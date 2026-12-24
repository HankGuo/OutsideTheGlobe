#!/usr/bin/env python3
"""Validate a recorded video and create a chronological frame contact sheet."""

import argparse
from datetime import datetime, timezone
import hashlib
import json
import math
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

STREAM_FIELDS = (
    "index", "codec_name", "codec_long_name", "profile", "codec_type",
    "width", "height", "pix_fmt", "r_frame_rate", "avg_frame_rate",
    "time_base", "start_time", "duration", "nb_frames", "nb_read_frames",
    "sample_rate", "channels", "channel_layout", "bit_rate",
)


def utc_now():
    return datetime.now(timezone.utc).isoformat()


def write_json(path, value):
    path = Path(path)
    handle = tempfile.NamedTemporaryFile(
        mode="w", encoding="utf-8", dir=path.parent,
        prefix=path.name + ".", suffix=".tmp", delete=False,
    )
    temporary = Path(handle.name)
    try:
        with handle:
            json.dump(value, handle, ensure_ascii=False, indent=2, allow_nan=False)
            handle.write("\n")
            handle.flush()
            os.fsync(handle.fileno())
        os.replace(temporary, path)
    finally:
        if temporary.exists():
            temporary.unlink()


def sha256(path):
    digest = hashlib.sha256()
    with Path(path).open("rb") as handle:
        for chunk in iter(lambda: handle.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def finite_number(value):
    if isinstance(value, bool) or value is None:
        return None
    try:
        result = float(value)
    except (TypeError, ValueError, OverflowError):
        return None
    return result if math.isfinite(result) else None


def executable(value):
    result = shutil.which(value)
    if result is None:
        raise FileNotFoundError(f"executable not found: {value}")
    return result


def run(command, timeout):
    return subprocess.run(
        list(map(str, command)), text=True, stdout=subprocess.PIPE,
        stderr=subprocess.PIPE, timeout=timeout, check=False,
    )


def summarize_stream(stream):
    result = {key: stream.get(key) for key in STREAM_FIELDS if key in stream}
    if "disposition" in stream:
        result["disposition"] = stream["disposition"]
    return result


def primary_video(streams):
    return next((
        stream for stream in streams
        if stream.get("codec_type") == "video"
        and not stream.get("disposition", {}).get("attached_pic")
    ), None)


def media_duration(probe):
    duration = finite_number(probe.get("format", {}).get("duration"))
    if duration is not None and duration > 0:
        return duration, "format"
    candidates = [
        finite_number(stream.get("duration")) for stream in probe.get("streams", [])
    ]
    candidates = [value for value in candidates if value is not None and value > 0]
    if candidates:
        return max(candidates), "streams"
    return None, None


def prepare_output(path, overwrite):
    path.mkdir(parents=True, exist_ok=True)
    frames = path / "frames"
    artifacts = [path / "video-qc.json", path / "contact-sheet.png", frames / "index.json"]
    artifacts.extend(frames.glob("frame_*.png"))
    existing = [item for item in artifacts if item.exists()]
    if existing and not overwrite:
        raise FileExistsError(
            f"QC artifacts already exist in {path}; pass --overwrite to replace tool-owned outputs"
        )
    for item in existing:
        if item.is_file() or item.is_symlink():
            item.unlink()
    frames.mkdir(exist_ok=True)
    return frames


def decode_video(ffmpeg, video, timeout):
    command = [
        ffmpeg, "-hide_banner", "-nostdin", "-v", "error", "-xerror",
        "-i", str(video), "-map", "0:v:0", "-map", "0:a?", "-f", "null", "-",
    ]
    try:
        result = run(command, timeout)
        return {
            "command": command,
            "returnCode": result.returncode,
            "stderr": result.stderr[-20000:],
            "timeoutSeconds": timeout,
            "complete": result.returncode == 0,
        }
    except subprocess.TimeoutExpired as error:
        return {
            "command": command,
            "returnCode": None,
            "stderr": (error.stderr or "")[-20000:] if isinstance(error.stderr, str) else "",
            "timeoutSeconds": timeout,
            "complete": False,
            "error": f"full decode exceeded {timeout} seconds",
        }


def extract_contact_sheet(ffmpeg, video, duration, video_stream, frames_dir, output, args):
    # Audio can extend beyond a recorder's final video frame. Sampling the
    # container duration in that gap produces a false missing-frame failure.
    video_duration = finite_number(video_stream.get("duration"))
    if video_duration is not None and video_duration > 0:
        duration = min(duration, video_duration)
    count = args.frames
    if count == 1:
        timestamps = [duration / 2]
    else:
        end_margin = min(0.25, duration * 0.1)
        end = max(0.0, duration - end_margin)
        timestamps = [end * index / (count - 1) for index in range(count)]

    extracted = []
    errors = []
    for index, timestamp in enumerate(timestamps):
        frame_path = frames_dir / f"frame_{index:03d}.png"
        command = [
            ffmpeg, "-hide_banner", "-nostdin", "-v", "error", "-y",
            "-ss", f"{timestamp:.6f}", "-i", str(video), "-map", "0:v:0",
            "-frames:v", "1", "-an", "-sn", "-dn", "-update", "1", str(frame_path),
        ]
        try:
            result = run(command, args.frame_timeout)
            if result.returncode != 0 or not frame_path.is_file() or frame_path.stat().st_size == 0:
                errors.append({
                    "timestampSeconds": round(timestamp, 6),
                    "returnCode": result.returncode,
                    "stderr": result.stderr[-10000:],
                })
                continue
        except subprocess.TimeoutExpired:
            errors.append({
                "timestampSeconds": round(timestamp, 6),
                "error": f"frame extraction exceeded {args.frame_timeout} seconds",
            })
            continue
        extracted.append({
            "index": index,
            "timestampSeconds": round(timestamp, 6),
            "path": str(frame_path),
            "bytes": frame_path.stat().st_size,
        })

    write_json(frames_dir / "index.json", {
        "video": str(video),
        "durationSeconds": duration,
        "ordering": "left-to-right, top-to-bottom",
        "frames": extracted,
        "errors": errors,
    })
    if errors:
        return {"frames": extracted, "errors": errors, "contactSheet": None}

    width = int(video_stream["width"])
    height = int(video_stream["height"])
    cell_width = args.cell_width
    cell_height = max(2, round(cell_width * height / width))
    if cell_height % 2:
        cell_height += 1
    columns = min(args.columns, count)
    rows = math.ceil(count / columns)
    partial = output.with_name("contact-sheet.partial.png")
    if partial.exists():
        partial.unlink()
    filter_graph = (
        f"scale={cell_width}:{cell_height}:force_original_aspect_ratio=decrease,"
        f"pad={cell_width}:{cell_height}:(ow-iw)/2:(oh-ih)/2:color=black,"
        f"tile={columns}x{rows}:nb_frames={count}:padding=8:margin=8:color=0x202020"
    )
    command = [
        ffmpeg, "-hide_banner", "-nostdin", "-v", "error", "-y",
        "-framerate", "1", "-start_number", "0", "-i", str(frames_dir / "frame_%03d.png"),
        "-vf", filter_graph, "-frames:v", "1", "-update", "1", str(partial),
    ]
    try:
        result = run(command, args.frame_timeout)
        if result.returncode != 0 or not partial.is_file() or partial.stat().st_size == 0:
            return {
                "frames": extracted,
                "errors": [{"stage": "tile", "returnCode": result.returncode, "stderr": result.stderr[-10000:]}],
                "contactSheet": None,
            }
    except subprocess.TimeoutExpired:
        return {
            "frames": extracted,
            "errors": [{"stage": "tile", "error": "contact sheet composition timed out"}],
            "contactSheet": None,
        }
    os.replace(partial, output)
    return {
        "frames": extracted, "errors": [], "contactSheet": str(output),
        "columns": columns, "rows": rows,
        "cellWidth": cell_width, "cellHeight": cell_height,
    }


def check_manifest(path, video, digest, required_markers):
    manifest_path = Path(path).expanduser().resolve()
    data = json.loads(manifest_path.read_text(encoding="utf-8"))
    issues = []
    if data.get("recordingComplete") is not True:
        issues.append("recording manifest does not confirm a finalized recording")
    if data.get("flowPassed") is not True:
        issues.append("recording manifest does not confirm a passing gameplay flow")
    runner = data.get("runner")
    if isinstance(runner, dict) and runner.get("returnCode") != 0:
        issues.append(f"recorded runner did not exit successfully: {runner.get('returnCode')}")
    recorded_path = data.get("video", {}).get("path")
    if recorded_path and Path(recorded_path).expanduser().resolve() != video:
        issues.append(f"manifest video path does not match: {recorded_path}")
    expected_hash = data.get("video", {}).get("sha256")
    if expected_hash and expected_hash != digest:
        issues.append("video SHA-256 differs from the recording manifest")
    names = [item.get("name") for item in data.get("markers", []) if isinstance(item, dict)]
    missing = [name for name in required_markers if name not in names]
    for name in missing:
        issues.append(f"required recording marker is missing: {name}")
    return {
        "path": str(manifest_path),
        "recordingComplete": data.get("recordingComplete"),
        "flowPassed": data.get("flowPassed"),
        "runner": data.get("runner"),
        "requiredMarkers": list(required_markers),
        "missingMarkers": missing,
    }, issues


def verify(args):
    video = Path(args.video).expanduser().resolve()
    if not video.is_file() or video.stat().st_size == 0:
        raise FileNotFoundError(f"video is missing or empty: {video}")
    numeric = (args.min_duration, args.max_duration, args.decode_timeout, args.frame_timeout)
    if not all(math.isfinite(value) for value in numeric):
        raise ValueError("duration bounds and timeouts must be finite")
    if args.min_duration < 0 or args.max_duration <= 0 or args.max_duration < args.min_duration:
        raise ValueError("duration bounds must satisfy 0 <= min-duration <= max-duration")
    if not 1 <= args.frames <= 64 or not 1 <= args.columns <= 8:
        raise ValueError("frames must be 1..64 and columns must be 1..8")
    if args.cell_width < 160 or args.decode_timeout <= 0 or args.frame_timeout <= 0:
        raise ValueError("cell width must be >=160 and timeouts must be positive")

    output = Path(args.output_dir).expanduser().resolve()
    frames_dir = prepare_output(output, args.overwrite)
    report_path = output / "video-qc.json"
    contact_path = output / "contact-sheet.png"
    report = {
        "schemaVersion": 1,
        "video": str(video),
        "bytes": video.stat().st_size,
        "sha256": sha256(video),
        "startedAt": utc_now(),
        "requirements": {
            "minDurationSeconds": args.min_duration,
            "maxDurationSeconds": args.max_duration,
            "audioRequired": args.require_audio,
        },
        "issues": [],
        "warnings": [],
        "passed": False,
    }

    ffprobe = executable(args.ffprobe)
    ffmpeg = executable(args.ffmpeg)
    probe_command = [
        ffprobe, "-v", "error", "-count_frames", "-show_format", "-show_streams",
        "-of", "json", str(video),
    ]
    try:
        result = run(probe_command, args.frame_timeout)
    except subprocess.TimeoutExpired:
        report["issues"].append("ffprobe timed out")
        write_json(report_path, report)
        return report
    if result.returncode != 0:
        report["issues"].append(f"ffprobe failed: {result.stderr[-10000:]}")
        write_json(report_path, report)
        return report
    try:
        probe = json.loads(result.stdout)
    except json.JSONDecodeError as error:
        report["issues"].append(f"ffprobe returned invalid JSON: {error}")
        write_json(report_path, report)
        return report
    report["probe"] = probe

    streams = probe.get("streams", [])
    video_stream = primary_video(streams)
    audio_streams = [stream for stream in streams if stream.get("codec_type") == "audio"]
    duration, duration_source = media_duration(probe)
    report["media"] = {
        "formatName": probe.get("format", {}).get("format_name"),
        "durationSeconds": duration,
        "durationSource": duration_source,
        "video": summarize_stream(video_stream) if video_stream else None,
        "audio": [summarize_stream(stream) for stream in audio_streams],
        "hasAudio": bool(audio_streams),
    }
    if video_stream is None:
        report["issues"].append("no primary video stream")
    else:
        if not isinstance(video_stream.get("width"), int) or video_stream["width"] <= 0:
            report["issues"].append("video width is missing or invalid")
        if not isinstance(video_stream.get("height"), int) or video_stream["height"] <= 0:
            report["issues"].append("video height is missing or invalid")
        decoded_frames = finite_number(video_stream.get("nb_read_frames"))
        if decoded_frames is None or decoded_frames <= 0:
            report["issues"].append("ffprobe could not count any decoded video frames")
    if duration is None or duration <= 0:
        report["issues"].append("media duration is missing, non-finite or zero")
    else:
        if duration < args.min_duration:
            report["issues"].append(
                f"duration {duration:.3f}s is below required {args.min_duration:.3f}s"
            )
        if duration > args.max_duration:
            report["issues"].append(
                f"duration {duration:.3f}s exceeds allowed {args.max_duration:.3f}s"
            )
    if not audio_streams:
        message = "no audio stream found in the recorded container"
        if args.require_audio:
            report["issues"].append(message)
        else:
            report["warnings"].append(message)
    for stream in audio_streams:
        channels = finite_number(stream.get("channels"))
        sample_rate = finite_number(stream.get("sample_rate"))
        if channels is None or channels <= 0 or sample_rate is None or sample_rate <= 0:
            report["issues"].append(f"audio stream {stream.get('index')} has invalid format metadata")

    if video_stream is not None:
        report["integrity"] = decode_video(ffmpeg, video, args.decode_timeout)
        if not report["integrity"]["complete"]:
            report["issues"].append("full audio/video decode failed or timed out")
    if args.manifest:
        try:
            manifest_result, manifest_issues = check_manifest(
                args.manifest, video, report["sha256"], args.require_marker,
            )
            report["manifest"] = manifest_result
            report["issues"].extend(manifest_issues)
        except (OSError, ValueError, json.JSONDecodeError) as error:
            report["issues"].append(f"cannot validate recording manifest: {error}")

    if (
        video_stream is not None and duration is not None and duration > 0
        and isinstance(video_stream.get("width"), int) and video_stream["width"] > 0
        and isinstance(video_stream.get("height"), int) and video_stream["height"] > 0
    ):
        report["visualReview"] = extract_contact_sheet(
            ffmpeg, video, duration, video_stream, frames_dir, contact_path, args,
        )
        for error in report["visualReview"]["errors"]:
            report["issues"].append(f"frame extraction/contact sheet failed: {error}")
    else:
        report["visualReview"] = {"frames": [], "contactSheet": None}

    report["passed"] = not report["issues"]
    report["finishedAt"] = utc_now()
    write_json(report_path, report)
    return report


def build_parser():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("video")
    parser.add_argument("--output-dir", help="default: <video-stem>-qc beside the video")
    parser.add_argument("--overwrite", action="store_true", help="replace only this tool's QC artifacts")
    parser.add_argument("--min-duration", type=float, default=0.0, help="minimum seconds; actual duration must also be >0")
    parser.add_argument("--max-duration", type=float, default=86400.0)
    parser.add_argument("--require-audio", action="store_true")
    parser.add_argument("--manifest", help="recording.json from record_gameplay.py")
    parser.add_argument("--require-marker", action="append", default=[], help="required manifest marker; repeatable")
    parser.add_argument("--frames", type=int, default=12)
    parser.add_argument("--columns", type=int, default=4)
    parser.add_argument("--cell-width", type=int, default=480)
    parser.add_argument("--decode-timeout", type=float, default=600.0)
    parser.add_argument("--frame-timeout", type=float, default=60.0)
    parser.add_argument("--ffmpeg", default="ffmpeg")
    parser.add_argument("--ffprobe", default="ffprobe")
    return parser


def main():
    parser = build_parser()
    args = parser.parse_args()
    if args.output_dir is None:
        video = Path(args.video).expanduser().resolve()
        args.output_dir = str(video.with_name(video.stem + "-qc"))
    try:
        report = verify(args)
        print(json.dumps({
            "ok": report["passed"],
            "video": report["video"],
            "durationSeconds": report.get("media", {}).get("durationSeconds"),
            "hasAudio": report.get("media", {}).get("hasAudio"),
            "decoded": report.get("integrity", {}).get("complete"),
            "contactSheet": report.get("visualReview", {}).get("contactSheet"),
            "report": str(Path(args.output_dir).expanduser().resolve() / "video-qc.json"),
            "issues": report["issues"],
            "warnings": report["warnings"],
        }, ensure_ascii=False))
        return 0 if report["passed"] else 1
    except Exception as error:
        print(json.dumps({
            "ok": False, "error": f"{type(error).__name__}: {error}",
        }, ensure_ascii=False))
        return 2


if __name__ == "__main__":
    sys.exit(main())

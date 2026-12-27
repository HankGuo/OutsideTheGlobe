#!/usr/bin/env python3
"""Package verified PICO V7.0.0 emulator recording into submission media under assets/v7/."""
import argparse
import hashlib
import json
from pathlib import Path
import shutil
import subprocess
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
FONT = "/System/Library/Fonts/Hiragino Sans GB.ttc"
LABELS = [
    ("showcase-dormant", "一颗装不下客厅的雪球"),
    ("step-a-wake-up", "轻触或轻摇，第一片雪逃出玻璃"),
    ("showcase-wake-up", "轻触或轻摇，第一片雪逃出玻璃"),
    ("step-b-lantern-drag", "黄铜提灯自由拖移，零排斥靠近雪屋"),
    ("step-b-globe-rotate", "轻转雪球，寻找背面暗藏的面包坊"),
    ("showcase-globe-drag", "轻转雪球，寻找背面暗藏的面包坊"),
    ("step-c-discover-1", "风铃屋顶亮起，雪桥开始生长"),
    ("showcase-discover-1", "风铃屋顶亮起，雪桥开始生长"),
    ("step-c-discover-2", "阁楼暖窗点亮，面包坊漫出桌面"),
    ("showcase-discover-2", "阁楼暖窗点亮，面包坊漫出桌面"),
    ("step-c-discover-3", "松林铺满地面，球心反转镜已解锁"),
    ("showcase-discover-3", "松林铺满地面，球心反转镜已解锁"),
    ("step-d-mood-align-0", "切换光色，重绘客厅冬夜"),
    ("showcase-mood-aurora-0", "切换为极光静夜"),
    ("step-d-mood-candle", "切换为烛光童话"),
    ("showcase-mood-candle", "切换为烛光童话"),
    ("step-d-spread-1", "切换溢出蔓延方向"),
    ("showcase-spread-shift", "切换溢出蔓延方向"),
    ("step-e-enter-reversal", "进入球内反转，窗外客厅正落雪"),
    ("showcase-enter-reversal", "进入球内反转，窗外客厅正落雪"),
    ("step-e-exit-reversal", "回到桌面微缩视角"),
    ("showcase-exit-reversal", "回到桌面微缩视角"),
    ("step-f-visit2-restored", "重启后跨夜留存 · 解锁第 2 次冬夜"),
    ("step-f-discover-1", "探寻重逢后的新微光"),
    ("showcase-final-secret", "继续点亮桌边微光"),
    ("showcase-final-shake", "轻摇雪球，再落一场雪"),
    ("step-g-recenter-anchor", "随时重定桌面落点"),
    ("step-g-eye-toggle-on", "可选眼动微光（不支持时自动回退）"),
    ("step-g-visitor-tour-reset", "初见模式重置给朋友，保留收藏"),
    ("all_v7_flows_passed", "全部 V7.1.0 流程通过 · PICO 模拟器"),
    ("story_recording_passed", "V7.1.0 连续实录演示 · PICO 模拟器"),
]
SKIP_PREFIXES = (
    "process", "grant_", "spatial_permission", "log:", "log_any:", "world_event",
    "stage_state", "restore_event", "screenshot", "visible-panel-pixels",
    "panel_text", "panel_accessibility_click", "scene_focus_pointer",
    "previous-volume-removed",
)
SCREENSHOT_SPECS = [
    (["01-dormant.png"], "landscape.png", "轻触或轻摇，唤醒客厅里的冬夜雪球"),
    (["02-awakened.png"], "01-awakened.png", "第一片雪逃出玻璃，漫上现实桌面"),
    (["03-table-overflow.png"], "02-table-overflow.png", "提灯探微，钟楼、雪桥、可可摊与生灵现身"),
    (["04-mood-shift.png", "04-mood-aurora.png"], "03-mood-shift.png", "极光雪夜与蔓延方向，随心改写客厅"),
    (["05-reversal.png", "05-inside-globe-reversal.png"], "04-reversal.png", "空间反转 · 走进雪球，窗外正落雪"),
    (["06-finale.png", "06-visit2-replay.png"], "05-finale.png", "跨夜留存 · 每次重逢都有新微光"),
]
HIGHLIGHT_CANDIDATES = [
    (["showcase-wake-up", "step-a-wake-up"], 4.5, 0.2, "唤醒雪球 · 雪景溢出"),
    (["showcase-discover-1", "step-c-discover-1"], 4.0, 0.0, "风铃屋顶 · 桌沿初雪"),
    (["showcase-discover-2", "step-c-discover-2"], 4.5, 0.0, "钟楼、雪桥与可可摊绽放"),
    (["showcase-globe-drag", "step-b-globe-rotate"], 4.0, 0.2, "轻转雪球 · 自由交互"),
    (["showcase-mood-aurora-0", "showcase-mood-candle", "step-d-mood-align-0", "step-d-mood-candle"], 4.0, 0.0, "极光静夜 · 改写客厅"),
    (["showcase-enter-reversal", "step-e-enter-reversal"], 6.0, 0.2, "空间反转 · 置身球内"),
    (["showcase-final-secret", "showcase-final-shake", "step-f-discover-1"], 3.0, 0.0, "微光延续 · 跨夜重逢"),
]


def run(command, timeout=900):
    print(" ".join(map(str, command)), flush=True)
    result = subprocess.run(
        list(map(str, command)),
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        text=True,
        timeout=timeout,
        check=False,
    )
    if result.returncode:
        raise RuntimeError(f"command failed ({result.returncode}):\n{result.stdout[-8000:]}")
    return result.stdout


def font(size):
    return ImageFont.truetype(FONT, size)


def has_audio_stream(video):
    out = subprocess.check_output([
        "ffprobe", "-v", "error", "-select_streams", "a:0",
        "-show_entries", "stream=codec_type", "-of", "csv=p=0", str(video),
    ], text=True, timeout=30)
    return "audio" in out


def markers(manifest):
    source = {name: label for name, label in LABELS}
    selected = []
    for marker in manifest["markers"]:
        name = marker.get("name", "")
        if not name.startswith("step:"):
            continue
        action = name[5:]
        if action in source and not action.startswith(SKIP_PREFIXES):
            selected.append({"atSec": marker["atSec"], "label": source[action], "action": action})
    valid_endings = {"all_v7_flows_passed", "story_recording_passed"}
    if not selected or selected[-1]["action"] not in valid_endings:
        raise RuntimeError("verified V7 recording has no completion marker")
    return selected


def make_guide(output, timeline):
    def stamp(sec):
        minutes, ms = divmod(round(max(0.0, sec) * 1000), 60000)
        return f"{minutes // 60:02d}:{minutes % 60:02d}:{ms // 1000:02d},{ms % 1000:03d}"

    lines = []
    for item, nxt in zip(timeline, timeline[1:]):
        start = item["atSec"]
        end = min(start + 2.8, nxt["atSec"] - 0.03)
        if end - start >= 0.65:
            lines.append(f"{len(lines) + 1}\n{stamp(start)} --> {stamp(end)}\n{item['label']}\n")
    output.write_text("\n".join(lines), encoding="utf-8")


def make_screenshot(source, output, caption):
    canvas = Image.new("RGBA", (2560, 1440), (16, 27, 41, 255))
    scene = Image.open(source).convert("RGBA")
    w, h = scene.size
    crop_h = round(w * 0.75)
    y = min(round(h * 0.20), h - crop_h)
    scene = scene.crop((0, y, w, y + crop_h)).resize((1920, 1440), Image.Resampling.LANCZOS)
    canvas.alpha_composite(scene, (640, 0))
    draw = ImageDraw.Draw(canvas)
    draw.text((80, 170), "一颗装不下客厅的雪球", font=font(42), fill=(248, 246, 238, 255))
    draw.text((80, 285), "一颗装不下客厅的雪球 · V7.1.0", font=font(24), fill=(230, 199, 124, 255))
    draw.text((80, 335), "Outside the Globe · V7.1.0", font=font(22), fill=(182, 206, 219, 255))
    draw.text((80, 445), caption, font=font(26), fill=(255, 255, 255, 255))
    draw.text((80, 550), "雪景溢出 · 空间反转 · 跨夜重逢", font=font(24), fill=(209, 223, 232, 255))
    draw.text((80, 1280), "PICO 模拟器实录 / 自动输入演示", font=font(22), fill=(159, 215, 220, 255))
    canvas.save(output)


def find_marker_start(manifest, names):
    begins = {}
    steps = {}
    for marker in manifest["markers"]:
        name = marker.get("name", "")
        if name.startswith("step:gesture-begin:"):
            begins.setdefault(name.removeprefix("step:gesture-begin:"), marker["atSec"])
        elif name.startswith("step:"):
            steps.setdefault(name[5:], marker["atSec"])
    for candidate in names:
        if candidate in begins:
            return candidate, begins[candidate]
        if candidate in steps:
            return candidate, steps[candidate]
    return None, None


def make_store_highlights(video, output, manifest):
    parts = output.parent / "source" / "cuts"
    parts.mkdir(parents=True, exist_ok=True)
    with_audio = has_audio_stream(video)
    selected = []
    for names, length, offset, title in HIGHLIGHT_CANDIDATES:
        matched, base_sec = find_marker_start(manifest, names)
        if matched is not None:
            selected.append((matched, max(0.0, base_sec + offset), length, title))
    if not selected:
        raise RuntimeError("no V7 timeline markers available for vibe-30s.mp4 highlights")

    cuts = []
    total = len(selected)
    for idx, (action, start, length, title) in enumerate(selected):
        cuts.append({"action": action, "start": round(start, 3), "duration": length, "title": title})
        sidebar = Image.new("RGB", (480, 1080), (14, 29, 36))
        draw = ImageDraw.Draw(sidebar)
        draw.text((40, 84), "OUTSIDE THE GLOBE    /    V7", font=font(22), fill="#e6c37e")
        draw.line((40, 160, 440, 160), fill="#967848", width=2)
        draw.text((40, 316), "一颗装不下客厅的雪球", font=font(28), fill="#e5eeee")
        draw.text((40, 364), "V7.1.0", font=font(22), fill="#9fd7dc")
        draw.text((40, 468), title, font=font(32), fill="#ffd281")
        draw.text((40, 855), f"{idx + 1:02}   /   {total:02}", font=font(28), fill="#d6b779")
        draw.text((40, 943), "PICO 模拟器实录 / 自动输入演示", font=font(20), fill="#cbe3de")
        sidebar_path = parts / f"{idx}.png"
        sidebar.save(sidebar_path)
        cmd = [
            "ffmpeg", "-nostdin", "-loglevel", "error", "-y", "-threads", "3",
            "-ss", f"{start:.3f}", "-i", str(video),
            "-loop", "1", "-framerate", "30", "-i", str(sidebar_path),
            "-filter_complex",
            "[0:v]setpts=PTS-STARTPTS,crop=iw:trunc(iw*0.75/2)*2:0:trunc(ih*0.20/2)*2,"
            "scale=1440:1080,setsar=1,fps=30[game];"
            "[1:v][game]hstack=shortest=1,format=yuv420p[v]",
            "-map", "[v]",
        ]
        if with_audio:
            cmd.extend(["-map", "0:a:0", "-c:a", "pcm_s16le"])
        else:
            cmd.append("-an")
        cmd.extend([
            "-t", str(length), "-c:v", "libx264", "-threads", "4",
            "-preset", "veryfast", "-crf", "18", str(parts / f"{idx}.mov"),
        ])
        run(cmd)

    (parts / "cuts.json").write_text(json.dumps(cuts, ensure_ascii=False, indent=2), encoding="utf-8")
    listing = parts / "list.txt"
    listing.write_text("".join(f"file '{i}.mov'\n" for i in range(len(selected))), encoding="utf-8")
    concat_cmd = [
        "ffmpeg", "-nostdin", "-loglevel", "error", "-y", "-f", "concat",
        "-i", str(listing), "-map", "0:v", "-c:v", "copy",
    ]
    if with_audio:
        concat_cmd.extend(["-map", "0:a", "-c:a", "aac", "-b:a", "192k"])
    concat_cmd.extend(["-t", "30", "-movflags", "+faststart", str(output)])
    run(concat_cmd)


def main():
    parser = argparse.ArgumentParser(description="Package verified PICO V7.0.0 gameplay into submission media")
    parser.add_argument("run_dir", help="directory containing gameplay.mp4 and recording.json")
    parser.add_argument("--result", default=str(ROOT / "build/e2e/simulator-regression/result.json"))
    parser.add_argument("--out", default=str(ROOT / "assets/v7"))
    parser.add_argument("--overwrite", action="store_true")
    args = parser.parse_args()

    run_dir = Path(args.run_dir).resolve()
    out = Path(args.out).resolve()
    if out.exists() and any(out.iterdir()) and not args.overwrite:
        raise FileExistsError(f"output is not empty; pass --overwrite to replace generated media: {out}")
    out.mkdir(parents=True, exist_ok=True)
    (out / "screenshots").mkdir(exist_ok=True)
    (out / "source").mkdir(exist_ok=True)

    manifest = json.loads((run_dir / "recording.json").read_text(encoding="utf-8"))
    if not manifest.get("passed") or not manifest.get("recordingComplete"):
        raise RuntimeError("the recording is incomplete or its gameplay flow failed")
    video = run_dir / "gameplay.mp4"
    timeline = markers(manifest)
    result = json.loads(Path(args.result).read_text(encoding="utf-8"))
    if not result.get("passed"):
        raise RuntimeError("simulator result did not pass")

    apk_path = ROOT / "app/build/outputs/apk/debug/app-debug.apk"
    apk_hash = hashlib.sha256(apk_path.read_bytes()).hexdigest()
    result_hash = result.get("apkSha256") or result.get("debugApkSha256")
    manifest_hash = manifest.get("debugApkSha256") or manifest.get("apkSha256")
    if result_hash != apk_hash or manifest_hash != apk_hash:
        raise ValueError("APK differs from the recorded build")
    if Path(manifest["timelineSource"]).resolve() != Path(args.result).resolve():
        raise ValueError("recording and screenshots come from different runs")

    digester = hashlib.sha256()
    with video.open("rb") as stream:
        for block in iter(lambda: stream.read(2**20), b""):
            digester.update(block)
    source_hash = digester.hexdigest()
    if source_hash != manifest["video"]["sha256"]:
        raise RuntimeError("gameplay video differs from the recording manifest")

    shutil.copy2(video, out / "full-gameplay-original.mp4")
    make_guide(out / "full-gameplay.srt", timeline)

    shot_dir = Path(args.result).parent / "screenshots"
    screenshot_files = {}
    for candidates, filename, caption in SCREENSHOT_SPECS:
        source = next((shot_dir / name for name in candidates if (shot_dir / name).is_file()), None)
        if source is None:
            raise FileNotFoundError(f"none of {candidates} found in {shot_dir}")
        make_screenshot(source, out / "screenshots" / filename, caption)
        shutil.copy2(source, out / "source" / source.name)
        screenshot_files[filename] = f"screenshots/{filename}"

    make_store_highlights(video, out / "vibe-30s.mp4", manifest)
    run([
        "ffmpeg", "-hide_banner", "-nostdin", "-v", "warning", "-y",
        "-i", str(out / "screenshots/04-reversal.png"), "-frames:v", "1",
        "-q:v", "2", "-update", "1", str(out / "vibe-cover.jpg"),
    ], timeout=120)

    metadata = {
        "version": "7.1.0",
        "title": "一颗装不下客厅的雪球 · V7.1.0",
        "captureSource": "PICO Emulator 6.3.1 / 模拟器实录（自动指针与面板无障碍点击）",
        "disclosure": "PICO 模拟器实录 / 自动输入演示",
        "deviceValidation": "pending",
        "recording": str(run_dir / "recording.json"),
        "simulatorResult": str(Path(args.result).resolve()),
        "simulatorResultSha256": hashlib.sha256(Path(args.result).read_bytes()).hexdigest(),
        "apkSha256": apk_hash,
        "inputReality": "Automated emulator input; human playability and headset validation remain pending",
        "sourceVideoSha256": source_hash,
        "timelineSteps": timeline,
        "files": {
            "original": "full-gameplay-original.mp4",
            "subtitles": "full-gameplay.srt",
            "storeClip": "vibe-30s.mp4",
            "cover": "vibe-cover.jpg",
            "screenshots": screenshot_files,
        },
    }
    (out / "media-manifest.json").write_text(
        json.dumps(metadata, ensure_ascii=False, indent=2), encoding="utf-8"
    )
    print(json.dumps({"passed": True, "version": "7.1.0", "out": str(out), "steps": len(timeline)}, ensure_ascii=False))


if __name__ == "__main__":
    main()

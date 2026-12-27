#!/usr/bin/env python3
"""Record the PICO emulator framebuffer through the AEMU Test Server."""

import argparse
from datetime import datetime, timezone
import hashlib
import importlib.util
import json
import math
import os
from pathlib import Path
import re
import signal
import subprocess
import sys
import tempfile
import time
import uuid

ROOT = Path(__file__).resolve().parents[1]
CLIENT_PATH = Path(os.getenv("PICO_HOME", Path.home() / "Library/PICO/sdk")) / (
    "6.3/emulator/skills/emulator-test-server-client/client.py"
)
DEFAULT_OUTPUT = ROOT / "build" / "e2e" / "gameplay-recordings"
PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
PNG_END = b"\x00\x00\x00\x00IEND\xaeB`\x82"


def utc_now():
    return datetime.now(timezone.utc).isoformat()


def safe_name(value):
    result = re.sub(r"[^\w.-]+", "-", value, flags=re.UNICODE).strip("-.")
    if not result or result in (".", ".."):
        raise ValueError("name must contain letters, numbers, dots, underscores or dashes")
    return result[:80]


def load_client_class(path):
    path = Path(path).expanduser().resolve()
    spec = importlib.util.spec_from_file_location("pico_recording_client", path)
    if spec is None or spec.loader is None:
        raise RuntimeError(f"cannot load PICO client: {path}")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module.Client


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


def png_info(path):
    path = Path(path)
    with path.open("rb") as handle:
        header = handle.read(24)
        handle.seek(-12, os.SEEK_END)
        end = handle.read(12)
    if len(header) != 24 or header[:8] != PNG_SIGNATURE or header[12:16] != b"IHDR":
        raise RuntimeError(f"not a complete PNG screenshot: {path}")
    if end != PNG_END:
        raise RuntimeError(f"PNG screenshot has no final IEND chunk: {path}")
    width = int.from_bytes(header[16:20], "big")
    height = int.from_bytes(header[20:24], "big")
    if width <= 0 or height <= 0:
        raise RuntimeError(f"PNG screenshot has invalid dimensions: {path}")
    return {"bytes": path.stat().st_size, "width": width, "height": height}


def error_info(error, stage):
    result = {
        "stage": stage,
        "type": type(error).__name__,
        "message": str(error),
        "at": utc_now(),
    }
    kind = getattr(error, "kind", None)
    if kind is not None:
        result["kind"] = kind
    details = getattr(error, "details", None)
    if isinstance(details, dict):
        result["details"] = details
    return result


def take_screenshot(client, output, force_16_by_9=False):
    output = Path(output).expanduser().resolve()
    if output.suffix != ".png":
        raise ValueError("screenshot output must use lowercase .png")
    output.parent.mkdir(parents=True, exist_ok=True)
    response = client.capture_screenshot(str(output), force_16_by_9=force_16_by_9)
    data = response["data"]
    if data.get("saved") is not True or data.get("filePath") != str(output):
        raise RuntimeError(f"PICO screenshot was not saved at the requested path: {response}")
    info = png_info(output)
    info.update({"path": str(output), "response": response})
    return info


class GameplayRecorder:
    """Own one command-initiated recording; never stop another client's session."""

    def __init__(
        self, output_root=DEFAULT_OUTPUT, name="gameplay", host="127.0.0.1",
        port=20178, timeout=8.0, client_path=CLIENT_PATH, client=None,
        force_16_by_9=False, capture_cursor=False, start_timeout=20.0,
        stop_timeout=90.0, poll_interval=0.2, stable_seconds=1.0,
    ):
        self.name = safe_name(name)
        self.run_dir = Path(output_root).expanduser().resolve() / self.name
        if self.run_dir.exists():
            raise FileExistsError(f"recording run directory already exists: {self.run_dir}")
        timing = (start_timeout, stop_timeout, poll_interval, stable_seconds)
        if not all(math.isfinite(value) for value in timing):
            raise ValueError("recording timeouts and intervals must be finite")
        if min(start_timeout, stop_timeout, poll_interval) <= 0 or stable_seconds < 0:
            raise ValueError("timeouts and poll interval must be positive; stable seconds may be zero")
        client_path = Path(client_path).expanduser().resolve()
        self.client = client or load_client_class(client_path)(
            host=host, port=port, timeout=timeout,
        )
        self.force_16_by_9 = force_16_by_9
        self.capture_cursor = capture_cursor
        self.start_timeout = start_timeout
        self.stop_timeout = stop_timeout
        self.poll_interval = poll_interval
        self.stable_seconds = stable_seconds
        self.run_dir.mkdir(parents=True)
        self.screenshot_dir = self.run_dir / "screenshots"
        self.screenshot_dir.mkdir()
        self.video_path = self.run_dir / "gameplay.mp4"
        self.temporary_video_path = self.run_dir / f".{uuid.uuid4().hex}.partial.mp4"
        self.manifest_path = self.run_dir / "recording.json"
        self._start_attempted = False
        self._start_accepted = False
        self._stop_attempted = False
        self._active = False
        self._complete = False
        self._closed = False
        self._origin = None
        self.manifest = {
            "schemaVersion": 1,
            "name": self.name,
            "createdAt": utc_now(),
            "status": "created",
            "recordingComplete": False,
            "clientPath": str(client_path),
            "connection": {"host": host, "port": port},
            "options": {
                "force16By9": force_16_by_9,
                "captureCursor": capture_cursor,
            },
            "video": {
                "path": str(self.video_path),
                "temporaryPath": str(self.temporary_video_path),
            },
            "recordingStates": [],
            "markers": [],
            "screenshots": [],
            "errors": [],
        }
        self._save()

    def _save(self):
        self.manifest["updatedAt"] = utc_now()
        write_json(self.manifest_path, self.manifest)

    def _elapsed(self):
        if self._origin is None:
            return None
        return round(time.monotonic() - self._origin, 3)

    def _state(self):
        data = self.client.get_recording_state()["data"]
        current = {
            "at": utc_now(),
            "atSec": self._elapsed(),
            "state": data["state"],
            "source": data["source"],
            "filePath": data["filePath"],
        }
        previous = self.manifest["recordingStates"][-1] if self.manifest["recordingStates"] else None
        if previous is None or any(previous[key] != current[key] for key in ("state", "source", "filePath")):
            self.manifest["recordingStates"].append(current)
        return data

    def _owns_active_state(self, data):
        return (
            data.get("source") == "Command"
            and data.get("filePath") == str(self.temporary_video_path)
        )

    def _require_owned_active_state(self, data):
        if not self._owns_active_state(data):
            raise RuntimeError(f"recording is owned by another session or path: {data}")

    def _fail(self, stage, error):
        self.manifest["status"] = "failed"
        self.manifest["errors"].append(error_info(error, stage))
        self._save()

    def start(self):
        if self._start_attempted or self._closed:
            raise RuntimeError("recording session cannot be started twice")
        try:
            before = self._state()
            if before["state"] != "Idle":
                raise RuntimeError(f"recorder is busy: {before}")
            self._start_attempted = True
            response = self.client.start_recording(
                str(self.temporary_video_path),
                force_16_by_9=self.force_16_by_9,
                capture_cursor=self.capture_cursor,
            )
            self._start_accepted = True
            self.manifest["startResponse"] = response
            if response["data"]["filePath"] != str(self.temporary_video_path):
                raise RuntimeError(f"PICO changed the recording output path: {response}")
            deadline = time.monotonic() + self.start_timeout
            while True:
                state = self._state()
                if state["state"] == "Recording":
                    self._require_owned_active_state(state)
                    break
                if state["state"] == "Starting":
                    self._require_owned_active_state(state)
                elif state["state"] == "Idle":
                    raise RuntimeError(f"recording returned to Idle before it started: {state}")
                else:
                    raise RuntimeError(f"unexpected state while starting: {state}")
                if time.monotonic() >= deadline:
                    raise TimeoutError("recording did not reach Recording before start timeout")
                time.sleep(self.poll_interval)
            self._origin = time.monotonic()
            self._active = True
            self.manifest["status"] = "recording"
            self.marker("recording_started", {"requestId": response["requestId"]})
            return response
        except Exception as error:
            self._fail("start", error)
            raise

    def marker(self, name, data=None):
        if self._origin is None:
            raise RuntimeError("recording must be started before adding markers")
        item = {
            "name": str(name),
            "at": utc_now(),
            "atSec": self._elapsed(),
            "data": data,
        }
        self.manifest["markers"].append(item)
        self._save()
        return item

    def capture(self, name):
        if not self._active:
            raise RuntimeError("screenshot capture requires an active recording owned by this session")
        filename = f"{len(self.manifest['screenshots']) + 1:02d}-{safe_name(name)}.png"
        try:
            info = take_screenshot(
                self.client, self.screenshot_dir / filename,
                force_16_by_9=self.force_16_by_9,
            )
        except Exception as error:
            self._fail("screenshot", error)
            raise
        self.manifest["screenshots"].append(info)
        self.marker(f"screenshot:{name}", {
            key: value for key, value in info.items() if key != "response"
        })
        return info

    def _wait_until_idle(self):
        deadline = time.monotonic() + self.stop_timeout
        while True:
            state = self._state()
            if state["state"] == "Idle":
                return state
            self._require_owned_active_state(state)
            if time.monotonic() >= deadline:
                raise TimeoutError(f"recording did not reach Idle; last state: {state}")
            time.sleep(self.poll_interval)

    def _wait_until_stable(self):
        deadline = time.monotonic() + self.stop_timeout
        previous = None
        stable_since = None
        while True:
            try:
                stat = self.temporary_video_path.stat()
                current = (stat.st_size, stat.st_mtime_ns)
            except FileNotFoundError:
                current = None
            now = time.monotonic()
            if current is not None and current[0] > 0 and current == previous:
                if stable_since is None:
                    stable_since = now
                if now - stable_since >= self.stable_seconds:
                    return current
            else:
                stable_since = None
            previous = current
            if now >= deadline:
                raise TimeoutError("recording file did not become non-empty and stable")
            time.sleep(self.poll_interval)

    def stop(self):
        if self._complete:
            return self.manifest["video"]
        if self._closed:
            raise RuntimeError("recording session is closed")
        if not self._start_attempted:
            self.manifest["status"] = "not_started"
            self._closed = True
            self._save()
            return None
        try:
            state = self._state()
            if state["state"] in ("Starting", "Recording", "Stopping"):
                self._require_owned_active_state(state)
            if state["state"] in ("Starting", "Recording") or (
                state["state"] == "Idle" and self._start_accepted and not self._stop_attempted
            ):
                self._stop_attempted = True
                response = self.client.stop_recording()
                self.manifest["stopResponse"] = response
                if response["data"]["filePath"] != str(self.temporary_video_path):
                    raise RuntimeError(f"PICO stopped an unexpected recording path: {response}")
            idle = self._wait_until_idle()
            self.manifest["finalRecordingState"] = idle
            size, mtime_ns = self._wait_until_stable()
            self.marker("recording_stopped", {"state": "Idle"})
            self._active = False
            os.replace(self.temporary_video_path, self.video_path)
            self.manifest["video"].update({
                "bytes": self.video_path.stat().st_size,
                "sha256": sha256(self.video_path),
                "stableSize": size,
                "stableMtimeNs": mtime_ns,
                "finalizedAt": utc_now(),
            })
            self._complete = True
            self.manifest["recordingComplete"] = True
            self.manifest["status"] = "complete"
            self._save()
            return self.manifest["video"]
        except Exception as error:
            self._active = False
            self._fail("stop", error)
            raise

    def close(self, flow_error=None, runner=None):
        if self._closed:
            return self.manifest
        pending = None
        try:
            if not self._complete:
                self.stop()
        except Exception as error:
            pending = error
        finally:
            if flow_error is not None:
                if isinstance(flow_error, BaseException):
                    flow_error = error_info(flow_error, "runner")
                self.manifest["flowError"] = flow_error
            if runner is not None:
                self.manifest["runner"] = runner
            self.manifest["flowPassed"] = flow_error is None
            self.manifest["passed"] = self._complete and flow_error is None
            if not self._complete:
                self.manifest["status"] = "failed"
            elif flow_error is not None:
                self.manifest["status"] = "flow_failed"
            self._closed = True
            self._save()
        if pending is not None and flow_error is None:
            raise pending
        return self.manifest

    def __enter__(self):
        try:
            self.start()
        except Exception as error:
            self.close(flow_error=error)
            raise
        return self

    def __exit__(self, exc_type, exc, traceback):
        self.close(flow_error=exc)
        return False


def stop_runner(process):
    if process.poll() is not None:
        return process.returncode
    process.send_signal(signal.SIGINT)
    try:
        return process.wait(timeout=10)
    except subprocess.TimeoutExpired:
        process.terminate()
    try:
        return process.wait(timeout=5)
    except subprocess.TimeoutExpired:
        process.kill()
        return process.wait()


def attach_gameplay_timeline(recorder, result_path):
    result_path = Path(result_path).expanduser().resolve()
    result = json.loads(result_path.read_text(encoding="utf-8"))
    if result.get("passed") is not True:
        raise RuntimeError(f"gameplay result did not pass: {result_path}")
    steps = result.get("steps", [])
    names = {step.get("name") for step in steps}
    if "all_v7_flows_passed" in names:
        events = result.get("events", [])
        actions = {e.get("action") for e in events}
        if not {"wake_up", "secret_discovered", "mood_changed", "view_mode_changed"} <= actions:
            raise RuntimeError("V7 regression timeline lacks core WORLD_EVENT coverage")
    elif result.get("scope") == "v7_continuous_showcase":
        if "story_recording_passed" not in names:
            raise RuntimeError(f"V7 showcase timeline lacks story_recording_passed marker: {result_path}")
        events = result.get("events", [])
        actions = {e.get("action") for e in events}
        if not {"wake_up", "secret_discovered", "mood_changed", "view_mode_changed"} <= actions:
            raise RuntimeError("V7 showcase timeline lacks core WORLD_EVENT coverage")
        if not any(e.get("action") == "view_mode_changed" and e.get("view") == "INSIDE_GLOBE" for e in events):
            raise RuntimeError("V7 showcase timeline lacks INSIDE_GLOBE reversal")
    elif "all_flows_passed" not in names:
        story_names = {"player-start", "reveal-bell-c1", "return-bell-c1", "wind-c1",
                       "reveal-window-c2", "return-window-c2", "wind-c2",
                       "reveal-hearth-c3", "return-hearth-c3", "wind-c3",
                       "ending-sealed", "ending-released", "challenge-start",
                       "challenge-ending", "story_recording_passed"}
        if result.get("scope") != "story_dual_endings_and_challenge" or not story_names <= names:
            raise RuntimeError(f"gameplay timeline has no verified completion marker: {result_path}")
        events = result.get("events", [])
        story_endings = {e.get("detail") for e in events if e.get("action") == "ending_selected" and e.get("mode") == "STORY"}
        if story_endings != {"SEALED", "RELEASED"} or not any(e.get("action") == "challenge_record" and e.get("mode") == "CHALLENGE" for e in events):
            raise RuntimeError("recorded story lacks real dual endings or challenge score")
    runner_started = next(
        item for item in recorder.manifest["markers"] if item["name"] == "runner_started"
    )
    offset = result["startedMonotonic"] - recorder._origin
    if not -0.5 <= offset <= runner_started["atSec"] + 10:
        raise ValueError("timeline does not belong to this recording")
    recorder.manifest["debugApkSha256"] = result["debugApkSha256"]
    timeline = [{
        "name": f"step:{step['name']}",
        "atSec": round(offset + step["atSec"], 3),
        "data": step.get("data"),
    } for step in steps]
    recorder.manifest["markers"].extend(timeline)
    recorder.manifest["markers"].sort(key=lambda item: item.get("atSec") or 0)
    recorder.manifest["timelineSource"] = str(result_path)
    recorder.manifest["timelineStepCount"] = len(timeline)
    recorder._save()


def run_recording(args):
    command = list(args.command)
    if command and command[0] == "--":
        command.pop(0)
    if not command:
        raise ValueError("record requires a command after --")
    recorder = GameplayRecorder(
        output_root=args.output_root, name=args.name, host=args.host,
        port=args.port, timeout=args.timeout, client_path=args.client_path,
        force_16_by_9=args.force_16_by_9, capture_cursor=args.capture_cursor,
        start_timeout=args.start_timeout, stop_timeout=args.stop_timeout,
        stable_seconds=args.stable_seconds,
    )
    cwd = Path(args.cwd).expanduser().resolve()
    process = None
    returncode = None
    interrupted = False
    flow_error = None
    try:
        recorder.start()
        recorder.marker("runner_command", {"argv": command, "cwd": str(cwd)})
        process = subprocess.Popen(command, cwd=cwd)
        recorder.marker("runner_started", {"pid": process.pid})
        try:
            returncode = process.wait()
        except KeyboardInterrupt:
            interrupted = True
            returncode = stop_runner(process)
        recorder.marker("runner_finished", {"returnCode": returncode})
        if returncode == 0 and args.timeline:
            try:
                attach_gameplay_timeline(recorder, args.timeline)
            except Exception as error:
                flow_error = error_info(error, "timeline")
        if returncode != 0:
            flow_error = {
                "stage": "runner", "type": "RunnerFailed",
                "message": f"runner exited with {returncode}", "at": utc_now(),
            }
    except BaseException as error:
        flow_error = error_info(error, "runner")
        if process is not None and process.poll() is None:
            returncode = stop_runner(process)
    runner = {
        "argv": command, "cwd": str(cwd),
        "pid": process.pid if process is not None else None,
        "returnCode": returncode, "interrupted": interrupted,
    }
    recording_error = None
    try:
        recorder.close(flow_error=flow_error, runner=runner)
    except Exception as error:
        recording_error = error_info(error, "recording")
    manifest = recorder.manifest
    passed = (
        manifest.get("recordingComplete") is True
        and flow_error is None and recording_error is None and returncode == 0
    )
    print(json.dumps({
        "ok": passed,
        "recordingComplete": manifest.get("recordingComplete"),
        "runnerReturnCode": returncode,
        "video": manifest["video"]["path"] if manifest.get("recordingComplete") else None,
        "manifest": str(recorder.manifest_path),
        "flowError": flow_error,
        "recordingError": recording_error,
    }, ensure_ascii=False))
    if interrupted:
        return 130
    if returncode not in (None, 0):
        return returncode if 0 < returncode < 256 else 1
    return 0 if passed else 1


def build_parser():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--host", default="127.0.0.1")
    parser.add_argument("--port", type=int, default=20178)
    parser.add_argument("--timeout", type=float, default=8.0)
    parser.add_argument("--client-path", default=str(CLIENT_PATH))
    commands = parser.add_subparsers(dest="command_name", required=True)

    record = commands.add_parser("record", help="record a real emulator session around a runner command")
    record.add_argument("--output-root", default=str(DEFAULT_OUTPUT))
    record.add_argument("--name", required=True, help="new per-run directory name")
    record.add_argument("--cwd", default=str(ROOT))
    record.add_argument("--force-16-by-9", action=argparse.BooleanOptionalAction, default=False)
    record.add_argument("--capture-cursor", action=argparse.BooleanOptionalAction, default=False)
    record.add_argument("--start-timeout", type=float, default=20.0)
    record.add_argument("--stop-timeout", type=float, default=90.0)
    record.add_argument("--stable-seconds", type=float, default=1.0)
    record.add_argument("--timeline", help="passed simulator_e2e result.json to attach verified step markers")
    record.add_argument("command", nargs=argparse.REMAINDER, help="runner command after --")

    screenshot = commands.add_parser("screenshot", help="save one real PICO PNG screenshot")
    screenshot.add_argument("--output", required=True)
    screenshot.add_argument("--force-16-by-9", action=argparse.BooleanOptionalAction, default=False)
    screenshot.add_argument("--overwrite", action="store_true")
    commands.add_parser("status", help="read-only recording status query")
    return parser


def main():
    args = build_parser().parse_args()
    try:
        if args.command_name == "record":
            return run_recording(args)
        client = load_client_class(args.client_path)(
            host=args.host, port=args.port, timeout=args.timeout,
        )
        if args.command_name == "status":
            result = client.get_recording_state()
        else:
            output = Path(args.output).expanduser().resolve()
            if output.exists() and not args.overwrite:
                raise FileExistsError(f"screenshot exists; pass --overwrite to replace it: {output}")
            result = {"ok": True, "data": take_screenshot(
                client, output, force_16_by_9=args.force_16_by_9,
            )}
        print(json.dumps(result, ensure_ascii=False))
        return 0
    except Exception as error:
        print(json.dumps({"ok": False, "error": error_info(error, "command")}, ensure_ascii=False))
        return 1


if __name__ == "__main__":
    sys.exit(main())

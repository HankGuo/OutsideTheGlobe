#!/usr/bin/env python3
import importlib.util
import hashlib
import os
import json
import re
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ADB = Path(os.getenv("ANDROID_HOME", Path.home() / "Library/Android/sdk")) / "platform-tools/adb"
CLIENT_PATH = Path(os.getenv("PICO_HOME", Path.home() / "Library/PICO/sdk")) / (
    "6.3/emulator/skills/emulator-test-server-client/client.py"
)
OUT = Path(os.getenv("PICO_RUN_DIR", ROOT / "build" / "e2e" / "simulator-regression"))
PACKAGE = "com.hankguo.outsidetheglobe"
ACTIVITY = f"{PACKAGE}/.platform.LaunchActivity"
SPATIAL_PERMISSION = "com.picovr.permission.SPATIAL_DATA"
ASSET_LOAD_TIMEOUT = 100
UI_LABELS = {
    "player-start": "轻触雪球开始",
    "story-retry": "重试本章",
    "replay-choice": "回到最终选择",
    "challenge-start": "房间重组 · 90 秒",
    "challenge-retry": "重试挑战",
    "restart-story": "重玩故事",
    "aux-sealed": "辅助封存",
    "aux-released": "辅助释放",
    "reset-anchor": "重新找桌面",
    "enable-eye": "启用眼动微光",
    "request-eye-permission": "启用眼动微光",
    "disable-eye": "关闭眼动微光",
}
EVENT_RE = re.compile(
    r"GAME_EVENT seq=(\d+) action=(\S+) phase=(\S+) mode=(\S+) "
    r"chapter=(\d+) completed=(\d+)(?: detail=(.*))?$"
)

spec = importlib.util.spec_from_file_location("pico_emulator_client", CLIENT_PATH)
client_module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(client_module)
Client = client_module.Client


class Runner:
    def __init__(self):
        self.client = Client(port=20178, timeout=8.0)
        self.raw_lines = []
        self.seen_log_lines = set()
        self.events = []
        self.steps = []
        self.process_pid = None
        self.scene_needs_focus = True
        self.started = time.monotonic()
        OUT.mkdir(parents=True, exist_ok=True)
        (OUT / "screenshots").mkdir(exist_ok=True)
        (OUT / "requests").mkdir(exist_ok=True)

    def adb(self, *args):
        result = subprocess.run(
            [str(ADB), *map(str, args)],
            text=True,
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            timeout=45,
        )
        if result.returncode != 0:
            raise AssertionError(f"adb failed: {args}\n{result.stdout}")
        return result.stdout

    def track_process(self):
        deadline = time.monotonic() + 10
        while time.monotonic() < deadline:
            try:
                self.process_pid = self.adb("shell", "pidof", "-s", PACKAGE).strip().splitlines()[0]
                self.record("process", {"pid": self.process_pid})
                return
            except AssertionError:
                time.sleep(0.1)
        raise AssertionError("application process did not start within 10 seconds")

    def read_events(self):
        text = self.adb(
            "logcat", "-d", "-s",
            "OutsideTheGlobe:I", "OutsideTheGlobeScene:I", "OutsideTheGlobeAudio:I", "AndroidRuntime:E", "ActivityManager:I",
        )
        lines = [
            line for line in text.splitlines()
            if self.process_pid is None or f" {self.process_pid} " in line or "ANR in " in line
        ]
        new_lines = [line for line in lines if line not in self.seen_log_lines]
        self.raw_lines.extend(new_lines)
        self.seen_log_lines.update(new_lines)
        for line in new_lines:
            if "FATAL EXCEPTION" in line or "ANR in " in line:
                self.record("anr_detected", {"line": line})
                raise AssertionError(f"Guest fatal error: {line}")
            match = EVENT_RE.search(line)
            if match:
                self.events.append({
                    "seq": int(match.group(1)),
                    "action": match.group(2),
                    "phase": match.group(3),
                    "mode": match.group(4),
                    "chapter": int(match.group(5)),
                    "completed": int(match.group(6)),
                    "detail": match.group(7) or "",
                    "raw": line,
                })
        return new_lines

    def wait_log(self, text, timeout=30, include_history=False):
        mark = 0 if include_history else len(self.raw_lines)
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            self.read_events()
            if any(text in line for line in self.raw_lines[mark:]):
                self.record(f"log:{text}")
                return
            time.sleep(0.25)
        recent = "\n".join(self.raw_lines[-18:])
        raise AssertionError(f"log not observed: {text}\nRecent Guest logs:\n{recent}")

    def wait_event(self, action, phase, chapter=None, completed=None, mode=None,
                   detail=None, mark=0, timeout=15):
        deadline = time.monotonic() + timeout
        cached = len(self.events) > mark
        while time.monotonic() < deadline:
            if not cached:
                self.read_events()
            cached = False
            for event in self.events[mark:]:
                if event["action"] != action or event["phase"] != phase:
                    continue
                if chapter is not None and event["chapter"] != chapter:
                    continue
                if completed is not None and event["completed"] != completed:
                    continue
                if mode is not None and event["mode"] != mode:
                    continue
                if detail is not None and event["detail"] != detail:
                    continue
                self.record("guest_event", event)
                return event
            time.sleep(0.25)
        raise AssertionError(
            f"event not observed: action={action} phase={phase} chapter={chapter} "
            f"completed={completed} mode={mode} detail={detail}"
        )

    def ui_text(self):
        self.adb("shell", "uiautomator", "dump", "/sdcard/otg-e2e-ui.xml")
        return self.adb("shell", "cat", "/sdcard/otg-e2e-ui.xml")

    def assert_ui(self, text, timeout=15):
        deadline = time.monotonic() + timeout
        latest = ""
        while time.monotonic() < deadline:
            latest = self.ui_text()
            if text in latest:
                self.record(f"ui:{text}")
                return
            time.sleep(0.4)
        raise AssertionError(f"UI text not observed: {text}\n{latest[-2000:]}")

    def assert_ui_any(self, *texts, timeout=15):
        deadline = time.monotonic() + timeout
        latest = ""
        while time.monotonic() < deadline:
            latest = self.ui_text()
            matched = next((text for text in texts if text in latest), None)
            if matched:
                self.record(f"ui:{matched}")
                return
            time.sleep(0.4)
        raise AssertionError(f"UI text not observed: {texts}\n{latest[-2000:]}")

    def assert_panel_text(self, text, timeout=15):
        deadline = time.monotonic() + timeout
        latest = []
        while time.monotonic() < deadline:
            raw = self.adb(
                "shell", "uiautomator", "spatial", "snapshot",
                "--package", PACKAGE, "--max-nodes", "240", "--max-depth", "12",
            )
            data = json.loads(raw)
            latest = [node.get("text") for node in data.get("nodes", []) if node.get("text")]
            if any(text in value for value in latest):
                self.record("panel_text", {"text": text})
                return
            time.sleep(0.4)
        raise AssertionError(f"panel text not observed: {text}; actual={latest}")

    def record(self, name, data=None):
        self.steps.append({
            "name": name,
            "atSec": round(time.monotonic() - self.started, 3),
            "data": data,
        })

    def capture(self, name):
        path = OUT / "screenshots" / f"{name}.png"
        if path.exists():
            path = path.with_name(f"{name}-{len(self.steps):04}.png")
        response = self.client.capture_screenshot(str(path), force_16_by_9=False)
        if response["data"].get("saved") is not True:
            raise AssertionError(f"screenshot not saved: {response}")
        self.record("screenshot", str(path))
        # Fixed livingroom_night and default HMD pose. The dark teal UI panel is
        # absent in a background-only capture, even when ECS reports root=true.
        frame = subprocess.check_output([
            "ffmpeg", "-v", "error", "-i", str(path), "-vf",
            "scale=240:240,crop=86:75:149:60", "-frames:v", "1",
            "-pix_fmt", "rgb24", "-f", "rawvideo", "-"
        ], timeout=15)
        teal = sum(b > r + 2 and g > r + 3 and b < 100
                   for r, g, b in zip(frame[0::3], frame[1::3], frame[2::3]))
        self.record("visible-panel-pixels", {"shot": name, "count": teal})
        if name not in ("eye-permission-dialog", "failure", "error") and teal < 50:
            raise AssertionError(f"missing visible scene panel in {path}, pixels={teal}")

    def panel_tap_named(self, name, x, y):
        label = UI_LABELS[name]
        for _ in (1, 2):
            raw = self.adb(
                "shell", "uiautomator", "spatial", "snapshot",
                "--package", PACKAGE, "--max-nodes", "240", "--max-depth", "12",
            )
            nodes = {node["id"]: node for node in json.loads(raw).get("nodes", [])}
            for node in nodes.values():
                if node.get("text") != label:
                    continue
                target = nodes.get(node.get("parentNodeId"), node)
                if not target.get("clickable"):
                    continue
                response = json.loads(self.adb(
                    "shell", "uiautomator", "spatial", "action",
                    "--package", PACKAGE, "--node-id", target["id"], "--action-id", "16",
                ))
                self.record("panel_accessibility_click", {
                    "label": label, "nodeId": target["id"], "response": response,
                })
                if not response.get("performed"):
                    raise AssertionError(f"panel ACTION_CLICK failed: {response}")
                self.scene_needs_focus = True
                return
            time.sleep(0.4)
        raise AssertionError(f"no actionable panel node for {label}")

    def focus_scene(self):
        interaction = self.client.get_state()["data"]["interaction"]
        if interaction.get("trackingMode") != 0:
            self.client.set_mode("controller_right")
            self.scene_needs_focus = True
        if self.scene_needs_focus:
            response = self.client.drag(
                "controller", "right",
                [{"atMs": 0, "x": 0.50, "y": 0.18}, {"atMs": 180, "x": 0.53, "y": 0.18}],
                hold_before_ms=160, hold_after_ms=180, wait=True,
            )
            if response["data"].get("state") != "completed":
                raise AssertionError(f"scene focus pointer failed: {response}")
            self.scene_needs_focus = False
            time.sleep(0.25)
            self.record("scene_focus_pointer", {"x": 0.50, "y": 0.18})

    def await_synthetic_input_ready(self):
        if self.process_pid is None:
            self.track_process()
        deadline = time.monotonic() + 3
        while time.monotonic() < deadline:
            state = self.client.get_state()["data"]
            hand_active = state.get("handInput", {}).get("active", False)
            gaze_active = state.get("gazeInput", {}).get("active", False)
            pointer_active = state.get("inputAction", {}).get("active", False)
            if not hand_active and not gaze_active and not pointer_active:
                return
            time.sleep(0.1)
        raise AssertionError("synthetic input remains active before a new hand sequence")

    def wait_input(self, action, mark, accepted=True, timeout=15):
        expected = f"INPUT_EVENT action={action}"
        accepted_text = f"accepted={str(accepted).lower()}"
        deadline = time.monotonic() + timeout
        cached = len(self.raw_lines) > mark
        while time.monotonic() < deadline:
            if not cached:
                self.read_events()
            cached = False
            for line in self.raw_lines[mark:]:
                if expected not in line:
                    continue
                if accepted_text in line:
                    self.record(f"input:{action}:{accepted_text}", line)
                    return
                if "accepted=false" in line:
                    raise AssertionError(f"input rejected: {line}")
            time.sleep(0.2)
        raise AssertionError(f"input not observed: {expected} {accepted_text}")

    def tap(self, name, x, y, action, phase, **expected):
        self.await_synthetic_input_ready()
        self.focus_scene()
        self.read_events()
        mark = len(self.events)
        raw_mark = len(self.raw_lines)
        points = [
            {"atMs": 0, "x": x, "y": y},
            {"atMs": 180, "x": x + 0.03, "y": y},
        ]
        self.record("gesture-begin:" + name)
        for attempt in (1, 2):
            response = self.client.drag(
                "controller", "right", points,
                hold_before_ms=160, hold_after_ms=200, wait=True, wait_timeout=30,
            )
            if response["data"].get("state") != "completed":
                raise AssertionError(f"Guest pointer tap failed: {response}")
            # The same physical poke can be classified by PICO as either a
            # direct spatial tap or a short drag. Require the real game event
            # AND one of the two matching Guest input paths; never synthesize it.
            try:
                self.wait_event(action, phase, mark=mark, timeout=10, **expected)
                break
            except AssertionError:
                self.read_events()
                if self.events[mark:] or attempt == 2:
                    raise
                self.record("input_delivery_retry", {"name": name, "attempt": 2})
                self.scene_needs_focus = True
                self.focus_scene()
        deadline = time.monotonic() + 15
        tap_path = None
        while time.monotonic() < deadline:
            self.read_events()
            for line in self.raw_lines[raw_mark:]:
                if "INPUT_EVENT action=tap target=GLOBE " in line:
                    tap_path = "spatial_tap"
                elif "INPUT_EVENT action=short_poke_tap accepted=true" in line:
                    tap_path = "short_poke_tap"
                if tap_path:
                    self.record("input:globe_tap:" + tap_path, line)
                    break
            if tap_path:
                break
            time.sleep(0.2)
        if not tap_path:
            raise AssertionError("Guest input absent: neither direct GLOBE tap nor accepted short poke")
        self.record(name, {"input": "guest_pointer", "gesturePath": tap_path, "points": points})

    def ui_tap(self, name, x, y, action, phase, **expected):
        for attempt in (1, 2):
            self.await_synthetic_input_ready()
            self.read_events()
            mark = len(self.events)
            self.panel_tap_named(name, x, y)
            try:
                self.wait_event(action, phase, mark=mark, timeout=10, **expected)
                self.record(name, {"attempt": attempt})
                return
            except AssertionError:
                unexpected = [event["action"] for event in self.events[mark:]]
                if unexpected:
                    raise AssertionError(f"unexpected game events after UI tap: {unexpected}")
                if attempt == 2:
                    raise
                self.record("ui_focus_retry", {"name": name})
                time.sleep(0.5)

    def ui_action(self, name, x, y):
        self.await_synthetic_input_ready()
        self.panel_tap_named(name, x, y)
        self.record(name)

    def drag(self, name, points, action, phase, **expected):
        self.hand(name, points[0], points[-1], action, phase, ready_phase="RETURN", **expected)

    def hand(self, name, start, end, action, phase, start_depth=0.95,
             end_depth=None, ready_phase=None, ready_chapter=None, waypoints=None, **expected):
        if ready_phase is not None:
            chapter_number = ready_chapter if ready_chapter is not None else expected.get("chapter")
            chapter = f" chapter={chapter_number}" if chapter_number is not None else ""
            mode = f" mode={expected['mode']}" if "mode" in expected else ""
            self.wait_log(
                f"INTERACTABLES_READY phase={ready_phase}{chapter}{mode}",
                timeout=15, include_history=True,
            )
        self.await_synthetic_input_ready()
        self.focus_scene()
        depth_end = start_depth if end_depth is None else end_depth
        anchors = waypoints or [start, end]
        # Allow deliberately slower physical gestures during simultaneous
        # capture. Keep the same placement, game events and input assertions.
        gesture_ms = int(os.getenv("PICO_GESTURE_MS", "2350"))
        settle_ms = int(os.getenv("PICO_GESTURE_SETTLE_MS", "330"))
        if not 2350 <= gesture_ms <= 5000 or not 330 <= settle_ms <= 1200:
            raise ValueError("invalid physical gesture timing")
        points = []
        for index, (x, y) in enumerate(anchors):
            at_ms = round(index * gesture_ms / (len(anchors) - 1))
            points.append({
                "atMs": at_ms, "x": x, "y": y,
            })
        request = {
            "backend": "guest_pointer",
            "source": "controller",
            "path": points,
            "holdBeforeMs": 380,
            "holdAfterMs": settle_ms,
            "requestedDepthMeters": [start_depth, depth_end],
        }
        request_path = OUT / "requests" / f"{len(self.steps):04}-{name}.json"
        request_path.write_text(json.dumps(request, indent=2), encoding="utf-8")
        self.read_events()
        mark = len(self.events)
        raw_mark = len(self.raw_lines)
        hmd_before = self.client.get_state()["data"].get("hmd")
        self.record("gesture-begin:" + name)
        for attempt in (1, 2):
            response = self.client.drag(
                "controller", "right", points,
                hold_before_ms=380, hold_after_ms=settle_ms, wait=True, wait_timeout=40,
            )
            if response["data"].get("state") != "completed":
                raise AssertionError(f"Guest pointer drag failed: {response}")
            try:
                self.wait_input("drag_start", raw_mark, timeout=6)
                break
            except AssertionError as error:
                if "input not observed" not in str(error) or attempt == 2:
                    raise
                try:
                    self.wait_event(action, phase, mark=mark, timeout=0.1, **expected)
                    break
                except AssertionError:
                    pass
                self.record("input_delivery_retry", {"name": name, "attempt": 2})
                self.scene_needs_focus = True
                self.focus_scene()
        self.wait_event(action, phase, mark=mark, **expected)
        self.wait_input("drag_end", raw_mark)
        hmd_after = self.client.get_state()["data"].get("hmd")
        self.record(name, {
            "input": "guest_pointer", "hmdBefore": hmd_before, "hmdAfter": hmd_after,
        })

    def spatial_permission_granted(self):
        text = self.adb("shell", "dumpsys", "package", PACKAGE)
        match = re.search(re.escape(SPATIAL_PERMISSION) + r": granted=(true|false)", text)
        if not match:
            raise AssertionError("spatial permission state missing")
        return match.group(1) == "true"

    def ensure_spatial_permission(self):
        if not self.spatial_permission_granted():
            self.adb("shell", "pm", "grant", PACKAGE, SPATIAL_PERMISSION)
            self.record("grant_spatial_permission", {"source": "pm_grant_fixture"})
        if not self.spatial_permission_granted():
            raise AssertionError("spatial permission pm_grant fixture did not take effect")
        self.record("spatial_permission_granted", {"source": "system_state"})

    def stop_and_drain(self):
        # am force-stop returns before SurfaceFlinger drops the previous spatial
        # volume. Do not start the next process inside that teardown window.
        self.adb("shell", "am", "force-stop", PACKAGE)
        deadline = time.monotonic() + 20
        while time.monotonic() < deadline:
            if PACKAGE not in self.adb("shell", "dumpsys", "SurfaceFlinger", "--list"):
                time.sleep(1.5)
                self.record("previous-volume-removed")
                return
            time.sleep(0.35)
        raise AssertionError("previous volume still present after force-stop")

    def restart_app(self):
        self.scene_needs_focus = True
        self.stop_and_drain()
        self.adb("shell", "am", "start", "-n", ACTIVITY)
        self.track_process()
        # Only accept readiness logged by this process, never a previous launch.
        for tag, limit in (("RESOURCE_MAP_READY", 45), ("ASSETS_READY", ASSET_LOAD_TIMEOUT)):
            deadline = time.monotonic() + limit
            while time.monotonic() < deadline:
                self.read_events()
                if any(tag in line and f" {self.process_pid} " in line for line in self.raw_lines):
                    self.record("log:" + tag, {"pid": self.process_pid})
                    break
                time.sleep(.25)
            else:
                raise AssertionError(f"{tag} missing after restart pid={self.process_pid}")
        time.sleep(1.5)
        self.capture(f"restored-{self.process_pid}")

    def reveal(self, memory, chapter, challenge=False):
        if memory == "hearth":
            side = (0.14, 0.66) if challenge else (0.86, 0.66)
            target = (0.24, 0.24) if challenge else (0.78, 0.24)
            self.hand(
                f"reveal-hearth-c{chapter}", (0.14, 0.72), target,
                "memory_revealed", "RETURN", chapter=chapter, completed=chapter - 1,
                detail=memory, ready_phase="SEEK",
                waypoints=[(0.14, 0.72), side, target],
            )
            return
        targets = {
            "bell": (0.08, 0.54) if challenge else (0.92, 0.54),
            "window": (0.92, 0.54) if challenge else (0.14, 0.54),
            "hearth": (0.28, 0.36) if challenge else (0.78, 0.36),
        }
        self.hand(
            f"reveal-{memory}-c{chapter}", (0.14, 0.72), targets[memory],
            "memory_revealed", "RETURN", chapter=chapter, completed=chapter - 1,
            detail=memory, ready_phase="SEEK",
        )

    def return_memory(self, memory, chapter, challenge=False):
        starts = {
            "bell": (0.18, 0.68) if challenge else (0.84, 0.68),
            "window": (0.84, 0.68) if challenge else (0.18, 0.68),
            "hearth": (0.28, 0.36) if challenge else (0.78, 0.36),
        }
        self.hand(
            f"return-{memory}-c{chapter}", starts[memory], (0.50, (0.54, 0.67, 0.76)[chapter-1]),
            "memory_returned", "WIND", chapter=chapter, completed=chapter - 1,
            detail=memory, ready_phase="RETURN",
        )

    def wind(self, chapter, mode, partial=False):
        if partial:
            self.hand(
                f"wind-partial-c{chapter}", (0.75, 0.75), (0.66, 0.75),
                "winding_paused", "WIND", chapter=chapter, completed=chapter - 1,
                mode=mode, ready_phase="WIND",
            )
        start, end = (0.66, 0.75) if partial else (0.75, 0.75), (0.40, 0.69)
        if chapter == 2:
            start, end = ((0.73, 0.68), (0.20, 0.68)) if mode == "CHALLENGE" else ((0.27, 0.68), (0.80, 0.68))
        elif chapter == 3:
            start, end = (0.73, 0.73), (0.73, 0.20)
        self.hand(
            f"wind-c{chapter}", start, end,
            "all_memories_restored" if chapter == 3 else "chapter_unlocked",
            "CHOICE" if chapter == 3 else "SEEK",
            chapter=3 if chapter == 3 else chapter + 1,
            completed=3 if chapter == 3 else chapter,
            mode=mode, ready_phase="WIND", ready_chapter=chapter,
        )

    def complete_loop(self, memory, chapter, challenge=False):
        mode = "CHALLENGE" if challenge else "STORY"
        self.reveal(memory, chapter, challenge)
        self.return_memory(memory, chapter, challenge)
        if not challenge:
            self.capture(f"workshop-{memory}")
        self.wind(chapter, mode, partial=chapter == 1 and not challenge)

    def run(self):
        self.client.set_scene("livingroom_night")
        self.client.set_mode("eye_hand")
        self.adb("install", "-r", "-d", str(ROOT / "app/build/outputs/apk/debug/app-debug.apk"))
        self.adb("shell", "pm", "clear", PACKAGE)
        self.stop_and_drain()
        self.adb("logcat", "-c")
        self.raw_lines = []
        self.seen_log_lines = set()
        self.events = []
        self.adb("shell", "am", "start", "-n", ACTIVITY)
        self.track_process()
        time.sleep(3)
        self.ensure_spatial_permission()
        self.wait_log("ASSETS_READY", timeout=ASSET_LOAD_TIMEOUT, include_history=True)
        self.ensure_spatial_permission()
        self.read_events()
        if any(event["action"] == "player_start" for event in self.events):
            raise AssertionError("auto start detected before player input")
        self.wait_log("RESTORE_EVENT phase=DORMANT mode=STORY chapter=1 completed=0", include_history=True)
        self.assert_panel_text("轻触雪球开始")
        time.sleep(1.5)
        self.capture("01-clean-dormant")

        self.ui_tap("player-start", 0.825, 0.523, "player_start", "SEEK", chapter=1)
        self.wait_log("ANCHOR_EVENT action=created", timeout=15, include_history=True)
        time.sleep(0.6)
        self.tap("story-recharge", 0.50, 0.55, "shake_recharge", "SEEK", chapter=1)
        self.reveal("bell", 1)

        for attempt in range(1, 5):
            self.drag(
                f"wrong-drop-{attempt}",
                # Aim outwards, never through the socket. Even a shortened
                # controller path must end away from the roof.
                [(0.84, 0.68), (0.96, 0.24)],
                "wrong_drop" if attempt < 4 else "game_failed",
                "RETURN" if attempt < 4 else "FAILED",
                chapter=1, completed=0,
            )
        time.sleep(1.0)
        self.assert_panel_text("重试本章")
        self.capture("02-story-failed")
        self.ui_tap("story-retry", 0.825, 0.523, "retry_chapter", "SEEK", chapter=1, completed=0)
        self.complete_loop("bell", 1)
        time.sleep(0.6)
        self.assert_panel_text("窗光")
        self.capture("03-chapter-one-complete")

        self.restart_app()
        self.wait_log(
            "RESTORE_EVENT phase=SEEK mode=STORY chapter=2 completed=1",
            include_history=True,
        )
        self.record("mid-story-restart-restored")
        self.complete_loop("window", 2)
        time.sleep(0.6)
        self.assert_panel_text("炉火")
        self.capture("04-chapter-two-complete")
        self.complete_loop("hearth", 3)
        time.sleep(0.6)
        self.assert_panel_text("把冬天留在哪里？")
        self.capture("05-story-choice")

        self.hand(
            "choice-small-move", (0.50, 0.55), (0.53, 0.55),
            "ending_drop_cancelled", "CHOICE", chapter=3, completed=3, ready_phase="CHOICE",
        )
        self.hand(
            "ending-sealed", (0.50, 0.55), (0.12, 0.72),
            "ending_selected", "ENDING", chapter=3, completed=3,
            detail="SEALED", ready_phase="CHOICE",
        )
        time.sleep(2.0)
        self.assert_panel_text("明天，雪球还会在桌上")
        self.capture("06-ending-sealed")
        self.restart_app()
        self.wait_log(
            "RESTORE_EVENT phase=ENDING mode=STORY chapter=3 completed=3 ending=SEALED",
            include_history=True,
        )
        self.record("ending-restart-restored")
        self.ui_tap("replay-choice", 0.825, 0.530, "replay_choice", "CHOICE", completed=3)
        self.hand(
            "ending-released", (0.50, 0.55), (0.92, 0.72),
            "ending_selected", "ENDING", chapter=3, completed=3,
            detail="RELEASED", ready_phase="CHOICE",
        )
        self.wait_log("VILLAGE_READY windows=4", timeout=25, include_history=True)
        time.sleep(1.5)
        self.assert_panel_text("今晚，客厅就是你的雪村")
        self.capture("07-ending-released")

        self.ui_tap(
            "challenge-start", 0.825, 0.505,
            "challenge_start", "SEEK", chapter=1, completed=0, mode="CHALLENGE",
        )
        self.record("challenge-clock-started")
        self.tap(
            "challenge-recharge", 0.50, 0.55,
            "shake_recharge", "SEEK", chapter=1, completed=0, mode="CHALLENGE",
        )
        mark = len(self.events)
        self.record("challenge-natural-timeout-started")
        self.wait_event(
            "game_failed", "FAILED", chapter=1, completed=0,
            mode="CHALLENGE", mark=mark, timeout=105,
        )
        time.sleep(1.0)
        self.assert_panel_text("重试挑战")
        self.capture("08-challenge-timeout")
        self.ui_tap(
            "challenge-retry", 0.825, 0.523,
            "retry_challenge", "SEEK", chapter=1, completed=0, mode="CHALLENGE",
        )
        self.record("challenge-retry-clock-restored")
        self.complete_loop("bell", 1, challenge=True)
        self.complete_loop("window", 2, challenge=True)
        self.complete_loop("hearth", 3, challenge=True)
        self.hand(
            "challenge-ending", (0.50, 0.55), (0.12, 0.72),
            "ending_selected", "ENDING", chapter=3, completed=3,
            mode="CHALLENGE", detail="SEALED", ready_phase="CHOICE",
        )
        self.wait_event(
            "challenge_record", "ENDING", chapter=3, completed=3,
            mode="CHALLENGE", mark=len(self.events) - 2,
        )
        time.sleep(0.6)
        self.assert_panel_text("最佳")
        self.capture("09-challenge-complete")

        self.ui_tap("replay-choice", 0.825, 0.530, "replay_choice", "CHOICE", completed=3)
        self.ui_tap(
            "aux-released", 0.825, 0.530, "ending_selected", "ENDING",
            chapter=3, completed=3, mode="CHALLENGE", detail="RELEASED",
        )
        self.ui_tap("replay-choice", 0.825, 0.530, "replay_choice", "CHOICE", completed=3)
        self.ui_tap(
            "aux-sealed", 0.825, 0.530, "ending_selected", "ENDING",
            chapter=3, completed=3, mode="CHALLENGE", detail="SEALED",
        )
        self.assert_panel_text("明天，雪球还会在桌上")
        self.capture("09b-aux-endings")
        self.read_events()
        if sum(e["action"] == "challenge_record" for e in self.events) != 1:
            raise AssertionError("replaying a completed ending changed the challenge record")

        self.ui_tap(
            "restart-story", 0.825, 0.555,
            "restart_story", "DORMANT", chapter=1, completed=0, mode="STORY",
        )
        self.ui_action("reset-anchor", 0.785, 0.573)
        self.wait_log("ANCHOR_EVENT action=reset", include_history=True)
        self.assert_panel_text("轻触雪球开始")
        self.capture("10-reset-anchor")
        self.tap("start-after-reset", 0.50, 0.55, "player_start", "SEEK", chapter=1)
        self.adb("shell", "pm", "revoke", PACKAGE, "com.picovr.permission.EYE_TRACKING")
        self.ui_action("enable-eye", 0.855, 0.573)
        self.wait_log("EYE_EVENT action=permission_requested")
        self.adb("shell", "pm", "grant", PACKAGE, "com.picovr.permission.EYE_TRACKING")
        self.wait_log("EYE_EVENT action=started result=SUCCESS", timeout=15)
        self.record("eye-enabled-by-system-grant")
        self.assert_panel_text("关闭眼动微光")
        self.capture("11-eye-enabled")
        self.ui_action("disable-eye", 0.855, 0.573)
        self.wait_log("EYE_EVENT action=disabled", include_history=True)
        self.client.set_mode("controller_right")
        self.scene_needs_focus = True
        self.focus_scene()
        self.record("controller_restored_after_eye")
        self.complete_loop("bell", 1)
        self.assert_panel_text("窗光")
        self.capture("12-replayed-first-chapter")
        self.read_events()
        self.record("all_flows_passed")

    def finish(self, passed, error=None):
        result = {
            "passed": passed,
            "startedMonotonic": self.started,
            "debugApkSha256": hashlib.sha256((ROOT / "app/build/outputs/apk/debug/app-debug.apk").read_bytes()).hexdigest(),
            "error": error,
            "elapsedSec": round(time.monotonic() - self.started, 3),
            "steps": self.steps,
            "eventCount": len(self.events),
            "events": self.events,
        }
        (OUT / "result.json").write_text(
            json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8"
        )
        # logcat's in-memory buffers may wrap during a multi-minute run.
        tail = self.adb("logcat", "-d", "-s", "OutsideTheGlobe:I", "OutsideTheGlobeScene:I",
                        "OutsideTheGlobeAudio:I", "AndroidRuntime:E", "ActivityManager:I")
        lines = dict.fromkeys(self.raw_lines + tail.splitlines())
        (OUT / "guest.log").write_text("\n".join(lines) + "\n", encoding="utf-8")


def main():
    runner = Runner()
    try:
        runner.run()
    except Exception as error:
        try:
            runner.capture("failure")
        except Exception:
            pass
        runner.finish(False, f"{type(error).__name__}: {error}")
        raise
    runner.finish(True)
    print(json.dumps({
        "passed": True,
        "result": str(OUT / "result.json"),
        "elapsedSec": runner.steps[-1]["atSec"],
        "steps": len(runner.steps),
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()

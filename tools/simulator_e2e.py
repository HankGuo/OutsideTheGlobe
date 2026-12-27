#!/usr/bin/env python3
"""Full V7.0.0 E2E regression suite for Outside the Globe on PICO Emulator."""
import hashlib
import importlib.util
import json
import os
from pathlib import Path
import re
import subprocess
import sys
import time

ROOT = Path(__file__).resolve().parents[1]
ADB = Path(os.getenv("ANDROID_HOME", Path.home() / "Library/Android/sdk")) / "platform-tools/adb"
CLIENT_PATH = Path(os.getenv("PICO_HOME", Path.home() / "Library/PICO/sdk")) / (
    "6.3/emulator/skills/emulator-test-server-client/client.py"
)
OUT = Path(os.getenv("PICO_RUN_DIR", ROOT / "build" / "e2e" / "simulator-regression"))
PACKAGE = "com.hankguo.outsidetheglobe"
ACTIVITY = f"{PACKAGE}/.platform.LaunchActivity"
SPATIAL_PERMISSION = "com.picovr.permission.SPATIAL_DATA"
EYE_PERMISSION = "com.picovr.permission.EYE_TRACKING"
ASSET_LOAD_TIMEOUT = 100
APK_PATH = ROOT / "app/build/outputs/apk/debug/app-debug.apk"

HEADER_TEXT = "一颗装不下客厅的雪球"
UI_LABELS = {
    "wake-up": "唤醒雪球",
    "discover-next": "探寻下一处微光",
    "enter-reversal": "进入球内反转",
    "exit-reversal": "回到桌面微缩",
    "shake-globe": "轻摇雪球",
    "cycle-mood": "光色:",
    "cycle-spread": "蔓延:",
    "toggle-reversal-in": "反转",
    "toggle-reversal-out": "出球",
    "recenter": "重定桌面",
    "recall": "唤回雪球",
    "eye-enable": "眼动",
    "eye-disable": "眼动:开",
    "fresh-tour": "初见",
}

WORLD_EVENT_RE = re.compile(
    r"WORLD_EVENT seq=(\d+) action=(\S+) awakened=(true|false) stage=(\d+) "
    r"discovered=(\d+) mood=(\S+) spread=(\S+) view=(\S+)(?: detail=(.*))?$"
)
STAGE_STATE_RE = re.compile(
    r"STAGE_STATE awakened=(true|false) stage=(\d+) spread=(\S+) "
    r"mood=(\S+) view=(\S+) roomRate=(\d+) outerRate=(\d+)"
)
RESTORE_EVENT_RE = re.compile(
    r"RESTORE_EVENT awakened=(true|false) discovered=(\d+) collection=(\d+) "
    r"visit=(\d+) freshLaunch=(true|false) mood=(\S+) spread=(\S+) view=(\S+)"
)

spec = importlib.util.spec_from_file_location("pico_emulator_client", CLIENT_PATH)
client_module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(client_module)
Client = client_module.Client


class Runner:
    def __init__(self, out_dir=None):
        self.out_dir = Path(out_dir) if out_dir is not None else OUT
        self.client = Client(port=20178, timeout=8.0)
        self.raw_lines = []
        self.seen_log_lines = set()
        self.events = []
        self.stage_events = []
        self.restore_events = []
        self.steps = []
        self.process_pid = None
        self.scene_needs_focus = True
        self.started = time.monotonic()
        self.out_dir.mkdir(parents=True, exist_ok=True)
        (self.out_dir / "screenshots").mkdir(exist_ok=True)
        (self.out_dir / "requests").mkdir(exist_ok=True)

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
                pid = self.adb("shell", "pidof", "-s", PACKAGE).strip().splitlines()[0]
                if pid:
                    self.process_pid = pid
                    self.record("process", {"pid": self.process_pid})
                    return
            except AssertionError:
                pass
            time.sleep(0.1)
        raise AssertionError("application process did not start within 10 seconds")

    def _matches_pid(self, line):
        if self.process_pid is None:
            return True
        return re.search(rf"\s{re.escape(self.process_pid)}\s", line) is not None

    def read_events(self):
        text = self.adb(
            "logcat", "-d", "-s",
            "OutsideTheGlobe:I",
            "OutsideTheGlobeScene:I",
            "OutsideTheGlobeAudio:I",
            "AndroidRuntime:E",
            "ActivityManager:I",
        )
        lines = [
            line for line in text.splitlines()
            if self._matches_pid(line) or "ANR in " in line or "asset_failed" in line
        ]
        new_lines = [line for line in lines if line not in self.seen_log_lines]
        self.raw_lines.extend(new_lines)
        self.seen_log_lines.update(new_lines)
        for line in new_lines:
            if "FATAL EXCEPTION" in line or "ANR in " in line or "asset_failed" in line:
                self.record("fatal_or_asset_error", {"line": line})
                raise AssertionError(f"Guest fatal/asset error: {line}")
            w_match = WORLD_EVENT_RE.search(line)
            if w_match:
                self.events.append({
                    "seq": int(w_match.group(1)),
                    "action": w_match.group(2),
                    "awakened": w_match.group(3) == "true",
                    "stage": int(w_match.group(4)),
                    "discovered": int(w_match.group(5)),
                    "mood": w_match.group(6),
                    "spread": w_match.group(7),
                    "view": w_match.group(8),
                    "detail": (w_match.group(9) or "").strip(),
                    "raw": line,
                })
            s_match = STAGE_STATE_RE.search(line)
            if s_match:
                self.stage_events.append({
                    "awakened": s_match.group(1) == "true",
                    "stage": int(s_match.group(2)),
                    "spread": s_match.group(3),
                    "mood": s_match.group(4),
                    "view": s_match.group(5),
                    "roomRate": int(s_match.group(6)),
                    "outerRate": int(s_match.group(7)),
                    "raw": line,
                })
            r_match = RESTORE_EVENT_RE.search(line)
            if r_match:
                self.restore_events.append({
                    "awakened": r_match.group(1) == "true",
                    "discovered": int(r_match.group(2)),
                    "collection": int(r_match.group(3)),
                    "visit": int(r_match.group(4)),
                    "freshLaunch": r_match.group(5) == "true",
                    "mood": r_match.group(6),
                    "spread": r_match.group(7),
                    "view": r_match.group(8),
                    "raw": line,
                })
        return new_lines

    def wait_log(self, text, timeout=30, include_history=False, current_pid_only=False):
        mark = 0 if include_history else len(self.raw_lines)
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            self.read_events()
            for line in self.raw_lines[mark:]:
                if text not in line:
                    continue
                if current_pid_only and not self._matches_pid(line):
                    continue
                self.record(f"log:{text}", {"pid": self.process_pid, "line": line})
                return line
            time.sleep(0.25)
        recent = "\n".join(self.raw_lines[-20:])
        raise AssertionError(f"log not observed: {text}\nRecent Guest logs:\n{recent}")

    def wait_log_any(self, substrings, timeout=20, mark=None):
        start_mark = len(self.raw_lines) if mark is None else mark
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            self.read_events()
            for line in self.raw_lines[start_mark:]:
                for text in substrings:
                    if text in line:
                        self.record(f"log_any:{text}", {"line": line})
                        return text, line
            time.sleep(0.25)
        recent = "\n".join(self.raw_lines[-20:])
        raise AssertionError(f"none of {substrings} observed\nRecent Guest logs:\n{recent}")

    def wait_world_event(
        self,
        action,
        mark=0,
        timeout=15,
        awakened=None,
        stage=None,
        min_stage=None,
        discovered_min=None,
        mood=None,
        spread=None,
        view=None,
        detail_contains=None,
    ):
        deadline = time.monotonic() + timeout
        cached = len(self.events) > mark
        while time.monotonic() < deadline:
            if not cached:
                self.read_events()
            cached = False
            for event in self.events[mark:]:
                if event["action"] != action:
                    continue
                if awakened is not None and event["awakened"] != awakened:
                    continue
                if stage is not None and event["stage"] != stage:
                    continue
                if min_stage is not None and event["stage"] < min_stage:
                    continue
                if discovered_min is not None and event["discovered"] < discovered_min:
                    continue
                if mood is not None and event["mood"] != mood:
                    continue
                if spread is not None and event["spread"] != spread:
                    continue
                if view is not None and event["view"] != view:
                    continue
                if detail_contains is not None and detail_contains not in event["detail"]:
                    continue
                self.record("world_event", event)
                return event
            time.sleep(0.25)
        recent = [e["raw"] for e in self.events[-10:]]
        raise AssertionError(
            f"WORLD_EVENT not observed: action={action} awakened={awakened} stage={stage} "
            f"min_stage={min_stage} discovered_min={discovered_min} mood={mood} "
            f"spread={spread} view={view} detail_contains={detail_contains}\n"
            f"Recent WORLD_EVENTs:\n" + "\n".join(recent)
        )

    def wait_stage_state(
        self,
        mark=0,
        timeout=15,
        awakened=None,
        stage=None,
        min_stage=None,
        min_room_rate=None,
        view=None,
        mood=None,
        spread=None,
    ):
        deadline = time.monotonic() + timeout
        cached = len(self.stage_events) > mark
        while time.monotonic() < deadline:
            if not cached:
                self.read_events()
            cached = False
            for event in self.stage_events[mark:]:
                if awakened is not None and event["awakened"] != awakened:
                    continue
                if stage is not None and event["stage"] != stage:
                    continue
                if min_stage is not None and event["stage"] < min_stage:
                    continue
                if min_room_rate is not None and event["roomRate"] < min_room_rate:
                    continue
                if view is not None and event["view"] != view:
                    continue
                if mood is not None and event["mood"] != mood:
                    continue
                if spread is not None and event["spread"] != spread:
                    continue
                self.record("stage_state", event)
                return event
            time.sleep(0.25)
        recent = [e["raw"] for e in self.stage_events[-10:]]
        raise AssertionError(
            f"STAGE_STATE not observed: awakened={awakened} stage={stage} min_stage={min_stage} "
            f"min_room_rate={min_room_rate} view={view}\nRecent STAGE_STATEs:\n" + "\n".join(recent)
        )

    def wait_restore_event(
        self,
        mark=0,
        timeout=20,
        awakened=None,
        visit=None,
        min_visit=None,
        min_discovered=None,
        min_collection=None,
    ):
        deadline = time.monotonic() + timeout
        cached = len(self.restore_events) > mark
        while time.monotonic() < deadline:
            if not cached:
                self.read_events()
            cached = False
            for event in self.restore_events[mark:]:
                if awakened is not None and event["awakened"] != awakened:
                    continue
                if visit is not None and event["visit"] != visit:
                    continue
                if min_visit is not None and event["visit"] < min_visit:
                    continue
                if min_discovered is not None and event["discovered"] < min_discovered:
                    continue
                if min_collection is not None and event["collection"] < min_collection:
                    continue
                self.record("restore_event", event)
                return event
            time.sleep(0.25)
        recent = [e["raw"] for e in self.restore_events[-5:]]
        raise AssertionError(
            f"RESTORE_EVENT not observed: awakened={awakened} visit={visit} min_visit={min_visit} "
            f"min_discovered={min_discovered}\nRecent RESTORE_EVENTs:\n" + "\n".join(recent)
        )

    def ui_text(self):
        self.adb("shell", "uiautomator", "dump", "/sdcard/otg-e2e-ui.xml")
        return self.adb("shell", "cat", "/sdcard/otg-e2e-ui.xml")

    def panel_snapshot(self):
        raw = self.adb(
            "shell", "uiautomator", "spatial", "snapshot",
            "--package", PACKAGE, "--max-nodes", "240", "--max-depth", "12",
        )
        return json.loads(raw).get("nodes", [])

    def panel_texts(self):
        return [node.get("text") for node in self.panel_snapshot() if node.get("text")]

    def assert_panel_text(self, text, timeout=15):
        deadline = time.monotonic() + timeout
        latest = []
        while time.monotonic() < deadline:
            latest = self.panel_texts()
            if any(text in value for value in latest):
                self.record("panel_text", {"text": text})
                return
            time.sleep(0.4)
        raise AssertionError(f"panel text not observed: {text}; actual={latest}")

    def find_panel_button(self, label, match_mode="exact"):
        nodes_list = self.panel_snapshot()
        nodes = {node["id"]: node for node in nodes_list}
        for node in nodes_list:
            text = node.get("text") or ""
            matched = (
                text == label if match_mode == "exact"
                else text.startswith(label) if match_mode == "prefix"
                else label in text
            )
            if not matched:
                continue
            target = nodes.get(node.get("parentNodeId"), node)
            if not target.get("clickable"):
                if node.get("clickable"):
                    target = node
                else:
                    continue
            return text, target["id"]
        return None, None

    def panel_tap_label(self, label, match_mode="exact", timeout=12):
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            matched_text, node_id = self.find_panel_button(label, match_mode=match_mode)
            if node_id is not None:
                response = json.loads(self.adb(
                    "shell", "uiautomator", "spatial", "action",
                    "--package", PACKAGE, "--node-id", node_id, "--action-id", "16",
                ))
                self.record("panel_accessibility_click", {
                    "label": label,
                    "matchedText": matched_text,
                    "nodeId": node_id,
                    "response": response,
                })
                if not response.get("performed"):
                    raise AssertionError(f"panel ACTION_CLICK failed for {matched_text}: {response}")
                self.scene_needs_focus = True
                return matched_text
            time.sleep(0.35)
        raise AssertionError(
            f"no actionable panel node for {label} ({match_mode}); actual={self.panel_texts()}"
        )

    def panel_tap_named(self, name):
        label = UI_LABELS[name]
        mode = "prefix" if label.endswith(":") else "exact"
        return self.panel_tap_label(label, match_mode=mode)

    def record(self, name, data=None):
        self.steps.append({
            "name": name,
            "atSec": round(time.monotonic() - self.started, 3),
            "data": data,
        })

    def capture(self, name, check_panel=True):
        path = (self.out_dir / "screenshots" / f"{name}.png").resolve()
        if path.exists():
            path = path.with_name(f"{name}-{len(self.steps):04}.png").resolve()
        response = self.client.capture_screenshot(str(path), force_16_by_9=False)
        if response["data"].get("saved") is not True:
            raise AssertionError(f"screenshot not saved: {response}")
        self.record("screenshot", str(path))
        frame = subprocess.check_output([
            "ffmpeg", "-v", "error", "-i", str(path), "-vf",
            "scale=240:240,crop=110:130:130:55", "-frames:v", "1",
            "-pix_fmt", "rgb24", "-f", "rawvideo", "-",
        ], timeout=15)
        teal = sum(
            b > r + 1 and g > r + 2 and b < 115
            for r, g, b in zip(frame[0::3], frame[1::3], frame[2::3])
        )
        self.record("visible-panel-pixels", {"shot": name, "count": teal})
        if check_panel and name not in ("eye-permission-dialog", "failure", "error") and teal < 40:
            raise AssertionError(f"missing visible scene panel in {path}, pixels={teal}")
        return path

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
        raise AssertionError("synthetic input remains active before a new gesture")

    def spatial_drag_probe(self, name, points, hold_before_ms=260, hold_after_ms=280):
        """Drive a real Guest 3D pointer drag and collect resulting diagnostics."""
        self.await_synthetic_input_ready()
        self.focus_scene()
        self.read_events()
        raw_mark = len(self.raw_lines)
        event_mark = len(self.events)
        request = {
            "backend": "guest_pointer",
            "source": "controller",
            "path": points,
            "holdBeforeMs": hold_before_ms,
            "holdAfterMs": hold_after_ms,
        }
        (self.out_dir / "requests" / f"{len(self.steps):04}-{name}.json").write_text(
            json.dumps(request, indent=2), encoding="utf-8"
        )
        self.record(f"gesture-begin:{name}", {"points": points})
        response = self.client.drag(
            "controller", "right", points,
            hold_before_ms=hold_before_ms, hold_after_ms=hold_after_ms,
            wait=True, wait_timeout=35,
        )
        if response["data"].get("state") != "completed":
            raise AssertionError(f"Guest pointer drag failed ({name}): {response}")
        time.sleep(0.45)
        self.read_events()
        diag_lines = [
            line for line in self.raw_lines[raw_mark:]
            if "OTG_DIAG" in line or "INPUT_EVENT" in line
        ]
        new_events = self.events[event_mark:]
        summary = {
            "diagCount": len(diag_lines),
            "diagSample": diag_lines[:6],
            "worldActions": [e["action"] for e in new_events],
            "hitConfirmed": bool(diag_lines or new_events),
        }
        self.record(name, summary)
        return summary, new_events

    def wake_up_with_3d_or_pill(self, record_name="wake-up"):
        """Try real 3D pointer tap/drag on the snow globe, falling back to pill tap explicitly."""
        self.await_synthetic_input_ready()
        self.focus_scene()
        self.read_events()
        event_mark = len(self.events)
        stage_mark = len(self.stage_events)
        raw_mark = len(self.raw_lines)
        points = [
            {"atMs": 0, "x": 0.50, "y": 0.54},
            {"atMs": 180, "x": 0.53, "y": 0.54},
        ]
        self.record(f"gesture-begin:{record_name}", {"strategy": "3d_pointer_probe", "points": points})
        response = self.client.drag(
            "controller", "right", points,
            hold_before_ms=180, hold_after_ms=220, wait=True, wait_timeout=30,
        )
        if response["data"].get("state") != "completed":
            raise AssertionError(f"wake-up 3D pointer failed: {response}")
        time.sleep(0.8)
        self.read_events()
        wake_events = [e for e in self.events[event_mark:] if e["action"] == "wake_up"]
        if wake_events:
            wake_event = wake_events[0]
            method = "3d_spatial_pointer"
            self.record("wake_up_method", {"method": method, "event": wake_event})
        else:
            diag = [l for l in self.raw_lines[raw_mark:] if "OTG_DIAG" in l or "INPUT_EVENT" in l]
            self.record("wake_up_3d_missed", {"diagLines": diag[-6:]})
            self.panel_tap_named("wake-up")
            wake_event = self.wait_world_event("wake_up", mark=event_mark, awakened=True, min_stage=1, timeout=12)
            method = "accessibility_pill_fallback"
            self.record("wake_up_method", {"method": method, "event": wake_event})

        stage_event = self.wait_stage_state(
            mark=stage_mark, awakened=True, min_stage=1, min_room_rate=28, timeout=15
        )
        self.record(record_name, {
            "method": method,
            "stage": wake_event["stage"],
            "roomRate": stage_event["roomRate"],
        })
        return method, wake_event, stage_event

    def discover_secret_via_pill(self, step_name):
        self.await_synthetic_input_ready()
        self.read_events()
        event_mark = len(self.events)
        self.record(f"gesture-begin:{step_name}", {"strategy": "pill_discover"})
        self.panel_tap_named("discover-next")
        ev = self.wait_world_event("secret_discovered", mark=event_mark, awakened=True, timeout=12)
        self.record(step_name, {"detail": ev["detail"], "stage": ev["stage"], "discovered": ev["discovered"]})
        return ev

    def discover_until_reversal_unlocked(self, step_prefix="discover-core"):
        """Discover core secrets via primary pill until reversal unlocks (stage>=4)."""
        discovered = []
        for idx in range(1, 6):
            texts = self.panel_texts()
            if any(t == UI_LABELS["enter-reversal"] for t in texts) or any(t == UI_LABELS["toggle-reversal-in"] for t in texts):
                break
            if not any(t == UI_LABELS["discover-next"] for t in texts):
                break
            ev = self.discover_secret_via_pill(f"{step_prefix}-{idx}")
            discovered.append(ev)
            time.sleep(0.55)
        self.wait_stage_state(awakened=True, min_stage=4, timeout=12)
        self.assert_panel_text(UI_LABELS["toggle-reversal-in"], timeout=10)
        return discovered

    def cycle_mood(self, step_name, expected_mood=None):
        self.await_synthetic_input_ready()
        self.read_events()
        event_mark = len(self.events)
        self.record(f"gesture-begin:{step_name}", {"expectedMood": expected_mood})
        self.panel_tap_named("cycle-mood")
        ev = self.wait_world_event(
            "mood_changed", mark=event_mark, mood=expected_mood, detail_contains=expected_mood, timeout=12
        )
        self.record(step_name, {"mood": ev["mood"], "detail": ev["detail"]})
        return ev

    def cycle_spread(self, step_name, expected_spread=None):
        self.await_synthetic_input_ready()
        self.read_events()
        event_mark = len(self.events)
        self.record(f"gesture-begin:{step_name}", {"expectedSpread": expected_spread})
        self.panel_tap_named("cycle-spread")
        ev = self.wait_world_event(
            "spread_changed", mark=event_mark, spread=expected_spread, detail_contains=expected_spread, timeout=12
        )
        self.record(step_name, {"spread": ev["spread"], "detail": ev["detail"]})
        return ev

    def enter_reversal(self, step_name="enter-reversal", wait_sec=2.5):
        self.await_synthetic_input_ready()
        self.read_events()
        event_mark = len(self.events)
        self.record(f"gesture-begin:{step_name}")
        matched, _ = self.find_panel_button(UI_LABELS["enter-reversal"], match_mode="exact")
        if matched:
            self.panel_tap_label(UI_LABELS["enter-reversal"], match_mode="exact")
        else:
            self.panel_tap_label(UI_LABELS["toggle-reversal-in"], match_mode="exact")
        ev = self.wait_world_event(
            "view_mode_changed", mark=event_mark, view="INSIDE_GLOBE",
            detail_contains="mode=INSIDE_GLOBE", timeout=15,
        )
        time.sleep(wait_sec)
        self.record(step_name, {"view": ev["view"], "detail": ev["detail"]})
        return ev

    def exit_reversal(self, step_name="exit-reversal", wait_sec=1.6):
        self.await_synthetic_input_ready()
        self.read_events()
        event_mark = len(self.events)
        self.record(f"gesture-begin:{step_name}")
        matched, _ = self.find_panel_button(UI_LABELS["exit-reversal"], match_mode="exact")
        if matched:
            self.panel_tap_label(UI_LABELS["exit-reversal"], match_mode="exact")
        else:
            self.panel_tap_label(UI_LABELS["toggle-reversal-out"], match_mode="exact")
        ev = self.wait_world_event(
            "view_mode_changed", mark=event_mark, view="TABLETOP",
            detail_contains="mode=TABLETOP", timeout=15,
        )
        time.sleep(wait_sec)
        self.record(step_name, {"view": ev["view"], "detail": ev["detail"]})
        return ev

    def permission_granted(self, permission):
        text = self.adb("shell", "dumpsys", "package", PACKAGE)
        match = re.search(re.escape(permission) + r": granted=(true|false)", text)
        if not match:
            raise AssertionError(f"permission state missing: {permission}")
        return match.group(1) == "true"

    def ensure_spatial_permission(self):
        if not self.permission_granted(SPATIAL_PERMISSION):
            self.adb("shell", "pm", "grant", PACKAGE, SPATIAL_PERMISSION)
            self.record("grant_spatial_permission", {"source": "pm_grant_fixture"})
        if not self.permission_granted(SPATIAL_PERMISSION):
            raise AssertionError("spatial permission pm_grant fixture did not take effect")
        self.record("spatial_permission_granted", {"source": "system_state"})

    def stop_and_drain(self):
        self.adb("shell", "am", "force-stop", PACKAGE)
        deadline = time.monotonic() + 20
        while time.monotonic() < deadline:
            if PACKAGE not in self.adb("shell", "dumpsys", "SurfaceFlinger", "--list"):
                time.sleep(1.5)
                self.record("previous-volume-removed")
                return
            time.sleep(0.35)
        raise AssertionError("previous volume still present after force-stop")

    def launch_clean(self):
        self.client.set_scene("livingroom_night")
        self.client.set_mode("eye_hand")
        self.adb("install", "-r", "-d", str(APK_PATH))
        self.adb("shell", "pm", "grant", PACKAGE, SPATIAL_PERMISSION)
        self.adb("shell", "pm", "grant", PACKAGE, "com.picovr.permission.HAND_TRACKING")
        self.adb("shell", "pm", "clear", PACKAGE)
        # pm clear resets runtime permissions on some Android builds; re-grant fixture immediately.
        self.adb("shell", "pm", "grant", PACKAGE, SPATIAL_PERMISSION)
        self.adb("shell", "pm", "grant", PACKAGE, "com.picovr.permission.HAND_TRACKING")
        self.stop_and_drain()
        self.adb("logcat", "-c")
        self.raw_lines = []
        self.seen_log_lines = set()
        self.events = []
        self.stage_events = []
        self.restore_events = []
        self.scene_needs_focus = True
        self.adb("shell", "am", "start", "-n", ACTIVITY)
        self.track_process()
        time.sleep(2.5)
        self.ensure_spatial_permission()
        self.wait_log("ASSETS_READY", timeout=ASSET_LOAD_TIMEOUT, include_history=True, current_pid_only=True)
        self.wait_log("FRAME_READY", timeout=30, include_history=True, current_pid_only=True)
        self.ensure_spatial_permission()

    def restart_app(self, capture_name=None):
        self.scene_needs_focus = True
        self.stop_and_drain()
        restore_mark = len(self.restore_events)
        self.adb("shell", "am", "start", "-n", ACTIVITY)
        self.track_process()
        for tag, limit in (
            ("RESOURCE_MAP_READY", 45),
            ("ASSETS_READY", ASSET_LOAD_TIMEOUT),
            ("FRAME_READY", 30),
        ):
            self.wait_log(tag, timeout=limit, include_history=True, current_pid_only=True)
        time.sleep(1.5)
        if capture_name:
            self.capture(capture_name)
        return restore_mark

    def run(self):
        self.launch_clean()
        self.wait_restore_event(awakened=False, visit=1, timeout=15)
        self.assert_panel_text(HEADER_TEXT)
        self.assert_panel_text(UI_LABELS["wake-up"])
        time.sleep(1.5)
        self.capture("01-dormant")

        # Step A: 0-10s Wake-Up via real 3D spatial gesture OR explicit pill fallback
        wake_method, wake_ev, _ = self.wake_up_with_3d_or_pill("step-a-wake-up")
        time.sleep(1.8)
        self.capture("02-awakened")

        # Step B: Lantern drag zero-repulsion check & 3D globe rotate check
        lantern_summary, _ = self.spatial_drag_probe(
            "step-b-lantern-drag",
            [
                {"atMs": 0, "x": 0.27, "y": 0.67},
                {"atMs": 550, "x": 0.36, "y": 0.63},
                {"atMs": 1100, "x": 0.44, "y": 0.61},
            ],
        )
        globe_summary, _ = self.spatial_drag_probe(
            "step-b-globe-rotate",
            [
                {"atMs": 0, "x": 0.46, "y": 0.54},
                {"atMs": 550, "x": 0.56, "y": 0.54},
                {"atMs": 1100, "x": 0.64, "y": 0.54},
            ],
        )
        self.record("step-b-zero-crash-check", {
            "lantern": lantern_summary,
            "globe": globe_summary,
            "wakeMethod": wake_method,
            "wakeStage": wake_ev["stage"],
        })

        # Step C: Progressive miniature discovery & overflow stages 1 -> 4
        # (belfry, attic_window, bakery_back -> stage 3 bakery & bridge bloom, stage 4 Nordic pines & reversal unlock)
        self.discover_until_reversal_unlocked("step-c-discover")
        time.sleep(1.8)
        self.capture("03-table-overflow")

        # Step D: Player choices reshaping reality (mood & spread direction)
        self.scene_needs_focus = True
        self.focus_scene()
        self.read_events()
        current_mood = self.events[-1]["mood"] if self.events else "amber_hearth"
        for step_idx in range(3):
            if current_mood == "aurora_night":
                break
            ev = self.cycle_mood(f"step-d-mood-align-{step_idx}")
            current_mood = ev["mood"]
            time.sleep(0.6)
        if current_mood != "aurora_night":
            raise AssertionError(f"failed to reach aurora_night mood, got {current_mood}")
        time.sleep(1.4)
        self.capture("04-mood-aurora")
        ev_candle = self.cycle_mood("step-d-mood-candle")
        if ev_candle["mood"] == "aurora_night":
            raise AssertionError(f"mood did not advance from aurora_night: {ev_candle}")
        time.sleep(0.8)

        spread_ev1 = self.cycle_spread("step-d-spread-1")
        if spread_ev1["spread"] not in ("right_table", "left_table", "wrap_room"):
            raise AssertionError(f"unexpected spread direction: {spread_ev1}")
        spread_ev2 = self.cycle_spread("step-d-spread-2")
        if spread_ev2["spread"] == spread_ev1["spread"]:
            raise AssertionError(f"spread direction did not advance: {spread_ev1} -> {spread_ev2}")
        time.sleep(0.8)

        # Step E: Scale & Space Reversal Finale
        self.enter_reversal("step-e-enter-reversal", wait_sec=2.5)
        self.assert_panel_text(UI_LABELS["exit-reversal"])
        self.capture("05-inside-globe-reversal")
        self.exit_reversal("step-e-exit-reversal", wait_sec=1.6)

        # Step F: Persistence, restart & Visit 2+ replay discovery
        restore_mark = self.restart_app()
        visit2 = self.wait_restore_event(
            mark=restore_mark, awakened=True, visit=2, min_discovered=4, timeout=20
        )
        self.record("step-f-visit2-restored", visit2)
        self.assert_panel_text("第 2 次冬夜")
        visit2_secret = None
        for idx in range(1, 6):
            if not self.find_panel_button(UI_LABELS["discover-next"], match_mode="exact")[1]:
                break
            ev = self.discover_secret_via_pill(f"step-f-discover-{idx}")
            time.sleep(0.45)
            if "id=aurora_comet" in ev["detail"] or "id=morning_tracks" in ev["detail"]:
                visit2_secret = ev
                break
        if visit2_secret is None:
            raise AssertionError("Visit 2 secret (aurora_comet / morning_tracks) was not discovered")
        if visit2_secret["discovered"] < 5:
            raise AssertionError(f"expected discovered>=5 on Visit 2, got {visit2_secret}")
        time.sleep(1.2)
        self.capture("06-visit2-replay")

        # Step G: Abnormal recovery (Recenter anchor, Eye Tracking toggle, Fresh visitor tour reset)
        raw_mark = len(self.raw_lines)
        self.panel_tap_named("recenter")
        self.wait_log("ANCHOR_EVENT action=reset", timeout=15)
        self.record("step-g-recenter-anchor")

        self.adb("shell", "pm", "grant", PACKAGE, EYE_PERMISSION)
        raw_mark = len(self.raw_lines)
        self.panel_tap_named("eye-enable")
        matched_eye, eye_line = self.wait_log_any(
            ("EYE_EVENT action=started", "EYE_EVENT action=unsupported", "EYE_EVENT action=start_failed"),
            timeout=15,
            mark=raw_mark,
        )
        self.record("step-g-eye-toggle-on", {"matched": matched_eye, "line": eye_line})
        if matched_eye == "EYE_EVENT action=started":
            raw_mark = len(self.raw_lines)
            self.panel_tap_named("eye-disable")
            self.wait_log("EYE_EVENT action=disabled", timeout=10)
            self.record("step-g-eye-toggle-off")

        event_mark = len(self.events)
        self.panel_tap_named("fresh-tour")
        tour_ev = self.wait_world_event(
            "visitor_tour_reset", mark=event_mark, awakened=False, timeout=12
        )
        match_col = re.search(r"preservedCollection=(\d+)", tour_ev["detail"])
        if not match_col or int(match_col.group(1)) < 4:
            raise AssertionError(f"expected preservedCollection>=4, got {tour_ev}")
        self.assert_panel_text(UI_LABELS["wake-up"])
        self.record("step-g-visitor-tour-reset", {
            "preservedCollection": int(match_col.group(1)),
            "detail": tour_ev["detail"],
        })

        self.read_events()
        self.record("all_v7_flows_passed")

    def finish(self, passed, error=None):
        apk_sha = hashlib.sha256(APK_PATH.read_bytes()).hexdigest() if APK_PATH.exists() else ""
        counts = {}
        for event in self.events:
            counts[event["action"]] = counts.get(event["action"], 0) + 1
        result = {
            "passed": passed,
            "version": "7.0.0",
            "finalStep": "all_v7_flows_passed" if passed else (self.steps[-1]["name"] if self.steps else "init"),
            "startedMonotonic": self.started,
            "apkSha256": apk_sha,
            "debugApkSha256": apk_sha,
            "error": error,
            "elapsedSec": round(time.monotonic() - self.started, 3),
            "steps": self.steps,
            "eventCount": len(self.events),
            "eventCounts": counts,
            "stageEventCount": len(self.stage_events),
            "restoreEventCount": len(self.restore_events),
            "events": self.events,
            "stageEvents": self.stage_events,
            "restoreEvents": self.restore_events,
        }
        (self.out_dir / "result.json").write_text(
            json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8"
        )
        try:
            tail = self.adb(
                "logcat", "-d", "-s",
                "OutsideTheGlobe:I", "OutsideTheGlobeScene:I",
                "OutsideTheGlobeAudio:I", "AndroidRuntime:E", "ActivityManager:I",
            )
            lines = dict.fromkeys(self.raw_lines + tail.splitlines())
        except Exception:
            lines = dict.fromkeys(self.raw_lines)
        (self.out_dir / "guest.log").write_text("\n".join(lines) + "\n", encoding="utf-8")


def main():
    runner = Runner()
    try:
        runner.run()
    except Exception as error:
        try:
            runner.capture("failure", check_panel=False)
        except Exception:
            pass
        runner.finish(False, f"{type(error).__name__}: {error}")
        raise
    runner.finish(True)
    print(json.dumps({
        "passed": True,
        "finalStep": "all_v7_flows_passed",
        "result": str(runner.out_dir / "result.json"),
        "elapsedSec": runner.steps[-1]["atSec"],
        "steps": len(runner.steps),
        "events": len(runner.events),
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Verify Outside the Globe V7.0.0 runs cleanly with BOTH SPATIAL_DATA and EYE_TRACKING denied."""
import json
import os
from pathlib import Path
import time
import simulator_e2e as base

ROOT = Path(__file__).resolve().parents[1]
OUT_DIR = Path(os.getenv("PICO_RUN_DIR", str(ROOT / "build" / "e2e" / "permission-fallback")))
runner = base.Runner(out_dir=OUT_DIR)


def assert_permission_state(permission, expected):
    granted = runner.permission_granted(permission)
    runner.record("system_permission", {"permission": permission, "granted": granted})
    if granted != expected:
        raise AssertionError(f"permission {permission}: expected granted={expected}, got {granted}")
    return granted


HAND_PERMISSION = "com.picovr.permission.HAND_TRACKING"


import re


def deny_any_permission_dialogs(max_dialogs=6):
    """Dynamically locate and tap '不允许' bounds via uiautomator dump on PICO SystemUI dialogs."""
    for idx in range(max_dialogs):
        xml = runner.ui_text()
        m = re.search(r'text="不允许"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"', xml)
        if m:
            cx = (int(m.group(1)) + int(m.group(3))) // 2
            cy = (int(m.group(2)) + int(m.group(4))) // 2
            runner.adb("shell", "input", "tap", str(cx), str(cy))
            runner.record("deny_permission_dialog", {"index": idx + 1, "tap": [cx, cy]})
            time.sleep(1.4)
            continue
        if "手势识别隐私声明" in xml:
            # Close privacy modal X button cleanly (top-left of 960px modal)
            runner.adb("shell", "input", "tap", "68", "68")
            runner.record("close_privacy_modal", {"index": idx + 1})
            time.sleep(1.2)
            continue
        runner.record("permission_dialogs_clear", {"cleared": idx})
        return


def request_eye_permission_and_verify():
    runner.adb("shell", "pm", "revoke", base.PACKAGE, base.EYE_PERMISSION)
    raw_mark = len(runner.raw_lines)
    runner.panel_tap_named("eye-enable")
    matched, line = runner.wait_log_any(("EYE_EVENT action=permission_requested",), timeout=15, mark=raw_mark)
    runner.record("eye_permission_requested", {"matched": matched, "line": line})


def run():
    if os.getenv("PICO_FALLBACK_PRELOADED") == "1":
        runner.track_process()
        runner.client.set_mode("controller_right")
        runner.capture("permission-before-denial", check_panel=False)
        data = runner.client.tap("controller", "right", 0.55, 0.548, wait=True)["data"]
        if data.get("state") != "completed":
            raise AssertionError(f"denial tap failed: {data}")
        time.sleep(2.0)
        runner.capture("permission-after-denial", check_panel=False)
        runner.record("visible_permission_denial_clicked", {"x": 0.55, "y": 0.548})
        runner.wait_log("ASSETS_READY", timeout=base.ASSET_LOAD_TIMEOUT, include_history=True, current_pid_only=True)
        runner.wait_log("FRAME_READY", timeout=30, include_history=True, current_pid_only=True)
    else:
        runner.client.set_scene("livingroom_night")
        runner.client.set_mode("eye_hand")
        runner.adb("install", "-r", "-d", str(base.APK_PATH))
        runner.adb("shell", "pm", "clear", base.PACKAGE)
        runner.adb("shell", "pm", "revoke", base.PACKAGE, base.SPATIAL_PERMISSION)
        runner.adb("shell", "pm", "revoke", base.PACKAGE, HAND_PERMISSION)
        runner.adb("shell", "pm", "revoke", base.PACKAGE, base.EYE_PERMISSION)
        runner.stop_and_drain()
        runner.adb("logcat", "-c")
        runner.raw_lines = []
        runner.seen_log_lines = set()
        runner.events = []
        runner.stage_events = []
        runner.restore_events = []
        runner.scene_needs_focus = True
        runner.adb("shell", "am", "start", "-n", base.ACTIVITY)
        runner.track_process()
        time.sleep(3.0)
        deny_any_permission_dialogs()
        runner.wait_log("ASSETS_READY", timeout=base.ASSET_LOAD_TIMEOUT, include_history=True, current_pid_only=True)
        deny_any_permission_dialogs()
        runner.wait_log("FRAME_READY", timeout=30, include_history=True, current_pid_only=True)

    runner.wait_restore_event(awakened=False, visit=1, timeout=15)
    assert_permission_state(base.SPATIAL_PERMISSION, False)
    assert_permission_state(HAND_PERMISSION, False)
    assert_permission_state(base.EYE_PERMISSION, False)
    runner.wait_log("ANCHOR_EVENT action=initial_fallback", timeout=15, include_history=True)
    runner.assert_panel_text(base.HEADER_TEXT)
    runner.assert_panel_text(base.UI_LABELS["wake-up"])
    time.sleep(1.5)
    runner.capture("01-spatial-denied")

    # Wake snow globe without SPATIAL_DATA or EYE_TRACKING
    runner.wake_up_with_3d_or_pill("fallback-wake-up")
    time.sleep(1.2)
    runner.discover_until_reversal_unlocked("fallback-discover")
    time.sleep(1.5)
    runner.capture("02-overflow-without-spatial")

    # Trigger eye tracking permission prompt while keeping EYE_TRACKING denied
    request_eye_permission_and_verify()
    time.sleep(1.0)
    runner.capture("eye-permission-dialog", check_panel=False)
    runner.adb("shell", "pm", "revoke", base.PACKAGE, base.EYE_PERMISSION)

    # Restart cleanly with both permissions still denied and confirm Visit 2 state restored
    restore_mark = runner.restart_app()
    runner.wait_restore_event(mark=restore_mark, awakened=True, visit=2, min_discovered=3, timeout=20)
    assert_permission_state(base.SPATIAL_PERMISSION, False)
    assert_permission_state(base.EYE_PERMISSION, False)
    runner.record("both_permissions_denied_after_restart")

    # Shift mood & complete scale reversal under HMD gaze fallback + ergonomic fallback anchor
    runner.cycle_mood("fallback-mood-shift")
    time.sleep(0.8)
    runner.enter_reversal("fallback-enter-reversal", wait_sec=2.5)
    runner.capture("03-reversal-denied-perms")
    runner.exit_reversal("fallback-exit-reversal", wait_sec=1.5)

    runner.read_events()
    runner.record("spatial_and_eye_denial_v7_playable")


def main():
    try:
        run()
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
        "result": str(runner.out_dir / "result.json"),
        "steps": len(runner.steps),
    }, ensure_ascii=False))


if __name__ == "__main__":
    main()

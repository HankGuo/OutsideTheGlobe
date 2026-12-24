#!/usr/bin/env python3
import json
import os
import re
import time
from pathlib import Path
import simulator_e2e as base


ROOT = Path(__file__).resolve().parents[1]
base.OUT = Path(os.getenv("PICO_RUN_DIR", str(ROOT / "build" / "e2e" / "permission-fallback")))
runner = base.Runner()


def permission_granted(permission):
    text = runner.adb("shell", "dumpsys", "package", base.PACKAGE)
    match = re.search(re.escape(permission) + r": granted=(true|false)", text)
    if not match:
        raise AssertionError(f"permission state missing: {permission}")
    granted = match.group(1) == "true"
    runner.record("system_permission", {"permission": permission, "granted": granted})
    return granted


def deny_dialog(marker):
    for attempt in range(3):
        text = runner.ui_text()
        if marker not in text:
            runner.record("permission_dialog_clear", marker)
            return
        runner.adb("shell", "input", "keyevent", "KEYCODE_DPAD_LEFT")
        runner.adb("shell", "input", "keyevent", "KEYCODE_ENTER")
        runner.record("deny_permission", {"marker": marker, "attempt": attempt + 1})
        deadline = time.monotonic() + 6
        while time.monotonic() < deadline:
            if marker not in runner.ui_text():
                runner.record("permission_dialog_clear", marker)
                return
            time.sleep(0.4)
    raise AssertionError(f"permission dialog did not close after denial: {marker}")


def request_eye_permission():
    runner.adb("shell", "pm", "revoke", base.PACKAGE, "com.picovr.permission.EYE_TRACKING")
    runner.ui_action("request-eye-permission", 0.855, 0.573)
    runner.wait_log("EYE_EVENT action=permission_requested", timeout=15)
    runner.record("eye_permission_requested")


def run():
    if os.getenv("PICO_FALLBACK_RESUME_WIND") == "1":
        # The previous physical drag stopped at incomplete progress, still a
        # valid WIND state. Continue from its real Guest log; do not restart
        # the test or overwrite the previously failed result.
        runner.track_process()
        runner.read_events()
        assert not permission_granted("com.picovr.permission.SPATIAL_DATA")
        assert runner.events and runner.events[-1]["action"] == "winding_paused" and runner.events[-1]["phase"] == "WIND" and runner.events[-1]["chapter"] == 1
        runner.record("continued_partial_winding", runner.events[-1])
        runner.wind(1,"STORY",partial=False)
        runner.assert_panel_text("窗光")
        runner.capture("02-first-loop-without-spatial")
    else:
        if os.getenv("PICO_FALLBACK_PRELOADED") == "1":
            runner.track_process()
            runner.client.set_mode("controller_right")
            runner.capture("permission-before-denial")
            # The visible CN PICO OS prompt has 不允许 at this normalized position.
            # Do not use a keyboard focus guess (it may open the privacy statement).
            data=runner.client.tap("controller", "right", 0.55, 0.548, wait=True)["data"]
            assert data.get("state")=="completed", data
            time.sleep(2)
            runner.capture("permission-after-denial")
            runner.record("visible_permission_denial_clicked", {"x":0.55,"y":0.548})
            runner.wait_log("ASSETS_READY", include_history=True)
        else:
            runner.client.set_scene("livingroom_night")
            runner.client.set_mode("eye_hand")
            runner.adb("install", "-r", "-d", str(base.ROOT / "app/build/outputs/apk/debug/app-debug.apk"))
            runner.adb("shell", "pm", "clear", base.PACKAGE)
            runner.stop_and_drain()
            runner.adb("logcat", "-c")
            runner.raw_lines = []
            runner.seen_log_lines = set()
            runner.events = []
            runner.adb("shell", "am", "start", "-n", base.ACTIVITY)
            runner.track_process()
            time.sleep(3)
            deny_dialog("获取空间数据")
            runner.wait_log("ASSETS_READY", timeout=base.ASSET_LOAD_TIMEOUT, include_history=True)
            deny_dialog("获取空间数据")
        runner.wait_log("RESTORE_EVENT phase=DORMANT mode=STORY chapter=1 completed=0", include_history=True)
        assert not permission_granted("com.picovr.permission.SPATIAL_DATA")
        time.sleep(1.5)
        runner.capture("01-spatial-denied")
        runner.assert_panel_text("轻触雪球开始")
        runner.ui_tap("player-start", 0.825, 0.523, "player_start", "SEEK", chapter=1)
        runner.record("fallback_start_via_visible_dock")
        runner.complete_loop("bell", 1)
        runner.capture("02-first-loop-without-spatial")

    request_eye_permission()
    runner.wait_log("EYE_EVENT action=permission_requested", include_history=True)
    runner.capture("eye-permission-dialog")
    runner.adb("shell", "pm", "revoke", base.PACKAGE, "com.picovr.permission.EYE_TRACKING")
    runner.restart_app()
    runner.wait_log(
        "RESTORE_EVENT phase=SEEK mode=STORY chapter=2 completed=1",
        include_history=True,
    )
    assert not permission_granted("com.picovr.permission.EYE_TRACKING")
    runner.record("eye_denied_by_system_revoke")
    runner.complete_loop("window", 2)
    runner.capture("03-eye-denied-next-chapter")
    runner.record("spatial_and_eye_denial_playable")


def main():
    try:
        run()
    except Exception as error:
        try:
            runner.capture("failure")
        except Exception:
            pass
        runner.finish(False, f"{type(error).__name__}: {error}")
        raise
    runner.finish(True)
    print(json.dumps({"passed": True, "result": str(base.OUT / "result.json")}))


if __name__ == "__main__":
    main()

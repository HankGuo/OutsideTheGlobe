#!/usr/bin/env python3
import json
import subprocess
import sys
import time
from pathlib import Path
import simulator_e2e as base

ROOT = Path(__file__).resolve().parents[1]
base.OUT = ROOT / "build" / "e2e" / "active-play"
runner = base.Runner()
trace_active = False


def trace(command):
    subprocess.run(
        [sys.executable, str(ROOT / "tools" / "frame_trace.py"), command],
        check=True,
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
        timeout=90,
    )


def run():
    runner.client.set_scene("livingroom_night")
    runner.client.set_mode("eye_hand")
    runner.adb("install", "-r", "-d", str(ROOT / "app/build/outputs/apk/debug/app-debug.apk"))
    runner.adb("shell", "pm", "clear", base.PACKAGE)
    runner.stop_and_drain()
    runner.adb("logcat", "-c")
    runner.raw_lines = []
    runner.seen_log_lines = set()
    runner.events = []
    runner.adb("shell", "am", "start", "-n", base.ACTIVITY)
    runner.track_process()
    time.sleep(3)
    runner.ensure_spatial_permission()
    runner.wait_log("ASSETS_READY", timeout=base.ASSET_LOAD_TIMEOUT, include_history=True)
    runner.ensure_spatial_permission()
    runner.wait_log("RESTORE_EVENT phase=DORMANT", include_history=True)
    runner.tap("player-start", 0.50, 0.55, "player_start", "SEEK", chapter=1)
    global trace_active
    trace("start")
    trace_active = True
    runner.complete_loop("bell", 1)
    runner.complete_loop("window", 2)
    runner.complete_loop("hearth", 3)
    runner.hand(
        "ending", (0.50, 0.55), (0.92, 0.72),
        "ending_selected", "ENDING", chapter=3, completed=3,
        detail="RELEASED", start_depth=0.95, end_depth=0.95,
    )
    runner.wait_log("VILLAGE_READY windows=4", timeout=25, include_history=True)
    trace("stop")
    trace_active = False
    metrics = json.loads(
        (ROOT / "build" / "e2e" / "frame-trace" / "metrics.json").read_text(encoding="utf-8")
    )
    if metrics["intervalCount"] < 100:
        raise AssertionError("insufficient active-play frame samples")
    runner.record("active-play-frame-metrics", metrics)
    runner.capture("active-play-ending")


def main():
    try:
        run()
    except Exception as error:
        try:
            if trace_active:
                trace("stop")
            runner.capture("failure")
        except Exception:
            pass
        runner.finish(False, f"{type(error).__name__}: {error}")
        raise
    runner.finish(True)
    print(json.dumps({"passed": True, "result": str(base.OUT / "result.json")}))


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Trace active V7.0.0 gameplay Choreographer frame intervals across core experience beats."""
import json
import os
from pathlib import Path
import subprocess
import sys
import time
import simulator_e2e as base

ROOT = Path(__file__).resolve().parents[1]
OUT_DIR = Path(os.getenv("PICO_RUN_DIR", str(ROOT / "build" / "e2e" / "active-play")))
runner = base.Runner(out_dir=OUT_DIR)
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
    global trace_active
    runner.launch_clean()
    runner.wait_restore_event(awakened=False, visit=1, timeout=15)
    runner.assert_panel_text(base.UI_LABELS["wake-up"])

    trace("start")
    trace_active = True

    # Awakening -> overflow bloom -> mood & spread shift -> scale reversal -> return
    runner.wake_up_with_3d_or_pill("trace-wake-up")
    time.sleep(1.5)
    runner.discover_until_reversal_unlocked("trace-discover")
    time.sleep(1.8)
    runner.cycle_mood("trace-mood-aurora")
    time.sleep(1.2)
    runner.cycle_spread("trace-spread-shift")
    time.sleep(1.2)
    runner.enter_reversal("trace-enter-reversal", wait_sec=3.0)
    runner.exit_reversal("trace-exit-reversal", wait_sec=1.5)

    trace("stop")
    trace_active = False

    metrics = json.loads(
        (ROOT / "build" / "e2e" / "frame-trace" / "metrics.json").read_text(encoding="utf-8")
    )
    if metrics.get("intervalCount", 0) < 100:
        raise AssertionError(f"insufficient active-play frame samples: {metrics}")
    runner.record("active-play-frame-metrics", metrics)
    runner.capture("active-play-ending")
    runner.record("active_play_trace_v7_passed")


def main():
    try:
        run()
    except Exception as error:
        try:
            if trace_active:
                trace("stop")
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

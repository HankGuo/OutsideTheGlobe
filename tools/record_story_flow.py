#!/usr/bin/env python3
"""Record a clean continuous V7.0.0 gameplay showcase with NO restart or fault injection.
Supports PICO_RECORD_PRELOADED=1 from an untouched DORMANT scene.
"""
import json
import os
import time
import simulator_e2e as s


def main():
    r = s.Runner()
    try:
        if os.getenv("PICO_RECORD_PRELOADED") == "1":
            r.track_process()
            r.wait_log("ASSETS_READY", timeout=s.ASSET_LOAD_TIMEOUT, include_history=True, current_pid_only=True)
            r.wait_log("FRAME_READY", timeout=30, include_history=True, current_pid_only=True)
            r.wait_restore_event(awakened=False, timeout=15)
            r.ensure_spatial_permission()
            r.read_events()
            if any(e["action"] == "wake_up" for e in r.events):
                raise AssertionError("preloaded scene is not untouched dormant state")
            r.record("preloaded_dormant_scene")
        else:
            r.launch_clean()
            r.wait_restore_event(awakened=False, visit=1, timeout=15)

        # Beat 1: Pristine dormant snow globe on table
        r.assert_panel_text(s.HEADER_TEXT)
        r.assert_panel_text(s.UI_LABELS["wake-up"])
        r.record("showcase-dormant")
        time.sleep(2.8)
        r.capture("01-dormant")

        # Beat 2: Wake-up & snow escaping the glass immediately
        r.wake_up_with_3d_or_pill("showcase-wake-up")
        time.sleep(3.2)
        r.capture("02-awakened")

        # Beat 3: Discover miniature secrets -> cobblestone path, snow bridge, bakery & Nordic pines
        for idx in range(1, 5):
            texts = r.panel_texts()
            if any(t == s.UI_LABELS["enter-reversal"] for t in texts):
                break
            if not any(t == s.UI_LABELS["discover-next"] for t in texts):
                break
            r.discover_secret_via_pill(f"showcase-discover-{idx}")
            time.sleep(2.6)
        r.wait_stage_state(awakened=True, min_stage=4, timeout=12)
        # Gentle spatial drag on globe for organic 3D showcase motion
        r.spatial_drag_probe(
            "showcase-globe-drag",
            [
                {"atMs": 0, "x": 0.47, "y": 0.54},
                {"atMs": 900, "x": 0.56, "y": 0.54},
                {"atMs": 1800, "x": 0.62, "y": 0.54},
            ],
            hold_before_ms=260,
            hold_after_ms=320,
        )
        time.sleep(2.5)
        r.capture("03-table-overflow")

        # Beat 4: Shifting living room mood & overflow spread direction
        r.read_events()
        cur_mood = r.events[-1]["mood"] if r.events else "amber_hearth"
        for step_idx in range(3):
            if cur_mood == "aurora_night":
                break
            ev = r.cycle_mood(f"showcase-mood-aurora-{step_idx}")
            cur_mood = ev["mood"]
            time.sleep(2.8)
        r.cycle_mood("showcase-mood-candle", expected_mood="candle_gold")
        time.sleep(2.6)
        r.cycle_spread("showcase-spread-shift")
        time.sleep(2.6)
        r.capture("04-mood-shift")

        # Beat 5: Scale & Space Reversal (INSIDE_GLOBE)
        r.enter_reversal("showcase-enter-reversal", wait_sec=3.5)
        r.assert_panel_text(s.UI_LABELS["exit-reversal"])
        r.capture("05-reversal")

        # Beat 6: Return smoothly to tabletop & wake final reachable secret
        r.exit_reversal("showcase-exit-reversal", wait_sec=2.6)
        if r.find_panel_button(s.UI_LABELS["discover-next"], match_mode="exact")[1]:
            r.discover_secret_via_pill("showcase-final-secret")
        else:
            r.panel_tap_named("shake-globe")
            r.record("showcase-final-shake")
        time.sleep(3.0)
        r.capture("06-finale")

        r.read_events()
        r.record("story_recording_passed")
        r.finish(True)
        path = r.out_dir / "result.json"
        data = json.loads(path.read_text(encoding="utf-8"))
        data["scope"] = "v7_continuous_showcase"
        data["finalStep"] = "story_recording_passed"
        path.write_text(json.dumps(data, ensure_ascii=False, indent=2), encoding="utf-8")
        print(json.dumps({
            "passed": True,
            "scope": "v7_continuous_showcase",
            "result": str(path),
            "events": len(r.events),
        }, ensure_ascii=False))
    except Exception as error:
        try:
            r.capture("failure", check_panel=False)
        except Exception:
            pass
        r.finish(False, f"{type(error).__name__}: {error}")
        raise


if __name__ == "__main__":
    main()

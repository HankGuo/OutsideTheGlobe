#!/usr/bin/env python3
"""Record a complete player story without restart/timeout fault injection.
Full regression is separate. Every event is produced by the emulator Guest.
"""
import json, os, time
from pathlib import Path
import simulator_e2e as s

r = s.Runner()
try:
    if os.getenv("PICO_RECORD_PRELOADED") == "1":
        # Record from the fully loaded, untouched dormant scene; no gameplay
        # state or progression is directly injected.
        r.track_process()
        r.wait_log("RESTORE_EVENT phase=DORMANT mode=STORY chapter=1 completed=0",include_history=True)
        r.wait_log("ASSETS_READY",include_history=True)
        r.ensure_spatial_permission()
        r.read_events()
        if any(e["action"]=="player_start" for e in r.events):
            raise AssertionError("preloaded scene is not untouched")
        r.record("preloaded_dormant_scene")
    else:
        r.client.set_scene('livingroom_night')
        r.client.set_mode('eye_hand')
        r.adb('install','-r','-d',str(s.ROOT/'app/build/outputs/apk/debug/app-debug.apk'))
        r.adb('shell','pm','clear',s.PACKAGE)
        r.stop_and_drain()
        r.adb('logcat','-c')
        r.adb('shell','am','start','-n',s.ACTIVITY)
        r.track_process()
        time.sleep(3)
        r.ensure_spatial_permission()
        r.wait_log('ASSETS_READY',timeout=s.ASSET_LOAD_TIMEOUT,include_history=True)
        r.ensure_spatial_permission()
    r.assert_panel_text('轻触雪球开始')
    r.capture('01-clean-dormant')
    r.ui_tap('player-start',.825,.523,'player_start','SEEK',chapter=1)
    r.wait_log('ANCHOR_EVENT action=created',include_history=True)
    r.tap('story-recharge',.50,.55,'shake_recharge','SEEK',chapter=1)
    for chapter, memory in enumerate(('bell','window','hearth'),1):
        r.complete_loop(memory,chapter)
        if chapter < 3:
            r.assert_panel_text(('窗光','炉火')[chapter-1])
    r.assert_panel_text('把冬天留在哪里？')
    r.capture('05-story-choice')
    r.hand('ending-sealed',(.50,.55),(.12,.72),'ending_selected','ENDING',chapter=3,completed=3,detail='SEALED',ready_phase='CHOICE')
    time.sleep(2)
    r.assert_panel_text('明天，雪球还会在桌上')
    r.capture('06-ending-sealed')
    r.ui_tap('replay-choice',.825,.530,'replay_choice','CHOICE',completed=3)
    r.hand('ending-released',(.50,.55),(.92,.72),'ending_selected','ENDING',chapter=3,completed=3,detail='RELEASED',ready_phase='CHOICE')
    r.wait_log('VILLAGE_READY windows=4',timeout=25,include_history=True)
    time.sleep(2)
    r.assert_panel_text('今晚，客厅就是你的雪村')
    r.capture('07-ending-released')
    r.ui_tap('challenge-start',.825,.505,'challenge_start','SEEK',chapter=1,completed=0,mode='CHALLENGE')
    for chapter,memory in enumerate(('bell','window','hearth'),1):
        r.complete_loop(memory,chapter,challenge=True)
    r.hand('challenge-ending',(.50,.55),(.12,.72),'ending_selected','ENDING',chapter=3,completed=3,mode='CHALLENGE',detail='SEALED',ready_phase='CHOICE')
    r.wait_event('challenge_record','ENDING',chapter=3,completed=3,mode='CHALLENGE',mark=len(r.events)-2)
    r.assert_panel_text('最佳')
    r.capture('09-challenge-complete')
    r.read_events()
    r.record('story_recording_passed')
    r.finish(True)
    path=s.OUT/'result.json'
    data=json.loads(path.read_text())
    data['scope']='story_dual_endings_and_challenge'
    path.write_text(json.dumps(data,ensure_ascii=False,indent=2))
    print('Complete recorded story, both endings, real challenge record verified.')
except Exception as error:
    try:r.capture('failure')
    except Exception:pass
    r.finish(False,f'{type(error).__name__}: {error}')
    raise

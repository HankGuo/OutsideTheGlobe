#!/usr/bin/env python3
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
    ("player-start", "轻触雪球，开始修复"),
    ("story-recharge", "轻触雪球，补充火光"),
    ("reveal-bell-c1", "提灯靠近，铃音显影"),
    ("wrong-drop-1", "错误投放会消耗稳定度"),
    ("wrong-drop-4", "连续错位，雪球失去平衡"),
    ("story-retry", "从当前章节重试"),
    ("return-bell-c1", "把铃挂回屋顶"),
    ("wind-partial-c1", "八音盒上弦，可以中途松手"),
    ("wind-c1", "继续上弦，完成第一章"),
    ("mid-story-restart-restored", "重启后恢复当前章节"),
    ("reveal-window-c2", "寻找第二束窗光"),
    ("wind-c2", "推开冰窗"),
    ("reveal-hearth-c3", "连续绕到侧面，显影最后一炉火"),
    ("wind-c3", "向上拨旺炉火"),
    ("choice-small-move", "中央松手，不选择结局"),
    ("ending-sealed", "左拖雪球，封存冬天"),
    ("ending-restart-restored", "结局与进度已保存"),
    ("ending-released", "右拖雪球，让客厅成为雪村"),
    ("challenge-start", "解锁 90 秒房间重组"),
    ("challenge-recharge", "挑战中补光会扣除 5 秒"),
    ("challenge-natural-timeout-started", "等待自然超时，验证失败条件"),
    ("challenge-retry", "重试挑战，重新寻找"),
    ("challenge-ending", "完成挑战并记录最佳成绩"),
    ("aux-released", "辅助释放按钮也可选择结局"),
    ("aux-sealed", "辅助封存按钮也可选择结局"),
    ("restart-story", "重玩故事"),
    ("reset-anchor", "重新定位桌面"),
    ("start-after-reset", "在新的落点继续"),
    ("enable-eye", "可选眼动微光"),
    ("eye-enabled-by-system-grant", "眼动授权后显示注视反馈"),
    ("disable-eye", "关闭眼动也能继续"),
    ("all_flows_passed", "全部流程通过 · PICO 模拟器"),
    ("story_recording_passed", "完整故事、双结局与挑战 · PICO 模拟器"),
]
SKIP_PREFIXES = (
    "process", "grant_", "spatial_permission", "log:", "input:",
    "screenshot", "guest_event", "challenge-clock", "mid-story-restart",
    "challenge-retry-clock",
)
SCREENSHOTS = {
    "01-clean-dormant": ("landscape.png", "轻触雪球，唤醒雪屋"),
    "workshop-bell": ("01-first-chapter.png", "挂回屋铃，转动八音盒"),
    "05-story-choice": ("02-choice.png", "封存冬天，或让客厅成为雪村"),
    "06-ending-sealed": ("03-sealed.png", "封存结局 · 明天雪球还会在桌上"),
    "07-ending-released": ("04-released.png", "释放结局 · 客厅成为雪村"),
    "09-challenge-complete": ("05-challenge.png", "90 秒房间重组 · 重排与计时"),
}


def run(command, timeout=900):
    print(" ".join(map(str, command)), flush=True)
    result = subprocess.run(
        list(map(str, command)), stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
        text=True, timeout=timeout, check=False,
    )
    if result.returncode:
        raise RuntimeError(f"command failed ({result.returncode}):\n{result.stdout[-8000:]}")
    return result.stdout


def font(size):
    return ImageFont.truetype(FONT, size)


def markers(manifest):
    source = {name: at for name, at in LABELS}
    selected = []
    for marker in manifest["markers"]:
        name = marker.get("name", "")
        if not name.startswith("step:"):
            continue
        action = name[5:]
        if action in source and not action.startswith(SKIP_PREFIXES):
            selected.append({"atSec": marker["atSec"], "label": source[action], "action": action})
    if not selected or selected[-1]["action"] not in {"all_flows_passed", "story_recording_passed"}:
        raise RuntimeError("verified recording has no completion marker")
    return selected


def make_guide(output, timeline):
    # Optional, separate captions leave every pixel in the recording intact.
    def stamp(sec):
        minutes, ms = divmod(round(sec * 1000), 60000)
        return f"{minutes // 60:02d}:{minutes % 60:02d}:{ms // 1000:02d},{ms % 1000:03d}"
    lines = []
    for item, nxt in zip(timeline, timeline[1:]):
        start = item["atSec"]
        end = min(start + 2.8, nxt["atSec"] - 0.03)
        if end - start >= 0.65:
            lines.append(f"{len(lines)+1}\n{stamp(start)} --> {stamp(end)}\n{item['label']}\n")
    output.write_text("\n".join(lines), encoding="utf-8")


def make_screenshot(source, output, caption):
    canvas = Image.new("RGBA", (2560, 1440), (16, 27, 41, 255))
    scene = Image.open(source).convert("RGBA")
    w,h=scene.size
    crop_h=round(w*0.75); y=min(round(h*0.20),h-crop_h)
    scene=scene.crop((0,y,w,y+crop_h)).resize((1920,1440),Image.Resampling.LANCZOS)
    canvas.alpha_composite(scene,(640,0))
    draw = ImageDraw.Draw(canvas)
    draw.text((80, 170), "一颗装不下客厅的雪球", font=font(42), fill=(248, 246, 238, 255))
    draw.text((80, 285), "Outside the Globe · V6.0.0", font=font(27), fill=(230, 199, 124, 255))
    draw.text((80, 410), caption, font=font(27), fill=(255, 255, 255, 255))
    draw.text((80, 520), "提灯寻找 · 双结局 · 限时挑战", font=font(25), fill=(209, 223, 232, 255))
    draw.text((80, 1280), "PICO 模拟器实录  /  自动指针操作", font=font(22), fill=(159, 215, 220, 255))
    canvas.save(output)


def make_store_highlights(video, output, timeline, manifest):
    # INPUT_EVENT and GAME_EVENT are observed after the gesture. Keep the lead-in.
    selected = [
        ("reveal-bell-c1", 4, 1.0, "提灯寻铃"),
        ("return-bell-c1", 4, 0.8, "挂回屋铃"),
        ("wind-partial-c1", 3, 0.4, "转动八音盒"),
        ("wind-c2", 4, 0.45, "推开冰窗"),
        ("wind-c3", 4, 0.45, "拨旺炉火"),
        ("ending-sealed", 4, 0.6, "封存冬夜"),
        ("ending-released", 7, 3.3, "让客厅成为雪村"),
    ]
    steps = {}
    for item in timeline:
        if item["action"] == "story-retry":
            steps.clear()
        steps.setdefault(item["action"], item)
    begins = {}
    for marker in manifest["markers"]:
        name=marker.get("name", "")
        if name.startswith("step:gesture-begin:"):
            begins.setdefault(name.removeprefix("step:gesture-begin:"), marker["atSec"])
    parts = output.parent / "source" / "cuts"
    parts.mkdir(parents=True, exist_ok=True)
    cuts = []
    for i, (action, length, offset, title) in enumerate(selected):
        start = begins[action] + offset
        cuts.append({"action": action, "start": start, "duration": length})
        sidebar = Image.new("RGB", (480, 1080), (14, 29, 36))
        draw = ImageDraw.Draw(sidebar)
        draw.text((40, 84), "OUTSIDE THE GLOBE    /    06", font=font(22), fill="#e6c37e")
        draw.line((40, 160, 440, 160), fill="#967848", width=2)
        draw.text((40, 326), "一颗装不下客厅的雪球", font=font(29), fill="#e5eeee")
        draw.text((40, 455), title, font=font(39), fill="#ffd281")
        draw.text((40, 855), f"{i+1:02}   /   07", font=font(28), fill="#d6b779")
        draw.text((40, 943), "PICO 模拟器实录   ·   自动指针操作", font=font(21), fill="#cbe3de")
        sidebar.save(parts / f"{i}.png")
        run(["ffmpeg", "-nostdin", "-loglevel", "error", "-y", "-threads", "3",
             "-ss", str(start), "-i", video, "-loop", "1", "-framerate", "30",
             "-i", parts / f"{i}.png", "-filter_complex",
             "[0:v]setpts=PTS-STARTPTS,crop=iw:trunc(iw*0.75/2)*2:0:trunc(ih*0.20/2)*2,"
             "scale=1440:1080,setsar=1,fps=30[game];"
             "[1:v][game]hstack=shortest=1,format=yuv420p[v]",
             "-map", "[v]", "-map", "0:a:0", "-t", str(length),
             "-c:v", "libx264", "-threads", "4", "-preset", "veryfast", "-crf", "18",
             "-c:a", "pcm_s16le", parts / f"{i}.mov"])
    (parts / "cuts.json").write_text(json.dumps(cuts, indent=2))
    listing = parts / "list.txt"
    listing.write_text("".join(f"file '{i}.mov'\n" for i in range(len(selected))))
    run(["ffmpeg", "-nostdin", "-loglevel", "error", "-y", "-f", "concat",
         "-i", listing, "-map", "0:v", "-map", "0:a", "-c:v", "copy", "-c:a",
         "aac", "-b:a", "192k", "-t", "30", "-movflags", "+faststart", output])


def main():
    parser = argparse.ArgumentParser(description="Package real PICO gameplay into review and store-candidate media")
    parser.add_argument("run_dir", help="directory containing gameplay.mp4 and recording.json")
    parser.add_argument("--result", default=str(ROOT / "build/e2e/simulator-regression/result.json"))
    parser.add_argument("--out", default=str(ROOT / "assets/v6"))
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
    apk_hash = hashlib.sha256((ROOT / "app/build/outputs/apk/debug/app-debug.apk").read_bytes()).hexdigest()
    if result["debugApkSha256"] != apk_hash or manifest["debugApkSha256"] != apk_hash:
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
    for key, (filename, caption) in SCREENSHOTS.items():
        source = shot_dir / f"{key}.png"
        if not source.is_file():
            raise FileNotFoundError(source)
        make_screenshot(source, out / "screenshots" / filename, caption)
        shutil.copy2(source, out / "source" / f"{key}.png")

    make_store_highlights(video, out / "vibe-30s.mp4", timeline, manifest)
    run([
        "ffmpeg", "-hide_banner", "-nostdin", "-v", "warning", "-y",
        "-i", str(out / "screenshots/04-released.png"), "-frames:v", "1",
        "-q:v", "2", "-update", "1", str(out / "vibe-cover.jpg"),
    ], timeout=120)
    metadata = {
        "version": "6.0.0",
        "captureSource": "PICO Emulator 6.3.1 / Guest controller pointer for spatial interactions and accessibility ACTION_CLICK for panel buttons",
        "deviceValidation": "pending",
        "recording": str(run_dir / "recording.json"),
        "simulatorResult": str(Path(args.result).resolve()),
        "simulatorResultSha256": hashlib.sha256(Path(args.result).read_bytes()).hexdigest(),
        "debugApkSha256": hashlib.sha256((ROOT / "app/build/outputs/apk/debug/app-debug.apk").read_bytes()).hexdigest(),
        "inputReality": "Automated Guest controller pointer; human playability and headset validation remain pending",
        "sourceVideoSha256": source_hash,
        "timelineSteps": timeline,
        "files": {
            "original": "full-gameplay-original.mp4",
            "subtitles": "full-gameplay.srt",
            "storeClip": "vibe-30s.mp4",
            "landscape": "screenshots/landscape.png",
            "cover": "vibe-cover.jpg",
        },
    }
    (out / "media-manifest.json").write_text(
        json.dumps(metadata, ensure_ascii=False, indent=2), encoding="utf-8",
    )
    print(json.dumps({"passed": True, "out": str(out), "steps": len(timeline)}, ensure_ascii=False))


if __name__ == "__main__":
    main()

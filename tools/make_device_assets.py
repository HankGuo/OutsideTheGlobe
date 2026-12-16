#!/usr/bin/env python3
"""Build ALL Vibe Lab submission assets from a real PICO device/emulator recording.

Replaces the old WebGL-prototype-derived assets, which violated the contest rule
"不接受静态 Demo、概念视频或纯模型展示" and contained prototype UI text.

Usage:
  python3 tools/make_device_assets.py <recording.mp4>

The recording is produced by:
  pico-cli capture record --time 15 --out rec.mp4 --device <serial> --replace
"""
import subprocess
import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "assets"
SIZE = (2560, 1440)
# Source recording is 2160x2158; crop to 16:9 centered on the globe.
CROP = "crop=2160:1215:0:471"

FRAMES = {
    "screenshot-1-2560x1440.png": 1.5,
    "screenshot-2-2560x1440.png": 6.0,
    "screenshot-3-2560x1440.png": 11.0,
}
POSTER_T = 4.0


def font(size: int):
    for p in ("/System/Library/Fonts/PingFang.ttc", "/System/Library/Fonts/STHeiti Light.ttc"):
        if Path(p).exists():
            return ImageFont.truetype(p, size)
    return ImageFont.load_default()


def frame(src: Path, t: float, dest: Path) -> Path:
    subprocess.run(
        ["ffmpeg", "-y", "-ss", str(t), "-i", str(src), "-frames:v", "1", "-update", "1",
         "-vf", f"{CROP},scale={SIZE[0]}:{SIZE[1]},setsar=1", str(dest)],
        check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=120,
    )
    im = Image.open(dest).convert("RGB")
    if im.size != SIZE:
        im = im.resize(SIZE, Image.LANCZOS)
    im.save(dest, optimize=True)
    return dest


def poster(path: Path):
    im = Image.open(path).convert("RGB")
    d = ImageDraw.Draw(im)
    x, y = 140, 430
    # subtle scrim so the title stays readable over the VST room
    d.rectangle([(0, 380), (1080, 1020)], fill=(14, 20, 26))
    d.rectangle([(0, 380), (1080, 1020)], outline=(40, 58, 68), width=2)
    d.text((x, y), "一颗装不下", font=font(96), fill=(224, 241, 244))
    d.text((x, y + 128), "客厅的雪球", font=font(96), fill=(224, 241, 244))
    d.line([(x, y + 268), (x + 168, y + 268)], fill=(255, 184, 102), width=3)
    d.text((x, y + 296), "OUTSIDE THE GLOBE", font=font(30), fill=(94, 231, 208))
    d.text((x, y + 346), "一枚云晶雪球落在房间里，展开成一段 15 秒的冬日空间循环",
           font=font(26), fill=(150, 186, 196))
    d.text((x, y + 404), "PICO SPATIAL SDK 6.3.4   /   MR   /   15S LOOP",
           font=font(20), fill=(108, 138, 146))
    im.save(path, optimize=True)


def main():
    if len(sys.argv) != 2:
        raise SystemExit("usage: make_device_assets.py <recording.mp4>")
    src = Path(sys.argv[1])
    ASSETS.mkdir(parents=True, exist_ok=True)
    for name, t in FRAMES.items():
        p = frame(src, t, ASSETS / name)
        print(f"{name}  {p.stat().st_size // 1024} KB  (t={t}s)")
    p = frame(src, POSTER_T, ASSETS / "poster-2560x1440.png")
    poster(p)
    print(f"{p.name}  {p.stat().st_size // 1024} KB  (t={POSTER_T}s, with title)")
    p = ASSETS / "icon-1024x1024.png"
    im = Image.open(ASSETS / "screenshot-1-2560x1440.png").convert("RGB")
    w, h = im.size
    s = min(w, h)
    im = im.crop(((w - s) // 2, (h - s) // 2, (w + s) // 2, (h + s) // 2)).resize((1024, 1024), Image.LANCZOS)
    d = ImageDraw.Draw(im)
    d.rectangle([(70, 840), (520, 970)], fill=(14, 20, 26))
    d.text((96, 852), "OUTSIDE", font=font(48), fill=(232, 245, 247))
    d.text((96, 906), "THE GLOBE", font=font(30), fill=(94, 231, 208))
    d.line([(96, 952), (232, 952)], fill=(255, 184, 102), width=6)
    im.save(p, optimize=True)
    print(f"{p.name}  {p.stat().st_size // 1024} KB")


if __name__ == "__main__":
    main()

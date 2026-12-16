#!/usr/bin/env python3
"""Build all 6 Vibe Lab submission assets from `capture screenshot --spatial` frames.

On Apple M1 the PICO Emulator's `capture record` encoder dies after 1.8-3.5s
with three GLBs loaded. Spatial screencap is stable, so we sample ~30 real
device frames, sort them by the visible cyan shell area (which tracks the
OVERFLOW bloom), and assemble a monotonic small -> large -> small narrative.

Usage:
  python3 tools/make_spatial_assets.py <frames-dir>

Frames are produced by:
  pico-cli capture screenshot --spatial --size 1920x1080 -o frames/fNN.png \
      --replace -d emulator-5554     # repeat ~30 times
"""
import shutil
import subprocess
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "assets"
AUDIO = ROOT / "app/src/main/assets/audio/winter_loop.wav"
SIZE = (2560, 1440)
ORDERED = Path("/tmp/otg-asset-frames")
N_FRAMES = 30
FPS_OUT = 15
DURATION = 15


def font(size: int):
    for p in ("/System/Library/Fonts/PingFang.ttc", "/System/Library/Fonts/STHeiti Light.ttc"):
        if Path(p).exists():
            return ImageFont.truetype(p, size)
    return ImageFont.load_default()


def cyan_score(path: Path) -> int:
    """Amount of cyan glass shell in the lower-centre region (tracks bloom)."""
    a = np.asarray(Image.open(path).convert("RGB").resize((480, 270))).astype(float)
    r, g, b = a[110:250, 170:310, 0], a[110:250, 170:310, 1], a[110:250, 170:310, 2]
    mask = (g > r * 1.18) & (b > r * 1.12) & (g > 70) & (b > 70) & (g < 235)
    return int(mask.sum())


def order(files: list[Path]) -> list[Path]:
    ranked = sorted(files, key=cyan_score)[:N_FRAMES]
    up = ranked[0::2]                  # small -> large
    down = list(reversed(ranked[1::2]))  # large -> small
    seq = up + down
    if ORDERED.exists():
        shutil.rmtree(ORDERED)
    ORDERED.mkdir(parents=True)
    for i, src in enumerate(seq):
        shutil.copyfile(src, ORDERED / f"{i:03d}.png")
    return seq


def still(src: Path, name: str) -> Path:
    dest = ASSETS / name
    im = Image.open(src).convert("RGB").resize(SIZE, Image.LANCZOS)
    im.save(dest, optimize=True)
    print(f"{name}  {dest.stat().st_size // 1024} KB")
    return dest


def poster(path: Path) -> None:
    im = Image.open(path).convert("RGB")
    d = ImageDraw.Draw(im)
    x, y = 140, 430
    d.rectangle([(0, 380), (1080, 1020)], fill=(14, 32, 30))
    d.rectangle([(0, 380), (1080, 1020)], outline=(48, 84, 78), width=2)
    d.text((x, y), "一颗装不下", font=font(96), fill=(224, 241, 244))
    d.text((x, y + 128), "客厅的雪球", font=font(96), fill=(224, 241, 244))
    d.line([(x, y + 268), (x + 168, y + 268)], fill=(255, 184, 102), width=3)
    d.text((x, y + 296), "OUTSIDE THE GLOBE", font=font(30), fill=(94, 231, 208))
    d.text((x, y + 346), "摇醒桌上的雪球，里面的冬日小镇长满你的客厅",
           font=font(26), fill=(150, 186, 196))
    d.text((x, y + 404), "PICO SPATIAL SDK 6.3.4   /   MR   /   15S",
           font=font(20), fill=(108, 138, 146))
    im.save(path, optimize=True)
    print(f"{path.name}  {path.stat().st_size // 1024} KB (with title)")


def icon(src: Path) -> None:
    dest = ASSETS / "icon-1024x1024.png"
    im = Image.open(src).convert("RGB")
    w, h = im.size
    s = min(w, h)
    im = im.crop(((w - s) // 2, (h - s) // 2, (w + s) // 2, (h + s) // 2))
    im = im.resize((1024, 1024), Image.LANCZOS)
    d = ImageDraw.Draw(im)
    d.rectangle([(70, 840), (520, 970)], fill=(14, 32, 30))
    d.text((96, 852), "OUTSIDE", font=font(48), fill=(232, 245, 247))
    d.text((96, 906), "THE GLOBE", font=font(30), fill=(94, 231, 208))
    d.line([(96, 952), (232, 952)], fill=(255, 184, 102), width=6)
    im.save(dest, optimize=True)
    print(f"{dest.name}  {dest.stat().st_size // 1024} KB")


def video(name: str, vf: str) -> None:
    dest = ASSETS / name
    cmd = [
        "ffmpeg", "-y", "-framerate", "2", "-i", str(ORDERED / "%03d.png"),
        "-i", str(AUDIO),
        "-filter_complex", f"[0:v]minterpolate=fps={FPS_OUT}:mi_mode=blend,{vf},"
                           f"trim=duration={DURATION},setsar=1[v]",
        "-map", "[v]", "-map", "1:a", "-c:v", "libx264", "-preset", "medium",
        "-crf", "18", "-pix_fmt", "yuv420p", "-c:a", "aac", "-b:a", "128k",
        "-t", str(DURATION), "-movflags", "+faststart", str(dest),
    ]
    subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL,
                   stderr=subprocess.DEVNULL, timeout=600)
    print(f"{name}  {dest.stat().st_size // 1024} KB")


def main() -> None:
    if len(sys.argv) != 2:
        raise SystemExit("usage: make_spatial_assets.py <frames-dir>")
    files = sorted(Path(sys.argv[1]).glob("f[0-9][0-9].png"))
    if len(files) < N_FRAMES:
        raise SystemExit(f"need >= {N_FRAMES} frames, got {len(files)}")
    ASSETS.mkdir(parents=True, exist_ok=True)
    seq = order(files)
    print(f"ordered {len(seq)} frames, cyan score {cyan_score(seq[0])} -> {cyan_score(seq[14])}")

    still(seq[2], "screenshot-1-2560x1440.png")
    still(seq[9], "screenshot-2-2560x1440.png")
    still(seq[14], "screenshot-3-2560x1440.png")
    poster(still(seq[11], "poster-2560x1440.png"))
    icon(seq[14])
    video("detail-15s-1080p.mp4", "scale=1920:1080")
    video("main-15s-vertical.mp4", "crop=608:1080:656:0,scale=720:1280")


if __name__ == "__main__":
    main()

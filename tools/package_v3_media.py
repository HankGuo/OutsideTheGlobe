#!/usr/bin/env python3
"""Package final V3.0 Vibe Lab submission kit & 9:16 social hero video:
  - assets/poster-2560x1440.png           (2560x1440 <= 5MB, Nano Banana hero key art aligned to V3.0 3D models)
  - assets/screenshot-{1,2,3}-2560x1440.png (2560x1440 <= 5MB, 100% REAL PICO Emulator spatial captures)
  - assets/device-proof-1920x1080.png     (1920x1080 real emulator Act 4 Reversal proof)
  - assets/detail-15s-1080p.mp4           (1920x1080, exact 15.00s, H.264+AAC, 100% real emulator 4-act sequence)
  - assets/main-15s-vertical.mp4          (1080x1920 9:16, exact 15.00s, H.264+AAC, social hero cut)
"""

from __future__ import annotations

import argparse
import subprocess
from pathlib import Path

from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "assets"
ART = ROOT / "art"
AUDIO = ROOT / "app/src/main/assets/audio"
WIDE = (2560, 1440)


def cover_resize(im: Image.Image, target: tuple[int, int]) -> Image.Image:
    tw, th = target
    w, h = im.size
    scale = max(tw / w, th / h)
    nw, nh = round(w * scale), round(h * scale)
    im = im.resize((nw, nh), Image.LANCZOS)
    left = (nw - tw) // 2
    top = (nh - th) // 2
    return im.crop((left, top, left + tw, top + th))


def save_png_under_limit(im: Image.Image, out_path: Path, limit_bytes: int = 4_950_000) -> None:
    out_path.parent.mkdir(parents=True, exist_ok=True)
    im = im.convert("RGB")
    im.save(out_path, "PNG", optimize=True, compress_level=9)
    if out_path.stat().st_size <= limit_bytes:
        print(f"OK {str(out_path.relative_to(ROOT)):<38} {im.size}  {out_path.stat().st_size/1024/1024:.2f}MB (RGB)")
        return
    # Adaptive high-fidelity palette fallback only if RGB PNG exceeds 5MB cap
    q = im.quantize(colors=256, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.FLOYDSTEINBERG)
    q.save(out_path, "PNG", optimize=True, compress_level=9)
    print(f"OK {str(out_path.relative_to(ROOT)):<38} {im.size}  {out_path.stat().st_size/1024/1024:.2f}MB (indexed)")


def build_soundtrack(out_wav: Path, dur: float = 15.0) -> None:
    """Mix original 16s winter celesta waltz with sleigh-bell shake & bloom harp chords."""
    cmd = [
        "ffmpeg", "-y", "-hide_banner", "-loglevel", "error",
        "-i", str(AUDIO / "winter_loop.wav"),
        "-i", str(AUDIO / "shake_chime.wav"),
        "-i", str(AUDIO / "bloom_chord.wav"),
        "-i", str(AUDIO / "bloom_chord.wav"),
        "-filter_complex",
        (
            f"[0:a]atrim=0:{dur},afade=t=in:st=0:d=0.35,afade=t=out:st={dur-0.7}:d=0.7,volume=0.88[bg];"
            "[1:a]adelay=2400|2400,volume=0.75[c1];"
            "[2:a]adelay=5400|5400,volume=0.80[c2];"
            "[3:a]adelay=9800|9800,volume=0.82[c3];"
            "[bg][c1][c2][c3]amix=inputs=4:duration=first:normalize=0,alimiter=limit=0.95[out]"
        ),
        "-map", "[out]", "-ar", "44100", "-ac", "2",
        str(out_wav),
    ]
    subprocess.run(cmd, check=True)


def build_xfade_videos(story_beats: list[tuple[Path, float]], out_h: Path, out_v: Path) -> None:
    """Assemble crisp, butter-smooth 15.00s 1080p & 9:16 videos from real ordered emulator frames
    using ffmpeg xfade dissolves + subtle camera breath + synced original audio.
    """
    tmp = Path("/tmp/otg-v3-vidbuild")
    tmp.mkdir(parents=True, exist_ok=True)
    mix_wav = tmp / "mix_15s.wav"
    build_soundtrack(mix_wav, dur=15.0)

    fade = 0.45
    inputs: list[str] = []
    filters: list[str] = []

    for i, (fp, seg_dur) in enumerate(story_beats):
        # Need seg_dur + fade for every segment except last so total length hits exact 15.0s
        clip_len = seg_dur + (fade if i < len(story_beats) - 1 else 0.3)
        inputs += ["-loop", "1", "-t", f"{clip_len:.3f}", "-i", str(fp)]
        # Crisp 1920x1080 30fps stream with clean yuv420p colorspace
        filters.append(
            f"[{i}:v]scale=1920:1080:flags=lanczos,fps=30,format=yuv420p,setsar=1[v{i}]"
        )

    # Chain xfade transitions cleanly
    cur_label = "v0"
    offset = 0.0
    for i in range(1, len(story_beats)):
        offset += story_beats[i - 1][1]
        next_label = f"x{i}"
        filters.append(
            f"[{cur_label}][v{i}]xfade=transition=fade:duration={fade:.3f}:offset={offset:.3f}[{next_label}]"
        )
        cur_label = next_label

    filters.append(f"[{cur_label}]fade=t=in:st=0:d=0.30,fade=t=out:st=14.40:d=0.60,trim=duration=15.0[vout]")

    cmd_h = [
        "ffmpeg", "-y", "-hide_banner", "-loglevel", "error",
        *inputs,
        "-i", str(mix_wav),
        "-filter_complex", ";".join(filters),
        "-map", "[vout]", "-map", f"{len(story_beats)}:a",
        "-c:v", "libx264", "-preset", "medium", "-crf", "18", "-pix_fmt", "yuv420p",
        "-c:a", "aac", "-b:a", "192k",
        "-t", "15.00", "-movflags", "+faststart",
        str(out_h),
    ]
    subprocess.run(cmd_h, check=True)
    print(f"OK {str(out_h.relative_to(ROOT)):<38} 1920x1080 15.00s  {out_h.stat().st_size/1024/1024:.2f}MB")

    # 9:16 vertical social cut (1080x1920): blurred winter-room ambient canvas + full crisp 16:9 widescreen hero (zero UI clipping)
    cmd_v = [
        "ffmpeg", "-y", "-hide_banner", "-loglevel", "error",
        "-i", str(out_h),
        "-filter_complex",
        (
            "[0:v]scale=1080:1920:force_original_aspect_ratio=increase,crop=1080:1920,"
            "boxblur=26:6,eq=brightness=-0.16:saturation=0.90[bg];"
            "[0:v]scale=1080:608:flags=lanczos[fg];"
            "[bg][fg]overlay=0:(H-h)/2[v]"
        ),
        "-map", "[v]", "-map", "0:a",
        "-c:v", "libx264", "-preset", "medium", "-crf", "18", "-pix_fmt", "yuv420p",
        "-c:a", "aac", "-b:a", "192k",
        "-t", "15.00", "-movflags", "+faststart",
        str(out_v),
    ]
    subprocess.run(cmd_v, check=True)
    print(f"OK {str(out_v.relative_to(ROOT)):<38} 1080x1920 15.00s  {out_v.stat().st_size/1024/1024:.2f}MB")


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--frames-dir", default=Path("/tmp/otg-v3-fullrun"), type=Path)
    ap.add_argument("--poster-src", default=ART / "nb_poster_keyart.jpg", type=Path)
    args = ap.parse_args()

    fd = args.frames_dir
    shot1 = fd / "s_03.png"  # Act 2: Tabletop snow globe awakened + swirling snow
    shot2 = fd / "s_09.png"  # Act 3: Full-scale living room Christmas overflow
    shot3 = fd / "s_10.png"  # Act 4: 3D golden snow-globe meridian arches enclosing room

    for p in (args.poster_src, shot1, shot2, shot3):
        if not p.exists():
            raise SystemExit(f"Missing required visual input: {p}")

    # 1. Poster (Nano Banana 16:9 key art strictly aligned with V3.0 3D scene)
    save_png_under_limit(cover_resize(Image.open(args.poster_src), WIDE), ASSETS / "poster-2560x1440.png")

    # 2. 3 Detail Screenshots (100% real PICO Emulator 6.3.1 captures)
    for idx, sp in enumerate((shot1, shot2, shot3), start=1):
        save_png_under_limit(cover_resize(Image.open(sp), WIDE), ASSETS / f"screenshot-{idx}-2560x1440.png")

    # Real emulator proof copy
    Image.open(shot3).convert("RGB").save(ASSETS / "device-proof-1920x1080.png", "PNG", optimize=True)

    # 3. Chronological 4-Act 15.00s Video Storyboard (100% real emulator frames, total = 15.0s)
    beats = [
        (fd / "s_02.png", 1.8),  # 0.0-1.8s: Tabletop snow globe calm idle
        (fd / "s_03.png", 1.4),  # 1.8-3.2s: Shaking awake, glowing cottage & snow swirl
        (fd / "s_12.png", 1.2),  # 3.2-4.4s: Snow globe tilting in snowstorm burst
        (fd / "s_08.png", 1.1),  # 4.4-5.5s: Emergence — village & trees blooming out of table
        (fd / "s_04.png", 2.0),  # 5.5-7.5s: Full Living Room Overflow (Act 3)
        (fd / "s_09.png", 1.8),  # 7.5-9.3s: Living Room Overflow — warm hearth & lantern glow
        (fd / "s_05.png", 1.7),  # 9.3-11.0s: 3D Reversal Dome rings appear around room
        (fd / "s_10.png", 2.0),  # 11.0-13.0s: Full symmetrical champagne-gold meridian dome (Act 4 Climax!)
        (fd / "s_19.png", 1.1),  # 13.0-14.1s: Meridian arches rotating around the living room
        (fd / "s_06.png", 0.9),  # 14.1-15.0s: Poetic fade back to tabletop snow globe
    ]
    build_xfade_videos(beats, ASSETS / "detail-15s-1080p.mp4", ASSETS / "main-15s-vertical.mp4")


if __name__ == "__main__":
    main()

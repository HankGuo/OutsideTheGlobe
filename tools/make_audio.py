#!/usr/bin/env python3
"""Generate the original 15s winter ambience + bell loop for the snow globe.

No third-party deps, no sampled material: wind is low-pass filtered noise,
bells are decaying inharmonic partial stacks. Everything is original and
matches the 15s four-stage timeline used by HomeVolume.kt and prototype/index.html.

Usage: python3 tools/make_audio.py
"""
import math
import random
import struct
import wave
from pathlib import Path

SR = 22050
DUR = 15.0
N = int(SR * DUR)
OUT = Path(__file__).resolve().parents[1] / "app/src/main/assets/audio/winter_loop.wav"

# Bell hits aligned to the four stages: 01 arrive, 02 shake, 03 bloom, 04 reveal
HITS = [(0.18, 880.0, 0.55), (2.45, 1320.0, 1.0), (2.78, 1760.0, 0.6),
        (4.60, 660.0, 0.8), (7.20, 990.0, 0.35), (11.25, 1320.0, 0.9)]
PARTIALS = [(1.0, 1.0), (2.76, 0.42), (5.40, 0.22), (8.93, 0.10)]

rng = random.Random(20261216)
buf = [0.0] * N

# Wind: one-pole low-pass of white noise with slow breathing envelope
lp = 0.0
for i in range(N):
    t = i / SR
    lp += 0.018 * (rng.uniform(-1, 1) - lp)
    breath = 0.55 + 0.45 * math.sin(2 * math.pi * t / DUR - math.pi / 2)
    buf[i] = lp * 0.42 * breath

# Sparse crystalline sparkle
for _ in range(70):
    at = rng.uniform(0, DUR - 0.3)
    start = int(at * SR)
    f = rng.uniform(2600, 5200)
    length = int(0.06 * SR)
    for k in range(length):
        if start + k >= N:
            break
        e = math.exp(-k / (0.012 * SR))
        buf[start + k] += 0.018 * e * math.sin(2 * math.pi * f * k / SR)

# Bells
for at, f0, gain in HITS:
    start = int(at * SR)
    length = int(1.6 * SR)
    for k in range(length):
        if start + k >= N:
            break
        t = k / SR
        s = 0.0
        for ratio, amp in PARTIALS:
            s += amp * math.sin(2 * math.pi * f0 * ratio * t)
        buf[start + k] += 0.16 * gain * s * math.exp(-t * 3.4)

# Loop-safe fade at both ends (0.25s)
fade = int(0.25 * SR)
for i in range(fade):
    g = i / fade
    buf[i] *= g
    buf[N - 1 - i] *= g

peak = max(abs(x) for x in buf) or 1.0
scale = 0.82 / peak
pcm = b"".join(struct.pack("<h", int(max(-1.0, min(1.0, x * scale)) * 32767)) for x in buf)

OUT.parent.mkdir(parents=True, exist_ok=True)
with wave.open(str(OUT), "wb") as w:
    w.setnchannels(1)
    w.setsampwidth(2)
    w.setframerate(SR)
    w.writeframes(pcm)
print(f"{OUT}  {OUT.stat().st_size} bytes  |  {SR}Hz mono {DUR:.2f}s  |  {len(HITS)} bell hits")

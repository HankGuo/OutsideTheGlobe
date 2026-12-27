#!/usr/bin/env python3
"""Synthesize original Christmas spatial audio assets (pure procedural DSP, 100% original).

Outputs (44.1 kHz 16-bit PCM WAV, uncompressed inside APK assets/audio/):
  1. app/src/main/assets/audio/winter_loop.wav   16.0s seamless looping celesta music-box waltz
                                                  + warm hearth pad + gentle winter snow breeze
  2. app/src/main/assets/audio/shake_chime.wav    2.4s sparkling glass snow-globe shake & sleigh-bell chime
  3. app/src/main/assets/audio/bloom_chord.wav    3.2s warm orchestral shimmer swell for overflow / reversal
"""

from __future__ import annotations

import math
import wave
from pathlib import Path

import numpy as np

ROOT = Path(__file__).resolve().parent.parent
AUDIO_DIR = ROOT / "app/src/main/assets/audio"
SR = 44100


def write_wav_mono(path: Path, samples: np.ndarray) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    peak = float(np.max(np.abs(samples))) if len(samples) else 1.0
    if peak > 0.92:
        samples = samples * (0.92 / peak)
    pcm = np.clip(np.round(samples * 32767.0), -32768, 32767).astype("<i2")
    with wave.open(str(path), "wb") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SR)
        wf.writeframes(pcm.tobytes())
    print(f"OK {path.relative_to(ROOT)}: {len(samples)/SR:.2f}s  {path.stat().st_size/1024:.1f} KB")


def celesta_note(freq: float, dur: float, amp: float = 0.22) -> np.ndarray:
    """Warm crystalline celesta / music-box tine synthesis."""
    n = int(SR * dur)
    t = np.arange(n, dtype=np.float64) / SR
    attack = np.minimum(1.0, t / 0.008)
    env1 = np.exp(-t * 2.8)
    env2 = np.exp(-t * 6.5)
    env3 = np.exp(-t * 14.0)
    sig = (
        1.00 * np.sin(2.0 * math.pi * freq * t) * env1
        + 0.34 * np.sin(2.0 * math.pi * (freq * 2.0) * t) * env2
        + 0.14 * np.sin(2.0 * math.pi * (freq * 3.005) * t) * env3
        + 0.08 * np.sin(2.0 * math.pi * (freq * 4.98) * t) * np.exp(-t * 22.0)
    )
    return sig * attack * amp


def add_stereo_like_reverb(x: np.ndarray, mix: float = 0.28) -> np.ndarray:
    """Simple multi-tap algorithmic snow-hall reverb."""
    out = x.copy()
    taps = [(0.037, 0.36), (0.071, 0.28), (0.119, 0.21), (0.183, 0.14), (0.271, 0.09)]
    for delay_s, gain in taps:
        d = int(delay_s * SR)
        if d < len(x):
            out[d:] += x[:-d] * (gain * mix)
    return out


def make_winter_loop() -> np.ndarray:
    """16-second seamless original winter music-box waltz in F major / D minor warmth."""
    dur = 16.0
    n = int(SR * dur)
    t = np.arange(n, dtype=np.float64) / SR
    buf = np.zeros(n, dtype=np.float64)

    # 1. Warm ethereal harmonic pad (Fmaj7 -> Dm9 -> Bbmaj7 -> C9sus4, 4s each)
    chords = [
        (0.0, [174.61, 220.00, 261.63, 329.63]),  # Fmaj7
        (4.0, [146.83, 220.00, 261.63, 329.63]),  # Dm9
        (8.0, [116.54, 174.61, 220.00, 293.66]),  # Bbmaj7
        (12.0, [130.81, 174.61, 196.00, 293.66]), # C9sus4
    ]
    for start_s, freqs in chords:
        s0 = int(start_s * SR)
        seg_n = int(4.4 * SR)
        lt = np.arange(seg_n, dtype=np.float64) / SR
        env = np.sin(np.clip(lt / 4.4, 0, 1) * math.pi) ** 1.3
        chord_sig = np.zeros(seg_n, dtype=np.float64)
        for f in freqs:
            vib = 1.0 + 0.0018 * np.sin(2.0 * math.pi * 0.45 * lt)
            chord_sig += 0.038 * np.sin(2.0 * math.pi * f * vib * lt)
            chord_sig += 0.012 * np.sin(2.0 * math.pi * f * 2.0 * lt)
        chord_sig *= env
        for i in range(seg_n):
            buf[(s0 + i) % n] += chord_sig[i]

    # 2. Delicate original celesta melody (32 eighth-notes across 16s)
    # Frequencies: F4=349.23, G4=392, A4=440, Bb4=466.16, C5=523.25, D5=587.33, E5=659.25, F5=698.46, G5=783.99, A5=880
    melody = [
        (0.00, 523.25, 1.3, 0.20), (0.50, 659.25, 1.1, 0.18), (1.00, 698.46, 1.5, 0.22),
        (1.50, 880.00, 1.4, 0.21), (2.25, 783.99, 1.2, 0.19), (2.75, 659.25, 1.3, 0.17), (3.25, 523.25, 1.5, 0.16),

        (4.00, 587.33, 1.4, 0.20), (4.50, 698.46, 1.2, 0.18), (5.00, 880.00, 1.6, 0.22),
        (5.75, 783.99, 1.2, 0.18), (6.25, 698.46, 1.3, 0.19), (7.00, 659.25, 1.6, 0.17),

        (8.00, 466.16, 1.3, 0.19), (8.50, 587.33, 1.2, 0.18), (9.00, 698.46, 1.5, 0.21),
        (9.50, 783.99, 1.3, 0.20), (10.25, 698.46, 1.3, 0.18), (11.00, 587.33, 1.5, 0.17),

        (12.00, 523.25, 1.3, 0.19), (12.50, 587.33, 1.2, 0.18), (13.00, 659.25, 1.4, 0.20),
        (13.50, 783.99, 1.4, 0.21), (14.25, 698.46, 1.3, 0.18), (14.75, 659.25, 1.3, 0.17), (15.25, 587.33, 1.2, 0.15),
    ]
    for onset, freq, ndur, amp in melody:
        note = celesta_note(freq, ndur, amp)
        s0 = int(onset * SR)
        for i in range(len(note)):
            buf[(s0 + i) % n] += note[i]

    # 3. Soft filtered snow-breeze whisper (deterministic seed)
    rng = np.random.default_rng(20261224)
    noise = rng.standard_normal(n)
    # Moving-average lowpass for velvety winter air
    k = 28
    smooth = np.convolve(noise, np.ones(k) / k, mode="same")
    breeze_env = 0.016 + 0.010 * np.sin(2.0 * math.pi * t / 8.0)
    buf += smooth * breeze_env

    # Circular-friendly reverb tail
    buf = add_stereo_like_reverb(buf, mix=0.32)
    return buf


def make_shake_chime() -> np.ndarray:
    """2.4s sparkling glass snow-globe shake & sleigh-bell cascade."""
    dur = 2.4
    n = int(SR * dur)
    buf = np.zeros(n, dtype=np.float64)
    # Ascending sparkling bell cluster (F5, A5, C6, E6, F6, A6, C7)
    bells = [
        (0.00, 698.46, 0.18), (0.07, 880.00, 0.17), (0.14, 1046.50, 0.18),
        (0.22, 1318.51, 0.16), (0.31, 1396.91, 0.17), (0.40, 1760.00, 0.14),
        (0.52, 2093.00, 0.12), (0.64, 1567.98, 0.11),
    ]
    for onset, freq, amp in bells:
        note = celesta_note(freq, 1.5, amp)
        s0 = int(onset * SR)
        end = min(n, s0 + len(note))
        buf[s0:end] += note[: end - s0]

    # Crisp glass sleigh-bell shimmer
    rng = np.random.default_rng(1225)
    t = np.arange(n, dtype=np.float64) / SR
    shimmer_env = np.exp(-t * 3.8) * np.minimum(1.0, t / 0.03)
    shimmer = np.zeros(n, dtype=np.float64)
    for f in (3120.0, 3890.0, 4670.0, 5410.0):
        shimmer += np.sin(2.0 * math.pi * f * t + rng.uniform(0, 6.28)) * 0.028
    buf += shimmer * shimmer_env
    return add_stereo_like_reverb(buf, mix=0.38)


def make_bloom_chord() -> np.ndarray:
    """3.2s warm magical harp/celesta swell for Overflow & Reversal transition."""
    dur = 3.2
    n = int(SR * dur)
    buf = np.zeros(n, dtype=np.float64)
    arp = [261.63, 349.23, 440.00, 523.25, 659.25, 698.46, 880.00, 1046.50, 1318.51]
    for idx, freq in enumerate(arp):
        onset = idx * 0.085
        note = celesta_note(freq, 2.2, 0.16)
        s0 = int(onset * SR)
        end = min(n, s0 + len(note))
        buf[s0:end] += note[: end - s0]
    t = np.arange(n, dtype=np.float64) / SR
    swell = np.sin(np.clip(t / dur, 0, 1) * math.pi) ** 1.4
    for f in (174.61, 261.63, 349.23, 523.25):
        buf += 0.045 * np.sin(2.0 * math.pi * f * t) * swell
    return add_stereo_like_reverb(buf, mix=0.42)


def make_secret_chime() -> np.ndarray:
    """1.8s warm intimate music-box discovery motif when a miniature window/secret awakens."""
    dur = 1.8
    n = int(SR * dur)
    buf = np.zeros(n, dtype=np.float64)
    # Tender ascending major-9th celesta motif (C5 -> E5 -> G5 -> D6)
    notes = [
        (0.00, 523.25, 1.1, 0.21),
        (0.11, 659.25, 1.1, 0.20),
        (0.22, 783.99, 1.2, 0.22),
        (0.35, 1174.66, 1.3, 0.19),
    ]
    for onset, freq, ndur, amp in notes:
        sig = celesta_note(freq, ndur, amp)
        s0 = int(onset * SR)
        end = min(n, s0 + len(sig))
        buf[s0:end] += sig[: end - s0]
    return add_stereo_like_reverb(buf, mix=0.40)


def make_mood_shift() -> np.ndarray:
    """1.4s delicate crystalline brass-lantern chime when shifting winter mood or gaze hover."""
    dur = 1.4
    n = int(SR * dur)
    buf = np.zeros(n, dtype=np.float64)
    notes = [
        (0.00, 880.00, 0.9, 0.17),
        (0.09, 1318.51, 1.1, 0.16),
    ]
    for onset, freq, ndur, amp in notes:
        sig = celesta_note(freq, ndur, amp)
        s0 = int(onset * SR)
        end = min(n, s0 + len(sig))
        buf[s0:end] += sig[: end - s0]
    return add_stereo_like_reverb(buf, mix=0.35)


def main() -> None:
    write_wav_mono(AUDIO_DIR / "winter_loop.wav", make_winter_loop())
    write_wav_mono(AUDIO_DIR / "shake_chime.wav", make_shake_chime())
    write_wav_mono(AUDIO_DIR / "bloom_chord.wav", make_bloom_chord())
    write_wav_mono(AUDIO_DIR / "secret_chime.wav", make_secret_chime())
    write_wav_mono(AUDIO_DIR / "mood_shift.wav", make_mood_shift())


if __name__ == "__main__":
    main()

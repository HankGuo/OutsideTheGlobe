#!/usr/bin/env python3
import os
import json
import math
import re
import statistics
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
ADB = str(Path(os.getenv("ANDROID_HOME", Path.home() / "Library/Android/sdk")) / "platform-tools/adb")
OUT = ROOT / "build" / "e2e" / "frame-trace"
PATTERN = re.compile(
    r"outsidetheglobe-(\d+).*?\s([0-9]+\.[0-9]+):\s+tracing_mark_write:\s+"
    r"B\|(\d+)\|Choreographer#doFrame"
)


def adb(*args, timeout=60):
    result = subprocess.run(
        [ADB, *args], text=True, stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT, timeout=timeout,
    )
    if result.returncode != 0:
        raise RuntimeError(result.stdout)
    return result.stdout


def percentile(sorted_values, fraction):
    return sorted_values[max(0, math.ceil(len(sorted_values) * fraction) - 1)]


def analyze(raw, pid):
    timestamps = [
        float(match.group(2))
        for line in raw.splitlines()
        if (match := PATTERN.search(line)) and int(match.group(1)) == pid
    ]
    intervals = [
        (current - previous) * 1000
        for previous, current in zip(timestamps, timestamps[1:])
        if current > previous
    ]
    if not intervals:
        raise AssertionError("No Choreographer intervals for current app process")
    ordered = sorted(intervals)
    return {
        "pid": pid,
        "callbackCount": len(timestamps),
        "intervalCount": len(intervals),
        "meanCallbackHz": 1000 / statistics.mean(intervals),
        "medianMs": statistics.median(intervals),
        "p95Ms": percentile(ordered, 0.95),
        "p99Ms": percentile(ordered, 0.99),
        "maxMs": max(intervals),
        "over50Ms": sum(value > 50 for value in intervals),
        "over100Ms": sum(value > 100 for value in intervals),
        "over200Ms": sum(value > 200 for value in intervals),
        "scope": "Guest application Choreographer begin markers; not headset presentation FPS",
    }


def main():
    command = sys.argv[1] if len(sys.argv) > 1 else "analyze"
    OUT.mkdir(parents=True, exist_ok=True)
    if command == "start":
        adb("shell", "atrace", "--async_stop")
        adb("shell", "atrace", "--async_start", "-b", "32768", "view")
        print(json.dumps({"tracing": True, "categories": ["view"]}))
        return
    raw_path = OUT / "trace.txt"
    metrics_path = OUT / "metrics.json"
    if command == "stop":
        raw = adb("shell", "atrace", "--async_dump")
        raw_path.write_text(raw, encoding="utf-8")
        adb("shell", "atrace", "--async_stop")
    elif command == "analyze":
        raw = raw_path.read_text(encoding="utf-8")
    else:
        raise SystemExit("usage: frame_trace.py start | stop | analyze")
    pid = int(adb("shell", "pidof", "com.hankguo.outsidetheglobe").strip())
    metrics = analyze(raw, pid)
    metrics_path.write_text(json.dumps(metrics, indent=2), encoding="utf-8")
    print(json.dumps(metrics))


if __name__ == "__main__":
    main()

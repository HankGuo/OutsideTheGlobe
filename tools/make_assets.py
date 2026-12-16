#!/usr/bin/env python3
"""生成 Vibe Lab 发布物料。

素材与 prototype/index.html 的 WebGL 体积渲染同源：用无头 Chrome 截取固定帧，
再用 Pillow 做海报排版与 PNG 压缩。不再用 Pillow 程序化绘制几何剪影。

依赖：本机 Google Chrome、Pillow、本地预览服务 http://127.0.0.1:8931
输出：assets/poster-2560x1440.png、assets/screenshot-{1,2,3}-2560x1440.png
"""

import os
import subprocess
import sys
import urllib.request
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "assets"
PROTOTYPE = "http://127.0.0.1:8931/prototype/index.html"
CHROME = "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
SIZE = (2560, 1440)
WINDOW = "2560,1440"

# 固定帧：01 落下 / 03 溢出 / 04 尺度反转 / 02 摇醒（海报）
FRAMES = {
    "screenshot-1-2560x1440.png": 0.08,
    "screenshot-2-2560x1440.png": 0.55,
    "screenshot-3-2560x1440.png": 0.88,
    "poster-2560x1440.png": 0.24,
}

FONTS = [
    "/System/Library/Fonts/PingFang.ttc",
    "/System/Library/Fonts/STHeiti Light.ttc",
    "/System/Library/Fonts/Helvetica.ttc",
]


def font(size: int):
    for path in FONTS:
        if os.path.exists(path):
            try:
                return ImageFont.truetype(path, size)
            except OSError:
                continue
    return ImageFont.load_default()


def check_server():
    try:
        with urllib.request.urlopen(PROTOTYPE, timeout=3) as r:
            if r.status != 200:
                raise RuntimeError(f"预览服务返回 {r.status}")
    except Exception as e:
        sys.exit(
            f"本地预览服务不可用：{e}\n"
            f"请先在项目根目录运行：python3 -m http.server 8931 --bind 127.0.0.1"
        )


def capture(t: float, dest: Path) -> Path:
    url = f"{PROTOTYPE}?t={t}&freeze=1"
    cmd = [
        CHROME,
        "--headless=new",
        "--no-sandbox",
        "--disable-dev-shm-usage",
        "--enable-unsafe-swiftshader",
        "--use-gl=angle",
        "--use-angle=swiftshader",
        f"--window-size={WINDOW}",
        "--force-device-scale-factor=1",
        "--virtual-time-budget=4000",
        "--hide-scrollbars",
        f"--screenshot={dest}",
        url,
    ]
    subprocess.run(cmd, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL, timeout=180)
    im = Image.open(dest).convert("RGB")
    if im.size != SIZE:
        im = im.resize(SIZE, Image.LANCZOS)
        im.save(dest)
    return dest


def poster(path: Path):
    """在渲染帧左侧留白区叠中文主标题，保持极简线框排版。"""
    im = Image.open(path).convert("RGB")
    d = ImageDraw.Draw(im)
    x, y = 132, 470
    d.text((x, y), "一颗装不下", font=font(96), fill=(220, 239, 242))
    d.text((x, y + 128), "客厅的雪球", font=font(96), fill=(220, 239, 242))
    d.line([(x, y + 268), (x + 168, y + 268)], fill=(255, 184, 102), width=3)
    d.text((x, y + 296), "OUTSIDE THE GLOBE", font=font(30), fill=(94, 231, 208))
    d.text((x, y + 346), "摇醒落在桌上的雪球，让里面的冬日世界长满你的房间", font=font(26), fill=(140, 180, 190))
    d.text((x, y + 404), "PICO SPATIAL SDK 6.3.4   /   CLOUD CRYSTAL   /   15S LOOP", font=font(20), fill=(108, 138, 146))
    im.save(path, optimize=True)


def main():
    ASSETS.mkdir(exist_ok=True)
    check_server()
    for name, t in FRAMES.items():
        out = ASSETS / name
        print(f"render t={t:.2f} -> {name}", flush=True)
        capture(t, out)
        if name.startswith("poster"):
            poster(out)
        else:
            im = Image.open(out)
            im.save(out, optimize=True)
        kb = out.stat().st_size // 1024
        print(f"  {name} {kb} KB", flush=True)
        if out.stat().st_size > 5 * 1024 * 1024:
            print("  WARNING: 超过 Vibe Lab 海报 5MB 上限，需压缩", flush=True)


if __name__ == "__main__":
    main()

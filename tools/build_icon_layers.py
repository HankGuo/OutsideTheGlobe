#!/usr/bin/env python3
"""Build museum-grade 1024x1024 layered PICO OS icon artwork from Nano Banana master.

Outputs:
  - art/layers/icon_bg.png          1024x1024 opaque Nordic midnight-indigo gradient
  - art/layers/icon_fg.png          1024x1024 razor-clean symmetrical cutout (shifted to dead center)
  - art/layers/icon_preview.png     1024x1024 composite check
  - assets/icon-1024x1024.png       1024x1024 Vibe Lab store icon (matches exact centered layout)
"""

from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "art/nb_icon_master.jpg"
LAYERS = ROOT / "art/layers"
ASSETS = ROOT / "assets"
SIZE = 1024
SHIFT_Y = -23  # Source globe spans y=204..866 (mid=535); shift up 23px -> dead center y=512


def fit_bg_plane(rgb: np.ndarray) -> np.ndarray:
    """Fit a smooth quadratic 2D background surface to the outer border pixels."""
    h, w, _ = rgb.shape
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float64)
    xn = (xx / (w - 1)) * 2.0 - 1.0
    yn = (yy / (h - 1)) * 2.0 - 1.0

    border = np.zeros((h, w), dtype=bool)
    m = 56
    border[:m, :] = True
    border[-m:, :] = True
    border[:, :m] = True
    border[:, -m:] = True

    def design(x, y):
        return np.stack([np.ones_like(x), x, y, x * x, x * y, y * y], axis=-1)

    A = design(xn[border], yn[border])
    A_full = design(xn.ravel(), yn.ravel())
    out = np.zeros_like(rgb, dtype=np.float64)
    for c in range(3):
        coef, _, _, _ = np.linalg.lstsq(A, rgb[border, c].astype(np.float64), rcond=None)
        out[..., c] = (A_full @ coef).reshape(h, w)
    return np.clip(out, 0, 255)


def analytic_globe_pedestal_alpha(size: int = SIZE, shift_y: int = SHIFT_Y) -> np.ndarray:
    """Construct a 4x supersampled, pixel-accurate, perfectly symmetric silhouette mask
    matching the exact measured snow globe dome + carved walnut/brass pedestal in nb_icon_master.jpg.
    """
    ss = 4
    s = size * ss
    yy, xx = np.mgrid[0:s, 0:s].astype(np.float64) / ss
    # Map canvas y back to source y before vertical centering
    sy = yy - shift_y
    dx = np.abs(xx - 512.0)

    # 1. Exact crystal dome circle: center (512, 460), radius 256.5
    dome = ((xx - 512.0) ** 2 + (sy - 460.0) ** 2) <= (256.5 ** 2)

    # 2. Exact turned walnut & brass pedestal half-width profile (y=645..866)
    prof_y = np.array([
        645, 658, 672, 684, 698, 718, 740, 762, 782, 798, 812, 824, 834, 844, 853, 860, 865, 868
    ], dtype=np.float64)
    prof_hw = np.array([
        186, 189, 198, 202, 196, 191, 196, 210, 224, 234, 236, 235, 229, 215, 190, 148, 92, 0
    ], dtype=np.float64)

    hw = np.interp(sy, prof_y, prof_hw, left=0.0, right=0.0)
    pedestal = (sy >= 645.0) & (sy <= 868.0) & (dx <= hw)

    mask_hi = np.where(dome | pedestal, 255.0, 0.0)
    # Box-filter downsample 4x -> smooth sub-pixel anti-aliased silhouette
    alpha = mask_hi.reshape(size, ss, size, ss).mean(axis=(1, 3))
    return np.clip(np.round(alpha), 0, 255).astype(np.uint8)


def main() -> None:
    if not SRC.exists():
        raise SystemExit(f"Missing {SRC}")
    LAYERS.mkdir(parents=True, exist_ok=True)
    ASSETS.mkdir(parents=True, exist_ok=True)

    src_im = Image.open(SRC).convert("RGB").resize((SIZE, SIZE), Image.LANCZOS)
    src_rgb = np.asarray(src_im)

    bg_f = fit_bg_plane(src_rgb)
    bg_im = Image.fromarray(np.round(bg_f).astype(np.uint8))

    # Shift source image upward by SHIFT_Y (filling bottom edge cleanly with fitted bg)
    shifted = np.round(bg_f).astype(np.uint8).copy()
    if SHIFT_Y < 0:
        off = -SHIFT_Y
        shifted[: SIZE - off, :, :] = src_rgb[off:, :, :]
    elif SHIFT_Y > 0:
        shifted[SHIFT_Y:, :, :] = src_rgb[: SIZE - SHIFT_Y, :, :]
    else:
        shifted = src_rgb.copy()

    alpha = analytic_globe_pedestal_alpha(SIZE, SHIFT_Y)
    fg_rgba = np.dstack([shifted, alpha])
    fg_im = Image.fromarray(fg_rgba)

    preview = bg_im.convert("RGBA")
    preview.alpha_composite(fg_im)
    preview_rgb = preview.convert("RGB")

    bg_path = LAYERS / "icon_bg.png"
    fg_path = LAYERS / "icon_fg.png"
    prev_path = LAYERS / "icon_preview.png"
    store_path = ASSETS / "icon-1024x1024.png"

    bg_im.save(bg_path, "PNG", optimize=True)
    fg_im.save(fg_path, "PNG", optimize=True)
    preview_rgb.save(prev_path, "PNG", optimize=True)
    preview_rgb.save(store_path, "PNG", optimize=True)

    ys, xs = np.where(alpha > 128)
    print(f"Centered FG bbox: x=[{xs.min()}..{xs.max()}] (mid={(xs.min()+xs.max())/2:.1f}), y=[{ys.min()}..{ys.max()}] (mid={(ys.min()+ys.max())/2:.1f})")
    for p in (bg_path, fg_path, prev_path, store_path):
        print(f"  {p.relative_to(ROOT)}  {p.stat().st_size/1024:.1f} KB")


if __name__ == "__main__":
    main()

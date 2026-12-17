#!/usr/bin/env python3
"""Optimize Tripo-V3.1 GLB assets from PICO SGS for PICO Spatial SDK 6.3.4.

Fixes & enhancements:
1. Dequantize `KHR_mesh_quantization` (e.g. BYTE/SHORT normalized TANGENT/NORMAL/TEXCOORD)
   to standard glTF 2.0 FLOAT32 (5126) and strip `KHR_mesh_quantization` from
   extensionsUsed/extensionsRequired so PICO Spatial SDK 6.3.4 loads 100% cleanly.
2. Add explicit glTF `samplers` (LINEAR_MIPMAP_LINEAR / LINEAR / REPEAT) to all textures.
3. Downsample huge 4K textures cleanly to crisp mobile-XR sizes (1536 diffuse / 1024 ORM & normal)
   so APK loads fast and stays well under size limits without visual degradation.
4. Auto-extract warm amber window & fairy-light `emissiveTexture` (for village & tree) so
   cottage windows, street lamps, and fairy lights genuinely emit warm golden glow in 3D.
5. Normalize pivot so Y=0 is at the exact bottom of each model (making floor/table/pedestal
   placement mathematically exact with zero floating or sinking!).
"""

from __future__ import annotations

import io
import json
import struct
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parent.parent
RAW_DIR = ROOT / "art/sgs_raw"
OUT_DIR = ROOT / "app/src/main/assets/models"

COMP_FMT = {
    5120: ("b", 1, True),   # BYTE
    5121: ("B", 1, True),   # UNSIGNED_BYTE
    5122: ("h", 2, True),   # SHORT
    5123: ("H", 2, True),   # UNSIGNED_SHORT
    5125: ("I", 4, False),  # UNSIGNED_INT
    5126: ("f", 4, False),  # FLOAT
}
TYPE_N = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT2": 4, "MAT3": 9, "MAT4": 16}


def read_accessor_bytes(gltf: dict, bin_data: bytes, acc_idx: int) -> tuple[np.ndarray, dict]:
    acc = gltf["accessors"][acc_idx]
    bv = gltf["bufferViews"][acc["bufferView"]]
    offset = bv.get("byteOffset", 0) + acc.get("byteOffset", 0)
    stride = bv.get("byteStride")
    ct = acc["componentType"]
    fmt_char, comp_sz, is_int = COMP_FMT[ct]
    ncomp = TYPE_N[acc["type"]]
    count = acc["count"]
    elem_sz = comp_sz * ncomp
    dtype = np.dtype("<" + fmt_char)

    if stride is None or stride == elem_sz:
        arr = np.frombuffer(bin_data, dtype=dtype, count=count * ncomp, offset=offset).reshape(count, ncomp).copy()
    else:
        rows = []
        for i in range(count):
            start = offset + i * stride
            rows.append(np.frombuffer(bin_data, dtype=dtype, count=ncomp, offset=start))
        arr = np.vstack(rows)
    return arr, acc


def extract_warm_emissive(diffuse_im: Image.Image, strength: float = 1.0, mode: str = "village") -> Image.Image:
    """Extract warm amber glowing pixels (cottage windows / lamps / fairy lights) into an emissive map."""
    arr = np.asarray(diffuse_im.convert("RGB"), dtype=np.float32) / 255.0
    r, g, b = arr[..., 0], arr[..., 1], arr[..., 2]
    lum = 0.299 * r + 0.587 * g + 0.114 * b

    if mode == "village":
        # Warm golden amber windows & street lamps: bright, clearly warmer than snow (r > b + 0.16, g > b + 0.08)
        warmth = np.clip((r - b - 0.14) / 0.26, 0.0, 1.0) * np.clip((g - b - 0.05) / 0.22, 0.0, 1.0)
        bright = np.clip((lum - 0.48) / 0.34, 0.0, 1.0)
        mask = (warmth * bright) ** 1.15
    elif mode == "tree":
        # Tiny bright warm fairy lights & golden star highlights: very bright warm gold
        warmth = np.clip((r - b - 0.12) / 0.25, 0.0, 1.0)
        bright = np.clip((lum - 0.62) / 0.28, 0.0, 1.0)
        mask = (warmth * bright) ** 1.25
    else:
        mask = np.zeros_like(lum)

    em = np.zeros_like(arr)
    em[..., 0] = np.clip(mask * 1.00 * strength, 0.0, 1.0)
    em[..., 1] = np.clip(mask * 0.72 * strength, 0.0, 1.0)
    em[..., 2] = np.clip(mask * 0.28 * strength, 0.0, 1.0)
    im = Image.fromarray(np.round(em * 255.0).astype(np.uint8))
    # Slight bloom softening so windows & lights look cozy and warm
    im = im.filter(ImageFilter.GaussianBlur(radius=1.0))
    return im


def pad4(b: bytes, fill: bytes = b"\x00") -> bytes:
    rem = len(b) % 4
    return b if rem == 0 else b + fill * (4 - rem)


def process_glb(
    src_path: Path,
    dst_path: Path,
    diffuse_max: int = 1536,
    aux_max: int = 1024,
    emissive_mode: str | None = None,
    emissive_factor: list[float] | None = None,
    metallic_scale: float = 1.0,
    roughness_min: float = 0.0,
    roughness_scale: float = 1.0,
    ground_y_zero: bool = True,
) -> dict:
    with open(src_path, "rb") as f:
        magic, version, total_len = struct.unpack("<4sII", f.read(12))
        assert magic == b"glTF" and version == 2
        json_len, json_type = struct.unpack("<II", f.read(8))
        gltf = json.loads(f.read(json_len).decode("utf-8"))
        bin_len, bin_type = struct.unpack("<II", f.read(8))
        old_bin = f.read(bin_len)

    # Rebuild binary buffer cleanly from scratch
    new_chunks: list[bytes] = []
    new_bvs: list[dict] = []

    def append_bv(data: bytes, target: int | None = None) -> int:
        offset = sum(len(c) for c in new_chunks)
        padded = pad4(data, b"\x00")
        new_chunks.append(padded)
        bv = {"buffer": 0, "byteOffset": offset, "byteLength": len(data)}
        if target is not None:
            bv["target"] = target
        new_bvs.append(bv)
        return len(new_bvs) - 1

    # 1. Process mesh accessors: dequantize non-FLOAT attributes, normalize bottom Y=0 for POSITION
    pos_acc_indices = set()
    for mesh in gltf.get("meshes", []):
        for prim in mesh.get("primitives", []):
            if "POSITION" in prim.get("attributes", {}):
                pos_acc_indices.add(prim["attributes"]["POSITION"])

    bounds_info = {}
    new_accessors = []
    for i, acc in enumerate(gltf.get("accessors", [])):
        arr, _ = read_accessor_bytes(gltf, old_bin, i)
        old_bv = gltf["bufferViews"][acc["bufferView"]]
        target = old_bv.get("target")
        ct = acc["componentType"]
        normalized = acc.get("normalized", False)

        # Dequantize normalized integer vertex attributes (such as KHR_mesh_quantization int8 TANGENT)
        if normalized and ct in (5120, 5121, 5122, 5123):
            if ct == 5120:
                farr = np.maximum(arr.astype(np.float32) / 127.0, -1.0)
            elif ct == 5121:
                farr = arr.astype(np.float32) / 255.0
            elif ct == 5122:
                farr = np.maximum(arr.astype(np.float32) / 32767.0, -1.0)
            else:
                farr = arr.astype(np.float32) / 65535.0
            raw = farr.astype("<f4").tobytes()
            bv_idx = append_bv(raw, target=target or 34962)
            new_acc = {
                "bufferView": bv_idx,
                "componentType": 5126,
                "count": acc["count"],
                "type": acc["type"],
                "min": [float(x) for x in farr.min(axis=0)],
                "max": [float(x) for x in farr.max(axis=0)],
            }
            new_accessors.append(new_acc)
            continue

        # Shift POSITION so bottom sits cleanly at Y=0 and X/Z centered
        if i in pos_acc_indices and ct == 5126:
            farr = arr.astype(np.float32)
            mn = farr.min(axis=0)
            mx = farr.max(axis=0)
            cx = 0.5 * (mn[0] + mx[0])
            cz = 0.5 * (mn[2] + mx[2])
            farr[:, 0] -= cx
            farr[:, 2] -= cz
            if ground_y_zero:
                farr[:, 1] -= mn[1]
            mn2 = farr.min(axis=0)
            mx2 = farr.max(axis=0)
            bounds_info = {
                "min": [round(float(x), 4) for x in mn2],
                "max": [round(float(x), 4) for x in mx2],
                "size": [round(float(mx2[k] - mn2[k]), 4) for k in range(3)],
            }
            raw = farr.astype("<f4").tobytes()
            bv_idx = append_bv(raw, target=target or 34962)
            new_acc = {
                "bufferView": bv_idx,
                "componentType": 5126,
                "count": acc["count"],
                "type": acc["type"],
                "min": [float(x) for x in mn2],
                "max": [float(x) for x in mx2],
            }
            new_accessors.append(new_acc)
            continue

        # Copy all other accessors (indices, float normals, float UVs) cleanly
        raw = arr.tobytes()
        bv_idx = append_bv(raw, target=target)
        new_acc = {
            "bufferView": bv_idx,
            "componentType": ct,
            "count": acc["count"],
            "type": acc["type"],
        }
        if "min" in acc:
            new_acc["min"] = acc["min"]
        if "max" in acc:
            new_acc["max"] = acc["max"]
        new_accessors.append(new_acc)

    # 2. Process images: resize + optimize + calibrate ORM + optional emissive texture
    new_images = []
    diffuse_pil = None
    for idx, img in enumerate(gltf.get("images", [])):
        bv = gltf["bufferViews"][img["bufferView"]]
        raw_img = old_bin[bv.get("byteOffset", 0):bv.get("byteOffset", 0) + bv["byteLength"]]
        im = Image.open(io.BytesIO(raw_img)).convert("RGB")

        if idx == 0:  # baseColorTexture
            diffuse_pil = im
            if max(im.size) > diffuse_max:
                im = im.resize((diffuse_max, diffuse_max), Image.LANCZOS)
            buf = io.BytesIO()
            im.save(buf, "JPEG", quality=90, optimize=True)
            mime = "image/jpeg"
        elif idx == 1:  # metallicRoughnessTexture (R=AO, G=Roughness, B=Metallic)
            if max(im.size) > aux_max:
                im = im.resize((aux_max, aux_max), Image.LANCZOS)
            arr = np.asarray(im, dtype=np.float32)
            # Calibrate roughness (G) and metallic (B)
            arr[..., 1] = np.clip(np.maximum(arr[..., 1] * roughness_scale, roughness_min * 255.0), 0, 255)
            arr[..., 2] = np.clip(arr[..., 2] * metallic_scale, 0, 255)
            im = Image.fromarray(np.round(arr).astype(np.uint8))
            buf = io.BytesIO()
            im.save(buf, "JPEG", quality=88, optimize=True)
            mime = "image/jpeg"
        else:  # normalTexture -> keep crisp PNG or high-quality JPEG (PNG at 1024px is super clean & ~1MB)
            if max(im.size) > aux_max:
                im = im.resize((aux_max, aux_max), Image.LANCZOS)
            buf = io.BytesIO()
            im.save(buf, "JPEG", quality=92, optimize=True)
            mime = "image/jpeg"

        bv_idx = append_bv(buf.getvalue())
        new_images.append({"bufferView": bv_idx, "mimeType": mime})

    # Optional warm emissive texture
    emissive_tex_idx = None
    if emissive_mode and diffuse_pil is not None:
        em_im = extract_warm_emissive(diffuse_pil, strength=1.0, mode=emissive_mode)
        if max(em_im.size) > aux_max:
            em_im = em_im.resize((aux_max, aux_max), Image.LANCZOS)
        buf = io.BytesIO()
        em_im.save(buf, "JPEG", quality=88, optimize=True)
        bv_idx = append_bv(buf.getvalue())
        em_img_idx = len(new_images)
        new_images.append({"bufferView": bv_idx, "mimeType": "image/jpeg"})
        emissive_tex_idx = em_img_idx

    # 3. Rebuild samplers & textures
    gltf["samplers"] = [
        {"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497}
    ]
    new_textures = [{"sampler": 0, "source": i} for i in range(len(new_images))]

    # 4. Update materials
    for m in gltf.get("materials", []):
        pbr = m.setdefault("pbrMetallicRoughness", {})
        pbr["baseColorFactor"] = [1.0, 1.0, 1.0, 1.0]
        pbr["metallicFactor"] = 1.0
        pbr["roughnessFactor"] = 1.0
        if emissive_tex_idx is not None:
            m["emissiveTexture"] = {"index": emissive_tex_idx}
            m["emissiveFactor"] = emissive_factor or [1.0, 0.85, 0.55]

    # 5. Strip KHR_mesh_quantization
    for key in ("extensionsUsed", "extensionsRequired"):
        if key in gltf:
            gltf[key] = [e for e in gltf[key] if e != "KHR_mesh_quantization"]
            if not gltf[key]:
                del gltf[key]

    new_bin = b"".join(new_chunks)
    gltf["accessors"] = new_accessors
    gltf["bufferViews"] = new_bvs
    gltf["images"] = new_images
    gltf["textures"] = new_textures
    gltf["buffers"] = [{"byteLength": len(new_bin)}]

    json_bytes = pad4(json.dumps(gltf, separators=(",", ":")).encode("utf-8"), b" ")
    total_size = 12 + 8 + len(json_bytes) + 8 + len(new_bin)

    dst_path.parent.mkdir(parents=True, exist_ok=True)
    with open(dst_path, "wb") as f:
        f.write(struct.pack("<4sII", b"glTF", 2, total_size))
        f.write(struct.pack("<II", len(json_bytes), 0x4E4F534A))
        f.write(json_bytes)
        f.write(struct.pack("<II", len(new_bin), 0x004E4942))
        f.write(new_bin)

    print(
        f"OK {dst_path.relative_to(ROOT)}: "
        f"{src_path.stat().st_size/1024/1024:.2f}MB -> {dst_path.stat().st_size/1024/1024:.2f}MB | "
        f"bounds={bounds_info}"
    )
    return bounds_info


def main() -> None:
    process_glb(
        RAW_DIR / "christmas_village.glb",
        OUT_DIR / "christmas_village.glb",
        diffuse_max=1536,
        aux_max=1024,
        emissive_mode="village",
        emissive_factor=[1.0, 0.78, 0.42],
        metallic_scale=0.35,
        roughness_min=0.45,
        roughness_scale=1.0,
        ground_y_zero=True,
    )
    process_glb(
        RAW_DIR / "christmas_tree.glb",
        OUT_DIR / "christmas_tree.glb",
        diffuse_max=1536,
        aux_max=1024,
        emissive_mode="tree",
        emissive_factor=[1.0, 0.84, 0.48],
        metallic_scale=0.65,
        roughness_min=0.28,
        roughness_scale=1.05,
        ground_y_zero=True,
    )
    process_glb(
        RAW_DIR / "globe_pedestal.glb",
        OUT_DIR / "globe_pedestal.glb",
        diffuse_max=1536,
        aux_max=1024,
        emissive_mode=None,
        metallic_scale=0.75,
        roughness_min=0.22,
        roughness_scale=1.05,
        ground_y_zero=True,
    )


if __name__ == "__main__":
    main()

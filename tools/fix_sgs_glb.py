#!/usr/bin/env python3
"""Repair a PICO SGS text_to_3d GLB for the Spatial SDK 6.3.4 glTF loader.

SGS (Rodin-2.5-Extreme-Low) emits a material with metallicFactor=1.0,
roughnessFactor=1.0, an ORM metallicRoughnessTexture and no samplers.
On the SDK this renders as a blown-out golden metal ball: the base-color
texture is not sampled, so the white base colour is lit as pure metal.

Fix: force non-metal PBR, keep diffuse + normal, add explicit samplers.
The binary chunk is left byte-for-byte intact; only the JSON chunk is
rewritten and the GLB header length is recalculated.
"""
import json
import struct
import sys
from pathlib import Path


def pad4(data: bytes, fill: bytes = b" ") -> bytes:
    return data + fill * ((-len(data)) % 4)


def repair(src: Path, dst: Path) -> None:
    raw = src.read_bytes()
    if raw[:4] != b"glTF":
        raise SystemExit(f"not a GLB: {src}")
    json_len = struct.unpack_from("<I", raw, 12)[0]
    doc = json.loads(raw[20 : 20 + json_len])
    bin_chunk = raw[20 + json_len :]

    pbr = doc["materials"][0]["pbrMetallicRoughness"]
    pbr["metallicFactor"] = 0.0
    pbr["roughnessFactor"] = 0.85
    pbr.pop("metallicRoughnessTexture", None)
    doc["samplers"] = [
        {"magFilter": 9729, "minFilter": 9987, "wrapS": 10497, "wrapT": 10497}
    ]
    for tex in doc.get("textures", []):
        tex["sampler"] = 0

    js = pad4(json.dumps(doc, separators=(",", ":")).encode("utf-8"))
    total = 12 + 8 + len(js) + len(bin_chunk)
    out = struct.pack("<4sII", b"glTF", 2, total)
    out += struct.pack("<I4s", len(js), b"JSON") + js + bin_chunk
    dst.write_bytes(out)
    print(f"{dst.name}: {len(out)} bytes | metallic=0 roughness=0.85 samplers=1")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("usage: fix_sgs_glb.py <in.glb> <out.glb>")
    repair(Path(sys.argv[1]), Path(sys.argv[2]))

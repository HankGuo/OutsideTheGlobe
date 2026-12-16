#!/usr/bin/env python3
"""Pack a glTF with external .bin/textures into a single self-contained .glb.

No third-party deps. Used to bring CC0 photogrammetry assets (Poly Haven) into
app/src/main/assets/models/ for `Entity.loadSuspend("asset://models/xxx.glb")`.

Usage: python3 tools/gltf_to_glb.py <input.gltf> <output.glb>
"""
import json
import struct
import sys
from pathlib import Path


def pad4(data: bytes, fill: bytes = b"\x00") -> bytes:
    return data + fill * ((-len(data)) % 4)


def pack(src: Path, dst: Path) -> None:
    root = src.parent
    doc = json.loads(src.read_text())
    blob = bytearray()

    buffers = doc.get("buffers", [])
    if len(buffers) != 1:
        raise SystemExit(f"only single-buffer glTF supported, got {len(buffers)}")
    buf = buffers[0]
    uri = buf.pop("uri", None)
    if not uri:
        raise SystemExit("expected an external .bin uri")
    blob += pad4((root / uri).read_bytes())
    buf["byteLength"] = len((root / uri).read_bytes())

    views = doc.setdefault("bufferViews", [])
    cache: dict[str, int] = {}
    for img in doc.get("images", []):
        uri = img.pop("uri", None)
        if not uri:
            continue
        if uri not in cache:
            data = (root / uri).read_bytes()
            offset = len(blob)
            blob += pad4(data)
            views.append({"buffer": 0, "byteOffset": offset, "byteLength": len(data)})
            cache[uri] = len(views) - 1
        img["bufferView"] = cache[uri]
        img.setdefault("mimeType", "image/jpeg")

    js = pad4(json.dumps(doc, separators=(",", ":")).encode("utf-8"), b" ")
    bb = pad4(bytes(blob))
    total = 12 + 8 + len(js) + 8 + len(bb)
    out = struct.pack("<4sII", b"glTF", 2, total)
    out += struct.pack("<I4s", len(js), b"JSON") + js
    out += struct.pack("<I4s", len(bb), b"BIN\x00") + bb
    dst.parent.mkdir(parents=True, exist_ok=True)
    dst.write_bytes(out)
    print(f"{dst}  {total} bytes  |  meshes={len(doc.get('meshes', []))} "
          f"materials={len(doc.get('materials', []))} images={len(doc.get('images', []))} "
          f"bufferViews={len(views)}")


if __name__ == "__main__":
    if len(sys.argv) != 3:
        raise SystemExit("usage: gltf_to_glb.py <input.gltf> <output.glb>")
    pack(Path(sys.argv[1]), Path(sys.argv[2]))

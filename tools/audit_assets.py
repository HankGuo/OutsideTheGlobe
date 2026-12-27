#!/usr/bin/env python3
"""Audit all runtime assets in app/src/main/assets/ and generate docs/asset-manifest.json.

Checks:
- SHA-256 hash and file size of every bundled runtime asset
- GLB triangle count, material/image counts, minY grounding, forbidden extensions
  (KHR_mesh_quantization, KHR_materials_transmission)
- Image texture dimensions (<= 2048 budget)
- Total Full Space triangle budget (<= 350,000)
"""

from __future__ import annotations

import hashlib
import json
import struct
import sys
import wave
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ASSETS_DIR = ROOT / "app/src/main/assets"
OUT_MANIFEST = ROOT / "docs/asset-manifest.json"

PROVENANCE = {
    "models/christmas_village.glb": {
        "source": "PICO SGS CLI image_to_3d (Tripo-V3.1, task 309e5666-cb6d-4ac8-b8be-0c30cf2c360f) from art/nb_ref_village.jpg",
        "author": "HankGuo (Original Concept + PICO SGS)",
        "license": "Original / PICO SGS Generated (Open-Source Safe)",
        "credits": 0,
        "batch": "Existing V4-V6 Core (Retained)",
    },
    "models/christmas_tree.glb": {
        "source": "PICO SGS CLI image_to_3d (Tripo-V3.1, task 85824de2-07bb-4397-b17c-bc78877ca1e5) from art/nb_ref_tree.jpg",
        "author": "HankGuo (Original Concept + PICO SGS)",
        "license": "Original / PICO SGS Generated (Open-Source Safe)",
        "credits": 0,
        "batch": "Existing V4-V6 Core (Retained)",
    },
    "models/globe_pedestal.glb": {
        "source": "PICO SGS CLI image_to_3d (Tripo-V3.1, task 0b4ac087-c386-484b-8a0a-50b6683343cd) from art/nb_ref_pedestal.jpg",
        "author": "HankGuo (Original Concept + PICO SGS)",
        "license": "Original / PICO SGS Generated (Open-Source Safe)",
        "credits": 0,
        "batch": "Existing Core Restored in V7 (Replaces procedural AtelierBase.glb)",
    },
    "models/Lantern_01.glb": {
        "source": "https://polyhaven.com/a/Lantern_01 (stripped KHR_materials_transmission, aligned BIN buffer)",
        "author": "Poly Haven",
        "license": "CC0 1.0 Universal",
        "credits": 0,
        "batch": "CC0 Hero Prop",
    },
    "models/snow_bridge_lamp.glb": {
        "source": "PICO SGS CLI image_to_3d (Tripo-V3.1, task a0974c3f-7ee6-4f82-a079-4f1a4a29b840) from art/v7_ref_bridge.jpg",
        "author": "HankGuo (Original Concept + PICO SGS)",
        "license": "Original / PICO SGS Generated (Open-Source Safe)",
        "credits": 240,
        "batch": "V7 Pilot 1 (Free Expiring Quota)",
    },
    "models/overflow_bakery.glb": {
        "source": "PICO SGS CLI image_to_3d (Tripo-V3.1, task eead9ff7-ba28-4327-9af9-16458eadd9fc) from art/v7_ref_bakery.jpeg (Seedream5Pro task 446ae2fa-8f29-467a-aff1-d11a1da4df88)",
        "author": "HankGuo (Original Concept + PICO SGS)",
        "license": "Original / PICO SGS Generated (Open-Source Safe)",
        "credits": 280,
        "batch": "V7 Pilot 2 (Free Expiring Quota; replaces Gatehouse.glb)",
    },
    "models/mini_living_room.glb": {
        "source": "PICO SGS CLI image_to_3d (Tripo-V3.1, task aeb1d38b-dcd9-4a8d-a2d0-66c544945177) from art/v7_ref_mini_living_room.jpeg (Seedream5Pro task 54c2b9a3-a03d-4af7-9ca8-047446d2ecaf)",
        "author": "HankGuo (Original Concept + PICO SGS)",
        "license": "Original / PICO SGS Generated (Open-Source Safe)",
        "credits": 280,
        "batch": "V7.0 Pilot 3 (Free Expiring Quota; Scale Reversal Core)",
    },
    "models/overflow_clocktower.glb": {
        "source": "PICO SGS CLI image_to_3d (Tripo-V3.1, task e02cce8b-a78d-48e5-a4ac-0d78a29f8af2) from art/v7_ref_overflow_clocktower.jpeg (Seedream5Pro task 7f0188a4-08b8-4268-900c-733aead378ce)",
        "author": "HankGuo (Original Concept + PICO SGS)",
        "license": "Original / PICO SGS Generated (Open-Source Safe)",
        "credits": 262,
        "batch": "V7.1 Architecture De-duplication 1 (Replaces right duplicate bakery)",
    },
    "models/mini_cocoa_stall.glb": {
        "source": "PICO SGS CLI image_to_3d (Tripo-V3.1, task 54268fec-9490-49c2-b09e-80db64862d2a) from art/v7_ref_mini_cocoa_stall.jpeg (Seedream5Pro task 64026885-815c-4c8e-b35d-07b392481858)",
        "author": "HankGuo (Original Concept + PICO SGS)",
        "license": "Original / PICO SGS Generated (Open-Source Safe)",
        "credits": 262,
        "batch": "V7.1 Architecture De-duplication 2 (Christmas market cocoa stall)",
    },
    "models/nordic_pine_signpost.glb": {
        "source": "PICO SGS CLI image_to_3d (Tripo-V3.1, task f4219656-4620-493f-8007-c00a646a65a0) from art/v7_ref_nordic_pine_signpost.jpeg (Seedream5Pro task 0bf56d7d-664d-487f-90bf-9c6ecc922cde)",
        "author": "HankGuo (Original Concept + PICO SGS)",
        "license": "Original / PICO SGS Generated (Open-Source Safe)",
        "credits": 262,
        "batch": "V7.1 Architecture De-duplication 3 (Replaces left duplicate tree)",
    },
    "models/mini_sleigh_gifts.glb": {
        "source": "PICO SGS CLI image_to_3d (Tripo-V3.1, task 198e9376-2b23-457c-9f27-0da4b93b2eb8) from art/v7_ref_mini_sleigh_gifts.jpeg (Seedream5Pro task 51935c5f-d001-4a1c-8db2-bc5669c50794)",
        "author": "HankGuo (Original Concept + PICO SGS)",
        "license": "Original / PICO SGS Generated (Open-Source Safe)",
        "credits": 262,
        "batch": "V7.1 Miniature Craftsmanship 1 (Handcrafted Christmas sleigh & gifts)",
    },
    "models/mini_winter_creatures.glb": {
        "source": "PICO SGS CLI image_to_3d (Tripo-V3.1, task 61568c7e-3f4c-46bf-84dc-141719733ea0) from art/v7_ref_mini_winter_creatures.jpeg (Seedream5Pro task e7e1ac0c-a8aa-4d06-852a-b924ff749a44)",
        "author": "HankGuo (Original Concept + PICO SGS)",
        "license": "Original / PICO SGS Generated (Open-Source Safe)",
        "credits": 262,
        "batch": "V7.1 Miniature Craftsmanship 2 (Reindeer, curled tabby cat & lantern)",
    },
    "models/mini_brass_music_box.glb": {
        "source": "PICO SGS CLI image_to_3d (Tripo-V3.1, task e462574f-abc9-43bc-b00a-c667a803d4dd) from art/v7_ref_mini_brass_music_box.jpeg (Seedream5Pro task 01588180-4cfe-449c-9add-3a6c54689fbc)",
        "author": "HankGuo (Original Concept + PICO SGS)",
        "license": "Original / PICO SGS Generated (Open-Source Safe)",
        "credits": 262,
        "batch": "V7.1 Miniature Craftsmanship 3 (Antique walnut & brass wind-up music box)",
    },
    "models/carved_wooden_plate.glb": {
        "source": "https://polyhaven.com/a/carved_wooden_plate (1k glTF packed to self-contained GLB, minY=0)",
        "author": "Poly Haven",
        "license": "CC0 1.0 Universal",
        "credits": 0,
        "batch": "V7.1 CC0 Antique Display Platter (Replaces procedural walnut coaster)",
    },
    "models/vintage_pocket_watch.glb": {
        "source": "https://polyhaven.com/a/vintage_pocket_watch (1k glTF packed to self-contained GLB, minY=0)",
        "author": "Poly Haven",
        "license": "CC0 1.0 Universal",
        "credits": 0,
        "batch": "V7.1 CC0 Antique Study Prop",
    },
    "models/vintage_oil_lamp.glb": {
        "source": "https://polyhaven.com/a/vintage_oil_lamp (1k glTF packed to self-contained GLB, minY=0)",
        "author": "Poly Haven",
        "license": "CC0 1.0 Universal",
        "credits": 0,
        "batch": "V7.1 CC0 Antique Lighting Prop",
    },
    "models/seadogs_compass.glb": {
        "source": "https://polyhaven.com/a/seadogs_compass (1k glTF baked world transforms & minY=0)",
        "author": "Poly Haven",
        "license": "CC0 1.0 Universal",
        "credits": 0,
        "batch": "V7.1 CC0 Antique Spread Compass",
    },
    "env/christmas_studio_1k.hdr": {
        "source": "https://polyhaven.com/a/christmas_photo_studio_05",
        "author": "Poly Haven",
        "license": "CC0 1.0 Universal",
        "credits": 0,
        "batch": "CC0 Warm IBL",
    },
    "env/blaubeuren_night_1k.hdr": {
        "source": "https://polyhaven.com/a/blaubeuren_night",
        "author": "Poly Haven",
        "license": "CC0 1.0 Universal",
        "credits": 0,
        "batch": "V7.1 CC0 Snowy Night IBL (AURORA_NIGHT mood)",
    },
    "textures/snow_02_diff_1k.jpg": {"source": "https://polyhaven.com/a/snow_02", "author": "Rob Tuytel / Poly Haven", "license": "CC0 1.0 Universal", "credits": 0, "batch": "CC0 PBR"},
    "textures/snow_02_nor_gl_1k.jpg": {"source": "https://polyhaven.com/a/snow_02", "author": "Rob Tuytel / Poly Haven", "license": "CC0 1.0 Universal", "credits": 0, "batch": "CC0 PBR"},
    "textures/snow_02_rough_1k.jpg": {"source": "https://polyhaven.com/a/snow_02", "author": "Rob Tuytel / Poly Haven", "license": "CC0 1.0 Universal", "credits": 0, "batch": "CC0 PBR"},
    "textures/cobble_pavement_diff_1k.jpg": {"source": "https://polyhaven.com/a/cobblestone_pavement", "author": "Poly Haven", "license": "CC0 1.0 Universal", "credits": 0, "batch": "V7 CC0 PBR"},
    "textures/cobble_pavement_nor_gl_1k.jpg": {"source": "https://polyhaven.com/a/cobblestone_pavement", "author": "Poly Haven", "license": "CC0 1.0 Universal", "credits": 0, "batch": "V7 CC0 PBR"},
    "textures/cobble_pavement_rough_1k.jpg": {"source": "https://polyhaven.com/a/cobblestone_pavement", "author": "Poly Haven", "license": "CC0 1.0 Universal", "credits": 0, "batch": "V7 CC0 PBR"},
    "textures/walnut_wood_diff_1k.jpg": {"source": "https://polyhaven.com/a/black_walnut_veneer_01", "author": "Poly Haven", "license": "CC0 1.0 Universal", "credits": 0, "batch": "V7 CC0 PBR"},
    "textures/walnut_wood_nor_gl_1k.jpg": {"source": "https://polyhaven.com/a/black_walnut_veneer_01", "author": "Poly Haven", "license": "CC0 1.0 Universal", "credits": 0, "batch": "V7 CC0 PBR"},
    "textures/walnut_wood_rough_1k.jpg": {"source": "https://polyhaven.com/a/black_walnut_veneer_01", "author": "Poly Haven", "license": "CC0 1.0 Universal", "credits": 0, "batch": "V7 CC0 PBR"},
    "textures/ice_003_diff_1k.jpg": {"source": "https://ambientcg.com/view?id=Ice003", "author": "Lennart Demes / ambientCG", "license": "CC0 1.0 Universal", "credits": 0, "batch": "V7.1 CC0 PBR"},
    "textures/ice_003_nor_gl_1k.jpg": {"source": "https://ambientcg.com/view?id=Ice003", "author": "Lennart Demes / ambientCG", "license": "CC0 1.0 Universal", "credits": 0, "batch": "V7.1 CC0 PBR"},
    "textures/ice_003_rough_1k.jpg": {"source": "https://ambientcg.com/view?id=Ice003", "author": "Lennart Demes / ambientCG", "license": "CC0 1.0 Universal", "credits": 0, "batch": "V7.1 CC0 PBR"},
    "textures/brass_aged_diff_1k.jpg": {"source": "https://ambientcg.com/view?id=Metal007", "author": "Lennart Demes / ambientCG", "license": "CC0 1.0 Universal", "credits": 0, "batch": "V7.1 CC0 PBR"},
    "textures/brass_aged_metal_1k.jpg": {"source": "https://ambientcg.com/view?id=Metal007", "author": "Lennart Demes / ambientCG", "license": "CC0 1.0 Universal", "credits": 0, "batch": "V7.1 CC0 PBR"},
    "textures/brass_aged_nor_gl_1k.jpg": {"source": "https://ambientcg.com/view?id=Metal007", "author": "Lennart Demes / ambientCG", "license": "CC0 1.0 Universal", "credits": 0, "batch": "V7.1 CC0 PBR"},
    "textures/brass_aged_rough_1k.jpg": {"source": "https://ambientcg.com/view?id=Metal007", "author": "Lennart Demes / ambientCG", "license": "CC0 1.0 Universal", "credits": 0, "batch": "V7.1 CC0 PBR"},
    "textures/frost_dome_360.jpg": {"source": "Original author-generated 360 frost texture", "author": "HankGuo", "license": "Original", "credits": 0, "batch": "V4-V7 Core"},
    "textures/snowflake_crystal.png": {"source": "Original author-generated snowflake sprite", "author": "HankGuo", "license": "Original", "credits": 0, "batch": "V4-V7 Core"},
    "textures/contact_shadow.png": {"source": "Original procedural radial AO contact shadow", "author": "HankGuo", "license": "Original", "credits": 0, "batch": "V7 Grounding"},
    "textures/globe_glass_frost.jpg": {"source": "Original procedural blown-glass frost & catchlight map", "author": "HankGuo", "license": "Original", "credits": 0, "batch": "V7 Optical"},
    "textures/snow_drift_soft.png": {"source": "Original soft-feathered alpha mask modulated with Poly Haven CC0 snow_02", "author": "HankGuo + Poly Haven CC0", "license": "CC0 / Original", "credits": 0, "batch": "V7 Grounding"},
    "audio/winter_loop.wav": {"source": "tools/make_audio.py procedural DSP", "author": "HankGuo", "license": "Original", "credits": 0, "batch": "Original DSP"},
    "audio/shake_chime.wav": {"source": "tools/make_audio.py procedural DSP", "author": "HankGuo", "license": "Original", "credits": 0, "batch": "Original DSP"},
    "audio/bloom_chord.wav": {"source": "tools/make_audio.py procedural DSP", "author": "HankGuo", "license": "Original", "credits": 0, "batch": "Original DSP"},
    "audio/secret_chime.wav": {"source": "tools/make_audio.py procedural DSP", "author": "HankGuo", "license": "Original", "credits": 0, "batch": "V7 Original DSP"},
    "audio/mood_shift.wav": {"source": "tools/make_audio.py procedural DSP", "author": "HankGuo", "license": "Original", "credits": 0, "batch": "V7 Original DSP"},
}

FORBIDDEN_GLTF_EXTS = {"KHR_mesh_quantization", "KHR_materials_transmission"}


def inspect_glb(path: Path) -> dict:
    with open(path, "rb") as f:
        magic, ver, _ = struct.unpack("<4sII", f.read(12))
        assert magic == b"glTF" and ver == 2, f"Invalid GLB header in {path}"
        jlen, _ = struct.unpack("<II", f.read(8))
        gltf = json.loads(f.read(jlen).decode("utf-8"))
    tris = 0
    minv, maxv = [1e9] * 3, [-1e9] * 3
    for m in gltf.get("meshes", []):
        for p in m.get("primitives", []):
            if "indices" in p:
                tris += gltf["accessors"][p["indices"]]["count"] // 3
            else:
                tris += gltf["accessors"][p["attributes"]["POSITION"]]["count"] // 3
            acc = gltf["accessors"][p["attributes"]["POSITION"]]
            if "min" in acc and "max" in acc:
                for i in range(3):
                    minv[i] = min(minv[i], acc["min"][i])
                    maxv[i] = max(maxv[i], acc["max"][i])
    exts = sorted(set(gltf.get("extensionsUsed", []) + gltf.get("extensionsRequired", [])))
    forbidden = [e for e in exts if e in FORBIDDEN_GLTF_EXTS]
    return {
        "triangles": tris,
        "materials": len(gltf.get("materials", [])),
        "embeddedImages": len(gltf.get("images", [])),
        "dimensions": [round(maxv[i] - minv[i], 4) for i in range(3)],
        "minY": round(minv[1], 4),
        "extensions": exts,
        "forbiddenExtensions": forbidden,
    }


def main() -> int:
    errors: list[str] = []
    entries = []
    total_tris = 0
    total_bytes = 0
    total_v7_credits = 0

    for path in sorted(ASSETS_DIR.rglob("*")):
        if not path.is_file() or path.name.startswith("."):
            continue
        rel = path.relative_to(ASSETS_DIR).as_posix()
        data = path.read_bytes()
        sha = hashlib.sha256(data).hexdigest()
        size = len(data)
        total_bytes += size
        prov = PROVENANCE.get(rel)
        if prov is None:
            errors.append(f"Missing provenance record for {rel}")
            prov = {"source": "UNKNOWN", "author": "UNKNOWN", "license": "UNKNOWN", "credits": 0, "batch": "UNKNOWN"}
        total_v7_credits += int(prov.get("credits", 0))

        entry = {
            "path": f"app/src/main/assets/{rel}",
            "bytes": size,
            "sha256": sha,
            **prov,
            "realDeviceVerified": False,
        }
        if path.suffix.lower() == ".glb":
            g = inspect_glb(path)
            entry["geometry"] = g
            total_tris += g["triangles"]
            if g["forbiddenExtensions"]:
                errors.append(f"{rel} uses forbidden extensions: {g['forbiddenExtensions']}")
            if g["embeddedImages"] == 0:
                errors.append(f"{rel} has 0 embedded textures (cheap untextured mesh!)")
            if abs(g["minY"]) > 0.01:
                errors.append(f"{rel} is not grounded at Y=0 (minY={g['minY']})")
        elif path.suffix.lower() in (".jpg", ".jpeg", ".png"):
            with Image.open(path) as im:
                entry["imageSize"] = [im.width, im.height]
                entry["imageMode"] = im.mode
                if max(im.width, im.height) > 2048:
                    errors.append(f"{rel} exceeds 2048 texture cap: {im.size}")
        elif path.suffix.lower() == ".wav":
            with wave.open(str(path), "rb") as wf:
                entry["audio"] = {
                    "channels": wf.getnchannels(),
                    "sampleRate": wf.getframerate(),
                    "durationSec": round(wf.getnframes() / wf.getframerate(), 2),
                }
        entries.append(entry)

    if total_tris > 350000:
        errors.append(f"Total unique model triangles {total_tris} exceeds 350k budget")

    manifest = {
        "version": "7.1.0",
        "assetCount": len(entries),
        "totalAssetBytes": total_bytes,
        "totalUniqueTriangles": total_tris,
        "sgsCreditsV7SeriesUsed": total_v7_credits,
        "sgsCreditsFreePoolRemaining": 0,
        "sgsCreditsIssuedPoolRemaining": 18664,
        "errors": errors,
        "assets": entries,
    }
    OUT_MANIFEST.parent.mkdir(parents=True, exist_ok=True)
    OUT_MANIFEST.write_text(json.dumps(manifest, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(
        f"Audited {len(entries)} assets | total={total_bytes/1024/1024:.2f}MB | "
        f"uniqueTris={total_tris} | v7SgsCredits={total_v7_credits} | errors={len(errors)}"
    )
    for err in errors:
        print(f"ERROR: {err}", file=sys.stderr)
    return 1 if errors else 0


if __name__ == "__main__":
    raise SystemExit(main())

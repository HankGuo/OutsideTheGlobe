# 第三方与生成式资产许可及溯源记录（V7.1.0）

本工程为公开开源项目，严格遵守「不得将不允许原始文件再分发的商业资产提交至 GitHub」红线。所有运行时资产（共 **45 份**，**31.30 MB**，**17 套独立 3D 模型**，唯一三角面总计 **297,811**，严格低于 PICO Spatial SDK Full Space 350,000 推荐上限）均为 **原创概念 + PICO SGS 官方生成**、**Poly Haven CC0 1.0 公共领域素材**、**ambientCG CC0 1.0 公共领域 PBR** 或 **100% 原创程序化纹理/DSP 空间音频**，完整 SHA-256 与几何/材质/扩展检查台账见 `docs/asset-manifest.json`（由 `tools/audit_assets.py` 自动校验，0 错误）。

## 1. 运行时 3D 模型（17 套独立资产，零复用、全部带 PBR 贴图、底面 Y=0 归零、无量化/传输扩展）

| 资产 | 文件路径 | 三角面 / 体积 | 来源与参数 | 许可证与合规 |
|---|---|---:|---|---|
| 胡桃木黄铜底座 | `app/src/main/assets/models/globe_pedestal.glb` | 12,200 / 959 KB | `art/nb_ref_pedestal.jpg` → PICO SGS `Tripo-V3.1` | 原创概念 + 官方 SGS，可开源 |
| 微缩圣诞雪村（球内 + 客厅溢出） | `app/src/main/assets/models/christmas_village.glb` | 14,950 / 1.40 MB | `art/nb_ref_village.jpg` → PICO SGS `Tripo-V3.1` | 原创概念 + 官方 SGS，可开源 |
| 暖灯北欧圣诞树（右侧落地） | `app/src/main/assets/models/christmas_tree.glb` | 14,934 / 1.54 MB | `art/nb_ref_tree.jpg` → PICO SGS `Tripo-V3.1` | 原创概念 + 官方 SGS，可开源 |
| 复古黄铜提灯（可抓握交互主角） | `app/src/main/assets/models/Lantern_01.glb` | 33,902 / 1.35 MB | Poly Haven `https://polyhaven.com/a/Lantern_01`（剥离不支持的 `KHR_materials_transmission`） | **CC0 1.0 Universal** |
| 雪覆石拱桥与黄铜路灯 | `app/src/main/assets/models/snow_bridge_lamp.glb` | 27,432 / 2.09 MB | 原创参考图 → PICO SGS `Tripo-V3.1` | 原创概念 + 官方 SGS，可开源 |
| 暖窗雪屋面包坊（左侧建筑） | `app/src/main/assets/models/overflow_bakery.glb` | 22,820 / 1.71 MB | `art/v7_ref_bakery.jpeg`（Seedream5Pro `446ae2fa`）→ SGS `Tripo-V3.1` | 原创概念 + 官方 SGS，可开源 |
| 球内反转微缩客厅（空间反转核心） | `app/src/main/assets/models/mini_living_room.glb` | 23,844 / 1.52 MB | `art/v7_ref_mini_living_room.jpeg`（Seedream5Pro `54c2b9a3`）→ SGS `Tripo-V3.1` | 原创概念 + 官方 SGS，可开源 |
| **V7.1** 欧式雪地钟楼教堂（右侧建筑，替代重复面包坊） | `app/src/main/assets/models/overflow_clocktower.glb` | 25,322 / 1.89 MB | `art/v7_ref_overflow_clocktower.jpeg`（Seedream5Pro `7f0188a4`）→ SGS `Tripo-V3.1` | 原创概念 + 官方 SGS，可开源 |
| **V7.1** 圣诞热可可姜饼集市摊 | `app/src/main/assets/models/mini_cocoa_stall.glb` | 20,452 / 1.50 MB | `art/v7_ref_mini_cocoa_stall.jpeg`（Seedream5Pro `64026885`）→ SGS `Tripo-V3.1` | 原创概念 + 官方 SGS，可开源 |
| **V7.1** 北欧双雪松木牌提灯（左侧落地，替代重复树） | `app/src/main/assets/models/nordic_pine_signpost.glb` | 20,996 / 2.10 MB | `art/v7_ref_nordic_pine_signpost.jpeg`（Seedream5Pro `0bf56d7d`）→ SGS `Tripo-V3.1` | 原创概念 + 官方 SGS，可开源 |
| **V7.1** 复古红木圣诞礼物雪橇 | `app/src/main/assets/models/mini_sleigh_gifts.glb` | 15,260 / 1.05 MB | `art/v7_ref_mini_sleigh_gifts.jpeg`（Seedream5Pro `51935c5f`）→ SGS `Tripo-V3.1` | 原创概念 + 官方 SGS，可开源 |
| **V7.1** 雪地微缩驯鹿与蜷睡橘猫 | `app/src/main/assets/models/mini_winter_creatures.glb` | 15,334 / 1.00 MB | `art/v7_ref_mini_winter_creatures.jpeg`（Seedream5Pro `e7e1ac0c`）→ SGS `Tripo-V3.1` | 原创概念 + 官方 SGS，可开源 |
| **V7.1** 胡桃木雕花黄铜八音盒 | `app/src/main/assets/models/mini_brass_music_box.glb` | 13,302 / 1.06 MB | `art/v7_ref_mini_brass_music_box.jpeg`（Seedream5Pro `01588180`）→ SGS `Tripo-V3.1` | 原创概念 + 官方 SGS，可开源 |
| **V7.1** 实木雕花托盘（替代程序圆柱底座垫） | `app/src/main/assets/models/carved_wooden_plate.glb` | 2,112 / 448 KB | Poly Haven `https://polyhaven.com/a/carved_wooden_plate` | **CC0 1.0 Universal** |
| **V7.1** 古董玻璃罩煤油灯（自发光灯芯） | `app/src/main/assets/models/vintage_oil_lamp.glb` | 7,208 / 801 KB | Poly Haven `https://polyhaven.com/a/vintage_oil_lamp` | **CC0 1.0 Universal** |
| **V7.1** 古董航海黄铜罗盘（联动冬雪蔓延方向） | `app/src/main/assets/models/seadogs_compass.glb` | 11,645 / 996 KB | Poly Haven `https://polyhaven.com/a/seadogs_compass`（烘焙世界变换与 Y=0 接地） | **CC0 1.0 Universal** |
| **V7.1** 古董黄铜怀表 | `app/src/main/assets/models/vintage_pocket_watch.glb` | 16,098 / 890 KB | Poly Haven `https://polyhaven.com/a/vintage_pocket_watch` | **CC0 1.0 Universal** |

## 2. 运行时贴图、双 HDRI 与原创空间音频（28 份）

- **暖冬 IBL 环境光**：`env/christmas_studio_1k.hdr` — Poly Haven `christmas_photo_studio_05`（**CC0 1.0**）。
- **V7.1 极光雪夜 IBL 环境光**：`env/blaubeuren_night_1k.hdr` — Poly Haven `blaubeuren_night`（**CC0 1.0**，`AURORA_NIGHT` 光色下动态切换）。
- **雪地 PBR**：`textures/snow_02_{diff,nor_gl,rough}_1k.jpg` — Poly Haven `snow_02`（Rob Tuytel，**CC0 1.0**）。
- **石板路 PBR**：`textures/cobble_pavement_{diff,nor_gl,rough}_1k.jpg` — Poly Haven `cobblestone_pavement`（**CC0 1.0**）。
- **胡桃木 PBR**：`textures/walnut_wood_{diff,nor_gl,rough}_1k.jpg` — Poly Haven `black_walnut_veneer_01`（**CC0 1.0**）。
- **V7.1 冰晶 PBR**：`textures/ice_003_{diff,nor_gl,rough}_1k.jpg` — ambientCG `Ice003`（Lennart Demes，**CC0 1.0**）。
- **V7.1 做旧黄铜 PBR**：`textures/brass_aged_{diff,metal,nor_gl,rough}_1k.jpg` — ambientCG `Metal007`（Lennart Demes，**CC0 1.0**）。
- **光学、阴影与雪粒贴图**：`frost_dome_360.jpg`、`snowflake_crystal.png`、`contact_shadow.png`、`globe_glass_frost.jpg`、`snow_drift_soft.png` — 100% 原创 / CC0。
- **原创空间音频（5 条）**：`audio/{winter_loop,shake_chime,bloom_chord,secret_chime,mood_shift}.wav` — 由 `tools/make_audio.py` 纯 Python/NumPy DSP 合成（44.1kHz 16-bit PCM，无第三方采样）。

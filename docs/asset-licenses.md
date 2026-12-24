# 第三方与生成式资产许可及溯源记录（V6.0）

对应赛事规则「参赛作品及视频须为参与者原创，不得抄袭、搬运，不得侵犯任何第三方的著作权…」。
本工程运行时资产包括自制几何道具、 **CC0 1.0 公共领域开源摄影测量/PBR 资产**、**PICO 官方 SGS（Tripo-V3.1）生成链路产出**、**Nano Banana 概念参考图与图标/主海报精绘** 以及 **程序化原创空间音频**，并经过完整的场景重构、去量化优化、暖光自发光贴图烘焙、空间交互与双尺度/反转叙事编排。

## 1. 运行时 3D 模型、贴图、环境光与音频（已打入 APK `app/src/main/assets/`）

| 资产 | 文件路径 | 来源与生成参数 | 许可与合规说明 |
|---|---|---|---|
| 微缩圣诞雪村（双尺度复用） | `app/src/main/assets/models/christmas_village.glb`（14,950 三角面） | 概念参考图 `art/nb_ref_village.jpg`（Nano Banana）→ **PICO SGS CLI** `image_to_3d`（模型 `Tripo-V3.1`，task `309e5666-cb6d-4ac8-b8be-0c30cf2c360f`，`--texture-quality high`，目标 50k 面） | 官方 SGS 生成产出；经 `tools/optimize_tripo_glb.py` 去量化（移除 `KHR_mesh_quantization`）、底部 Y=0 归零、补 sampler 并从漫反射提取暖黄窗光自发光贴图 |
| 暖灯北欧圣诞树与礼盒堆（双树布景） | `app/src/main/assets/models/christmas_tree.glb`（14,934 三角面） | 概念参考图 `art/nb_ref_tree.jpg`（Nano Banana）→ **PICO SGS CLI** `image_to_3d`（模型 `Tripo-V3.1`，task `85824de2-07bb-4397-b17c-bc78877ca1e5`，目标 45k 面） | 官方 SGS 生成产出；经 `tools/optimize_tripo_glb.py` 去量化、底部 Y=0 归零并烘焙暖色灯串自发光贴图 |
| 旧底座（仅历史保留，V6 未加载） | `app/src/main/assets/models/globe_pedestal.glb`（12,200 三角面） | 概念参考图 `art/nb_ref_pedestal.jpg`（Nano Banana）→ **PICO SGS CLI** `image_to_3d`（模型 `Tripo-V3.1`，task `0b4ac087-c386-484b-8a0a-50b6683343cd`，目标 30k 面） | 官方 SGS 生成产出；经 `tools/optimize_tripo_glb.py` 去量化与 PBR 校准 |
| 复古黄铜提灯（前景互动光源） | `app/src/main/assets/models/Lantern_01.glb`（1.42 MB） | Poly Haven `https://polyhaven.com/a/Lantern_01` | **CC0 1.0 Universal**；已剥离 SDK 不支持的 `KHR_materials_transmission`，修正 GLB buffer 声明长度与实际 BIN 数据对齐，并叠加热感烛芯发光核 |
| 真实雪地 PBR 贴图（漫反射/法线/粗糙度） | `app/src/main/assets/textures/snow_02_{diff,nor_gl,rough}_1k.jpg` | Poly Haven `https://polyhaven.com/a/snow_02`（Rob Tuytel） | **CC0 1.0 Universal**；驱动客厅溢出雪地圆台 PBR 材质 |
| 圣诞客厅环境光 HDRI（IBL） | `app/src/main/assets/env/christmas_studio_1k.hdr`（1.4 MB） | Poly Haven `https://polyhaven.com/a/christmas_photo_studio_05`（1k HDR） | **CC0 1.0 Universal**；通过 `ImageBasedLightComponent` 提供玻璃、黄铜、彩球真实环境反射 |
| 原创冬日八音盒环境音与交互音效（3 条） | `app/src/main/assets/audio/{winter_loop,shake_chime,bloom_chord}.wav` | `tools/make_audio.py` 纯 Python/NumPy DSP 合成（44.1 kHz 16-bit PCM，无第三方采样） | 100% 原创；分别绑定 `AmbientAudioComponent`（16s 无缝循环）与 `ObjectAudioComponent`（3D 空间交互铃铛/和弦） |
| 穹顶与雪花 | `app/src/main/assets/textures/frost_dome_360.jpg`、`snowflake_crystal.png` | 作者使用 Nano Banana 生成并提供 | 2048×1024 黑底霜纹以加法混合显示，256×256 透明雪花用于三层粒子 |

自 V4 起使用 [meshoptimizer](https://github.com/zeux/meshoptimizer) 在构建前精简三份 Tripo 模型的网格，V5 继续沿用这些优化资产，保留原贴图和材质。工具未打入 APK。

## 2. 图标与商店展示物料（`assets/` 与 `app/src/main/res/`）

| 物料 | 文件路径 | 来源 | 一致性与规范说明 |
|---|---|---|---|
| 应用主图标 + PICO OS 3D/SDF 分层图标 | `assets/icon-1024x1024.png`、`art/layers/icon_{bg,fg}.png`、`app/src/main/res/drawable/icon_3d_{layer,sdf}_{0,1}.png`、`mipmap-xxxhdpi/ic_spatial_launcher.png` | Nano Banana 生成 `art/nb_icon_master.jpg` → `tools/build_icon_layers.py` 对称解析分层 → 官方 `pico-cli project icon create` 本地生成 3D/SDF 资源 | 彻底替换模板默认紫方块图标，无文字/LOGO/水印，已通过 `aapt2 dump resources` 校验 |
| V4 历史主海报和四幕截图 | `assets/v4/*.png` | PICO Emulator 6.3.1 实际运行场景 | 仅作历史留档，与 V6 隔离 |
| V4 历史商店视频和封面 | `assets/v4/vibe-30s.mp4`、`vibe-cover.jpg` | 用 [scrcpy](https://github.com/Genymobile/scrcpy) 同步录制模拟器画面与播放声音，使用 FFmpeg 取景和编码 | 连续 30 秒，封面取自正片。仅作历史留档，与 V6 隔离 |
| V6 候选实玩视频、截图与字幕 | `assets/v6/`、`build/e2e/gameplay-recordings/` | `tools/record_gameplay.py` 录制 PICO Test Server framebuffer 和音轨；`tools/make_submission_media.py` 制作实录节选与独立说明栏 | 原始实玩与合成输入时间线一并保存；字幕明确标注模拟器，不将其称为真机或纯手动实录。候选素材通过验收后才能替换 V4 |
| 中文字幕字体 | 本机 `/System/Library/Fonts/Hiragino Sans GB.ttc` | macOS 系统字体，仅在生成字幕与展示图时读取 | 字体文件不复制、不打包进 APK；工程没有新增字体依赖 |

## 3. 已移除的旧版/死资产
- 已删除 SDK 模板自带未引用死资产 `app/src/main/assets/box.usdz`。
- 已删除旧版低模 `app/src/main/assets/models/cottage.glb`（由全新 `christmas_village.glb` 替代）。
- 原始未压缩 SGS 下载包与前期废弃草图已列入 `.gitignore`，不进入公开仓库与云打包流程。


## V6 原创道具

通过仓库内的 [winter_props.py](../tools/winter_props.py) 构建。旋转体、榫接构件、金属嵌条及着色参数均保存在脚本中。无需购买模型、调用 SGS 或下载纹理。以下为 `app/src/main/assets/models` 下的产物。沿用的音频未重制。

| GLB | 三角面 | SHA-256 |
|---|---:|---|
| AtelierBase.glb | 5440 | `3994cc059403775654b78c9b1e16a185c94366b706d004d0721199d6d3fe4215` |
| SolsticeBell.glb | 2004 | `b170401cde618521512d1e398c141b213b2034b86cd765e356db4b04ae650098` |
| FrostPane.glb | 168 | `0ee510fb383b2c5aa2e5066763a63ceedff448825599542f7dc78c203d39f6df` |
| LitPane.glb | 168 | `7910f9260a1d7cc785d7cd35ed7b470415dd809029557a8ec8807df1ee7f9083` |
| Ember.glb | 352 | `3765652fd4e329ecb0a72746c16f928b3f630ff8650187080541ca6ffb5ebfbe` |
| Stove.glb | 372 | `970c18d93cb3d8b7f271aabfbfe73659cc82d2b67b156489e89e82f6f485cb9e` |
| WinterBox.glb | 1152 | `91b18bffd6a929c3a735d35583df1571d77dcbe3d72acf501d71dccfc2b82689` |
| Winder.glb | 372 | `3a2f2dd4867a35fa71989fd3d26f036689247959f4529a72ef3b26fba80a11c1` |
| MarquetryTable.glb | 3648 | `d065d6d59a7dca0ddbda7cf9be22b255257501a0827cd3b58bde296819b196b3` |
| Gatehouse.glb | 432 | `5dae053983bccef27f115c7746b88127dae7fe87464cda31e9d547180ea5f772` |

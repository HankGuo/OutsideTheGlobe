# 第三方与生成式资产许可及溯源记录（V4.0）

对应赛事规则「参赛作品及视频须为参与者原创，不得抄袭、搬运，不得侵犯任何第三方的著作权…」。
本工程所有运行时资产均来自 **CC0 1.0 公共领域开源摄影测量/PBR 资产**、**PICO 官方 SGS（Tripo-V3.1）生成链路产出**、**Nano Banana 概念参考图与图标/主海报精绘** 以及 **程序化原创空间音频**，并经过完整的场景重构、去量化优化、暖光自发光贴图烘焙、空间交互与双尺度/反转叙事编排。

## 1. 运行时 3D 模型、贴图、环境光与音频（已打入 APK `app/src/main/assets/`）

| 资产 | 文件路径 | 来源与生成参数 | 许可与合规说明 |
|---|---|---|---|
| 微缩圣诞雪村（双尺度复用） | `app/src/main/assets/models/christmas_village.glb`（14,950 三角面） | 概念参考图 `art/nb_ref_village.jpg`（Nano Banana）→ **PICO SGS CLI** `image_to_3d`（模型 `Tripo-V3.1`，task `309e5666-cb6d-4ac8-b8be-0c30cf2c360f`，`--texture-quality high`，目标 50k 面） | 官方 SGS 生成产出；经 `tools/optimize_tripo_glb.py` 去量化（移除 `KHR_mesh_quantization`）、底部 Y=0 归零、补 sampler 并从漫反射提取暖黄窗光自发光贴图 |
| 暖灯北欧圣诞树与礼盒堆（双树布景） | `app/src/main/assets/models/christmas_tree.glb`（14,934 三角面） | 概念参考图 `art/nb_ref_tree.jpg`（Nano Banana）→ **PICO SGS CLI** `image_to_3d`（模型 `Tripo-V3.1`，task `85824de2-07bb-4397-b17c-bc78877ca1e5`，目标 45k 面） | 官方 SGS 生成产出；经 `tools/optimize_tripo_glb.py` 去量化、底部 Y=0 归零并烘焙暖色灯串自发光贴图 |
| 雕花胡桃木+黄铜铭牌雪球底座 | `app/src/main/assets/models/globe_pedestal.glb`（12,200 三角面） | 概念参考图 `art/nb_ref_pedestal.jpg`（Nano Banana）→ **PICO SGS CLI** `image_to_3d`（模型 `Tripo-V3.1`，task `0b4ac087-c386-484b-8a0a-50b6683343cd`，目标 30k 面） | 官方 SGS 生成产出；经 `tools/optimize_tripo_glb.py` 去量化与 PBR 校准 |
| 复古黄铜提灯（前景互动光源） | `app/src/main/assets/models/Lantern_01.glb`（1.42 MB） | Poly Haven `https://polyhaven.com/a/Lantern_01` | **CC0 1.0 Universal**；已剥离 SDK 不支持的 `KHR_materials_transmission` 并叠加热感烛芯发光核 |
| 真实雪地 PBR 贴图（漫反射/法线/粗糙度） | `app/src/main/assets/textures/snow_02_{diff,nor_gl,rough}_1k.jpg` | Poly Haven `https://polyhaven.com/a/snow_02`（Rob Tuytel） | **CC0 1.0 Universal**；驱动客厅溢出雪地圆台 PBR 材质 |
| 圣诞客厅环境光 HDRI（IBL） | `app/src/main/assets/env/christmas_studio_1k.hdr`（1.4 MB） | Poly Haven `https://polyhaven.com/a/christmas_photo_studio_05`（1k HDR） | **CC0 1.0 Universal**；通过 `ImageBasedLightComponent` 提供玻璃、黄铜、彩球真实环境反射 |
| 原创冬日八音盒环境音与交互音效（3 条） | `app/src/main/assets/audio/{winter_loop,shake_chime,bloom_chord}.wav` | `tools/make_audio.py` 纯 Python/NumPy DSP 合成（44.1 kHz 16-bit PCM，无第三方采样） | 100% 原创；分别绑定 `AmbientAudioComponent`（16s 无缝循环）与 `ObjectAudioComponent`（3D 空间交互铃铛/和弦） |
| 穹顶与雪花 | `app/src/main/assets/textures/frost_dome_360.jpg`、`snowflake_crystal.png` | 作者使用 Nano Banana 生成并提供 | 2048×1024 黑底霜纹以加法混合显示，256×256 透明雪花用于三层粒子 |

V4 使用 [meshoptimizer](https://github.com/zeux/meshoptimizer) 在构建前精简三份 Tripo 模型的网格，保留原贴图和材质。工具未打入 APK。

## 2. 图标与商店展示物料（`assets/` 与 `app/src/main/res/`）

| 物料 | 文件路径 | 来源 | 一致性与规范说明 |
|---|---|---|---|
| 应用主图标 + PICO OS 3D/SDF 分层图标 | `assets/icon-1024x1024.png`、`art/layers/icon_{bg,fg}.png`、`app/src/main/res/drawable/icon_3d_{layer,sdf}_{0,1}.png`、`mipmap-xxxhdpi/ic_spatial_launcher.png` | Nano Banana 生成 `art/nb_icon_master.jpg` → `tools/build_icon_layers.py` 对称解析分层 → 官方 `pico-cli project icon create` 本地生成 3D/SDF 资源 | 彻底替换模板默认紫方块图标，无文字/LOGO/水印，已通过 `aapt2 dump resources` 校验 |
| V4 主海报和四幕截图 | `assets/v4/*.png` | PICO Emulator 6.3.1 实际运行场景 | 无概念图替换 |
| V4 商店视频和封面 | `assets/v4/vibe-30s.mp4`、`vibe-cover.jpg` | 用 [scrcpy](https://github.com/Genymobile/scrcpy) 同步录制模拟器画面与播放声音，使用 FFmpeg 取景和编码 | 连续 30 秒，封面取自正片。商店物料不随源码分发 |

## 3. 已移除的旧版/死资产
- 已删除 SDK 模板自带未引用死资产 `app/src/main/assets/box.usdz`。
- 已删除旧版低模 `app/src/main/assets/models/cottage.glb`（由全新 `christmas_village.glb` 替代）。
- 原始未压缩 SGS 下载包与前期废弃草图已列入 `.gitignore`，不进入公开仓库与云打包流程。

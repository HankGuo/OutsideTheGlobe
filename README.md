# 一颗装不下客厅的雪球 / Outside the Globe

**PICO × TRAE「圣诞空间奇境」Vibe Coding 空间作品征集赛**参赛作品（个人参赛 · V3.0.0）。

> **一句话**：摇醒桌上的雪球，里面的冬日小镇长满你的客厅；再一回头，你的整个客厅早已被装进一枚巨型雪球。

---

## 创作花絮（真实 Vibe Coding 口径）

本作早期骨架由 **WorkBuddy + HY4-Flash** 搭建，初版提交后因默认 3D/SDF 应用图标被退回且实机画面偏 Demo；本次 **V3.0.0** 由 **Antigravity + Gemini 4 Neon + Nano Banana** 全面接管重塑——从 3D 主角资产、真实光照材质、空间音频到 3D 巨型雪球反转穹顶逐一打磨并在 PICO Emulator 6.3.1 上多轮实拍验收。

顺带如实交代一下：全程没用 TRAE——作为一路从 MarsCode、红标 TRAE 追到绿标 TRAE 的首批订阅老会员，感情上稍微被折腾过几回，这次干脆换个搭子找点新鲜 Vibe（纯属老粉善意调侃，和本次作品诚意无关 😄）。

---

## V3.0.0 四幕混合现实体验

1. **01 落球 / 02 待摇醒**：以 Full Space `DefaultStage`（Mixed，VST 真实客厅可见）启动，接入 `SPATIAL_DATA` 权限与 `PlaneTrackingManager` 平面检测，将雕花胡桃木黄铜底座与透明光学玻璃雪球稳稳落在桌面，球内微缩阿尔卑斯木屋亮起暖灯、雪花轻落。
2. **02 摇醒**：点击 3D 雪球或右侧暗夜暖金毛玻璃控制卡，触发晃动脉冲、原创雪橇铃铛空间音效（`ObjectAudioComponent`）与球内雪涡翻涌。
3. **03 溢出**：真实尺度的暖灯阿尔卑斯雪村、双棵北欧圣诞树与礼盒堆、Poly Haven CC0 复古黄铜烛光提灯及 CC0 雪地 PBR 圆台铺满真实客厅，360° 飘雪笼罩空间。溢出后支持**点击圣诞树切换三套灯效（暖金圣诞 / 极光冰晶 / 炉火童话）**、**点击提灯触发暖光脉冲**、随时点击**「再摇雪」**触发雪花爆发。
4. **04 反转**：2.70m 巨型冰晶玻璃穹顶与四道香槟金经纬环缓缓笼罩整个真实客厅，将用户的房间装进雪球之中，支持点击**「换铭牌」**在 4 套节日纪念铭牌间即时切换，方便 15 秒短视频与二创打卡。

默认开启「自动演示」便于评审与展台体验；用户任意一次 3D 手势或按钮交互后会无缝切换为自由探索模式，绝不锁死按钮。

---

## 技术栈与资产架构

- **SDK 与引擎**：PICO Spatial SDK 6.3.4 / Kotlin SpatialUI + ECS（Gradle 8.13 / JDK 17）。
- **核心能力**：`DefaultStage`（Mixed VST）、`com.picovr.permission.SPATIAL_DATA` 动态权限 + `PlaneTrackingManager`、`detectSpatialTapGesture` + `CollisionComponent` + `InteractableComponent` + `HoverEffectComponent`、`ImageBasedLightComponent`（CC0 圣诞客厅 HDRI）、物理单位三灯系统（Lux / Lumens）、三层 GPU 雪粒子、`AmbientAudioComponent` + `ObjectAudioComponent`。
- **真实 3D 与音频资产**（全部按 `androidResources.noCompress` 存储，详细溯源见 `docs/asset-licenses.md`）：
  - `app/src/main/assets/models/christmas_village.glb`（2.79 MB）：Nano Banana 概念图 → PICO SGS `Tripo-V3.1`，去量化并烘焙暖黄窗光自发光贴图；
  - `app/src/main/assets/models/christmas_tree.glb`（2.81 MB）：Nano Banana 概念图 → PICO SGS `Tripo-V3.1`，去量化并烘焙圣诞灯串自发光贴图；
  - `app/src/main/assets/models/globe_pedestal.glb`（1.59 MB）：Nano Banana 概念图 → PICO SGS `Tripo-V3.1`，胡桃木与古铜铭牌 PBR 校准；
  - `app/src/main/assets/models/Lantern_01.glb`（1.42 MB）：Poly Haven CC0 摄影测量黄铜提灯 + 烛芯暖光核；
  - `app/src/main/assets/textures/snow_02_{diff,nor_gl,rough}_1k.jpg`：Poly Haven CC0 雪地 PBR 材质；
  - `app/src/main/assets/env/christmas_studio_1k.hdr`：Poly Haven CC0 圣诞客厅 IBL 环境光；
  - `app/src/main/assets/audio/{winter_loop,shake_chime,bloom_chord}.wav`：纯 DSP 合成原创 16s 冬日八音盒圆舞曲 + 摇雪铃铛 + 绽放和弦。
- **官方 3D/SDF 应用图标**：Nano Banana 精绘 → `tools/build_icon_layers.py` 对称解析分层 → 官方 `pico-cli project icon create` 本地生成全套 `icon_3d_layer_{0,1}.png`、`icon_3d_sdf_{0,1}.png`、`drawables_3d.xml` 与 `ic_spatial_launcher.png`，彻底替换模板默认紫方块图标。

---

## 目录结构

| 路径 | 说明 |
| --- | --- |
| `app/src/main/java/.../Main.kt` | `DefaultStage` 入口 |
| `app/src/main/java/.../content/GlobeExperience.kt` | 四幕 MR 场景、3D 反转穹顶、IBL/物理光照、手势分发与毛玻璃 SpatialUI |
| `app/src/main/java/.../content/ExperienceState.kt` | 四幕状态机、三套光效主题、4 套纪念铭牌与插值逻辑 |
| `app/src/main/java/.../content/SpatialAudioController.kt` | 空间环境音与交互音效生命周期管理 |
| `tools/optimize_tripo_glb.py` | SGS `Tripo-V3.1` GLB 去量化、Y=0 归零、纹理压缩与暖窗自发光烘焙 |
| `tools/build_icon_layers.py` | 从 Nano Banana 主图提取对称无噪背景/前景层供 `pico-cli project icon create` 使用 |
| `tools/make_audio.py` | 程序化生成 3 条原创圣诞空间音频 WAV |
| `tools/package_v3_media.py` | 打包 2560×1440 主海报、3 张实机截图、15s 1080p 详情视频与 9:16 社媒主片 |
| `assets/` | 商店上传物料（1 图标 + 1 主海报 + 3 张模拟器实拍截图 + 2 支实拍 15s 视频） |
| `docs/asset-licenses.md` | 全量第三方与生成式资产许可与溯源记录 |
| `docs/rule-compliance.md` | 参赛规则逐条核查与验收状态 |
| `docs/submit-copy.md` | 表单与社媒发布文案汇总 |

---

## 构建与模拟器验证

```bash
./gradlew assembleDebug assembleRelease --console=plain --no-daemon
```

- 云打包同款 `./gradlew assembleRelease` 产出唯一 unsigned release APK（约 41 MB），无 `mavenLocal()`，不调用 Node，仓库不含 `local.properties` 或密钥。
- 在 PICO Emulator 6.3.1（`livingroom_night` VST）实测验证：4 个 GLB、CC0 雪地 PBR、圣诞 HDRI、3 条音频零报错加载；3D 手势点击雪球实证触发状态切换；四幕画面与 3D 反转穹顶均通过 `capture screenshot --spatial` 逐帧目视验收。

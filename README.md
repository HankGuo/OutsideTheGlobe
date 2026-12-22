# 一颗装不下客厅的雪球 · Outside the Globe

**摇一摇桌上的雪球，抬头看看，谁在玻璃球里？**

这是我为 PICO × TRAE「圣诞空间奇境」征集赛做的混合现实小品。灵感来自《题西林壁》里的“只缘身在此山中”。开场时你隔着玻璃看一座小村庄。等到屋顶上方出现冰霜和金环，玻璃已经在你身后了。

## V4.0.0 的四幕体验

1. **落球**　雪球落在桌上。透过玻璃能看到木屋、暖窗和细雪。
2. **摇醒**　点一下雪球，听见铃铛，雪涡在玻璃里转起来。
3. **溢出**　雪球移向左前方，雪村从雪地中心向两侧铺开。点树切换暖金、极光、炉火三种光色，点提灯触发暖光与飘雪。
4. **反转**　抬头看霜花沿穹顶展开。两道细金环围住客厅。点「换铭牌」从四句冬日寄语里选一句。

默认自动演示。轻触雪球或面板主按钮可手动推进，点「演示」切换自动模式。应用使用空间数据权限寻找桌面，未找到合适的平面时采用默认位置。

## 为什么重做展开动作

上一版的两层缓动把主要变化压在约 0.6 秒内。V4 让落球、摇动和换幕共用帧时钟，把雪村的缩放中心移到雪地中央。按 60 Hz 的理想时间步算，从 10% 展开到 90% 约用 1.58 秒。暖窗先亮，再让雪地展开，最后才出现霜纹。这个时长描述的是动画曲线。模拟器实测仍有偶发停顿，真机表现待复核。

## 技术栈与资产架构

- **SDK 与引擎**：PICO Spatial SDK 6.3.4 / Kotlin SpatialUI + ECS（Gradle 8.13 / JDK 17）。
- **核心能力**：`DefaultStage`（Mixed VST）、`com.picovr.permission.SPATIAL_DATA` 动态权限 + `PlaneTrackingManager`、`detectSpatialTapGesture` + `CollisionComponent` + `InteractableComponent` + `HoverEffectComponent`、`ImageBasedLightComponent`（CC0 圣诞客厅 HDRI）、物理单位三灯系统（Lux / Lumens）、三层 GPU 雪粒子、`AmbientAudioComponent` + `ObjectAudioComponent`。
- **真实 3D 与音频资产**（GLB、WAV、HDR 按 `androidResources.noCompress` 存储，详细溯源见 `docs/asset-licenses.md`）：
  - `app/src/main/assets/models/christmas_village.glb`（14,950 三角面）：PICO SGS `Tripo-V3.1` 定制生成，去量化并烘焙暖黄窗光自发光贴图；
  - `app/src/main/assets/models/christmas_tree.glb`（14,934 三角面）：PICO SGS `Tripo-V3.1` 定制生成，去量化并烘焙圣诞灯串自发光贴图；
  - `app/src/main/assets/models/globe_pedestal.glb`（12,200 三角面）：PICO SGS `Tripo-V3.1` 定制生成，胡桃木与古铜铭牌 PBR 校准；
  - `app/src/main/assets/models/Lantern_01.glb`（1.42 MB）：Poly Haven CC0 摄影测量黄铜提灯 + 烛芯暖光核；
  - `app/src/main/assets/textures/snow_02_{diff,nor_gl,rough}_1k.jpg`：Poly Haven CC0 雪地 PBR 材质；
  - `app/src/main/assets/textures/frost_dome_360.jpg` 和 `snowflake_crystal.png` 用于穹顶与冰晶粒子。
  - `app/src/main/assets/env/christmas_studio_1k.hdr`：Poly Haven CC0 圣诞客厅 IBL 环境光；
  - `app/src/main/assets/audio/{winter_loop,shake_chime,bloom_chord}.wav`：纯 DSP 合成原创 16s 冬日八音盒圆舞曲 + 摇雪铃铛 + 绽放和弦。
- **官方 3D/SDF 应用图标**：定制圣诞雪球主图 → `tools/build_icon_layers.py` 对称解析分层 → 官方 `pico-cli project icon create` 本地生成全套 `icon_3d_layer_{0,1}.png`、`icon_3d_sdf_{0,1}.png`、`drawables_3d.xml` 与 `ic_spatial_launcher.png`，彻底替换模板默认紫方块图标。

---

## 目录结构

| 路径 | 说明 |
| --- | --- |
| `app/src/main/java/.../Main.kt` | `DefaultStage` 入口 |
| `app/src/main/java/.../content/GlobeExperience.kt` | 四幕 MR 场景、3D 反转穹顶、IBL/物理光照、手势分发与毛玻璃 SpatialUI |
| `app/src/main/java/.../content/ExperienceState.kt` | 四幕状态机、三套光效主题、4 套纪念铭牌与插值逻辑 |
| `app/src/main/java/.../content/SpatialAudioController.kt` | 空间环境音与交互音效生命周期管理 |
| `tools/optimize_tripo_glb.py` | SGS `Tripo-V3.1` GLB 去量化、Y=0 归零、纹理压缩与暖窗自发光烘焙 |
| `tools/build_icon_layers.py` | 从定制主图提取对称无噪背景/前景层供 `pico-cli project icon create` 使用 |
| `tools/make_audio.py` | 程序化生成 3 条原创圣诞空间音频 WAV |
| `tools/package_v3_media.py` | 上个版本的商店物料打包脚本 |
| `assets/` | 本地商店上传目录，不参与构建。V4 使用模拟器实录和四幕截图 |
| `docs/asset-licenses.md` | 全量第三方与生成式资产许可与溯源记录 |
| `docs/rule-compliance.md` | 参赛规则逐条核查与验收状态 |
| `docs/submit-copy.md` | 表单与社媒发布文案汇总 |

---

## 构建与模拟器验证

使用 JDK 17 和 Android SDK，在仓库根目录执行以下命令。

```bash
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

构建生成 Debug 和未签名 Release APK。包名为 `com.hankguo.outsidetheglobe`，versionCode 为 3。测试覆盖多档刷新率、手动推进、落球连续性、中途反向过渡和恢复前台。模拟器验证了四幕、三条音轨与交互。Vibe Lab 发布素材独立于源码，克隆后构建无需商店截图或录屏。

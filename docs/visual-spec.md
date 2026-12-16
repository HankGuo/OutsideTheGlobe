# 视觉规格 v2：从「圣诞贺卡」到「空间计算作品」

> **存档声明（2026-12-16）**：本文件记录 v1→v2 视觉重构时的调研结论与当时方案，属历史存档。当前工程已推进到 V2.0 可交互产品（`content/GlobeExperience.kt` + `DefaultStage` + 平面检测 + 手势 + 双尺度布局 + SGS 生成资产），四阶段分镜、参数表、`createCone` 光锥、numpy 离线体积渲染等描述**均已不再代表当前实现**。当前口径一律以 `README.md`、`docs/rule-compliance.md`、`docs/submit-copy.md` 与源码为准。

> 触发：HANK 判定 v1「几个几何图形、幼儿园玩具、像上一个时代的产物，放到 PICO MR 场景下 low 爆了」，要求引入 Bladex3D / MCP / 设计 skill / 设计元素并全网调研。
> 结论：**不再做平面剪影与 box 拼贴，改用 PICO Spatial SDK 6.3.4 原生材质 / 光照 / 粒子 / 透明排序 + 3DGS 资产接口**。所有 API 均已用本机 `core-6.3.4.aar` / `foundation-6.3.4.aar` 反编译核验，不是想象出来的。

## 1. 调研结论（三条，直接决定技术选型）

1. **没有「Bladex3D MCP」这个产品。** 最接近的是 BladeX Digital Twin System（Three.js、91 个预设 3D 模型、零代码 3D 编辑器、数据绑定、WebSocket/MQTT、双向 2D/3D 联动）、BladeX 大模型平台（MCP 调用 / 知识库 / 智能体编排）和 `bladex.cn/skills`（`/blade-storm` 等 Claude Code Skills）。它们是 Web 数字孪生 + Agent 编排生态，**不产 PICO Spatial SDK 的 `.bundle` / `.spz` 资产**，硬接只会多一层不落地的中间件。本工程不引入 BladeX 运行时，只借用它的两条设计语言：**多层材质层级 + 数据驱动的空间事件动画**（由 `OpacityControllerComponent` / 粒子参数随时间曲线驱动实现）。
2. **2026 年高级 MR 视觉收敛为三件事**：云晶 / 液态玻璃材质层级（Cloud Crystal / Liquid Glass）+ 带物理响应的空间光照与体积效果（体积光 / 粒子 / Portal）+ 高斯泼溅（3DGS）作为照片级资产。
3. **PICO 官方通道比外部 MCP 更近**：`pico-cli editor`（Spatial Editor + MCP gateway）、`pico-cli workflow spatial-3d-generation`、`pico-sgs-cli-cn text_to_3d / image_generate / image_to_3d`、`spatial-editor-workflow`、`spatial-design-to-app`、`spatial-sdk-scene-builder`，以及 SDK 原生 `GaussianSplattingComponent`。**这些才是这台机器上真正能把「low」改掉的东西。**

## 2. 视觉规格（新）

| 层 | 旧版（弃用） | 新版规格 | SDK 落地 API |
|---|---|---|---|
| 外壳 | `createBox` 线框冒充玻璃 | 液态玻璃球壳：低粗糙度 PBR、透明混合、双面不裁剪、不写深度、菲涅尔感靠金属度+发光近似 | `MeshResource.createSphere` + `PhysicallyBasedMaterial(BlendingMode.TRANSPARENT)` + `MaterialCullingMode.NONE` + `setDepthWrite(false)` + `DrawOrderGroupComponent` |
| 结构 | 6 棵 box 雪松 + 2 间 box 小屋 | 陀螺仪式赤道环 / 倾斜光环：金属 PBR 环 + ADD 混合发光环，随时间反向旋转 | `MeshResource.createTorus` + `setEulerAngles` + `UnlitMaterial(BlendingMode.ADD)` |
| 光 | 只有 `UnlitMaterial`，**零光照响应** | 3 盏动态光：球心暖点光（呼吸）、冷色聚光锥（体积感/投影）、冷月光平行光；溢出阶段光强与衰减半径上升 | `PointLightComponent` / `SpotLightComponent` / `DirectionalLightComponent` |
| 体积光 | 无 | 半透明 ADD 圆锥近似体积光锥，随 bloom 拉长 | `MeshResource.createCone` + `BlendingMode.ADD` + `setOpacity` |
| 雪 | 90 个 `createBox` 手动改坐标 | GPU 粒子系统：球形体积发射、涡旋、生命周期、加色混合；摇醒阶段涡旋强度与出生率飙升 | `ParticleComponent` + `ParticleEmitterShape(SPHERE, …, VOLUME, …)` |
| 层级淡入淡出 | 整体坐标乘 `spread`（幼稚） | 层级透明度 + 尺度 + 光强 + 粒子参数的独立曲线 | `OpacityControllerComponent` + `setScaleVector` + 光强/粒子属性 |
| 照片级资产 | 无 | 预留 3DGS：授权后用 SGS 生成 / 或放入 `.spz`，`Entity.load(afd, ModelFormat.SPZ)` 或 `GaussianSplattingResource` 加载 | `GaussianSplattingComponent` / `GaussianSplattingResource.loadFromMemory` |
| 底座 | box 铭牌 | 车削金属底座 + 环状刻度，不再出现方形铭牌 | `MeshResource.createCylinder` + PBR `metallic=0.9` |

**配色**：冷青玻璃 `#8FD8DE`、深空墨 `#07131A`、暖琥珀点光 `#FFB866`、极光青 `#5EE7D0`。禁纸感奶白底、禁墨绿小树、禁黑线描边、禁 emoji / 渐变 UI 卡片。

## 3. 15 秒分镜（四阶段，参数化）

| 阶段 | 时间 | 视觉事件 | 驱动参数 |
|---|---|---|---|
| 01 落下 | 0–2.4s | 深色空间里一枚云晶球落在金属底座，赤道环缓缓转动，环境几乎无光 | `root.opacity` 0→1、暖点光 0→4 |
| 02 摇醒 | 2.4–4.5s | 涡旋开启，粒子出生率飙升，球壳出现折射高光与色散环 | `vortexStrength` 0→1、`birthRate` ×6、`metallic` / 环旋转加速 |
| 03 溢出 | 4.5–11.1s | 球壳膨胀到房间尺度，体积光锥拉长，暖光铺满真实空间，粒子从球内扩散到观者周围 | `shell.scaleVector` 1→5.2、`spot.intensity` ↑、`cone.opacity` ↑、`point.attenuationRadius` ↑ |
| 04 尺度反转 | 11.1–15s | 光环收束，镜头拉远感由外环收缩 + 整体 opacity 衰减表达，露出「房间才是球内微缩」 | `shell.scaleVector` 5.2→0.9、`root.opacity` 1→0.15、粒子出生率归零 |

## 4. 落地路线（按依赖排序）

**A. 不依赖登录，本轮已完成**
1. `HomeVolume.kt` 重写为 PBR / 动态光 / GPU 粒子 / 透明排序场景，`./gradlew assembleRelease` 验证。
2. `prototype/index.html` 重写为 WebGL GLSL 体积渲染原型（raymarch 玻璃球 + 菲涅尔 + 色散 + 体积光 + 粒子点云 + bloom），零依赖离线可跑，可导出 PNG 帧。
3. `tools/make_assets.py` 重写为 numpy 离线体积渲染，产出 2560×1440 海报 + 3 张截图。
4. `docs/visual-spec.md`（本文件）与 `README.md` 更新。

**B. 依赖 PICO 登录授权（需 HANK 配合）**
1. 完成浏览器授权 → `pico-auth-cli-cn login --resume-pending` → `pico-cli auth status` = Signed in。
2. `pico-sgs-cli-cn image_generate`（seedream-5-pro）生成环境贴图 / 概念图；`text_to_3d`（rodin / tripo）生成带贴图 GLB；`estimate_credits` 先查积分再提交。
3. 生成资产放入 `app/src/main/assets/`，在 `HomeVolume.kt` 用 `Entity.loadSuspend("asset://...")` 或 `Entity.load(afd, ModelFormat.SPZ)` 接入；同步启用本地 IBL（`ImageBasedLightComponent` + `ImageBasedLightReceiverComponent`）。
4. `pico-cli editor install -y` → `pico-cli editor pack` 产出 `.bundle` + `.scenes.json`，走 `spatial-editor-workflow` 做场景精修（GUI mode；headless 与粒子编排冲突）。

**C. 依赖模拟器 / 真机（已部分完成）**
1. 已完成：安装 PICO Emulator 6.3.1、创建 AVD、本机 M1 启动成功（CLI `emulator start` 有文件锁问题，直接跑底层 emulator 二进制绕过）、debug APK 安装与启动、`capture screenshot --spatial` 抓到真实 MR 画面（卧室 VST 背景 + 云晶球 + 光环 + 雪点），见 `assets/device-proof-1920x1080.png`。
2. 运行时修复：初始 `OpacityControllerComponent(0f)` 导致全透明不可见 → 改 1；ADD `createCone` 光锥在 VST 下变成黄色实体 → 移除；并按真机画面调薄球壳、加大粒子、降 tick 频率。
3. 仍待：`pico-cli capture record` 真实录屏（可替换详情页视频）；用 Spatial Editor ShaderGraph / 3DGS 资产把真机材质质感拉近 WebGL 原型。

## 5. 当前待办（原「需要 HANK 配合的具体项」已过期）

1. PICO 授权**已打通**（`Signed in`，有效期 2026-12-31）；SGS `text_to_3d` 已消耗 150 积分生成 `cottage.glb` 并接入工程。
2. 报名问卷仍缺：手机号、微信号、各社媒账号（非必填）、原创条款确认、渠道来源与最终提交。不会替 HANK 填手机号和微信号。
3. `git init` / 创建 GitHub 公开仓库 / push 与公网发布前，按约定先给三行计划等确认。
4. 真机复核：平面检测真实桌面落点、捏合/点击回调触发（模拟器 CLI 无法回报 Guest outcome）。

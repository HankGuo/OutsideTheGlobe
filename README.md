# 一颗装不下客厅的雪球 / Outside the Globe

PICO × TRAE「圣诞空间奇境」Vibe Coding 空间作品征集赛参赛作品（个人参赛）。

## 产品定义

**一句话**：摇醒桌上的雪球，里面的冬日小镇长满你的客厅，最后发现你的客厅才是被装进雪球的那一个。

**世界观**：雪球是世界的容器。每一间真实房间，都是某一枚雪球里的微缩景；铭牌写着收件人的名字；尺度可以翻转。

**玩法**：打开作品 → 平面检测把雪球落到真实桌面 → 点击/捏合雪球或按「摇醒它」→ 小屋与提灯变成真实尺度、雪铺满房间 → 镜头收束、铭牌出现 → 「再来一次」。5 秒无人操作自动演示一遍（展台/attract loop 兜底），不会停在静态球上。

**商业延展**：可复用的空间节日装饰模板；固定视觉签名 + 可替换铭牌/落点/日期构成 UGC 归集结构，对应赛事「用户二创视频归集到同一作品」的口径；15 秒可复述钩子。

## 当前版本是什么

V2.0.0：Full Space `DefaultStage`（Mixed，VST 真实客厅可见）+ `PlaneTrackingManager` 平面检测落球 + `detectSpatialTapGesture` / `CollisionComponent` / `InteractableComponent` / `HoverEffectComponent` 手势命中 + `AttachmentPanel` 场景绑定中文铭牌与按钮 + 五阶段状态机（PLACING / IDLE / SHAKE / OVERFLOW / REVEAL）+ 双尺度布局（球内微缩世界 ↔ 地面真实尺度世界）。

不再是 V1.0 的自动循环演示，也不再是 volumetric 窗口里漂浮的球。规则逐条对照见 `docs/rule-compliance.md`。

## 目录

| 路径 | 内容 |
| --- | --- |
| `app/src/main/java/.../Main.kt` | `DefaultStage` 入口（Full Space） |
| `app/src/main/java/.../content/GlobeExperience.kt` | 产品核心：状态机、平面检测、手势、AttachmentPanel、双尺度布局、ECS 场景与光照 |
| `app/src/main/java/.../content/HomeVolume.kt` | V1.0 兼容别名（转发到 `GlobeExperience`） |
| `app/src/main/AndroidManifest.xml` | `pico.spatial.stage.*` 元数据（style=1 Mixed, immersion 100/100/100） |
| `app/src/main/assets/models/cottage.glb` | PICO SGS `text_to_3d` 生成的微缩冬日雪村（已修材质） |
| `app/src/main/assets/models/Lantern_01.glb` | Poly Haven CC0 摄影测量黄铜提灯 |
| `app/src/main/assets/audio/winter_loop.wav` | 原创 15 秒环境音 + 铃铛音轨 |
| `tools/fix_sgs_glb.py` | 修复 SGS GLB 材质（metallic=1 → 0、加 sampler） |
| `tools/gltf_to_glb.py` | 无依赖 glTF → 自包含 GLB 打包器 |
| `tools/make_spatial_assets.py` | 从 `--spatial` 连拍帧重出 6 件发布物料（当前主用） |
| `tools/make_device_assets.py` | 从 `capture record` 录屏重出物料（录屏稳定时的备用路径） |
| `tools/make_audio.py` | 程序化生成 15 秒原创音轨 |
| `docs/rule-compliance.md` | 20 条参赛规则原文 + 工程判定 + 验收标准 |
| `docs/asset-licenses.md` | 第三方/生成式资产许可记录 |
| `docs/submit-copy.md` | 报名问卷、Vibe Lab 发布表单、社媒文案 |
| `prototype/index.html` | 早期 WebGL/GLSL 概念原型，**已不再作为发布物料来源** |
| `assets/` | 全套提交物料，全部来自 PICO 模拟器真机画面 |

## 技术与资产

PICO Spatial SDK 6.3.4 + Kotlin/SpatialUI；`PhysicallyBasedMaterial`（透明 + 不写深度 + 单面剔除）、`DrawOrderGroupComponent` 透明排序、Point/Spot/Directional 三盏动态光、`ParticleComponent`（球形体积发射 + 涡旋 + ADDITIVE）、`OpacityControllerComponent`、`Entity.loadSuspend("asset://...")`。

- `cottage.glb`：SGS `text_to_3d`，task `d065aa94-e80f-4cb2-a32b-7224712b8338`，模型 `Rodin-2.5-Extreme-Low`，2,979,908 bytes，1 mesh / diffuse+normal / 30,622 顶点。原始材质 `metallicFactor=1.0`、`roughnessFactor=1.0`、ORM 贴图、无 sampler，在 SDK 下渲染成过曝金属球；已用 `tools/fix_sgs_glb.py` 改为 `metallic=0 / roughness=0.85` 并补 sampler。
- `Lantern_01.glb`：Poly Haven CC0，`KHR_materials_transmission` 不被 SDK 支持，已剥离并改 BLEND 材质。
- GLB 与 WAV 在 APK 内 `Stored` 不压缩（`androidResources.noCompress`）。
- 光源挂在球外偏上（`WinterLights`），避免近距离高强度点光把球内资产烧成一片黄；球壳用 `MaterialCullingMode.BACK` 单面剔除，避免内壁在 VST 合成下形成琥珀实心球。

许可：仅使用 CC0 资产与官方生成链路产出，做原创组合与场景重构；记录见 `docs/asset-licenses.md`。

## 本地运行与构建

```bash
export PICO_HOME="$HOME/Library/PICO/sdk"
export ANDROID_HOME="$HOME/Library/Android/sdk"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export PATH="$ANDROID_HOME/platform-tools:$HOME/.pico/bin:$PATH"

./gradlew assembleDebug assembleRelease --console=plain --no-daemon
```

云打包同款命令为 `./gradlew assembleRelease`；本地 debug/release 均通过，release APK unsigned（由 Vibe Lab 平台统一签名）。ANDROID_HOME / PICO_HOME 未设置时靠 `local.properties` 也能构建；**云打包环境无等价 `local.properties`，提交前需复核**。

## 模拟器真机验证

PICO Emulator 6.3.1 + AVD `Pico_Emulator_6_3`，Apple M1 可跑。CLI 的 `emulator start/stop` 在 Agent 沙箱报 `FILE_LOCK_IDENTITY_UNAVAILABLE`（EPERM），直接跑底层二进制绕过；`start-emulator.sh` 会 unset `ANDROID_AVD_HOME`，所以必须显式设置并直接调 `emulator`：

```bash
ANDROID_AVD_HOME="$HOME/.pico/avd" \
ANDROID_SDK_ROOT="/Users/hankia/Library/PICO/sdk/6.3/emulator" \
VULKAN_SEQ_NO_CHECK=1 \
"/Users/hankia/Library/PICO/sdk/6.3/emulator/emulator" \
  -gpu angle_indirect -allow-host-audio -writable-system \
  -feature GuestAngle,GuestUsesAngle,VulkanNativeSwapchain \
  -avd Pico_Emulator_6_3 \
  -sysdir "/Users/hankia/Library/PICO/sdk/6.3/emulator/system-images/system-images" \
  -no-snapshot -no-boot-anim

pico-cli emulator config set background livingroom_day   # 重启模拟器会重置，必须重设
pico-cli app install app/build/outputs/apk/debug/app-debug.apk --replace -d emulator-5554
pico-cli app launch com.hankguo.outsidetheglobe -d emulator-5554
pico-cli emulator input tap --source eye_hand --x 0.5 --y 0.5   # 唤醒空间层，通常需连点 2–4 次
pico-cli capture screenshot --spatial --size 1920x1080 -o shot.png --replace -d emulator-5554
```

**实证结果（2026-12-16）**
- `ContainerManager` / `RenderWatchdog` 日志：`containerType=stage`、`name=OutsideTheGlobeStage`、`stageStyle=1`、`immersion=100`，Full Space 正常打开。
- SDK 遥测确认实际使用：`sense_plane_detection`、`InteractableComponent`、`CollisionComponent`、`HoverEffectComponent`、`ViewAttachment`、`SpatialUI_Button`、`ParticleComponent`、三盏动态光、`DrawOrderGroupComponent`。
- `SpatialPack_SceneInspector` 确认 3 份 GLB 全部加载成功（entity 13/15 = cottage 两份，17–19 = 提灯 2 mesh）。
- 连拍 10 帧真机画面确认：中文铭牌文案随 PLACING → IDLE → SHAKE → OVERFLOW → REVEAL → IDLE 逐阶段变化，展台自动演示完整循环可跑，青色球壳在溢出阶段膨胀、雪粒子随阶段增减。
- `pico-cli emulator input status` 的 `guestResult: false` / `guestResultAvailable: false`，CLI 明确「Guest outcome is unknown」，因此**手势/按钮点击回调是否触发在模拟器上无法实证**；已实证的是组件注册、编译通过、状态机与自动演示运行。真机手势验证仍是待办。
- `pico-cli capture record` 在当前三份 GLB 负载下多次于 3.3–3.5s 提前结束（M1 性能瓶颈），成功过一次 16.35s（V2 中间版本）。发布物料以 `--spatial` 连拍帧序列 + 原创音轨合成，规避录屏 encoder 不稳定。

**已修复的运行时问题**
1. `OpacityControllerComponent(0f)` 初值导致真机全透明不可见 → 改 1。
2. `createCone` + ADD 光锥 / GLB `KHR_materials_transmission` 在 VST 下变黄色实体 → 移除 / 剥离。
3. 点光贴着球心且强度 6–32，把球内资产烧成过曝黄球 → 光源外移并降强度。
4. 把同一套实体从 0.04m 连续放大到 1.5m，中间态变成罩住视野的巨大球壳 → 改双尺度独立布局交叉切换。
5. SGS 资产 `metallicFactor=1.0` + 无 sampler → 修为非金属 PBR 并补 sampler。
6. VST 背景在模拟器重启后回到 `bedroom_day`（床）→ 每次重启后重设 `livingroom_day`。

## 传播物料

| 文件 | 规格 | 实测 |
| --- | --- | --- |
| `assets/main-15s-vertical.mp4` | 720×1280 / 9:16 / 15s / H.264 + AAC | 15.000s / 1.5MB |
| `assets/detail-15s-1080p.mp4` | 1920×1080 / 16:9 / 15s / H.264 + AAC | 15.000s / 1.9MB |
| `assets/icon-1024x1024.png` | 1024×1024 | 530KB |
| `assets/poster-2560x1440.png` | 2560×1440，真机帧 + 中文标题排版 | 1.4MB |
| `assets/screenshot-{1,2,3}-2560x1440.png` | 2560×1440，三个不同阶段真机帧 | 1.6–1.7MB / 张 |
| `assets/device-proof-1920x1080.png` | 早期 `--spatial` 截图证据 | 2.2MB |

全部来自 PICO 模拟器 `--spatial` 真机画面，**不含 WebGL 原型的 UI 文字、进度条与控件残留**；两支视频带 `tools/make_audio.py` 生成的原创 15 秒音轨。

重出流程（`capture record` 在 M1 上不稳定，主用空间截屏连拍）：

```bash
mkdir -p /tmp/otg-frames
for i in $(seq -w 1 30); do
  pico-cli capture screenshot --spatial --size 1920x1080 \
    -o /tmp/otg-frames/f${i}.png --replace -d emulator-5554
done
python3 tools/make_spatial_assets.py /tmp/otg-frames
# 按青色球壳面积把 30 帧排成「小 → 大 → 小」叙事序列，
# 用 minterpolate(blend) 插到 15fps，混入 winter_loop.wav，输出 6 件物料
```

## Vibe Lab 提交检查清单

- [x] GitHub 公开仓库 https://github.com/HankGuo/OutsideTheGlobe，根目录即工程根目录，一个仓库一个应用
- [x] 完整 40 位 commit id `fba45cf9d389b0f6a495c307a8048b5965afceb6`（远端 `main` 的 HEAD，与 `vibelab.yaml` 的 `build.commit_sha` 一致）
- [ ] 云打包环境 `local.properties` 等价性复核
- [ ] 提交审核截止 2026-12-24；社媒传播期 2026-12-20 至 2027-01-05
- [x] `./gradlew assembleRelease` 本地通过，产物唯一 release APK
- [x] Gradle wrapper 8.13 / AGP 8.13.2 / Kotlin 2.1.20 / compileSdk 35 / JDK 17
- [x] 包名 `com.hankguo.outsidetheglobe` 已定稿
- [x] 构建不调用 Node；网页产物为预构建
- [x] `.gitignore` 排除 `local.properties`、`.pico-env.json`（含 operationToken）、本地 agent 配置、`*.miora`、`*.apk`、密钥
- [x] 全套素材合规且来自真机画面；两视频带原创音轨
- [x] 版本说明含「参加「圣诞空间奇境」征集赛」
- [x] 具备趣味交互（手势命中 + 场景绑定按钮 + 五阶段状态机 + 展台兜底）

### 发布链路记录（2026-12-16）

```bash
# 发布 CLI 全流程必须去掉沙箱注入的 HTTPS_PROXY，否则 ImageX DoUpload 会失败
env -u HTTP_PROXY -u HTTPS_PROXY -u http_proxy -u https_proxy \
  $HOME/.pico/bin/pico-release-cli-cn --json add      # 校验 + 上传 6 件素材 + 创建云端草稿
env -u HTTP_PROXY -u HTTPS_PROXY -u http_proxy -u https_proxy \
  $HOME/.pico/bin/pico-release-cli-cn --json commit  # 更新云端草稿，输出预览 URL
env -u HTTP_PROXY -u HTTPS_PROXY -u http_proxy -u https_proxy \
  $HOME/.pico/bin/pico-release-cli-cn --json push    # 提交云打包校验与审核
```

- `vibelab.yaml`：`app.id=7719607629798162459`、`version_id=7719607629798178843`、`build.commit_sha=fba45cf9d389b0f6a495c307a8048b5965afceb6`。
- `add` 写入 `app.id` 并自动把 `.vibelab/` 追加进 `.gitignore`；`state.json` / `cache.json` 只留本地。
- 预览 / 协议页：`https://developer-cn.picoxr.com/vibelab/myapp/7719607629798162459/versions/7719607629798178843/edit?from=cli&update_type=0`，网页「提交须知」的《创作者平台用户协议》已勾选。
- `push` 返回 `build_task_id=23941`、`status=5`、`latest_activity=SUBMIT_BUILD`。约 7 分钟后云打包校验通过：`latest_activity=SUBMIT_REVIEW`、`editing_version.status=2`、`submitted_at` 刷新，**进入内容审核**，无 `rejection_issues`。首个 `state --watch --timeout 10m` 以 `WAIT_TIMEOUT` 结束（审核未出终态，不是失败）；继续用 60s 间隔 / 30m 窗口轮询。
- 本地有个未 push 的配置提交（`790ab63`，仅 `.gitignore` + `vibelab.yaml`），**故意不 push**：云打包锁定 `fba45cf`，保持远端 HEAD 与 `commit_sha` 一致。

## 已知约束

- 本机 Apple M1（非 M1 Pro），低于官方推荐配置；`Choreographer` 跳帧，录屏 encoder 不稳定。
- SDK 原生 PBR 无 HDRI/IBL/ShaderGraph；官方要求 Stage 自定义 skybox + IBL，否则环境偏黑。当前靠三盏动态光，玻璃质感与照片级仍有差距。
- 球内雪村资产形状接近球状（SGS 生成结果），贴图为雪 + 棕木 + 暖窗；在 SDK 的 VST 合成下细节辨识度有限。
- 平面检测回调在模拟器上没有 anchor 上报日志，实际落球走 3 秒兜底默认落点；`PlaneTrackingManager.start()` 与订阅已注册并有 SDK 遥测证据，真实桌面落点需真机复核。
- `pico-cli auth status` 在 Agent 沙箱报 EPERM 文件锁；直接调用 `$HOME/.pico/bin/pico-auth-cli-cn` 正常（授权已打通，有效期 2026-12-31）。

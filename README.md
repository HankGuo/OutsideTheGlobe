# 一颗装不下客厅的雪球 · Outside the Globe

**提一盏灯，救回玻璃球里即将熄火的雪村。**

PICO × TRAE「圣诞空间奇境」参赛项目。V6.0.0 为开发候选版，商店在架版本独立维护。

## 玩法

1. 轻触雪球，拖动左侧提灯寻找屋顶的铃。把铃拖回微光处，分段横拖右侧八音盒上弦。
2. 举灯找到冰窗，装回木屋。沿箭头推开冰窗，让暖光透出来。
3. 举高提灯找到火种，归位后从炉口向上拨火。
4. 左拖封存，右拖释放。释放时桌上积雪向外展开，木屋和树从小路两边升起，四扇窗依次点亮。
5. 完成任一结局解锁 90 秒挑战。布局随种子变化，举灯靠近才可见目标。轻触雪球补光会扣 5 秒。完成后获得纪念铃和本地成绩。
6. 错投会降低稳定度。失败可重试，结局可重选。空间定位不可用时使用备用桌面，眼动可选。

## 空间能力与降级

- `DefaultStage` Full Space / Mixed，使用 PICO Spatial SDK 6.3.4、Kotlin SpatialUI 与 ECS。
- `detectSpatialTapGesture` 负责开局与补光，`detectSpatialDragGesture` 负责提灯、音符、八音盒和结局拖动；同一手势通道中的短位移也复用正式开局/补光规则。射线输入使用 `dragAmount` 并修正屏幕 Y 方向，手部输入读取设备位姿；两者通过 `convertSize` 转换位移，再进入 ECS 场景坐标。
- 提灯有球体防穿插约束；八音盒只累计横向拖动；结局有中央松手死区，必须明确向左或向右拖动才会触发。
- 模拟器视角工具只改变观察相机的位置，不改动游戏实体。左右观察、上下观察和相机复位须与游戏内手势分开验收。
- 空间数据权限用于桌面识别与 `WorldTrackingManager` 持久锚点。无平面、锚点找回失败或重新定位时，使用可见的默认落点。拒绝后不会在后续启动反复弹窗，点“重新找桌面”可主动重试授权。
- 眼动微光通过 `EyeTrackingProvider` 提供额外视觉反馈，需要用户主动启用并授权；拒绝眼动权限不影响任何关卡。
- 每个阶段只开放当前需要的实体命中区域，减少提灯、雪球和音符之间的误抓。
- 游戏规则时钟与动画时间步分离。挑战按实际经过时间计时，动画仍使用受限时间步保证过渡稳定。
- `ResourceIdToAdapterMap` 在 `Dispatchers.IO` 预初始化，完成后才创建 PBR 材质。`RESOURCE_MAP_READY` 与 `ASSETS_READY` 分开记录，避免首次材质初始化阻塞主线程。
- 默认落点不依赖真实平面锚点恢复；只有实际检测到桌面的锚点才走持久位置恢复。
- `SharedPreferences` 保存章节、已修复音符、失败状态、结局、挑战解锁与最佳成绩；损坏存档会回退到新游戏。

## 代码结构

| 文件 | 职责 |
| --- | --- |
| `app/src/main/java/.../Main.kt` | `DefaultStage` 入口 |
| `app/src/main/java/.../content/ExperienceState.kt` | 游戏规则、空间拖动状态、失败、双结局、挑战计时与快照 |
| `app/src/main/java/.../content/GameStore.kt` | 本地持久化与锚点 UUID |
| `app/src/main/java/.../content/GlobeExperience.kt` | 权限、空间输入、生命周期、事件日志与精简 SpatialUI |
| `app/src/main/java/.../content/GameScene.kt` | ECS 场景、可交互实体、分级内容、材质、粒子与光照 |
| `app/src/main/java/.../content/SpatialAudioController.kt` | 冬日循环音轨与空间交互音效 |
| `app/src/test/java/.../content/SnowGlobeGameTest.kt` | 确定性规则测试 |
| `app/src/androidTest/java/.../content/GameStoreInstrumentedTest.kt` | 真实 Android 存档测试 |
| `tools/simulator_e2e.py` | 干净首装、真实空间输入、失败重试、重启恢复、双结局与挑战的模拟器回归 |
| `tools/permission_fallback_e2e.py` | 拒绝空间数据与眼动权限后的实际玩法回归 |
| `tools/frame_trace.py` | Guest 应用帧回调采集与长间隔统计，不等同于真机呈现帧率 |
| `tools/active_play_trace.py` | 排除冷启动和静止等待后，连续完整游玩过程中的帧回调验收 |

## 构建与测试

使用 JDK 17 和 Android SDK，在仓库根目录执行：

```bash
./gradlew testDebugUnitTest assembleDebug assembleRelease
```

连接已启动的 PICO Emulator 后执行设备侧存档测试：

```bash
./gradlew connectedDebugAndroidTest
```

端到端脚本要求模拟器启动时设置 `AEMU_TEST_SERVER_UI_CONTROL=1`，测试服务端口为 `20178`。脚本会安装当前 Debug APK、切换至 `livingroom_night`，并清空**模拟器内本应用**的数据后从新用户流程开始：

```bash
python3 tools/simulator_e2e.py
```

主回归结果、Guest 日志、输入轨迹和分阶段截图写入 `build/e2e/simulator-regression/`。权限降级与帧分析分别写入 `build/e2e/permission-fallback/`、`build/e2e/frame-trace/`。Host 输入完成不等于应用成功，脚本同时等待实体就绪日志、对应的 Guest 游戏事件和崩溃日志。遇到 ANR 立即失败；输入未送达时最多补试一次并保留记录，命中被拒绝不重试。关键截图还须出现对应面板文字。

- 三维玩法使用 PICO Test Server 的 `inject_guest_drag`（`controller_right`）驱动真实 SDK 射线拖动与短按，不以直接调用游戏规则代替操作。当前模拟器的合成手注入未能送达 Guest，不能据此声称真实手部体验已通过。
- 面板按钮通过 `uiautomator spatial snapshot` 动态定位，并执行实际发布的 `ACTION_CLICK (16)`；三维玩法使用 Guest 控制器指针。面板操作后恢复一次场景输入，后续拖动保持控制器会话。两类操作都必须等待对应的 Guest 游戏事件，Host 完成不代表通过。
- 冷启动资源加载最多等待 100 秒。超时仍会失败并保留最近 Guest 日志，不能把冷启动空白帧当成可玩状态。
- 主流程的空间数据授权通过 `pm grant` 准备，并回读系统授权状态核验；这属于 `pm_grant_fixture`，不代表系统授权弹窗通过。`permission_fallback_e2e.py` 单独验证拒绝空间数据后仍能游玩；眼动拒绝使用 `pm revoke`，不冒充弹窗 UI 验收。

```bash
python3 tools/permission_fallback_e2e.py
./gradlew connectedDebugAndroidTest lintDebug
python3 tools/active_play_trace.py
```

完整实玩通过 `tools/record_gameplay.py` 同步录制模拟器视频与音频，只有玩法脚本成功才会标记为通过：

```bash
python3 tools/record_gameplay.py record \
  --name v6-candidate \
  --timeline build/e2e/simulator-regression/result.json \
  -- python3 tools/simulator_e2e.py
python3 tools/make_submission_media.py \
  build/e2e/gameplay-recordings/v6-candidate --overwrite
python3 tools/verify_video.py \
  assets/v6/full-gameplay-original.mp4 \
  --manifest build/e2e/gameplay-recordings/v6-candidate/recording.json \
  --output-dir build/e2e/final-video-qc \
  --require-audio --min-duration 120 --frames 24 --columns 4 \
  --cell-width 360 --require-marker step:all_flows_passed
```

`assets/v6/full-gameplay-original.mp4` 保留完整模拟器画面；`full-gameplay.srt` 单独提供中文步骤说明。录制清单、源视频哈希及失败录像保存在 `build/e2e/gameplay-recordings/`。

模拟器用于规则与流程回归。真实手势手感、遮挡、空间音频方向、佩戴舒适度和性能仍须在 PICO 真机上复测。

## 资产

现有雪村、圣诞树、黄铜提灯、雪地 PBR、HDRI、霜花与三条原创合成音轨继续沿用。提灯 GLB 的 buffer 声明长度已与实际 BIN 数据对齐，二进制几何和贴图保持不变。完整来源与许可见 `docs/asset-licenses.md`。

Vibe Lab 展示素材需在游戏化版本验收后重新录制；旧 V4 自动演示图片和视频不代表本版本。


---

## Author & Links

- **HANK**（五花肉 / 算力白肉）· Chengdu AI & FDE practitioner · [aichi.food](https://aichi.food/)
- **RAYDA-TECH · 睿达技术 · 成都** · [rayda-tech.com](https://rayda-tech.com/)

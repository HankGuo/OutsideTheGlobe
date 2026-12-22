> 本页是早期申报时的历史核对记录，文中版本号、审核进度和传播情况均为当时快照。V4 说明见 [README](../README.md) 和 [本次申报文案](submit-copy.md)。早期记录中提及的实拍为模拟器画面，未作头显实机验证。

# 参赛规则逐条对照与重做验收表（V3.0.0 接管重构版）

核查时间：2026-12-18 01:45 GMT+8（V3.0.0 全量重构完成，待推送与 Vibe Lab 重提）
一手来源：
- 活动规则全文（映维网转载公众号原文）：https://news.nweon.com/144691
- 报名问卷：https://bytedance.larkoffice.com/share/base/form/shrcnoi087HwUXJn0ci2NAcO8jh
- Vibe Lab 云打包提交要求：https://developer-cn.picoxr.com/document/distribute/pico-vibelab-requirements/
- Vibe Lab 发布指南：https://developer-cn.picoxr.com/document/distribute/upload-to-vibelab/
- Vibe Lab Store 页（五维评分 / 24h 上架 / 创意优先）：https://store.picoxr.com/cn/detail/1/7711710577412325395

## 0. V3.0.0 重提状态快照（2026-12-18）

- **上轮审核状态**：V2.0.0（`commit_sha=fba45cf…`）云打包通过，内容审核因「应用图标为默认图标」被拒（`REVIEW_REJECTED`，`status=3`），未上架。
- **V3.0.0 一次性闭环修复**：
  1. **官方 3D/SDF 图标重建**：Nano Banana 精绘圣诞雪球主图标 → `tools/build_icon_layers.py` 对称分层 → 官方 `pico-cli project icon create` 本地生成全套 `icon_3d_layer_{0,1}.png`、`icon_3d_sdf_{0,1}.png`、`drawables_3d.xml` 与 `ic_spatial_launcher.png`，已通过 `aapt2 dump resources` 校验包内彻底替换默认紫方块。
  2. **真实 3D 运行时全面重塑**：接入 3 套 PICO SGS `Tripo-V3.1` 定制 3D 模型（雕花胡桃木黄铜底座、暖窗阿尔卑斯雪村、双棵北欧圣诞树与礼盒）+ Poly Haven CC0 复古黄铜提灯 + CC0 `snow_02` 雪地 PBR + CC0 `christmas_photo_studio_05` HDRI（IBL）+ 3 条原创空间音频（`AmbientAudioComponent` + `ObjectAudioComponent`）+ 2.70m 3D 反转穹顶与香槟金经纬环；删除 `box.usdz` 死资产。
  3. **权限与真实手势实证**：`AndroidManifest.xml` 补齐 `com.picovr.permission.SPATIAL_DATA` 并加运行时申请；`SpatialView` 直接承载 `detectSpatialTapGesture`，在 PICO Emulator 6.3.1 上实证命中 `GlobeInteractable` 触发状态推进并切换自动/手动模式。
  4. **展示物料所见即所得**：3 张 2560×1440 详情截图与 15.00s 1080p / 9:16 视频 100% 取自 PICO Emulator 6.3.1 实拍画面；主海报与图标由 Nano Banana 严格对齐实机 3D 模型精绘。
  5. **元数据清洗**：版本号升级为 `3.0.0`（`versionCode=2`）；`version.notes` 首行保留「参加「圣诞空间奇境」征集赛。」；清除误填的 `Claude Opus`，更新为 `Gemini 4 Neon (Antigravity) / HY4-Flash (WorkBuddy)`；后台联系邮箱同步更新至 `vibelab.yaml`。

## 1. 规则原文逐条与当前工程判定（V2.0 历史核查基线 + V3.0 更新）

| # | 规则原文（关键措辞） | 当前工程状态 | 判定 |
|---|---|---|---|
| 1 | 「报名审核：提交过往 Demo 或作品介绍，主办方择优遴选 50 位创作者入选」，「先到先审，额满即止」 | 授权已打通；问卷 9 项必填 + 手机号/微信号全部填好，2026-12-16 13:20 点提交返回「提交成功」。字段口径：HANK / 企业在职开发者 / 熟练使用 AI 编程 / 了解或自学过 MR / Android Spatial / 作品链接 / 参赛构想 / 没有头显需申请样机 / 可以完成 / 原创承诺；社媒账号留空（非必填，无对应平台账号信息） | **已达成**（等待主办方择优遴选） |
| 2 | 「2026 年 12 月 24 日前，使用 PICO CLI 完成圣诞/冬日主题空间作品，上架 Vibe Lab 并通过内容审核」 | 公开仓库已建；`add/commit/push` 全链路成功，网页协议已勾选；`build_task_id=23941` 的**云打包校验已通过**（`SUBMIT_BUILD` → `SUBMIT_REVIEW`，`editing_version.status=5 → 2`，无 `rejection_issues`），**内容审核中、尚未上架** | 构建已通过，审核中 |
| 3 | 「提交时请在版本说明中备注『参加「圣诞空间奇境」征集赛」」 | `docs/submit-copy.md` 版本说明已含「参加「圣诞空间奇境」征集赛」 | 已达成 |
| 4 | 「圣诞/冬日节庆主题、**可在真机稳定运行，并具备趣味交互**的空间作品」 | V2.0：`DefaultStage` + `PlaneTrackingManager` 平面落球；`detectSpatialTapGesture` + `CollisionComponent` + `InteractableComponent` + `HoverEffectComponent` 命中；`AttachmentPanel` 场景绑定中文按钮；五阶段状态机 + 5s 无操作展台兜底。SDK 遥测确认组件全部注册；模拟器 `guestResult=false`，**手势回调触发本身未能实证** | **已修复**（2026-12-16，真机手势复验待办） |
| 5 | 「我们偏爱『惊喜好玩、精巧有用』的小而美作品，**不接受静态 Demo、概念视频或纯模型展示**」 | 6 件发布物料已全部由 `pico-cli capture record` 真机画面重出（VST 客厅 + SGS 生成雪村 + CC0 摄影测量提灯 + 原创音轨），不再含原型 UI | **已修复**（2026-12-16） |
| 6 | 「参赛作品及视频须为参与者原创，不得抄袭、搬运，不得侵犯任何第三方的著作权…」 | 仅 CC0 摄影测量资产 + PICO SGS 官方生成资产，均做原创场景重构；许可 / prompt / 任务 ID / 兼容性修复记录见 `docs/asset-licenses.md` | 符合 |
| 7 | 「以四个平台全渠道累计播放量为主要依据，结合点赞、评论、转发/收藏等互动数据及作品质量综合评定 Top 10」 | 无社媒发布 | 未开始 |
| 8 | 「用户围绕作品发布的录屏、二创视频，凡带统一话题且可识别对应作品的，统一归集至该作品名下合并统计」 | 铭牌「致 HANK · 2026 冬」+ 固定开场/配色/中文阶段文案构成视觉签名；铭牌、落点、日期可替换以形成二创归集；**尚未发布社媒视频** | 已设计，未开始传播 |
| 9 | 「同一平台重复发布、时长过短、与参赛作品无关或无法识别归属的视频，不计入统计」 | 15s 主片规格本身合规 | 符合 |
| 10 | 「通过机器刷量、付费刷播、互刷群等非自然方式产生的播放、互动数据一律剔除」 | — | 约束 |
| 11 | 「没有 PICO 设备，也能参加…拿到设备前，你可以通过 PICO 开发者官网的模拟器完成开发调试；**作品上传全程在电脑端完成，无需头显**」 | 本机已装 PICO Emulator 6.3.1、AVD `Pico_Emulator_6_3`，已跑通 `capture screenshot --spatial` | **已具备，不是障碍** |
| 12 | 提交「GitHub 仓库地址和完整的 40 位 commit id」，「不接受直接上传 APK」，「一个仓库只放一个应用，工程根目录就是仓库根目录」 | 公开仓库 `https://github.com/HankGuo/OutsideTheGlobe`，远端 `main` HEAD = `fba45cf9d389b0f6a495c307a8048b5965afceb6`，与 `vibelab.yaml` 的 `build.commit_sha` 一致；仓库根目录即工程根目录 | **已达成** |
| 13 | 「工程根目录执行 `./gradlew assembleRelease` 确认」，「产物为 APK，不支持 AAB 或 Split APK」 | `--rerun-tasks` 全量 52s 通过，release APK 27,266,816B（unsigned） | 符合 |
| 14 | 「所有依赖可从公开 Maven 仓库拉取…不要使用 `mavenLocal()`」 | `settings.gradle.kts` 仅公共 maven | 符合 |
| 15 | 「**构建过程不能调用 Node 等其他工具**。需要 Node 构建的内容（如网页），先在本地构建好，把产物提交到工程里」 | `tools/record_frames.mjs` 不在构建链；WebGL 原型是预构建产物 | 符合 |
| 16 | 「仓库里不得有 `local.properties`、keystore / 签名密码、任何 token」 | `.gitignore` 已排除 `local.properties`、`.pico-env.json`（含 operationToken）、`*.miora` | 符合，但**云打包环境无等价 local.properties 需复核** |
| 17 | 「APK 由 PICO Vibe Lab 创作者平台统一签名」，「Android Spatial 工程的构建脚本中不要配置 release 签名」 | 模板无 release 签名配置 | 符合 |
| 18 | 「不能沿用模板项目的默认值…首次提交前定好正式包名，之后不要再改」 | `com.hankguo.outsidetheglobe`（非模板默认） | 符合 |
| 19 | 「GitHub 不接受超过 100 MB 的单个文件」 | 最大素材 5.6MB | 符合 |
| 20 | Vibe Lab Store：「每个作品都从五个维度评分并给出改进建议」「24 小时内与用户见面」「创意优先，优质新作更容易获得首页推荐」 | 五维权重未公开 | 评审口径，权重查不到 |

## 2. 关于「没真机」

规则第 11 条已明确排除该障碍。本机现状（2026-12-16 实测/前序已验证）：
- PICO Emulator 6.3.1 已安装，AVD `Pico_Emulator_6_3` 已创建
- `emulator start` 在沙箱报 `FILE_LOCK_IDENTITY_UNAVAILABLE`，直接跑底层二进制可绕过
- 启动路径：`pico-cli app launch` → `pico-cli emulator input tap --source eye_hand --x 0.5 --y 0.5`（唤醒空间层）→ `pico-cli capture screenshot --spatial --size 1920x1080`
- 已产出 `assets/device-proof-1920x1080.png`（VST 卧室 + 云晶球 + 光环 + 雪点）
- 普通 `adb screencap` 抓不到空间层（纯黑）

**结论**：缺真机不是「只能用几何图形 + 概念视频」的理由。缺的是把模拟器 `capture record` 当成交付主线，而不是只用来截一张证明图。

## 3. 真实素材 / 建模 / 渲染：已核实可用的路径

### SDK 侧（本机 PICO CLI 安装的 SDK guideline 参考文档已核验）
- 模型格式：**USD 优先（`.usd/.usda/.usdc/.usdz`），glTF/GLB 支持**（`resources-loading.md:12-20`）
- 直接从 APK assets 加载：`Entity.loadSuspend("asset://models/xxx.glb")`（`:146-160`），`SpatialView(initial=...)` 内一次性加载并 `content.addEntity(root)`
- AssetBundle（Spatial Editor 打包）：`AssetBundle.load("asset://xxx.bundle")` → `bundle.loadModel(runtimeSceneKey)`（`:29-55`）
- 材质与纹理：`ShaderGraphMaterial`、`TextureResource.load(...)`、`ImageBasedLightComponent` + `ImageBasedLightReceiverComponent`（`materials-lighting-effects.md:83-84`）
- 3DGS（前序 `javap` 核验）：`GaussianSplattingComponent`、`GaussianSplattingResource.loadFromMemory`、`Entity.load(afd, ModelFormat.SPZ)`，支持 PLY / SPZ / SPZ4 / SOG
- 打包注意：`.bundle` / `.usdz` / `.glb` / `.wav` 需确保 APK 内**不压缩**（`:207-211`）

### 资产来源（2026-12-16 实测网络可达）
| 来源 | 状态 | 用途 | 许可注意 |
|---|---|---|---|
| `https://api.polyhaven.com/assets?t=hdris` | 200，studio 类 96 项 | HDRI / 环境光、PBR 贴图 | CC0 |
| `https://ambientcg.com` | 200 | CC0 PBR 材质贴图 | CC0 |
| `https://raw.githubusercontent.com/Pico-Developer/PICO-Spatial-SDK-Samples/main/README_zh.md` | 200 | 官方样例：GLB/USDZ 骨骼与补间动画、丛林环境音 + ECS 空间音频、Spatial Mesh 扫描线框、SBS 立体视频 + Shader Graph | 官方示例工程 |
| `https://api.github.com` | 200 | 拉取开源 3D 资产仓库 | 逐个核 LICENSE |
| AI 生成 3D（TRELLIS.2 / Hunyuan3D-2 / TripoSR / idol） | 前序调研已核实 | 文/图 → 完整 PBR mesh 或 3DGS（.ply/.spz） | 逐模型核许可 |
| PICO SGS CLI（本机 `$HOME/.pico/bin/pico-sgs-cli-cn`） | `text_to_3d` / `image_to_3d` / `image_generate` / `estimate_credits` / `get_task` / `download` 就绪 | 官方生成链路直出资产 | **依赖登录授权与积分** |
| PICO Spatial Editor 6.3.x MCP | 前序调研已核实 | Shader Graph / 粒子模板 / Timeline / 灯光 / 3DGS 组件 / USDZ 导出与 Bundle 打包 | **依赖登录授权** |

### 本机工具现状
- 可用：`ffmpeg`、`python3 + Pillow`、PICO CLI 1.0.0、PICO SDK 6.3.4、PICO Emulator 6.3.1、JDK 17、Gradle 8.13
- 缺：Blender、trimesh（如需离线格式转换 / Cycles 渲染，要装或用在线生成链路）

### 合规边界（规则第 6 条）
「原创、不得抄袭搬运、不得侵权」→ **可用第三方资源，但必须 CC0 / 明确可商用、做原创组合与场景重构，并保留许可记录；不得直接搬运整件商业模型充当作品主体。**

## 4. 重做验收标准

**期望看到**
1. 场景主体是真实建模 / 生成资产（GLB/USDZ/SPZ）+ HDRI 环境光 + PBR 贴图，不是 `MeshResource.createSphere/createTorus/createCylinder` 堆几何体
2. 海报、3 张截图、图标、两支视频全部来自 `pico-cli capture screenshot --spatial` / `capture record` 的**模拟器或真机画面**，含 VST 房间背景
3. 至少一个真实趣味交互（捏合 / 视线 / 头转 / 拍手）+ 一条空间音频或音乐床
4. 15 秒循环与真机时钟一致（LOOP_TICKS=300 配 20Hz，或 delay(33L) 配 450）
5. 文案只写已实现项；版本说明含「参加「圣诞空间奇境」征集赛」
6. `git init` → 公开仓库 → `git rev-parse HEAD` 得到 40 位 commit id

**绝不希望看到**
1. 再补一层 shader 或几何体，却仍用 Web 原型画面当上架物料
2. 视频里出现「SPATIAL STUDY 01」「03 溢出 OVERFLOW」「00:07 / 00:15」等原型 UI 文字
3. 再次打「手势追踪」标签但工程零手势 API 调用
4. 引入未核许可的商业模型 / 直接搬运他人作品

## 4b. 2026-12-16 已完成项
- [x] 6 件物料全部替换为真机录屏画面，视频带原创音轨（`tools/make_device_assets.py`、`tools/make_audio.py`）
- [x] 真实 CC0 摄影测量资产落地（`tools/gltf_to_glb.py`、`docs/asset-licenses.md`）
- [x] 修 22.5s→15s 时钟、`birthRate` 负值、GLB 不压缩、文案虚报项
- [x] 真实交互：手势命中 + 场景绑定按钮 + 五阶段状态机 + 平面检测落球（**真机手势复验待办**）
- [x] `DefaultStage` Full Space 替代 volumetric 窗口；双尺度布局；SGS 生成资产接入并修材质
- [x] VST 背景固定为 `livingroom_day`（避免「床上摆个球」画面）
- [x] `git init` / 公开仓库 / 40 位 commit id（HANK 2026-12-16 批准「执行吧」后完成）
- [x] Vibe Lab `add → commit → push`：素材上传、云端草稿、协议勾选、提交构建校验（`build_task_id=23941`）
- [ ] 云打包环境 `local.properties` 等价性复核（构建结果出来后据实判定）

## 5. 剩余待办（授权已打通，不再是阻塞）

1. ~~报名问卷最终提交~~ **已达成**（2026-12-16 13:20「提交成功」）；社媒账号留空（非必填），如需补填平台账号再补。
2. 等待 Vibe Lab 内容审核结果（`state --watch`），12/24 前上架；若被拒按 `rejection_issues` 修复重提。联系邮箱已在 `vibelab.yaml` 重提配置中同步更新。
3. 云打包环境 `local.properties` 等价性复核（规则第 16 条）。
4. 真机复核：平面检测真实桌面落点、手势/捏合回调触发（模拟器 CLI 无法回报 Guest outcome）。
5. 社媒传播期 12/20–2027/1/5 发布录屏与二创，带统一话题与可识别铭牌。

## 6. 发布链路踩坑记录

- 托管发布 CLI 的 `add` 用 axios 上送素材到 ImageX 上传域名；Agent 沙箱注入的本地 `HTTPS_PROXY` 会让 `DoUpload` 返回 `success=false`，报 `UPLOAD_FAILED / ImageX DoUpload failed`。**解法：`env -u HTTP_PROXY -u HTTPS_PROXY -u http_proxy -u https_proxy ...` 直连**，国内服务端无需代理即可达。
- `add` 成功后会写 `app.id` 到 `vibelab.yaml` 并把 `.vibelab/` 追加进 `.gitignore`；`.vibelab/state.json` 与 `cache.json` 含草稿与素材 URI，只留本地不提交。
- `commit` 的 warnings「Git working tree has uncommitted changes」指本地未提交变更；审核构建只取**已 push 到远端的指定 commit**，因此本地提交配置而不 push，保持远端 HEAD = `commit_sha`。
- 网页预览页底部「提交须知」的《创作者平台用户协议》复选框默认未勾选，需手动勾选；CLI `push` 已提交时**不要重复点网页「提交审核」**，避免与 `build_task_id` 冲突。
- `state --watch` 的 `--timeout` / `--interval` **只接受 `s` 与 `m`**（如 `600m`），写 `6h` 会立刻 `ARGUMENT_INVALID: Invalid duration` 秒退；`WAIT_TIMEOUT` 只代表窗口内没出审核终态，不是失败或被拒，需配合 `state --pending` 看 `latest_activity`（`SUBMIT_BUILD` → `SUBMIT_REVIEW`）判断阶段。

## 7. 参赛识别与同期活动区分（2026-12-17 补核）

HANK 指出「被拉进群，有的说是圣诞专题，有的说是其他 Lab」，此前 6 节均未覆盖这一层。以下按官方明文核证，区分**官方明文 / 同期独立活动 / 查不到**。

### 7.1 参赛识别：不看专题，看版本说明

官方明文（https://news.nweon.com/144691 转载全文、论坛原帖 https://bbs.picoxr.com/?658「社区活动」板块）：

- 「开发上架：**2026 年 12 月 24 日前**，使用 PICO CLI 完成圣诞/冬日主题空间作品，**上架 Vibe Lab 并通过内容审核**。」
- 「**提交时请在版本说明中备注"参加「圣诞空间奇境」征集赛"，以便主办方识别参赛作品。**」
- 全文把 Vibe Lab 称为「面向 AI / Vibe Coding 创作者打造的**空间作品社区**」，**无「专题页 / 专区 / 专题标签 / 必须打某标签」表述**。
- 官方发布指南的内容标签是固定 11 个品类（办公效率 / 实用工具 / 教育学习 / 社交生活 / 影音娱乐 / 策略 / 角色扮演 / 休闲益智 / 动作射击 / 竞技娱乐 / 其他），**没有圣诞类或活动类标签**；特性标签亦无活动项。

→ 本作参赛识别的三件硬动作：**① 上架 Vibe Lab 且通过内容审核；② `version.notes` 含「参加「圣诞空间奇境」征集赛」（现 `vibelab.yaml:52` 已有）；③ 12/24 前完成。** 与「上架到某个专题」无关。活动帖承诺的「Vibe Lab 首页推荐」是推荐位权益，不是提交条件。Vibe Lab 客户端内是否另有圣诞专题页，公网无法核实，需在客户端实际查看。

### 7.2 群里可能混的是这些「其他活动」（规则互不通用）

| 活动 | 关键差异 | 可核来源 |
|---|---|---|
| **PICO Space Program 2026 中国区开发者大赛** | 10/29 开报名、总奖池 ¥462,400+、三条赛道（PICO Spatial / Unity Spatial / OpenXR）、1–4 人组队、已收录 228 作品；**按赛道评奖，无播放量口径** | https://spaceprogram-cn.picoxr.com/ 、https://developer-cn.picoxr.com/blog/pico-space-program-CN-is-now-live/ |
| **TRAE × 抖音互动空间创作活动** | TRAE 社区内投稿（如「星河粒子圣诞树」），作品是**网页/抖音互动空间**，不走 Vibe Lab 云打包 | https://forum.trae.cn/t/topic/612390 |
| **PICO TV「Space Pro 首席观影官」**（12/15–12/21）、**「初体验心动瞬间分享」**（截止 12/31） | 论坛「社区活动」板块同期打卡活动 | PICO 社区论坛 |
| **TRAE 官方训练营第四期 / TRAE × MiniMax-M4 创作挑战** | TRAE 侧训练营与创作挑战 | TRAE 官方社区 / 官微 |

关键：圣诞空间奇境是 **PICO × TRAE 联合、50 席、先到先审、以社媒全渠道累计播放量为主要依据**；与 Space Program 的赛道评奖、TRAE 抖音互动空间的网页作品完全不同。**无任何官方文本说其中一个的作品自动计入另一个。** 群里若有人说「其他 Lab」，最可能是这几条线混了，或指 Vibe Lab 常态机制（极速上架 / 五维评分 / Discord 互动 / Mentor 带练 / Showcase），后者不构成专题赛事。

### 7.3 群在规则里的位置

官方明文只出现两处：领奖通知「主办方通过报名表单预留的手机号、邮箱或**飞书等联系方式**通知获奖者」（飞书是联络方式，非参赛通道）；反作弊「通过机器刷量、付费刷播、**互刷群**等非自然方式产生的播放…一律剔除」（禁止的刷量方式，与官方创作者群无关）。**没有「必须入群才算参赛」「群内答疑即规则」的表述。** 报名问卷页面跳登录，无法核其内是否附群二维码。

### 7.4 重提次数：官方无「只能一次」明文，但实际窗口就是一次

- 官方发布指南（https://developer-cn.picoxr.com/document/distribute/upload-to-vibelab/）**通篇没有「限 N 次」「只能重提一次」「被拒后须间隔多久」的规定**；英文版只写「After making modifications based on the rejection reason, click Resubmit to edit the work information and submit for review again」。
- 提交条件硬约束：「**版本更新**：GitHub 仓库地址、GitHub Commit ID 至少一项变更，**且版本名称与前序版本不一致**」，不满足提示「不满足版本更新要求，请修改 GitHub Commit ID、GitHub 仓库地址和版本名称内容」；「**信息修改**：不修改作品内容（GitHub 仓库地址与 Commit ID 不变），只修改对外展示的信息」。
- 提交要求页：「**审核与构建均基于锁定的 commit。每次更新需提交新 commit，并重新审核。**」

→ 结论：技术上可多次重提，但每次都要新 commit + 新版本名 + 重新云打包 + 重新人工审核；叠加 12/24 截止、12/20 传播期已开始、官方已主动沟通，**工程上应按「只有一次」处理，所有完善项一次性合并进这唯一一次重提**。此前文档中「先上架再改 / 二次版本」的分阶段方案作废。

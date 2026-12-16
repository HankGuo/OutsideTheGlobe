# 提交物料文案（Vibe Lab / 报名问卷 / 社媒）

> 字段按《PICO Vibe Lab 平台作品发布指南（中国大陆）》字符上限写好，可直接复制。
> 参赛身份为个人；不含任何公司项目、客户信息与内网细节。
> **口径底线**：只写当前工程已实现的功能。未实证或未落地项一律不写进发布表单与版本说明；报名问卷的「参赛构想」字段可写规划，但须明确是构想。
> 规则原文与逐条合规判定见 `docs/rule-compliance.md`。

## 1. 作品基本信息（发布表单）

| 字段 | 值 |
| --- | --- |
| 作品名称 | 一颗装不下客厅的雪球（≤50 字符） |
| 一句话简介 | 摇醒落在桌上的雪球，里面的冬日小镇长满你的客厅（≤80 字符） |
| 技术栈 | Android Spatial |
| 内容分类 | 应用 |
| 特性标签 | 混合现实 / 手势互动 / 空间感知（工程已接入 `detectSpatialTapGesture`、`CollisionComponent`、`PlaneTrackingManager`；真机手势复验待办） |
| 内容标签 | 影音娱乐 / 休闲益智 |
| 版本名称 | V2.0.0 |
| AI IDE / 创作工具 | custom（表单「其他/自定义」；只写实际使用的类别，不写宿主产品名） |
| 主要 AI 模型 | Claude Opus（只写模型名） |
| GitHub 仓库地址 | https://github.com/HankGuo/OutsideTheGlobe |
| 仓库可见性 | 公开 |

## 2. 应用简介（≤1000 字符，支持 Markdown）

```markdown
# 一颗装不下客厅的雪球

雪球是世界的容器。每一间真实房间，都是某一枚雪球里的微缩景。

打开作品，雪球会寻找并落到你面前的真实桌面。点击或捏合它摇醒里面的冬天：雪点涡旋、暖光亮起、球壳散开，球内的微缩雪村长成真实尺度，铺满你的客厅。最后镜头收束，铭牌出现——你的客厅，也是一枚雪球。

## 当前版本怎么体验

1. 打开作品，进入混合现实 Full Space，雪球落到真实桌面（未检测到平面时用默认落点）。
2. 点击/捏合雪球，或按场景铭牌上的「摇醒它」。
3. 摇醒 → 溢出 → 反转，五个阶段依次推进，雪粒子、动态光、球壳与双尺度场景给出对应变化。
4. 铭牌「致 HANK · 2026 冬」，按「再来一次」重玩；5 秒无人操作自动演示一遍。

## 视觉与资产

冷青液态玻璃 + 深空墨 + 琥珀窗光。PBR 透明球壳（不写深度、显式透明排序、单面剔除）；三盏动态光；GPU 雪粒子（球形体积发射 + 涡旋 + 加色混合）；场景绑定的中文铭牌与按钮。球内与房间各用一份 PICO SGS 生成的微缩冬日雪村，另有一盏 Poly Haven CC0 摄影测量黄铜提灯。许可与生成参数见工程 docs/asset-licenses.md。

## 创作方式

AI 编程工具 + PICO CLI 开发，PICO Spatial SDK 6.3.4（Kotlin + SpatialUI），PICO Emulator 完成调试与画面验证。
```

## 3. 版本说明（≤1000 字符，必填）

```text
参加「圣诞空间奇境」征集赛。

V2.0.0：从自动循环演示重做为可交互作品。改为 DefaultStage（Full Space / Mixed），接入 PlaneTrackingManager 平面检测落球；雪球本体加 CollisionComponent + InteractableComponent + HoverEffectComponent 与 detectSpatialTapGesture；AttachmentPanel 提供场景绑定的中文铭牌、阶段文案与操作按钮；五阶段状态机（落球 / 待摇醒 / 摇醒 / 溢出 / 反转）+ 5 秒无操作展台兜底；球内微缩世界与地面真实尺度世界双布局交叉切换。

真实资产：PICO SGS text_to_3d 生成的微缩冬日雪村（已修 PBR 材质与 sampler）、Poly Haven CC0 摄影测量黄铜提灯（已剥离 SDK 不支持的透射扩展）；原创 15 秒环境音 + 铃铛音轨。技术栈：PICO Spatial SDK 6.3.4（Kotlin + SpatialUI）、PICO CLI 1.0.0、PICO Emulator。作品与视频为原创组合，第三方资产仅使用 CC0 素材，许可记录见 docs/asset-licenses.md。
```

## 4. 报名问卷文案

**创作者昵称/姓名**：HANK

**参赛构想**（用于「参赛构想 / 作品介绍」类字段；此处可写规划，但须标明是构想）：

```text
《一颗装不下客厅的雪球》：反过来的一颗雪球。今年圣诞流行的格式是「把人缩小放进玻璃球」，而 PICO 官方演示《掉进客厅的兔子洞》证明真实房间被魔法改写最能打动人。本作把两者合并并反转——雪球落在真实桌面，摇醒后球内冬日世界溢出铺满房间，最后镜头拉远，房间本身成了球里的微缩模型。

已实现：DefaultStage Full Space、平面检测落球、手势命中与场景绑定按钮、五阶段状态机与展台自动演示、双尺度布局、PBR 液态玻璃球壳、三盏动态光、GPU 涡旋雪粒子、PICO SGS 生成的微缩冬日雪村 + CC0 摄影测量提灯、原创音轨、中文铭牌叙事，可在 PICO Emulator 稳定构建与运行，全套物料来自模拟器真机画面。

下一步构想（尚未落地/待真机复核）：空间音频、HDRI/IBL 环境光、真机确认平面检测落点与捏合回调、每人不同的铭牌与落点。

传播设计对应规则的二创归集口径：固定开场、固定结尾与配色保证「可识别」；铭牌名字、房间落点与日期可替换，保证「每人不同」，让体验者有理由发布自己的那一条。

实现方式：PICO Spatial SDK（Kotlin + SpatialUI）+ PICO CLI + PICO Emulator，无头显也能完成开发、调试、上架与出片（规则明确「作品上传全程在电脑端完成，无需头显」）。
```

**过往作品/能力介绍**（用于「过往 Demo 或作品介绍」类字段）：

```text
10 年产研背景，AI Native 全栈开发者。独立开发并上线过微信小程序（约 100 用户）、多个 Web/H5 应用与数据可视化系统、付费 key 制内容站点（Vite + React + TS + Hono / Cloudflare Workers + D1）、以及 Remotion / Motion Canvas 生成的演示视频。熟练使用 AI 编程工具完成从需求到构建到部署的全链路交付，具备 Java 17 / Gradle / Android 生态底子与 Jetpack Compose 相近的声明式 UI 经验。技术公众号「算力白肉」主理人，社区 Meetup 分享者。
```

## 4b. 联系方式（2026-12-16 用户提供）

| 项 | 值 | 用途 |
| --- | --- | --- |
| 手机号 | 18602840605 | 报名问卷字段 2（必填），已填并成功提交 |
| 微信号 | 18602840605 | 报名问卷字段 3，已填并成功提交 |
| 邮箱 | 18602840605@163.com | 参赛联系邮箱；报名问卷无邮箱字段 |

> Vibe Lab 已提交版本的 `version.contact_email` 仍是 `guohao.hank@gmail.com`（取自 git config）。要换成 163 邮箱需改 `vibelab.yaml` 后重跑 `add → commit → push`，**会重新触发云打包与内容审核**。当前版本已通过云打包、正在内容审核，故本次未改动；待审核出结果或确需重提时再换。

## 5. 社媒主片文案与话题

**主片标题（15 秒竖屏）**：我在客厅里摇醒了一颗雪球，然后它把房间装了进去

```text
#PICO×TRAE圣诞空间奇境# #VibeCoding# #PICOSpacePro# #MR#
```

## 6. 素材规格（官方发布指南）—— 真机画面

| 项 | 规格 | 文件 | 状态 |
| --- | --- | --- | --- |
| 作品图标 | png ≤4MB，1024×1024 | `assets/icon-1024x1024.png`（530KB） | 已备 |
| 宣传海报 | png ≤5MB，16:9，2560×1440 | `assets/poster-2560x1440.png`（1.4MB） | 已备 |
| 详情页截图 ×3 | png ≤5MB/张，16:9，2560×1440 | `assets/screenshot-{1,2,3}-2560x1440.png`（1.6–1.7MB / 张） | 已备 |
| 详情页视频 | mp4 ≤500MB，1080p | `assets/detail-15s-1080p.mp4`（1920×1080 / 15s / 1.9MB / H.264 + AAC） | 已备 |
| 社媒主片 | 9:16 竖屏 | `assets/main-15s-vertical.mp4`（720×1280 / 9:16 / 15s / 1.5MB / H.264 + AAC） | 已备 |

> 物料来自 `pico-cli capture screenshot --spatial` / `capture record` 的 PICO 模拟器真机画面（VST 客厅背景 + SGS 生成雪村 + CC0 提灯 + 中文铭牌），**不含 WebGL 原型的 UI 文字、进度条与控件**；两支视频带 `tools/make_audio.py` 生成的原创 15 秒环境音 + 铃铛音轨。
> 当前 M1 模拟器 `capture record` 易在 1.8–3.5s 提前结束，主用 `--spatial` 连拍 30 帧，按青色球壳面积排成「小 → 大 → 小」叙事序列后插帧合成视频；重出命令：`python3 tools/make_spatial_assets.py /tmp/otg-frames`（详见 README）。

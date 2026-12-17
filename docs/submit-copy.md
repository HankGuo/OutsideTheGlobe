# 提交物料文案与发布核对表（V3.0.0）

> 对应赛事：**PICO × TRAE「圣诞空间奇境」Vibe Coding 空间作品征集赛**
> 身份口径：个人参赛；公开内容不含真实姓名、手机号/微信号、在职公司项目或内网细节。

## 1. Vibe Lab 作品基本信息（与 `vibelab.yaml` 同步）

| 字段 | 值 |
| --- | --- |
| App ID | `7719607629798162459` |
| 作品名称 | `一颗装不下客厅的雪球` |
| 一句话简介 | `摇醒落在桌上的雪球，里面的冬日小镇长满你的客厅` |
| 版本名称 | `3.0.0`（与 `app/build.gradle.kts` `versionName="3.0.0"`, `versionCode=2` 一致） |
| 内容分类 / 标签 | `application` / `vibelab_server_vibe_app_tag_media_entertainment`（影音娱乐） |
| 特性标签 | `mixed_reality`、`hand_tracking` |
| 技术栈 | `android_spatial` |
| AI 工具 (`ai_tool`) | `custom` |
| AI 模型 (`ai_model`) | `Gemini 4 Neon (Antigravity) / HY4-Flash (WorkBuddy)` |
| 联系邮箱 (`contact_email`) | 见 `vibelab.yaml`（后台联系用，不写入公开文档） |
| GitHub 仓库 | `https://github.com/HankGuo/OutsideTheGlobe`（PUBLIC / `main`） |

## 2. 参赛识别必填项检查

- `version.notes` 首行保留：`参加「圣诞空间奇境」征集赛。`
- 审核说明明确列出默认图标修复路径：通过官方 `pico-cli project icon create` 重建全套 3D/SDF 图标层并经 `aapt2 dump resources` 验证。
- 创作工具如实披露：早期 WorkBuddy + HY4-Flash 起步，V3.0 由 Antigravity + Gemini 4 Neon + Nano Banana 重构；以轻松老粉口吻说明未使用 TRAE（MarsCode → 红标 TRAE → 绿标 TRAE 首批老会员找点新鲜 Vibe）。

## 3. 社媒传播主片文案（12/20 — 2027/1/5，抖音 / 小红书 / B 站 / 视频号）

- **竖屏主片文件**：`assets/main-15s-vertical.mp4`（1080×1920，15.00s，全实机画面 + 原创八音盒铃铛音轨）
- **标题建议**：我在客厅里摇醒了一颗雪球，下一秒整个房间被它装了进去 ❄️🎄
- **必填统一话题**：

```text
#PICO×TRAE圣诞空间奇境# #VibeCoding# #PICOSpacePro# #混合现实# #圣诞节#
```

## 4. 商店 6 件素材规格核验

| 项 | 文件 | 规格 | 来源 |
| --- | --- | --- | --- |
| 作品图标 | `assets/icon-1024x1024.png` | 1024×1024 PNG ≤ 4MB | Nano Banana 精绘（与 APK 内 3D/SDF 图标同源） |
| 宣传主海报 | `assets/poster-2560x1440.png` | 2560×1440 PNG ≤ 5MB | Nano Banana 严格对齐 V3.0 实机 3D 场景精绘 |
| 详情截图 1 | `assets/screenshot-1-2560x1440.png` | 2560×1440 PNG ≤ 5MB | 100% PICO Emulator 实拍（Act 2 桌面雪球摇醒） |
| 详情截图 2 | `assets/screenshot-2-2560x1440.png` | 2560×1440 PNG ≤ 5MB | 100% PICO Emulator 实拍（Act 3 圣诞小镇溢出客厅） |
| 详情截图 3 | `assets/screenshot-3-2560x1440.png` | 2560×1440 PNG ≤ 5MB | 100% PICO Emulator 实拍（Act 4 3D 巨型雪球反转穹顶） |
| 详情页视频 | `assets/detail-15s-1080p.mp4` | 1920×1080 MP4 15.00s | 100% PICO Emulator 四幕连续实拍 + 原创音轨 |

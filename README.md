# 一颗装不下客厅的雪球

在 PICO Space Pro 上，摇一摇桌上的雪球，用提灯寻找微缩雪村里的六处秘密。雪景会从桌面逐渐蔓延到房间。解锁「反转」后，再看看球里的客厅。

## 7.1.0

- 从「唤醒雪球」开始，沿着灯光探索。也可以使用「探寻下一处微光」和「进入球内反转」等面板操作。
- 可切换三种光色与三种蔓延方向。用「重定桌面」调整位置，用「初见」向朋友展示。
- 这一版采用自由探索玩法，独立保存进度。6.0 的章节与限时挑战成绩不会转为新版进度。
- 空间、手部和眼动能力依赖设备与授权。展示素材取自 PICO 模拟器。

## 构建与测试

工程使用 PICO Spatial SDK、Android SDK 35 和 Gradle 8.13。使用 JDK 17 或 21，在项目根目录执行以下命令。

```sh
./gradlew :app:testDebugUnitTest :app:assembleRelease
```

正式应用包名为 `com.hankguo.outsidetheglobe`。发布构建交由 Vibe Lab 签名。资源来源见[许可清单](docs/asset-licenses.md)。仓库内早期申报文案和历史验证文档对应旧版。

---

## Author & Links

- **HANK**（五花肉 / 算力白肉）· Chengdu AI & FDE practitioner · [aichi.food](https://aichi.food/)
- **RAYDA-TECH · 睿达技术 · 成都** · [rayda-tech.com](https://rayda-tech.com/)

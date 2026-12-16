# 第三方 / 生成式资产许可记录

对应赛事规则「参赛作品及视频须为参与者原创，不得抄袭、搬运，不得侵犯任何第三方的著作权…」。
本工程只使用 CC0 资产与官方生成链路产出，且均经过场景重构（缩放、摆位、双尺度布局、与云晶外壳/光环/粒子/动态光组合），不构成对单件模型的搬运展示。

| 资产 | 文件 | 来源 | 许可 | 获取方式 |
|---|---|---|---|---|
| Lantern_01（黄铜提灯，摄影测量） | `app/src/main/assets/models/Lantern_01.glb` | Poly Haven `https://polyhaven.com/a/Lantern_01` | **CC0 1.0 Universal**（https://polyhaven.com/license） | `https://api.polyhaven.com/files/Lantern_01` 取 1k glTF + `.bin` + 3 张 1k jpg；用 `tools/gltf_to_glb.py` 打包为自包含 GLB |
| 微缩冬日雪村（cottage） | `app/src/main/assets/models/cottage.glb` | **PICO SGS CLI** `text_to_3d`（官方生成链路，账户积分消耗 150） | 官方 SGS 生成产出，按 PICO 平台生成内容条款使用；非第三方商业模型搬运 | 见下方「cottage 详情」 |

## Lantern_01 详情
- 原始文件：`Lantern_01_1k.gltf`、`Lantern_01.bin`、`textures/Lantern_01_brass_{arm,nor_gl,diff}_1k.jpg`
- 材质：`Lantern_01_brass`、`Lantern_01_glass`（`KHR_materials_transmission`）
- 2 mesh / 2 node / 4 image / 11 bufferView
- 打包产物：1,418,540 bytes，GLB 2.0；随后剥离 `KHR_materials_transmission` 并把玻璃改成 `BLEND` + 双面 + 冷白低 alpha，产物 1,418,524 bytes
- 工程内不压缩：见 `app/build.gradle.kts` 的 `androidResources.noCompress += "glb"`

## cottage 详情（生成式资产记录）
- 任务：`d065aa94-e80f-4cb2-a32b-7224712b8338`，`task_type=text_to_3d`，模型 `Rodin-2.5-Extreme-Low`，`status=succeeded`
- Prompt 要点：微缩冬日小屋 / 雪覆盖的木屋村落、暖黄窗光、等距构图、适合放进圣诞雪球（生成式，非拷贝他人模型）
- 原始产物：2,979,832 bytes，GLB 2.0，1 mesh / 1 PBR 材质 / 3 张 JPEG（diffuse / orm / normal）/ 30,622 顶点，无扩展
- SDK 兼容修复（`tools/fix_sgs_glb.py`）：`metallicFactor=1.0 → 0.0`、`roughnessFactor=1.0 → 0.85`、移除 `metallicRoughnessTexture`、补 `samplers`；产物 2,979,908 bytes，二进制 chunk 未改动
- 工程内双尺度使用：球内 `MINI_SCALE=0.022`、房间 `ROOM_SCALE=0.85`，两份独立加载，均由外层 holder 承载缩放（SDK GLB loader 会覆盖加载节点自身 transform）

## 原创部分
- 场景结构、状态机、阶段文案、铭牌、交互、程序化云晶外壳/光环/粒子/动态光、海报排版
- `app/src/main/assets/audio/winter_loop.wav`：`tools/make_audio.py` 程序化合成的 15 秒环境音 + 铃铛，无采样素材

## 后续新增资产的规则
1. 只用 CC0 / CC-BY（需署名）/ 官方生成链路明确可商用的资产，逐个核 LICENSE 与平台条款。
2. 每次新增在本表追加一行，记录来源 URL、许可、获取方式；生成式资产记录 prompt、模型、任务 ID 与条款。
3. 不使用来源不明、抓取自商业商店、或要求「仅限个人/非商用」的模型。
4. 生成式资产同样需要核 SDK 兼容性（材质扩展、sampler、单位），修复脚本一并入库。

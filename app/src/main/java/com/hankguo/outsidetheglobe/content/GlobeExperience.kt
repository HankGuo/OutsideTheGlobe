package com.hankguo.outsidetheglobe.content

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.DrawOrderGroup
import com.pico.spatial.core.ecs.DrawOrderGroupComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.ImageBasedLightComponent
import com.pico.spatial.core.ecs.ImageBasedLightReceiverComponent
import com.pico.spatial.core.ecs.ImageBasedLightSource
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.ecs.ParticleComponent
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.SpotLightComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.particle.ParticleBlendingMode
import com.pico.spatial.core.ecs.particle.ParticleEmissionLocation
import com.pico.spatial.core.ecs.particle.ParticleEmitterShape
import com.pico.spatial.core.ecs.particle.ParticleEmitterShapeType
import com.pico.spatial.core.ecs.particle.ParticleFloatVaryingProperty
import com.pico.spatial.core.ecs.particle.ParticleSimulation
import com.pico.spatial.core.ecs.particle.ParticleSpace
import com.pico.spatial.core.ecs.particle.ParticleVaryingPropertyType
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.ImageBasedLightingGenerationOption
import com.pico.spatial.core.ecs.resource.ImageBasedLightingSampleQuality
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureColorSpace
import com.pico.spatial.core.ecs.resource.TextureEncoding
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 《一颗装不下客厅的雪球》/ Outside the Globe —— V4.0 穆拉诺水晶空间装置版。
 *
 * 四幕完整 MR 体验：
 * 1. 落球（PLACING / IDLE）：雕花胡桃木黄铜底座 + 透明光学玻璃球 + 暖灯微缩雪村 + 球内雪落；
 * 2. 摇醒（SHAKE）：点击雪球或按钮触发晃动、八音盒铃铛空间音效、球内暖光渐亮与雪涡翻涌；
 * 3. 溢出（OVERFLOW）：真实尺度圣诞树（2.15m）、雪村、等比例黄铜提灯与 CC0 雪地铺满客厅；
 * 4. 反转（REVEAL）：2.70m 穆拉诺冰霜蕨叶水晶穹顶在头顶绽放，客厅实体保持 100% 实心无鬼影。
 */
private const val LOG_TAG = "OutsideTheGlobe"
private const val SPATIAL_DATA_PERMISSION = "com.picovr.permission.SPATIAL_DATA"

// 默认雪球底座底面落点：拉近到更亲密的桌面尺度，强化“小雪球 → 满客厅”反差
private val DEFAULT_TABLE_ANCHOR = Vector3(-0.04f, 0.22f, -1.08f)
private val OVERFLOW_GLOBE_ANCHOR = Vector3(-0.88f, 0.04f, -1.62f)

// 雪球光学比例（底座宽 42cm，玻璃球直径 48cm，拉开与客厅大世界的尺度反差）
private const val PEDESTAL_SCALE = 0.42f
private const val PEDESTAL_TOP_Y = 0.192f
private const val MINI_VILLAGE_SCALE = 0.38f
private const val GLOBE_RADIUS = 0.240f
private const val GLOBE_CENTER_Y = 0.340f

// 客厅真实尺度布局（修正提灯过大的“小人国”错位，扩大雪地半径并拉开双树环抱感）
private const val ROOM_FLOOR_Y = 0.02f
private const val ROOM_VILLAGE_SCALE = 2.08f
private const val ROOM_TREE_MAIN_SCALE = 2.15f
private const val ROOM_TREE_SIDE_SCALE = 1.78f
private const val ROOM_LANTERN_SCALE = 0.78f // 0.294m * 0.78 ≈ 22.9cm，真实手持马灯比例

// 分离灯实体后，三种照明会同时生效。按各灯的物理单位衰减，保留三套氛围的相对强弱。
private const val KEY_GAIN = 0.018f
private const val FILL_GAIN = 0.16f
private const val RIM_GAIN = 0.40f

private fun varying(value: Float) =
    ParticleFloatVaryingProperty(ParticleVaryingPropertyType.CONSTANT, value, 0f)

private fun Entity.transform(): TransformComponent? = components[TransformComponent::class.java]
private fun Entity.setScale(s: Float) = transform()?.setScaleVector(Vector3(s))
private fun Entity.setScale(x: Float, y: Float, z: Float) = transform()?.setScaleVector(Vector3(x, y, z))
private fun Entity.setPos(v: Vector3) = transform()?.setPosition(v)
private fun Entity.setPos(x: Float, y: Float, z: Float) = setPos(Vector3(x, y, z))
private fun Entity.setEuler(pitch: Float, yaw: Float, roll: Float) =
    transform()?.setEulerAngles(EulerAngles(pitch, yaw, roll))

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private suspend fun <T> safeLoad(label: String, loader: suspend () -> T): T? =
    try {
        loader()
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        Log.e(LOG_TAG, "Failed to load $label: ${t.message}", t)
        null
    }

private fun Entity.bindIblRecursively(iblEntity: Entity) {
    runCatching {
        components.set(
            ImageBasedLightReceiverComponent::class.java,
            ImageBasedLightReceiverComponent(iblEntity),
        )
    }
    for (child in getChildren()) {
        child.bindIblRecursively(iblEntity)
    }
}

/**
 * 作用域内的场景控制器（替代旧版进程级全局单例），负责全部 ECS 实体、材质与资源的创建与释放。
 */
private class SceneRig {
    var ready = false
    var disposed = false

    val sceneRoot = Entity().apply { setName("SceneRoot") }
    val globeRoot = Entity().apply { setName("GlobeRoot") }
    val miniWorldRoot = Entity().apply { setName("MiniWorldRoot") }
    val roomWorldRoot = Entity().apply { setName("RoomWorldRoot") }
    val reversalDomeRoot = Entity().apply { setName("ReversalDomeRoot") }
    val iblEntity = Entity().apply { setName("ChristmasStudioIBL") }
    val ambientAudioEntity = Entity().apply { setName("AmbientAudioHost") }

    var glassDome: Entity? = null
    var brassCollar: Entity? = null
    var globeSnowEntity: Entity? = null
    var roomSnowEntity: Entity? = null
    var outerSnowEntity: Entity? = null
    var reversalShell: Entity? = null
    var snowFloorPad: Entity? = null

    var pedestalHolder: Entity? = null
    var miniVillageHolder: Entity? = null
    var roomVillageHolder: Entity? = null
    var roomTreeMainHolder: Entity? = null
    var roomTreeSideHolder: Entity? = null
    var roomLanternHolder: Entity? = null

    var globeHitEntity: Entity? = null
    var treeHitEntity: Entity? = null
    var lanternHitEntity: Entity? = null

    var glassDomeMat: PhysicallyBasedMaterial? = null
    var reversalGlassMat: UnlitMaterial? = null
    var reversalGoldMat: PhysicallyBasedMaterial? = null

    var keyDirLight: DirectionalLightComponent? = null
    var hearthPointLight: PointLightComponent? = null
    var accentSpotLight: SpotLightComponent? = null
    var lightRigEntity: Entity? = null

    var globeParticles: ParticleComponent? = null
    var globeSnowSim: ParticleSimulation? = null
    var roomParticles: ParticleComponent? = null
    var roomSnowSim: ParticleSimulation? = null
    var outerParticles: ParticleComponent? = null

    var globeOpacity: OpacityControllerComponent? = null
    var roomOpacity: OpacityControllerComponent? = null
    var reversalOpacity: OpacityControllerComponent? = null

    var iblTexture: TextureResource? = null
    var snowDiffTex: TextureResource? = null
    var snowNormTex: TextureResource? = null
    var snowRoughTex: TextureResource? = null
    var frostDomeTex: TextureResource? = null
    var snowflakeTex: TextureResource? = null
    var snowGroundMat: PhysicallyBasedMaterial? = null
    var iblReady = false

    val audio = SpatialAudioController()

    // 记录已提交的状态，静止时不向空间运行时重复写入同一个值。
    var lastArrival = Float.NaN
    var lastOverflow = Float.NaN
    var lastReveal = Float.NaN
    var lastRoomOpacity = 0f
    var lastMood: LightingMood? = null
    var lastEnergy = Float.NaN
    var lastVortex = Float.NaN
    var globeRate = 95
    var roomRate = 0
    var outerRate = 0

    @Volatile
    var targetAnchor: Vector3 = DEFAULT_TABLE_ANCHOR
    var currentAnchor: Vector3 = DEFAULT_TABLE_ANCHOR

    @Volatile
    var planeFound = false

    fun destroyAll() {
        if (disposed) return
        disposed = true
        ready = false
        audio.release()
        runCatching { sceneRoot.destroy(true) }
        runCatching { iblTexture?.close() }
        runCatching { snowDiffTex?.close() }
        runCatching { snowNormTex?.close() }
        runCatching { snowRoughTex?.close() }
        runCatching { frostDomeTex?.close() }
        runCatching { snowflakeTex?.close() }
        iblTexture = null
        snowDiffTex = null
        snowNormTex = null
        snowRoughTex = null
        frostDomeTex = null
        snowflakeTex = null
        snowGroundMat = null
    }
}

@Composable
fun GlobeExperience() {
    val context = LocalContext.current
    val story = remember { StoryController() }
    val rig = remember { SceneRig() }
    var uiTick by remember { mutableIntStateOf(0) }
    val panelSize = panelSize(365.dp, Dp.Unspecified)

    val onEnter: (Act) -> Unit = remember {
        { act ->
            Log.i(LOG_TAG, "GlobeAct $act")
            when (act) {
                Act.SHAKE -> rig.audio.playShakeChime()
                Act.OVERFLOW, Act.REVEAL -> rig.audio.playBloomChord()
                else -> Unit
            }
            uiTick++
        }
    }

    // 1. 叙事和渲染共用帧时钟。仅在入幕或交互后刷新面板。
    LaunchedEffect(Unit) {
        var lastFrameNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                val dtSec = if (lastFrameNs == 0L) 0f else
                    ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastFrameNs = frameNs
                if (rig.ready && !rig.disposed) {
                    story.advanceSmooth(dtSec, onEnter)
                    updateSceneFrame(rig, story, dtSec)
                }
            }
        }
    }

    // 2. SPATIAL_DATA 权限检查 + PlaneTrackingManager 安全订阅与释放
    DisposableEffect(Unit) {
        val isSubscribed = AtomicBoolean(true)
        var planeSub: Cancellable? = null

        val hasSpatialPerm = ContextCompat.checkSelfPermission(
            context,
            SPATIAL_DATA_PERMISSION,
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasSpatialPerm) {
            context.findActivity()?.let { act ->
                runCatching {
                    ActivityCompat.requestPermissions(act, arrayOf(SPATIAL_DATA_PERMISSION), 1001)
                }.onFailure { err ->
                    Log.w(LOG_TAG, "Spatial permission prompt skipped: ${err.message}")
                }
            }
        }

        planeSub = runCatching {
            PlaneTrackingManager.subscribeAnchorUpdate { update ->
                if (!isSubscribed.get() || rig.planeFound) return@subscribeAnchorUpdate
                if (update.event != AnchorUpdate.Event.ADDED &&
                    update.event != AnchorUpdate.Event.UPDATED &&
                    update.event != AnchorUpdate.Event.LOADED
                ) return@subscribeAnchorUpdate

                val anchor = update.anchor
                val isHorizontalUp = anchor.planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD
                val isValidSurface = anchor.semantics == SemanticLabelType.TABLE ||
                    anchor.semantics == SemanticLabelType.UNKNOWN
                if (!isHorizontalUp || !isValidSurface) return@subscribeAnchorUpdate

                // 修复旧版 convertPositionFrom(rawPos, self) 自己转自己的空操作 Bug
                val stagePos = anchor.transform.position

                // 地面中心和偏在视野边缘的平面不能作为桌心。继续等候合适的桌面，
                // 未找到时保留默认落点，避免将侧面的锚点硬截到茶几边沿。
                if (stagePos.x !in -0.32f..0.32f ||
                    stagePos.z !in -1.85f..-0.85f ||
                    stagePos.y !in 0.18f..0.95f
                ) return@subscribeAnchorUpdate
                rig.targetAnchor = stagePos
                rig.planeFound = true
            }
        }.onFailure { err ->
            Log.w(LOG_TAG, "PlaneTracking subscribe unavailable: ${err.message}")
        }.getOrNull()

        runCatching { PlaneTrackingManager.start() }
            .onFailure { err -> Log.w(LOG_TAG, "PlaneTracking start skipped: ${err.message}") }

        onDispose {
            isSubscribed.set(false)
            runCatching { planeSub?.cancel() }
            runCatching { PlaneTrackingManager.stop() }
            rig.destroyAll()
        }
    }

    // 3. 同步纹理读取放在 IO 线程，GLB 使用挂起接口。材质绑定和实体操作留在主线程。
    LaunchedEffect(Unit) {
        while (!rig.ready) withFrameNanos { }

        coroutineScope {
            val hdrJob = async(Dispatchers.IO) {
                safeLoad("christmas_studio_1k.hdr") {
                    val opt = ImageBasedLightingGenerationOption().apply {
                        name = "ChristmasStudioIBL"
                        textureEncoding = TextureEncoding.LINEAR
                        colorSpace = TextureColorSpace.SRGB
                        desiredCubemapFaceSize = 256L
                        sampleQuality = ImageBasedLightingSampleQuality.NORMAL
                    }
                    TextureResource.load("env/christmas_studio_1k.hdr", LoadType.FROM_ASSETS, opt)
                }
            }
            val frostJob = async(Dispatchers.IO) {
                safeLoad("textures/frost_dome_360.jpg") {
                    TextureResource.load("textures/frost_dome_360.jpg", LoadType.FROM_ASSETS)
                }
            }
            val snowflakeJob = async(Dispatchers.IO) {
                safeLoad("textures/snowflake_crystal.png") {
                    TextureResource.load("textures/snowflake_crystal.png", LoadType.FROM_ASSETS)
                }
            }
            val snowDiffJob = async(Dispatchers.IO) {
                safeLoad("textures/snow_02_diff_1k.jpg") {
                    TextureResource.load("textures/snow_02_diff_1k.jpg", LoadType.FROM_ASSETS)
                }
            }
            val snowNormJob = async(Dispatchers.IO) {
                safeLoad("textures/snow_02_nor_gl_1k.jpg") {
                    TextureResource.load("textures/snow_02_nor_gl_1k.jpg", LoadType.FROM_ASSETS)
                }
            }
            val snowRoughJob = async(Dispatchers.IO) {
                safeLoad("textures/snow_02_rough_1k.jpg") {
                    TextureResource.load("textures/snow_02_rough_1k.jpg", LoadType.FROM_ASSETS)
                }
            }
            val pedestalJob = async {
                safeLoad("models/globe_pedestal.glb") { Entity.loadSuspend("asset://models/globe_pedestal.glb") }
            }
            val miniVillageJob = async {
                safeLoad("models/christmas_village.glb (mini)") { Entity.loadSuspend("asset://models/christmas_village.glb") }
            }
            val roomVillageJob = async {
                safeLoad("models/christmas_village.glb (room)") { Entity.loadSuspend("asset://models/christmas_village.glb") }
            }
            val treeMainJob = async {
                safeLoad("models/christmas_tree.glb (main)") { Entity.loadSuspend("asset://models/christmas_tree.glb") }
            }
            val treeSideJob = async {
                safeLoad("models/christmas_tree.glb (side)") { Entity.loadSuspend("asset://models/christmas_tree.glb") }
            }
            val lanternJob = async {
                safeLoad("models/Lantern_01.glb") { Entity.loadSuspend("asset://models/Lantern_01.glb") }
            }

            // (a) 挂载 HDRI IBL
            hdrJob.await()?.let { hdrTex ->
                if (!rig.disposed) {
                    rig.iblTexture = hdrTex
                    runCatching {
                        rig.iblEntity.components.set(
                            ImageBasedLightComponent::class.java,
                            ImageBasedLightComponent(ImageBasedLightSource.Single(hdrTex), 2.10f),
                        )
                        rig.iblReady = true
                        rig.globeRoot.bindIblRecursively(rig.iblEntity)
                        rig.roomWorldRoot.bindIblRecursively(rig.iblEntity)
                    }.onFailure { err -> Log.w(LOG_TAG, "IBL attach fallback: ${err.message}") }
                }
            }

            // (b) 挂载穆拉诺冰霜蕨叶穹顶贴图（纯黑底加法混合）
            frostJob.await()?.let { frostTex ->
                if (!rig.disposed) {
                    rig.frostDomeTex = frostTex
                    runCatching {
                        rig.reversalGlassMat?.setBaseColorTexture(frostTex)
                        rig.reversalGlassMat?.setOpacity(0.72f * story.revealMix)
                    }
                        .onFailure { err -> Log.w(LOG_TAG, "Frost dome texture fallback: ${err.message}") }
                }
            }

            // (c) 挂载六角冰晶雪花粒子精灵贴图
            snowflakeJob.await()?.let { flakeTex ->
                if (!rig.disposed) {
                    rig.snowflakeTex = flakeTex
                    runCatching {
                        rig.globeSnowSim?.material?.baseColorMap = flakeTex
                        rig.roomSnowSim?.material?.baseColorMap = flakeTex
                        rig.outerParticles?.mainSimulation?.material?.baseColorMap = flakeTex
                    }.onFailure { err -> Log.w(LOG_TAG, "Snowflake sprite fallback: ${err.message}") }
                }
            }

            // (d) 异步绑定雪地 PBR 贴图
            val sDiff = snowDiffJob.await()
            val sNorm = snowNormJob.await()
            val sRough = snowRoughJob.await()
            if (!rig.disposed) {
                rig.snowGroundMat?.apply {
                    sDiff?.let { rig.snowDiffTex = it; runCatching { setBaseColorTexture(it) } }
                    sNorm?.let { rig.snowNormTex = it; runCatching { setNormalTexture(it); setNormalScale(0.60f) } }
                    sRough?.let { rig.snowRoughTex = it; runCatching { setRoughnessTexture(it) } }
                }
            }

            // (e) 雕花胡桃木+黄铜铭牌雪球底座
            pedestalJob.await()?.let { model ->
                if (!rig.disposed) {
                    val holder = Entity().apply { setName("PedestalHolder") }
                    holder.setScale(PEDESTAL_SCALE)
                    holder.setPos(0f, 0f, 0f)
                    holder.setEuler(0f, 42f, 0f)
                    holder.addChild(model)
                    rig.globeRoot.addChild(holder)
                    rig.pedestalHolder = holder
                    if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
                }
            } ?: run {
                if (!rig.disposed) {
                    val fallbackMat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                        setBaseColor(Color4(0.18f, 0.11f, 0.08f, 1f))
                        setRoughness(0.32f)
                        setMetallic(0.10f)
                    }
                    val fallbackBase = ModelEntity(MeshResource.createCylinder(0.14f, 0.16f), fallbackMat)
                    fallbackBase.setPos(0f, 0.07f, 0f)
                    rig.globeRoot.addChild(fallbackBase)
                }
            }

            // (f) 球内微缩圣诞雪村
            miniVillageJob.await()?.let { model ->
                if (!rig.disposed) {
                    val holder = Entity().apply { setName("MiniVillageHolder") }
                    holder.setScale(MINI_VILLAGE_SCALE)
                    holder.setPos(0f, 0f, 0f)
                    holder.setEuler(0f, -35f, 0f)
                    holder.addChild(model)
                    rig.miniWorldRoot.addChild(holder)
                    rig.miniVillageHolder = holder
                    if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
                }
            }

            // (g) 客厅圣诞雪村
            roomVillageJob.await()?.let { model ->
                if (!rig.disposed) {
                    val holder = Entity().apply { setName("RoomVillageHolder") }
                    // 让高出雪地约 12cm 的雪村底盘退到提灯后方，保留灯脚与命中体对齐。
                    holder.setPos(-0.08f, 0.03f, -2.78f)
                    holder.setScale(ROOM_VILLAGE_SCALE)
                    holder.setEuler(0f, -32f, 0f)
                    holder.addChild(model)
                    rig.roomWorldRoot.addChild(holder)
                    rig.roomVillageHolder = holder
                    if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
                }
            }

            // (h) 客厅主圣诞树（右侧稍近，增强 180° 环抱感）
            treeMainJob.await()?.let { model ->
                if (!rig.disposed) {
                    val holder = Entity().apply { setName("RoomTreeMainHolder") }
                    holder.setPos(1.26f, 0.03f, -2.38f)
                    holder.setScale(ROOM_TREE_MAIN_SCALE)
                    holder.setEuler(0f, -20f, 0f)
                    holder.addChild(model)
                    rig.roomWorldRoot.addChild(holder)
                    rig.roomTreeMainHolder = holder
                    if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
                }
            }

            // (i) 左侧伴生雪松圣诞树
            treeSideJob.await()?.let { model ->
                if (!rig.disposed) {
                    val holder = Entity().apply { setName("RoomTreeSideHolder") }
                    holder.setPos(-1.34f, 0.03f, -2.45f)
                    holder.setScale(ROOM_TREE_SIDE_SCALE)
                    holder.setEuler(0f, 28f, 0f)
                    holder.addChild(model)
                    rig.roomWorldRoot.addChild(holder)
                    rig.roomTreeSideHolder = holder
                    if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
                }
            }

            // (j) 等比例复古黄铜提灯（高 ~23cm，不再比木屋一楼还高）
            lanternJob.await()?.let { model ->
                if (!rig.disposed) {
                    val holder = Entity().apply { setName("RoomLanternHolder") }
                    holder.setPos(0.54f, 0.03f, -1.78f)
                    holder.setScale(ROOM_LANTERN_SCALE)
                    holder.setEuler(0f, -25f, 0f)
                    holder.addChild(model)
                    val flameMat = UnlitMaterial.create(BlendingMode.ADD).apply {
                        setBaseColor(Color4(1.00f, 0.78f, 0.34f, 1f))
                        setOpacity(0.95f)
                        setDepthWrite(false)
                    }
                    val flame = ModelEntity(MeshResource.createSphere(0.024f), flameMat).apply {
                        setName("LanternWarmFlame")
                        setPos(0f, 0.095f, 0f)
                    }
                    holder.addChild(flame)
                    rig.roomWorldRoot.addChild(holder)
                    rig.roomLanternHolder = holder
                    if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
                }
            }
        }

        // (k) 启动原创冬日八音盒环境音与空间交互音效
        if (!rig.disposed) {
            rig.audio.attachAndStart(rig.ambientAudioEntity, rig.globeRoot)
        }
    }

    // 4. SpatialView：直接绑定 3D 手势命中分发（修掉旧版挂在空 Box 的缺陷）
    SpatialView(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectSpatialTapGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                ) { tap ->
                    val hit = tap.targetEntity ?: return@detectSpatialTapGesture
                    when (hit) {
                        rig.treeHitEntity -> {
                            story.cycleMood()
                            rig.audio.playShakeChime()
                            uiTick++
                        }
                        rig.lanternHitEntity -> {
                            story.triggerLanternFlare()
                            story.triggerShakeBurst()
                            rig.audio.playShakeChime()
                            uiTick++
                        }
                        rig.globeHitEntity -> {
                            story.advanceManually(onEnter)
                        }
                        else -> Unit
                    }
                }
            },
        update = { _, _ ->
            // 3D 连续动画已迁移到 withFrameNanos → updateSceneFrame()，此处不再重复逐帧覆盖
        },
        attachments = {
            AttachmentPanel(
                id = "story_dock",
                size = panelSize,
                alignment = AttachmentPanelComponent.Alignment.CENTER_LEFT,
            ) {
                // 在面板自己的组合中读取状态，换幕时不重建 SpatialView 的附件。
                val copy = remember(uiTick) { copyFor(story.act, story.nameplate) }
                SpatialStoryDock(
                    copy = copy,
                    moodLabel = story.mood.label,
                    autoShowcase = story.autoShowcase,
                    onPrimary = {
                        story.advanceManually(onEnter)
                    },
                    onShakeSnow = {
                        story.triggerShakeBurst()
                        rig.audio.playShakeChime()
                        uiTick++
                    },
                    onSwitchMood = {
                        story.cycleMood()
                        rig.audio.playShakeChime()
                        uiTick++
                    },
                    onSwitchNameplate = {
                        story.cycleNameplate()
                        rig.audio.playShakeChime()
                        uiTick++
                    },
                    onToggleAuto = {
                        story.toggleAutoShowcase()
                        uiTick++
                    },
                )
            }
        },
    ) { content, attachments ->
        if (!rig.ready && !rig.disposed) {
            buildInitialScene(rig)
            rig.ready = true
        }
        content.addEntity(rig.sceneRoot)
        attachments.entity("story_dock")?.let { panel ->
            panel.setPos(0.96f, 0.86f, -1.52f)
            panel.setEuler(0f, -24f, 0f)
            content.addEntity(panel)
        }
    }
}

/** 仅在发射速率变化时分配 SDK 属性，跨过零点时才开关发射器。 */
private fun ParticleComponent?.updateRate(previous: Int, rate: Int): Int {
    if (this != null && previous != rate) {
        birthRateFull = varying(rate.toFloat())
        if ((previous > 0) != (rate > 0)) isEmitting = rate > 0
    }
    return rate
}

private fun updateSceneFrame(rig: SceneRig, story: StoryController, dtSec: Float) {
    val t = story.animTimeSec
    val overflow = story.overflowMix
    val reveal = story.revealMix
    val roomChanged = rig.lastOverflow != overflow
    val domeChanged = rig.lastReveal != reveal
    val mood = story.mood
    val moodChanged = rig.lastMood != mood

    // A. 锚点收敛后停止写位置。找到桌面只改变落点，不截断落球动画。
    val target = rig.targetAnchor
    val moving = rig.currentAnchor !== target
    if (moving) {
        val a = lerp(rig.currentAnchor, target, 1f - kotlin.math.exp(-dtSec * 2.8f))
        val delta = abs(a.x - target.x) + abs(a.y - target.y) +
            abs(a.z - target.z)
        rig.currentAnchor = if (delta < 0.0001f) target else a
    }
    val arrive = story.arrival
    if (moving || roomChanged || rig.lastArrival != arrive) {
        val anchor = lerp(rig.currentAnchor, OVERFLOW_GLOBE_ANCHOR, overflow)
        rig.globeRoot.setPos(anchor.x, anchor.y + (1f - arrive) * 0.24f, anchor.z)
    }
    if (rig.lastArrival != arrive) rig.globeOpacity?.opacity = arrive
    if (roomChanged) rig.globeRoot.setScale(lerp(1f, 0.56f, overflow))
    if (roomChanged || domeChanged) {
        rig.glassDomeMat?.setOpacity(0.16f - overflow * 0.04f + reveal * 0.03f)
    }

    // B. 每次摇动从零角起振，微缩村保持独立转动。
    val shake = story.shakeAngle
    rig.globeRoot.setEuler(shake * 0.30f, sin(t * 0.28f) * 4.5f + shake * 0.42f, shake)
    rig.miniVillageHolder?.setEuler(0f, -32f + sin(t * 0.36f) * 22f, 0f)

    // C. 绕雪地中心展开，避免雪村从观察者脚下快速扫过。完全展开后回到原布局。
    val roomActive = overflow > 0.012f
    if (roomActive != (rig.lastOverflow > 0.012f)) {
        rig.roomWorldRoot.enabled = roomActive
        rig.roomSnowEntity?.enabled = roomActive
    }
    if (roomActive) {
        if (roomChanged) {
            val scale = lerp(0.20f, 1f, overflow)
            rig.roomWorldRoot.setScale(scale)
            rig.roomWorldRoot.setPos(0f, ROOM_FLOOR_Y, -2.35f * (1f - scale))
        }
        val opacity = if (story.act == Act.REVEAL) 1f else smoothStep(overflow / 0.65f)
        if (rig.lastRoomOpacity != opacity) {
            rig.roomOpacity?.opacity = opacity
            rig.lastRoomOpacity = opacity
        }
        rig.roomTreeMainHolder?.setEuler(0f, -20f + sin(t * 0.32f) * 2.2f, 0f)
        rig.roomLanternHolder?.setEuler(0f, -25f + cos(t * 0.42f) * 3.0f, 0f)
    }
    val hitEnabled = overflow > 0.45f
    if (hitEnabled != (rig.lastOverflow > 0.45f)) {
        rig.treeHitEntity?.enabled = hitEnabled
        rig.lanternHitEntity?.enabled = hitEnabled
    }

    // D. 有限角度的慢摆让霜纹留在视野边缘。两道圆环无需逐帧绕自身轴旋转。
    val revActive = reveal > 0.012f
    if (revActive != (rig.lastReveal > 0.012f)) rig.reversalDomeRoot.enabled = revActive
    if (revActive) {
        if (domeChanged) {
            rig.reversalOpacity?.opacity = reveal
            val domeGain = if (rig.frostDomeTex != null) 0.72f else 0.06f
            rig.reversalGlassMat?.setOpacity(domeGain * reveal)
        }
        rig.reversalShell?.setEuler(0f, 30f + sin(t * 0.20f) * 10f, 0f)
    }

    // E. 摇醒时暖窗先亮，主光沿用各氛围的原始设置。
    if (moodChanged) {
        rig.hearthPointLight?.color = mood.pointColor
        rig.accentSpotLight?.color = mood.spotColor
        rig.keyDirLight?.color = mood.dirColor
        rig.reversalGoldMat?.setEmissiveColor(mood.rimGlowEmissive)
    }
    if (roomChanged) rig.hearthPointLight?.attenuationRadius = 4.8f + overflow * 2.5f
    val flare = story.lanternFlareSec / 1.8f * 0.55f
    val warm = smoothStep((story.snowIntensity - 0.30f) / 0.97f) * (1f - overflow) * 0.24f
    val energy = (0.78f + warm + overflow * 0.32f + reveal * 0.18f + flare).coerceAtMost(1.55f)
    if (moodChanged || abs(rig.lastEnergy - energy) > 0.001f) {
        rig.hearthPointLight?.intensity = mood.pointBase * FILL_GAIN * energy
        rig.accentSpotLight?.intensity = mood.spotBase * RIM_GAIN * (0.42f + 0.18f * energy)
        rig.keyDirLight?.intensity = mood.dirBase * KEY_GAIN * (0.90f + 0.16f * energy)
        rig.lastEnergy = energy
    }

    // F. 保持原有粒子数量、寿命、尺寸和速度。速率按每秒整粒更新。
    val snow = story.snowIntensity
    val vortex = if (story.shakeImpulseSec > 0f) 1.65f else 0.45f + snow * 0.45f
    if (rig.lastVortex.isNaN() || abs(rig.lastVortex - vortex) > 0.002f) {
        rig.globeSnowSim?.vortexStrength = vortex
        rig.lastVortex = vortex
    }
    if (domeChanged) rig.roomSnowSim?.vortexStrength = 0.22f + reveal * 0.40f
    rig.globeRate = rig.globeParticles.updateRate(rig.globeRate, (48f + snow * 120f).toInt())
    val roomRate = if (overflow > 0.12f) (95f * overflow + 75f * snow).toInt() else 0
    rig.roomRate = rig.roomParticles.updateRate(rig.roomRate, roomRate)
    val outerRate = if (reveal > 0.15f) (120f * reveal).toInt() else 0
    rig.outerRate = rig.outerParticles.updateRate(rig.outerRate, outerRate)

    rig.lastArrival = arrive
    rig.lastOverflow = overflow
    rig.lastReveal = reveal
    rig.lastMood = mood
}

private fun buildInitialScene(rig: SceneRig) {
    val transparentOrder = DrawOrderGroup.create()

    rig.sceneRoot.addChild(rig.iblEntity)
    rig.sceneRoot.addChild(rig.ambientAudioEntity)
    rig.sceneRoot.addChild(rig.globeRoot)
    rig.sceneRoot.addChild(rig.roomWorldRoot)
    rig.sceneRoot.addChild(rig.reversalDomeRoot)

    // 1. 雪球根节点（底座由异步 GLB 挂载，球内微缩村挂在 miniWorldRoot）
    rig.globeRoot.setPos(DEFAULT_TABLE_ANCHOR)
    val globeOpacity = OpacityControllerComponent(1f)
    rig.globeRoot.components.set(OpacityControllerComponent::class.java, globeOpacity)
    rig.globeOpacity = globeOpacity

    rig.miniWorldRoot.setPos(0f, PEDESTAL_TOP_Y, 0f)
    rig.globeRoot.addChild(rig.miniWorldRoot)

    // 2. 光学清澈玻璃球壳（使用 BlendingMode.FADE 让透明与反光同步柔顺通透）
    val glassMat = PhysicallyBasedMaterial.create(BlendingMode.FADE).apply {
        setBaseColor(Color4(0.88f, 0.96f, 1.00f, 1f))
        setMetallic(0.05f)
        setRoughness(0.03f)
        setOpacity(0.16f)
        setCullingMode(MaterialCullingMode.BACK)
        setDepthWrite(false)
        setEmissiveColor(Color4(0.03f, 0.05f, 0.08f, 1f))
    }
    val glassDome = ModelEntity(MeshResource.createSphere(GLOBE_RADIUS), glassMat).apply {
        setName("CrystalGlassDome")
        setPos(0f, GLOBE_CENTER_Y, 0f)
        components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(transparentOrder, 2))
    }
    rig.globeRoot.addChild(glassDome)
    rig.glassDome = glassDome
    rig.glassDomeMat = glassMat

    // （底座 GLB 自带雕花黄铜围环，不再叠放多余几何圆环，保持 100% 雕塑级一体感）

    // 雪球独立交互碰撞体（覆盖整个球体与底座，支持点击/凝视高亮）
    val globeHit = Entity().apply {
        setName("GlobeInteractable")
        setPos(0f, GLOBE_CENTER_Y - 0.03f, 0f)
        components.set(InteractableComponent::class.java, InteractableComponent())
        components.set(
            CollisionComponent::class.java,
            CollisionComponent(
                collisionShape = listOf(ShapeResource.createSphere(radius = GLOBE_RADIUS + 0.03f)),
                physicsMaterial = PhysicsMaterialResource(),
            ),
        )
        components.set(HoverEffectComponent::class.java, HoverEffectComponent())
    }
    rig.globeRoot.addChild(globeHit)
    rig.globeHitEntity = globeHit

    // 3. 球内微缩雪花粒子（收紧发射半径至 0.145m 与短生命周期，防止摇晃时穿模飞出玻璃壳）
    val globeSnow = Entity().apply {
        setName("GlobeInnerSnow")
        setPos(0f, GLOBE_CENTER_Y + 0.02f, 0f)
    }
    val globeParticles = ParticleComponent().apply {
        emitterShape = ParticleEmitterShape(
            ParticleEmitterShapeType.SPHERE,
            Vector3(0.145f),
            ParticleEmissionLocation.VOLUME,
            360f,
            0f,
        )
        mainSimulation.material.blendingMode = ParticleBlendingMode.ADDITIVE
        // 整个生命周期都跟随玻璃壳平移、缩放和摇晃。
        mainSimulation.simulationSpace = ParticleSpace.LOCAL
        mainSimulation.descriptionSpace = ParticleSpace.LOCAL
        mainSimulation.maxParticleCount = 380
        mainSimulation.lifetime = varying(2.6f)
        mainSimulation.startSize = varying(0.015f)
        mainSimulation.startSpeed = varying(0.018f)
        mainSimulation.emitSpreadingAngle = 40f
        mainSimulation.isVortexEnabled = true
        mainSimulation.vortexStrength = 0.65f
        mainSimulation.acceleration = Vector3(0f, -0.015f, 0f)
        birthRateFull = varying(95f)
        isLoop = true
        isEmitting = true
    }
    globeSnow.components.set(ParticleComponent::class.java, globeParticles)
    rig.globeRoot.addChild(globeSnow)
    rig.globeSnowEntity = globeSnow
    rig.globeParticles = globeParticles
    rig.globeSnowSim = globeParticles.mainSimulation

    // 4. 客厅真实尺度世界（初始真正 setEnabled(false)，零无效遍历开销）
    rig.roomWorldRoot.setPos(0f, ROOM_FLOOR_Y, 0f)
    rig.roomWorldRoot.setScale(1f)
    rig.roomWorldRoot.enabled = false
    val roomOpacity = OpacityControllerComponent(0f)
    rig.roomWorldRoot.components.set(OpacityControllerComponent::class.java, roomOpacity)
    rig.roomOpacity = roomOpacity

    // 真实 CC0 snow_02 PBR 雪地圆台（贴图由 LaunchedEffect 并发异步绑定，绝不阻塞主线程）
    val snowGroundMat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(Color4(0.95f, 0.97f, 1.00f, 1f))
        setRoughness(0.90f)
        setMetallic(0.0f)
    }
    rig.snowGroundMat = snowGroundMat
    // SDK 6.3.4: MeshResource.createCylinder(height, radius) —— 扩大半径至 2.65m 增强漫延感
    val snowPad = ModelEntity(MeshResource.createCylinder(0.026f, 2.65f), snowGroundMat).apply {
        setName("LivingRoomSnowPad")
        setPos(0f, 0.013f, -2.35f)
    }
    rig.roomWorldRoot.addChild(snowPad)
    rig.snowFloorPad = snowPad

    // 圣诞树可交互命中体（同步右前新坐标）
    val treeHit = Entity().apply {
        setName("TreeInteractable")
        setPos(1.26f, 1.08f, -2.38f)
        components.set(InteractableComponent::class.java, InteractableComponent())
        components.set(
            CollisionComponent::class.java,
            CollisionComponent(
                collisionShape = listOf(ShapeResource.createBox(Vector3(1.05f, 2.15f, 1.05f))),
                physicsMaterial = PhysicsMaterialResource(),
            ),
        )
        components.set(HoverEffectComponent::class.java, HoverEffectComponent())
    }
    treeHit.enabled = false
    rig.roomWorldRoot.addChild(treeHit)
    rig.treeHitEntity = treeHit

    // 黄铜提灯可交互命中体（同步 0.78f 等比例尺寸与新坐标）
    val lanternHit = Entity().apply {
        setName("LanternInteractable")
        setPos(0.54f, 0.14f, -1.78f)
        components.set(InteractableComponent::class.java, InteractableComponent())
        components.set(
            CollisionComponent::class.java,
            CollisionComponent(
                collisionShape = listOf(ShapeResource.createSphere(radius = 0.18f)),
                physicsMaterial = PhysicsMaterialResource(),
            ),
        )
        components.set(HoverEffectComponent::class.java, HoverEffectComponent())
    }
    lanternHit.enabled = false
    rig.roomWorldRoot.addChild(lanternHit)
    rig.lanternHitEntity = lanternHit

    // 客厅 360° 全空间飘雪粒子
    val roomSnow = Entity().apply {
        setName("LivingRoomSnow")
        setPos(0f, 2.35f, -1.65f)
    }
    val roomParticles = ParticleComponent().apply {
        emitterShape = ParticleEmitterShape(
            ParticleEmitterShapeType.BOX,
            Vector3(3.4f, 0.35f, 3.2f),
            ParticleEmissionLocation.VOLUME,
            360f,
            0f,
        )
        mainSimulation.material.blendingMode = ParticleBlendingMode.ADDITIVE
        mainSimulation.maxParticleCount = 520
        mainSimulation.lifetime = varying(6.5f)
        mainSimulation.startSize = varying(0.026f)
        mainSimulation.startSpeed = varying(0.035f)
        mainSimulation.emitSpreadingAngle = 25f
        mainSimulation.isVortexEnabled = true
        mainSimulation.vortexStrength = 0.25f
        mainSimulation.acceleration = Vector3(0f, -0.052f, 0f)
        birthRateFull = varying(0f)
        isLoop = true
        isEmitting = false
    }
    roomSnow.components.set(ParticleComponent::class.java, roomParticles)
    roomSnow.enabled = false
    rig.sceneRoot.addChild(roomSnow)
    rig.roomSnowEntity = roomSnow
    rig.roomParticles = roomParticles
    rig.roomSnowSim = roomParticles.mainSimulation

    // 5. 高潮核心：穆拉诺水晶冰霜蕨叶穹顶（半径 2.70m，纯黑底加法混合霜花在头顶绽放，彻底告别黄线牢笼）
    rig.reversalDomeRoot.setPos(0f, 0.85f, -1.25f)
    rig.reversalDomeRoot.setScale(1f)
    rig.reversalDomeRoot.enabled = false
    val revOpacity = OpacityControllerComponent(0f)
    rig.reversalDomeRoot.components.set(OpacityControllerComponent::class.java, revOpacity)
    rig.reversalOpacity = revOpacity

    val revGlassMat = UnlitMaterial.create(BlendingMode.ADD).apply {
        setBaseColor(Color4(0.92f, 0.96f, 1.00f, 1f))
        setOpacity(0.0f)
        setCullingMode(MaterialCullingMode.FRONT)
        setDepthWrite(false)
    }
    val revShell = ModelEntity(MeshResource.createSphere(2.70f), revGlassMat).apply {
        setName("ReversalGlassDome")
        components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(transparentOrder, 3))
    }
    rig.reversalDomeRoot.addChild(revShell)
    rig.reversalShell = revShell
    rig.reversalGlassMat = revGlassMat

    // 仅保留底部与赤道两道极细、低自发光的香槟金光学参考环（移除刺眼的粗拱形笼子）
    val revGoldMat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(Color4(0.88f, 0.74f, 0.44f, 1f))
        setMetallic(0.92f)
        setRoughness(0.18f)
        setEmissiveColor(Color4(0.22f, 0.17f, 0.08f, 1f))
    }
    val equatorRing = ModelEntity(MeshResource.createTorus(2.675f, 2.667f), revGoldMat).apply {
        setName("ReversalEquatorRing")
        setPos(0f, 0.18f, 0f)
        setEuler(0.8f, 0f, 0f)
    }
    val lowerRing = ModelEntity(MeshResource.createTorus(2.500f, 2.482f), revGoldMat).apply {
        setName("ReversalLowerRing")
        setPos(0f, -0.78f, 0f)
    }
    rig.reversalDomeRoot.addChild(equatorRing)
    rig.reversalDomeRoot.addChild(lowerRing)
    rig.reversalGoldMat = revGoldMat

    // 穹顶外缘缓缓飘落的巨型雪花（进一步拉开内外尺度反转感）
    val outerSnow = Entity().apply {
        setName("ReversalOuterSnow")
        setPos(0f, 1.25f, 0f)
    }
    val outerParticles = ParticleComponent().apply {
        emitterShape = ParticleEmitterShape(
            ParticleEmitterShapeType.SPHERE,
            Vector3(2.65f),
            ParticleEmissionLocation.SURFACE,
            360f,
            0f,
        )
        mainSimulation.material.blendingMode = ParticleBlendingMode.ADDITIVE
        mainSimulation.maxParticleCount = 400
        mainSimulation.lifetime = varying(6.5f)
        mainSimulation.startSize = varying(0.036f)
        mainSimulation.startSpeed = varying(0.035f)
        mainSimulation.acceleration = Vector3(0f, -0.045f, 0f)
        birthRateFull = varying(0f)
        isLoop = true
        isEmitting = false
    }
    outerSnow.components.set(ParticleComponent::class.java, outerParticles)
    rig.reversalDomeRoot.addChild(outerSnow)
    rig.outerSnowEntity = outerSnow
    rig.outerParticles = outerParticles

    // 三盏灯各自拥有独立变换。暖光从前侧照亮雪球，冷光从右上方勾勒雪村。
    val lightRig = Entity().apply {
        setName("ChristmasLightRig")
    }
    val keyDir = DirectionalLightComponent(LightingMood.WARM_GOLD.dirColor, LightingMood.WARM_GOLD.dirBase * KEY_GAIN, false)
    val hearthPt = PointLightComponent(LightingMood.WARM_GOLD.pointColor, LightingMood.WARM_GOLD.pointBase * FILL_GAIN, 8.0f)
    val accentSpot = SpotLightComponent(LightingMood.WARM_GOLD.spotColor, LightingMood.WARM_GOLD.spotBase * RIM_GAIN, 11f, 30f, 58f, false)
    lightRig.addChild(Entity().apply {
        setName("WinterKey")
        setEuler(-42f, -24f, 0f)
        components.set(DirectionalLightComponent::class.java, keyDir)
    })
    lightRig.addChild(Entity().apply {
        setName("WarmFill")
        setPos(-0.48f, 1.16f, -0.42f)
        components.set(PointLightComponent::class.java, hearthPt)
    })
    lightRig.addChild(Entity().apply {
        setName("SnowRim")
        setPos(1.15f, 2.35f, -0.85f)
        setEuler(-38f, 24f, 0f)
        components.set(SpotLightComponent::class.java, accentSpot)
    })
    rig.sceneRoot.addChild(lightRig)
    rig.lightRigEntity = lightRig
    rig.keyDirLight = keyDir
    rig.hearthPointLight = hearthPt
    rig.accentSpotLight = accentSpot
}

/**
 * 暗夜暖金磨砂玻璃 SpatialUI 控制铭牌（替代旧版土绿方框，全 SpatialUI + PicoTheme 构建）
 */
@Composable
private fun SpatialStoryDock(
    copy: ActCopy,
    moodLabel: String,
    autoShowcase: Boolean,
    onPrimary: () -> Unit,
    onShakeSnow: () -> Unit,
    onSwitchMood: () -> Unit,
    onSwitchNameplate: () -> Unit,
    onToggleAuto: () -> Unit,
) {
    val cardShape = RoundedCornerShape(28.dp)
    Column(
        modifier = Modifier
            .width(365.dp)
            .clip(cardShape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xE00B1324),
                        Color(0xE8121E36),
                    ),
                ),
            )
            .border(1.5.dp, Color(0x66E4C07A), cardShape)
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 顶部幕次徽章 + 当前光效主题
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = copy.badge,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFE9C982),
            )
            Text(
                text = "光效 · $moodLabel",
                fontSize = 15.sp,
                color = Color(0xFFAEC5E0),
            )
        }

        // 标题与叙事副标题 / 铭牌
        Text(
            text = copy.title,
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFFF9F7F2),
        )
        Text(
            text = copy.subtitle,
            fontSize = 18.sp,
            color = Color(0xFFD0DCEB),
        )

        // 主交互按钮 + 再摇雪
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Button(onClick = onPrimary) {
                Text(copy.primaryAction, fontSize = 20.sp, color = Color(0xFFFFFBF2))
            }
            Button(onClick = onShakeSnow) {
                Text("再摇雪", fontSize = 18.sp, color = Color(0xFFE7F0FA))
            }
        }

        // 微交互工具行：切灯效 / 换铭牌 / 演示开关
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = onSwitchMood) {
                Text("切灯效", fontSize = 15.sp, color = Color(0xFFE9C982))
            }
            Button(onClick = onSwitchNameplate) {
                Text("换铭牌", fontSize = 15.sp, color = Color(0xFFD6E4F5))
            }
            Button(onClick = onToggleAuto) {
                Text(
                    text = if (autoShowcase) "演示:开" else "演示:关",
                    fontSize = 15.sp,
                    color = if (autoShowcase) Color(0xFF9BE8C5) else Color(0xFFB7C4D6),
                )
            }
        }
    }
}

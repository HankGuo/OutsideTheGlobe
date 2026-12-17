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
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * 《一颗装不下客厅的雪球》/ Outside the Globe —— V3.0 空间叙事作品。
 *
 * 四幕完整 MR 体验：
 * 1. 落球（PLACING / IDLE）：雕花胡桃木黄铜底座 + 透明光学玻璃球 + 暖灯微缩雪村 + 球内雪落，通过平面检测落在桌面；
 * 2. 摇醒（SHAKE）：点击雪球或按钮触发晃动、八音盒铃铛空间音效、球内暖光渐亮与雪涡翻涌；
 * 3. 溢出（OVERFLOW）：真实尺度圣诞树（1.72m）、微缩雪村（1.65m）、复古黄铜提灯与 CC0 雪地铺满真实 VST 客厅，支持点击圣诞树切灯效、点击提灯触发暖光脉冲、随时再摇雪；
 * 4. 反转（REVEAL）：2.75m 巨型光学玻璃球穹顶与双层镀金赤道经纬环升起，把用户的真实客厅完整装进一枚巨型雪球，支持切换 4 套纪念铭牌。
 */
private const val LOG_TAG = "OutsideTheGlobe"
private const val SPATIAL_DATA_PERMISSION = "com.picovr.permission.SPATIAL_DATA"
private const val TICK_MS = 50L // 20Hz 逻辑时钟

// 默认雪球底座底面落点：稳稳落在茶几/桌面正中黄金构图，雕花铭牌正对观者
private val DEFAULT_TABLE_ANCHOR = Vector3(-0.04f, 0.14f, -1.26f)
private val OVERFLOW_GLOBE_ANCHOR = Vector3(-0.82f, 0.04f, -1.72f)

// 雪球光学比例（基于底座 bottom Y=0，直径 0.50m，高度 0.242m；玻璃穹顶高至 0.88m）
private const val PEDESTAL_SCALE = 0.50f
private const val PEDESTAL_TOP_Y = 0.228f
private const val MINI_VILLAGE_SCALE = 0.45f
private const val GLOBE_RADIUS = 0.285f
private const val GLOBE_CENTER_Y = 0.405f

// 客厅真实尺度布局（贴合客厅平面 Y=0.02m，圣诞树与雪村高耸入画）
private const val ROOM_FLOOR_Y = 0.02f
private const val ROOM_VILLAGE_SCALE = 2.08f
private const val ROOM_TREE_MAIN_SCALE = 2.15f
private const val ROOM_TREE_SIDE_SCALE = 1.72f
private const val ROOM_LANTERN_SCALE = 1.55f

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
    var reversalUpperRing: Entity? = null
    var reversalEquatorRing: Entity? = null
    var reversalLowerRing: Entity? = null
    var reversalArchA: Entity? = null
    var reversalArchB: Entity? = null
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
    var iblReady = false

    val audio = SpatialAudioController()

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
        iblTexture = null
        snowDiffTex = null
        snowNormTex = null
        snowRoughTex = null
    }
}

@Composable
fun GlobeExperience() {
    val context = LocalContext.current
    val story = remember { StoryController() }
    val rig = remember { SceneRig() }
    var uiTick by remember { mutableIntStateOf(0) }
    val panelSize = panelSize(365.dp, Dp.Unspecified)

    // 1. 20Hz 逻辑时钟（5Hz 刷新 SpatialUI 文案，保持流畅且低重组开销）
    LaunchedEffect(Unit) {
        while (true) {
            delay(TICK_MS)
            story.step { enteredAct ->
                when (enteredAct) {
                    Act.SHAKE -> rig.audio.playShakeChime()
                    Act.OVERFLOW, Act.REVEAL -> rig.audio.playBloomChord()
                    else -> Unit
                }
            }
            if (story.totalTicks % 4 == 0) {
                uiTick = story.totalTicks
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
                    anchor.semantics == SemanticLabelType.FLOOR ||
                    anchor.semantics == SemanticLabelType.UNKNOWN
                if (!isHorizontalUp || !isValidSurface) return@subscribeAnchorUpdate

                val rawPos = anchor.transform.position
                val stagePos = runCatching {
                    rig.sceneRoot.convertPositionFrom(rawPos, rig.sceneRoot)
                }.getOrElse { rawPos }

                // 仅采用用户前方合理范围内的真实桌面/地面锚点，避免异常远处坐标把雪球传到墙后
                val horizDist = sqrt(stagePos.x * stagePos.x + stagePos.z * stagePos.z)
                val reasonable = horizDist in 0.65f..2.60f && stagePos.z < -0.45f && stagePos.y in 0.0f..1.25f
                if (!reasonable) return@subscribeAnchorUpdate

                // 若检测到地面（y < 0.15m），稳稳落在茶几/桌面上；桌面则直接贴合桌表面
                val placedY = if (stagePos.y < 0.15f) 0.14f else stagePos.y.coerceIn(0.14f, 0.95f)
                rig.targetAnchor = Vector3(stagePos.x.coerceIn(-0.6f, 0.6f), placedY, stagePos.z)
                rig.planeFound = true
                if (story.act == Act.PLACING) {
                    story.transitionTo(Act.IDLE)
                }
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

    // 3. 异步加载全部真实 3D GLB 主角、CC0 PBR 贴图与圣诞 HDRI（绝不吞 CancellationException）
    LaunchedEffect(Unit) {
        while (!rig.ready) delay(TICK_MS)

        // (a) 加载 Poly Haven CC0 圣诞客厅 HDRI 作为局部 IBL 环境反射
        safeLoad("christmas_studio_1k.hdr") {
            val opt = ImageBasedLightingGenerationOption().apply {
                name = "ChristmasStudioIBL"
                textureEncoding = TextureEncoding.LINEAR
                colorSpace = TextureColorSpace.SRGB
                desiredCubemapFaceSize = 256L
                sampleQuality = ImageBasedLightingSampleQuality.NORMAL
            }
            TextureResource.load("env/christmas_studio_1k.hdr", LoadType.FROM_ASSETS, opt)
        }?.let { hdrTex ->
            if (!rig.disposed) {
                rig.iblTexture = hdrTex
                runCatching {
                    rig.iblEntity.components.set(
                        ImageBasedLightComponent::class.java,
                        ImageBasedLightComponent(ImageBasedLightSource.Single(hdrTex), 2.35f),
                    )
                    rig.iblReady = true
                    rig.globeRoot.bindIblRecursively(rig.iblEntity)
                    rig.roomWorldRoot.bindIblRecursively(rig.iblEntity)
                }.onFailure { err ->
                    Log.w(LOG_TAG, "IBL attach fallback: ${err.message}")
                }
            }
        }

        // (b) 加载雕花胡桃木+黄铜铭牌雪球底座（雕花黄铜铭牌正对观者）
        safeLoad("models/globe_pedestal.glb") {
            Entity.loadSuspend("asset://models/globe_pedestal.glb")
        }?.let { model ->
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
            // 极端容错降级底座（仅 GLB 加载失败时启用）
            if (!rig.disposed) {
                val fallbackMat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                    setBaseColor(Color4(0.18f, 0.11f, 0.08f, 1f))
                    setRoughness(0.32f)
                    setMetallic(0.10f)
                }
                val fallbackBase = ModelEntity(MeshResource.createCylinder(0.185f, 0.16f), fallbackMat)
                fallbackBase.setPos(0f, 0.08f, 0f)
                rig.globeRoot.addChild(fallbackBase)
            }
        }

        // (c) 加载球内微缩圣诞雪村（带自发光暖窗，正面朝向观者）
        safeLoad("models/christmas_village.glb (mini)") {
            Entity.loadSuspend("asset://models/christmas_village.glb")
        }?.let { model ->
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

        // (d) 加载客厅真实尺度圣诞雪村（正门花环、暖光窗与石子路正对观者）
        safeLoad("models/christmas_village.glb (room)") {
            Entity.loadSuspend("asset://models/christmas_village.glb")
        }?.let { model ->
            if (!rig.disposed) {
                val holder = Entity().apply { setName("RoomVillageHolder") }
                holder.setPos(-0.10f, 0.03f, -2.75f)
                holder.setScale(ROOM_VILLAGE_SCALE)
                holder.setEuler(0f, -32f, 0f)
                holder.addChild(model)
                rig.roomWorldRoot.addChild(holder)
                rig.roomVillageHolder = holder
                if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
            }
        }

        // (e) 加载客厅主圣诞树（2.15m 真实人高 + 可点击切换灯效）
        safeLoad("models/christmas_tree.glb (main)") {
            Entity.loadSuspend("asset://models/christmas_tree.glb")
        }?.let { model ->
            if (!rig.disposed) {
                val holder = Entity().apply { setName("RoomTreeMainHolder") }
                holder.setPos(1.16f, 0.03f, -2.55f)
                holder.setScale(ROOM_TREE_MAIN_SCALE)
                holder.setEuler(0f, -20f, 0f)
                holder.addChild(model)
                rig.roomWorldRoot.addChild(holder)
                rig.roomTreeMainHolder = holder
                if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
            }
        }

        // (f) 加载左侧伴生雪松圣诞树（形成全景沉浸包裹感）
        safeLoad("models/christmas_tree.glb (side)") {
            Entity.loadSuspend("asset://models/christmas_tree.glb")
        }?.let { model ->
            if (!rig.disposed) {
                val holder = Entity().apply { setName("RoomTreeSideHolder") }
                holder.setPos(-1.28f, 0.03f, -2.62f)
                holder.setScale(ROOM_TREE_SIDE_SCALE)
                holder.setEuler(0f, 28f, 0f)
                holder.addChild(model)
                rig.roomWorldRoot.addChild(holder)
                rig.roomTreeSideHolder = holder
                if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
            }
        }

        // (g) 加载 Poly Haven CC0 摄影测量黄铜提灯 + 内部暖色烛芯光点
        safeLoad("models/Lantern_01.glb") {
            Entity.loadSuspend("asset://models/Lantern_01.glb")
        }?.let { model ->
            if (!rig.disposed) {
                val holder = Entity().apply { setName("RoomLanternHolder") }
                holder.setPos(0.52f, 0.03f, -1.94f)
                holder.setScale(ROOM_LANTERN_SCALE)
                holder.setEuler(0f, -25f, 0f)
                holder.addChild(model)
                val flameMat = UnlitMaterial.create(BlendingMode.ADD).apply {
                    setBaseColor(Color4(1.00f, 0.78f, 0.34f, 1f))
                    setOpacity(0.95f)
                    setDepthWrite(false)
                }
                val flame = ModelEntity(MeshResource.createSphere(0.022f), flameMat).apply {
                    setName("LanternWarmFlame")
                    setPos(0f, 0.095f, 0f)
                }
                holder.addChild(flame)
                rig.roomWorldRoot.addChild(holder)
                rig.roomLanternHolder = holder
                if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
            }
        }

        // (h) 启动原创冬日八音盒环境音与空间交互音效
        if (!rig.disposed) {
            rig.audio.attachAndStart(rig.ambientAudioEntity, rig.globeRoot)
        }
    }

    // 读取刷新状态驱动 SpatialUI 文案更新
    @Suppress("UNUSED_VARIABLE")
    val syncTick = uiTick
    val copy = copyFor(story.act, story.nameplate)
    val mood = story.mood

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
                            uiTick = story.totalTicks + 1
                        }
                        rig.lanternHitEntity -> {
                            story.triggerLanternFlare()
                            story.triggerShakeBurst()
                            rig.audio.playShakeChime()
                            uiTick = story.totalTicks + 1
                        }
                        rig.globeHitEntity -> {
                            story.advanceManually { enteredAct ->
                                when (enteredAct) {
                                    Act.SHAKE -> rig.audio.playShakeChime()
                                    Act.OVERFLOW, Act.REVEAL -> rig.audio.playBloomChord()
                                    else -> Unit
                                }
                            }
                            uiTick = story.totalTicks + 1
                        }
                        else -> Unit
                    }
                }
            },
        update = { _, _ ->
            if (!rig.ready || rig.disposed) return@SpatialView
            val t = story.totalTicks
            val p = story.progress()
            val act = story.act
            val overflow = story.overflowMix
            val reveal = story.revealMix
            val snow = story.snowIntensity
            val currentMood = story.mood

            // A. 雪球落点平滑跟随 + PLACING 落下；溢出时优雅落座到雪地左前方，绝不半空悬停
            rig.currentAnchor = lerp(rig.currentAnchor, rig.targetAnchor, 0.08f)
            val baseAnchor = rig.currentAnchor
            val sideBlend = overflow.coerceIn(0f, 1f)
            val anchor = lerp(baseAnchor, OVERFLOW_GLOBE_ANCHOR, easeInOutCubic(sideBlend))
            val dropOffset = if (act == Act.PLACING) (1f - easeInOutCubic(p)) * 0.28f else 0f
            rig.globeRoot.setPos(anchor.x, anchor.y + dropOffset, anchor.z)
            rig.globeRoot.setScale(lerp(1f, 0.56f, sideBlend))

            // B. 摇晃脉冲与球内微缩世界优雅旋转（始终面向观者展示正门与暖灯窗）
            val shakeAmt = if (story.shakeImpulseTicks > 0) {
                val env = (story.shakeImpulseTicks / 48f).coerceIn(0f, 1f)
                sin(t * 1.45f) * 10.5f * env
            } else {
                0f
            }
            val gentleYaw = sin(t * 0.014f) * 5f
            rig.globeRoot.setEuler(shakeAmt * 0.32f, gentleYaw + shakeAmt * 0.45f, shakeAmt)
            rig.miniVillageHolder?.setEuler(0f, -32f + sin(t * 0.018f) * 24f, 0f)

            // 雪球玻璃壳（BlendingMode.FADE）：清晰水晶弧光与高透内部视角
            val domeOpacity = (0.17f - overflow * 0.04f + reveal * 0.03f).coerceIn(0.11f, 0.20f)
            rig.glassDomeMat?.setOpacity(domeOpacity)
            rig.glassDome?.setScale(1f)

            // C. 客厅真实尺度世界（圣诞树 + 雪村 + CC0 提灯 + PBR 雪地）：从地表柔顺生长绽放
            val roomVisibleScale = if (overflow > 0.015f) lerp(0.01f, 1f, easeInOutCubic(overflow)) else 0.0005f
            rig.roomWorldRoot.setScale(roomVisibleScale)
            rig.roomOpacity?.opacity = overflow.coerceIn(0f, 1f)
            rig.roomTreeMainHolder?.setEuler(0f, -20f + sin(t * 0.015f) * 2.5f, 0f)
            rig.roomLanternHolder?.setEuler(0f, -25f + cos(t * 0.02f) * 3.5f, 0f)

            // 碰撞体在溢出时启用位置同步，未溢出时缩小避免误触
            rig.treeHitEntity?.setScale(if (overflow > 0.45f) 1f else 0.001f)
            rig.lanternHitEntity?.setScale(if (overflow > 0.45f) 1f else 0.001f)

            // D. 高潮：固定安全半径 2.70m（始终包裹在相机外侧，永不穿墙挡镜头！）通过纯透明渐显与旋转展开
            val revEase = easeInOutCubic(reveal)
            val revVisible = revEase > 0.015f
            rig.reversalDomeRoot.setScale(if (revVisible) 1f else 0.0005f)
            rig.reversalDomeRoot.setPos(0f, 0.85f, -1.25f)
            rig.reversalOpacity?.opacity = revEase
            rig.reversalGlassMat?.setOpacity(0.075f * revEase)
            rig.reversalGoldMat?.setEmissiveColor(currentMood.rimGlowEmissive)
            rig.reversalUpperRing?.setEuler(4f, t * 0.24f, 0f)
            rig.reversalEquatorRing?.setEuler(1.5f, -t * 0.14f, 0f)
            rig.reversalLowerRing?.setEuler(0f, -t * 0.16f, 0f)
            rig.reversalArchA?.setEuler(0f, 34f + t * 0.12f, 90f)
            rig.reversalArchB?.setEuler(0f, -34f - t * 0.12f, 90f)

            // E. 三盏物理单位动态光（Lux / Lumens，克制且通透立体）
            val flareBoost = if (story.lanternFlareTicks > 0) {
                (story.lanternFlareTicks / 36f) * 0.55f
            } else {
                0f
            }
            val energy = (0.75f + overflow * 0.35f + reveal * 0.20f + flareBoost).coerceIn(0.65f, 1.55f)
            rig.hearthPointLight?.apply {
                color = currentMood.pointColor
                intensity = currentMood.pointBase * energy
                attenuationRadius = 4.8f + overflow * 2.5f
            }
            rig.accentSpotLight?.apply {
                color = currentMood.spotColor
                intensity = currentMood.spotBase * (0.85f + 0.35f * energy)
            }
            rig.keyDirLight?.apply {
                color = currentMood.dirColor
                intensity = currentMood.dirBase * (0.90f + 0.18f * energy)
            }

            // F. 三层 GPU 雪粒子：球内雪涡 + 客厅 360° 飘雪 + 巨型玻璃球外巨雪
            rig.globeSnowSim?.vortexStrength = if (story.shakeImpulseTicks > 0) 3.4f else 0.55f + snow * 0.8f
            rig.globeParticles?.birthRateFull = varying(45f + snow * 140f)
            rig.globeParticles?.isEmitting = true

            rig.roomParticles?.birthRateFull = varying(if (overflow > 0.12f) 110f * overflow + 90f * snow else 0f)
            rig.roomParticles?.isEmitting = overflow > 0.12f
            rig.roomSnowSim?.vortexStrength = 0.25f + reveal * 0.45f

            rig.outerParticles?.birthRateFull = varying(if (reveal > 0.15f) 140f * reveal else 0f)
            rig.outerParticles?.isEmitting = reveal > 0.15f

            // G. 入场淡入
            val arrive = if (act == Act.PLACING) easeInOutCubic(p) else 1f
            rig.globeOpacity?.opacity = arrive
        },
        attachments = {
            AttachmentPanel(
                id = "story_dock",
                size = panelSize,
                alignment = AttachmentPanelComponent.Alignment.CENTER_LEFT,
            ) {
                SpatialStoryDock(
                    copy = copy,
                    moodLabel = mood.label,
                    autoShowcase = story.autoShowcase,
                    onPrimary = {
                        story.advanceManually { enteredAct ->
                            when (enteredAct) {
                                Act.SHAKE -> rig.audio.playShakeChime()
                                Act.OVERFLOW, Act.REVEAL -> rig.audio.playBloomChord()
                                else -> Unit
                            }
                        }
                        uiTick = story.totalTicks + 1
                    },
                    onShakeSnow = {
                        story.triggerShakeBurst()
                        rig.audio.playShakeChime()
                        uiTick = story.totalTicks + 1
                    },
                    onSwitchMood = {
                        story.cycleMood()
                        rig.audio.playShakeChime()
                        uiTick = story.totalTicks + 1
                    },
                    onSwitchNameplate = {
                        story.cycleNameplate()
                        rig.audio.playShakeChime()
                        uiTick = story.totalTicks + 1
                    },
                    onToggleAuto = {
                        story.toggleAutoShowcase()
                        uiTick = story.totalTicks + 1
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

    // 3. 球内微缩雪花粒子（严格约束在半径 0.21m 球壳以内，清晰闪耀）
    val globeSnow = Entity().apply {
        setName("GlobeInnerSnow")
        setPos(0f, GLOBE_CENTER_Y + 0.04f, 0f)
    }
    val globeParticles = ParticleComponent().apply {
        emitterShape = ParticleEmitterShape(
            ParticleEmitterShapeType.SPHERE,
            Vector3(0.20f),
            ParticleEmissionLocation.VOLUME,
            360f,
            0f,
        )
        mainSimulation.material.blendingMode = ParticleBlendingMode.ADDITIVE
        mainSimulation.maxParticleCount = 420
        mainSimulation.lifetime = varying(4.2f)
        mainSimulation.startSize = varying(0.0095f)
        mainSimulation.startSpeed = varying(0.022f)
        mainSimulation.emitSpreadingAngle = 45f
        mainSimulation.isVortexEnabled = true
        mainSimulation.vortexStrength = 0.85f
        mainSimulation.acceleration = Vector3(0f, -0.016f, 0f)
        birthRateFull = varying(95f)
        isLoop = true
        isEmitting = true
    }
    globeSnow.components.set(ParticleComponent::class.java, globeParticles)
    rig.globeRoot.addChild(globeSnow)
    rig.globeSnowEntity = globeSnow
    rig.globeParticles = globeParticles
    rig.globeSnowSim = globeParticles.mainSimulation

    // 4. 客厅真实尺度世界（溢出阶段在客厅构图平面展开）
    rig.roomWorldRoot.setPos(0f, ROOM_FLOOR_Y, 0f)
    rig.roomWorldRoot.setScale(0.0005f)
    val roomOpacity = OpacityControllerComponent(0f)
    rig.roomWorldRoot.components.set(OpacityControllerComponent::class.java, roomOpacity)
    rig.roomOpacity = roomOpacity

    // 真实 CC0 snow_02 PBR 雪地圆台（衔接客厅地面与木屋、圣诞树）
    val snowGroundMat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(Color4(0.95f, 0.97f, 1.00f, 1f))
        setRoughness(0.90f)
        setMetallic(0.0f)
        runCatching {
            val diff = TextureResource.load("textures/snow_02_diff_1k.jpg", LoadType.FROM_ASSETS)
            val norm = TextureResource.load("textures/snow_02_nor_gl_1k.jpg", LoadType.FROM_ASSETS)
            val rough = TextureResource.load("textures/snow_02_rough_1k.jpg", LoadType.FROM_ASSETS)
            rig.snowDiffTex = diff
            rig.snowNormTex = norm
            rig.snowRoughTex = rough
            setBaseColorTexture(diff)
            setNormalTexture(norm)
            setNormalScale(0.60f)
            setRoughnessTexture(rough)
        }.onFailure { err ->
            Log.w(LOG_TAG, "Snow PBR texture load fallback: ${err.message}")
        }
    }
    // SDK 6.3.4: MeshResource.createCylinder(height, radius) —— 第一参数是高度，第二参数是半径！
    val snowPad = ModelEntity(MeshResource.createCylinder(0.030f, 2.05f), snowGroundMat).apply {
        setName("LivingRoomSnowPad")
        setPos(0f, 0.015f, -2.65f)
    }
    rig.roomWorldRoot.addChild(snowPad)
    rig.snowFloorPad = snowPad

    // 圣诞树可交互命中体（点击切换暖金/极光/炉火主题）
    val treeHit = Entity().apply {
        setName("TreeInteractable")
        setPos(1.16f, 1.08f, -2.55f)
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
    rig.roomWorldRoot.addChild(treeHit)
    rig.treeHitEntity = treeHit

    // 黄铜提灯可交互命中体（点击触发暖光爆发与雪花飞舞）
    val lanternHit = Entity().apply {
        setName("LanternInteractable")
        setPos(0.52f, 0.26f, -1.94f)
        components.set(InteractableComponent::class.java, InteractableComponent())
        components.set(
            CollisionComponent::class.java,
            CollisionComponent(
                collisionShape = listOf(ShapeResource.createSphere(radius = 0.24f)),
                physicsMaterial = PhysicsMaterialResource(),
            ),
        )
        components.set(HoverEffectComponent::class.java, HoverEffectComponent())
    }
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
            Vector3(3.2f, 0.35f, 3.0f),
            ParticleEmissionLocation.VOLUME,
            360f,
            0f,
        )
        mainSimulation.material.blendingMode = ParticleBlendingMode.ADDITIVE
        mainSimulation.maxParticleCount = 600
        mainSimulation.lifetime = varying(7.0f)
        mainSimulation.startSize = varying(0.018f)
        mainSimulation.startSpeed = varying(0.04f)
        mainSimulation.emitSpreadingAngle = 25f
        mainSimulation.isVortexEnabled = true
        mainSimulation.vortexStrength = 0.25f
        mainSimulation.acceleration = Vector3(0f, -0.055f, 0f)
        birthRateFull = varying(0f)
        isLoop = true
        isEmitting = false
    }
    roomSnow.components.set(ParticleComponent::class.java, roomParticles)
    rig.sceneRoot.addChild(roomSnow)
    rig.roomSnowEntity = roomSnow
    rig.roomParticles = roomParticles
    rig.roomSnowSim = roomParticles.mainSimulation

    // 5. 高潮核心：巨型 3D 反转雪球穹顶（安全中心 (0, 0.85, -1.25)，半径 2.70m 始终包裹相机外侧！）
    rig.reversalDomeRoot.setPos(0f, 0.85f, -1.25f)
    rig.reversalDomeRoot.setScale(0.0005f)
    val revOpacity = OpacityControllerComponent(0f)
    rig.reversalDomeRoot.components.set(OpacityControllerComponent::class.java, revOpacity)
    rig.reversalOpacity = revOpacity

    // 使用 UnlitMaterial(ADD) 渲染极轻冰晶蓝内壁光泽，零乳白雾感、零穿镜头穿帮！
    val revGlassMat = UnlitMaterial.create(BlendingMode.ADD).apply {
        setBaseColor(Color4(0.08f, 0.18f, 0.34f, 1f))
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

    // 纤细香槟金雪球天顶光环 + 底部底座围环 + 双斜向拱形经纬金肋（无遮挡地勾勒出巨型玻璃球空间轮廓！）
    val revGoldMat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(Color4(0.96f, 0.80f, 0.44f, 1f))
        setMetallic(0.90f)
        setRoughness(0.16f)
        setEmissiveColor(Color4(0.65f, 0.50f, 0.20f, 1f))
    }
    // SDK 6.3.4: MeshResource.createTorus(outRingRadius, innerRingRadius) —— 第一参数外半径、第二参数内孔半径！
    val upperRing = ModelEntity(MeshResource.createTorus(2.265f, 2.235f), revGoldMat).apply {
        setName("ReversalUpperRing")
        setPos(0f, 1.05f, 0f)
    }
    val equatorRing = ModelEntity(MeshResource.createTorus(2.652f, 2.632f), revGoldMat).apply {
        setName("ReversalEquatorRing")
        setPos(0f, 0.34f, 0f)
    }
    val lowerRing = ModelEntity(MeshResource.createTorus(2.500f, 2.460f), revGoldMat).apply {
        setName("ReversalLowerRing")
        setPos(0f, -0.78f, 0f)
    }
    val archA = ModelEntity(MeshResource.createTorus(2.672f, 2.652f), revGoldMat).apply {
        setName("ReversalArchA")
        setEuler(0f, 34f, 90f)
    }
    val archB = ModelEntity(MeshResource.createTorus(2.672f, 2.652f), revGoldMat).apply {
        setName("ReversalArchB")
        setEuler(0f, -34f, 90f)
    }
    rig.reversalDomeRoot.addChild(upperRing)
    rig.reversalDomeRoot.addChild(equatorRing)
    rig.reversalDomeRoot.addChild(lowerRing)
    rig.reversalDomeRoot.addChild(archA)
    rig.reversalDomeRoot.addChild(archB)
    rig.reversalUpperRing = upperRing
    rig.reversalEquatorRing = equatorRing
    rig.reversalLowerRing = lowerRing
    rig.reversalArchA = archA
    rig.reversalArchB = archB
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

    // 6. 严谨 3 盏物理单位动态光系统（正前上方柔光充分照亮雪球铭牌、木屋与圣诞树彩球）
    val lightRig = Entity().apply {
        setName("ChristmasLightRig")
        setPos(0.15f, 1.48f, -1.45f)
        setEuler(-28f, -15f, 0f)
    }
    val keyDir = DirectionalLightComponent(LightingMood.WARM_GOLD.dirColor, LightingMood.WARM_GOLD.dirBase, false)
    val hearthPt = PointLightComponent(LightingMood.WARM_GOLD.pointColor, LightingMood.WARM_GOLD.pointBase, 8.0f)
    val accentSpot = SpotLightComponent(LightingMood.WARM_GOLD.spotColor, LightingMood.WARM_GOLD.spotBase, 11f, 30f, 58f, false)
    lightRig.components.set(DirectionalLightComponent::class.java, keyDir)
    lightRig.components.set(PointLightComponent::class.java, hearthPt)
    lightRig.components.set(SpotLightComponent::class.java, accentSpot)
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

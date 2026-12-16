package com.hankguo.outsidetheglobe.content

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.DrawOrderGroup
import com.pico.spatial.core.ecs.DrawOrderGroupComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.InteractableComponent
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
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.ShapeResource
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
import kotlinx.coroutines.delay
import kotlin.math.sin

/**
 * 《一颗装不下客厅的雪球》/ Outside the Globe —— 可交互产品实现（V2.0）。
 *
 * 世界观：雪球是世界的容器。每一间真实房间，都是某一枚雪球里的微缩景；尺度可以翻转。
 * 玩法：平面检测落球 → 摇醒 → 球内小屋长到真实尺度 → 拉远，房间缩回球内 → 铭牌 → 重玩。
 *
 * 容器：DefaultStage（Full Space / Mixed），Stage 右手系米制，原点在用户脚部。
 * 资产：cottage.glb（SGS 生成的微缩冬日小屋）、Lantern_01.glb（Poly Haven CC0 摄影测量提灯）。
 * 许可见 docs/asset-licenses.md；规则对照见 docs/rule-compliance.md。
 */
private const val TICK_MS = 50L
private const val PLACING_TICKS = 60 // 3s 平面检测兜底
private const val SHAKE_TICKS = 50 // 2.5s
private const val OVERFLOW_TICKS = 110 // 5.5s
private const val REVEAL_TICKS = 70 // 3.5s
private const val IDLE_AUTO_TICKS = 100 // 5s 无人操作后自动演示一遍（展台/attract loop 兜底）

/** 球心默认落点（桌面高度、用户前方 1.6m）。平面检测成功后由锚点覆盖。 */
private val DEFAULT_CENTER = Vector3(0f, 1.12f, -1.60f)

/** 房间尺度世界落在真实地面：模型半高 0.787 × 0.85 ≈ 0.67m。 */
private val ROOM_CENTER = Vector3(0f, 0.67f, -2.20f)

private const val GLOBE_R = 0.20f
private const val MINI_SCALE = 0.022f // 球内微缩小屋：1.78 × 0.022 ≈ 0.04m
private const val ROOM_SCALE = 0.85f // 房间尺度小屋：1.78 × 0.85 ≈ 1.5m

private enum class Phase { PLACING, IDLE, SHAKE, OVERFLOW, REVEAL }

private class Clock {
    var phase = Phase.PLACING
    var phaseTicks = 0
    var tick = 0
    var idleTicks = 0

    fun to(next: Phase) {
        phase = next
        phaseTicks = 0
        idleTicks = 0
    }

    fun duration(): Int = when (phase) {
        Phase.PLACING -> PLACING_TICKS
        Phase.IDLE -> Int.MAX_VALUE
        Phase.SHAKE -> SHAKE_TICKS
        Phase.OVERFLOW -> OVERFLOW_TICKS
        Phase.REVEAL -> REVEAL_TICKS
    }

    fun progress(): Float =
        (phaseTicks / duration().toFloat()).coerceIn(0f, 1f)

    /** 只接受「摇醒」与「再来一次」，叙事阶段不能被打断。 */
    fun advance() {
        when (phase) {
            Phase.PLACING, Phase.IDLE -> to(Phase.SHAKE)
            Phase.REVEAL -> to(Phase.IDLE)
            else -> Unit
        }
    }

    fun advanceAutomatically() {
        // 展台兜底：无人操作时也把完整叙事走一遍，避免作品停在静态球上。
        if (phase == Phase.IDLE) {
            idleTicks++
            if (idleTicks >= IDLE_AUTO_TICKS) to(Phase.SHAKE)
            return
        }
        if (phaseTicks < duration()) return
        when (phase) {
            Phase.PLACING -> to(Phase.IDLE)
            Phase.SHAKE -> to(Phase.OVERFLOW)
            Phase.OVERFLOW -> to(Phase.REVEAL)
            Phase.REVEAL -> to(Phase.IDLE)
            Phase.IDLE -> Unit
        }
    }
}

private data class Copy(val title: String, val body: String, val action: String)

private fun copyFor(phase: Phase): Copy = when (phase) {
    Phase.PLACING -> Copy(
        "正在找一张桌子",
        "看前方，雪球落到真实桌面",
        "直接开始",
    )
    Phase.IDLE -> Copy(
        "一颗装不下客厅的雪球",
        "点击或捏合，摇醒里面的冬天",
        "摇醒它",
    )
    Phase.SHAKE -> Copy(
        "雪下起来了",
        "球里的灯亮了，小镇松动",
        "摇醒中",
    )
    Phase.OVERFLOW -> Copy(
        "小镇长满了你的客厅",
        "屋子与提灯变成真实尺度",
        "继续看",
    )
    Phase.REVEAL -> Copy(
        "你的客厅，也是一枚雪球",
        "致 HANK · 2026 冬",
        "再来一次",
    )
}

private fun ease(t: Float): Float {
    val u = -2f * t + 2f
    return if (t < 0.5f) 4f * t * t * t else 1f - u * u * u / 2f
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun lerp(a: Vector3, b: Vector3, t: Float): Vector3 =
    Vector3(lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.z, b.z, t))

private fun varying(value: Float) =
    ParticleFloatVaryingProperty(ParticleVaryingPropertyType.CONSTANT, value, 0f)

private fun Entity.transform(): TransformComponent? = components.get(TransformComponent::class.java)

private fun Entity.scale(s: Float) = transform()?.setScaleVector(Vector3(s))

private fun Entity.place(v: Vector3) = transform()?.setPosition(v)

private fun Entity.place(x: Float, y: Float, z: Float) = place(Vector3(x, y, z))

private fun Entity.rotate(pitch: Float, yaw: Float, roll: Float) =
    transform()?.setEulerAngles(EulerAngles(pitch, yaw, roll))

/** 场景实体与组件跨重组保持；平面回调只写普通字段，ECS 写入统一在渲染帧里执行。 */
private object Rig {
    var ready = false
    lateinit var ball: Entity
    lateinit var mini: Entity
    lateinit var room: Entity
    lateinit var shell: Entity
    lateinit var equator: Entity
    lateinit var halo: Entity
    lateinit var snow: Entity
    lateinit var shellMat: PhysicallyBasedMaterial
    lateinit var coreMat: PhysicallyBasedMaterial
    lateinit var point: PointLightComponent
    lateinit var spot: SpotLightComponent
    lateinit var particles: ParticleComponent
    lateinit var simulation: ParticleSimulation
    lateinit var opacity: OpacityControllerComponent
    var miniCottage: Entity? = null
    var roomCottage: Entity? = null
    var lantern: Entity? = null
    var panel: Entity? = null
    var subscription: Cancellable? = null

    @Volatile
    var targetCenter: Vector3 = DEFAULT_CENTER
    var currentCenter: Vector3 = DEFAULT_CENTER

    @Volatile
    var planeFound = false
}

@Composable
fun GlobeExperience() {
    val context = LocalContext.current
    val clock = remember { Clock() }
    val ball = remember { Entity().apply { setName("GlobeOnYourTable") } }
    val mini = remember { Entity().apply { setName("TownInsideTheGlobe") } }
    val room = remember { Entity().apply { setName("TownInYourRoom") } }
    var frame by remember { mutableStateOf(0) }
    val panelSize = panelSize(420.dp, Dp.Unspecified)

    // 20Hz 逻辑时钟；UI 4Hz 重组，避免每帧重组 Compose 树。
    LaunchedEffect(Unit) {
        while (true) {
            delay(TICK_MS)
            clock.tick++
            clock.phaseTicks++
            clock.advanceAutomatically()
            if (clock.tick % 5 == 0) frame = clock.tick
        }
    }

    // 平面检测：只在回调里记录锚点位置，所有 ECS 写入留给渲染帧，避免跨线程组件写。
    DisposableEffect(Unit) {
        Rig.subscription = runCatching {
            PlaneTrackingManager.subscribeAnchorUpdate { update ->
                if (update.event != AnchorUpdate.Event.ADDED &&
                    update.event != AnchorUpdate.Event.UPDATED &&
                    update.event != AnchorUpdate.Event.LOADED
                ) return@subscribeAnchorUpdate
                val anchor = update.anchor
                val horizontal = anchor.planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD
                val surface = anchor.semantics == SemanticLabelType.TABLE ||
                    anchor.semantics == SemanticLabelType.FLOOR ||
                    anchor.semantics == SemanticLabelType.UNKNOWN
                if (!horizontal || !surface || Rig.planeFound) return@subscribeAnchorUpdate
                val p = anchor.transform.position
                Rig.targetCenter = Vector3(p.x, p.y + 0.235f, p.z)
                Rig.planeFound = true
                if (clock.phase == Phase.PLACING) clock.to(Phase.IDLE)
            }
        }.getOrNull()
        runCatching { PlaneTrackingManager.start() }
        onDispose {
            Rig.subscription?.cancel()
            Rig.subscription = null
            runCatching { PlaneTrackingManager.stop() }
            runCatching { ball.destroy(true) }
            runCatching { room.destroy(true) }
            Rig.miniCottage = null
            Rig.roomCottage = null
            Rig.lantern = null
            Rig.panel = null
            Rig.planeFound = false
            Rig.targetCenter = DEFAULT_CENTER
            Rig.currentCenter = DEFAULT_CENTER
            Rig.ready = false
        }
    }

    // 双尺度布局：同一份生成资产各加载一次，分别挂在「球内」与「房间」两个独立根节点下。
    // 不把一套实体从 0.04m 连续放大到 1.5m —— 中间态会变成罩住视野的巨大黄球。
    LaunchedEffect(Unit) {
        while (!Rig.ready) delay(TICK_MS)
        // SDK 6.3.4 的 GLB loader 会覆盖加载节点自身的 transform；缩放必须挂到外层 holder。
        runCatching { Entity.loadSuspend("asset://models/cottage.glb") }
            .onSuccess { model ->
                val holder = Entity().apply { setName("MiniTown") }
                holder.scale(MINI_SCALE)
                holder.addChild(model)
                mini.addChild(holder)
                Rig.miniCottage = holder
            }
        runCatching { Entity.loadSuspend("asset://models/cottage.glb") }
            .onSuccess { model ->
                val holder = Entity().apply { setName("RoomTown") }
                holder.scale(ROOM_SCALE)
                holder.addChild(model)
                room.addChild(holder)
                Rig.roomCottage = holder
            }
        runCatching { Entity.loadSuspend("asset://models/Lantern_01.glb") }
            .onSuccess { model ->
                model.place(0f, -0.07f, 0f)
                model.scale(0.30f)
                ball.addChild(model)
                Rig.lantern = model
            }
    }

    // 3D 手势：命中带 InteractableComponent 的碰撞体（只有雪球本体有）。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectSpatialTapGesture(
                    context,
                    targetedToEntity = TargetEntity.any(),
                ) { clock.advance() }
            },
    )

    val copy = copyFor(clock.phase)
    @Suppress("UNUSED_VARIABLE") frame

    SpatialView(
        update = { _, _ ->
            if (!Rig.ready) return@SpatialView
            val phase = clock.phase
            val p = clock.progress()
            val t = clock.tick
            val b = ease(p)

            // 落点平滑跟随平面锚点；PLACING 阶段从上方 0.5m 落下。
            Rig.currentCenter = lerp(Rig.currentCenter, Rig.targetCenter, 0.08f)
            val center = Rig.currentCenter
            val drop = if (phase == Phase.PLACING) (1f - ease(p)) * 0.5f else 0f
            Rig.ball.place(center.x, center.y + drop, center.z)

            // 双尺度：球内微缩世界 ↔ 地面真实尺度世界，交叉切换而非连续放大。
            val bloom = when (phase) {
                Phase.OVERFLOW -> ease(p)
                Phase.REVEAL -> 1f - ease(p)
                else -> 0f
            }
            Rig.mini.scale(lerp(1f, 0.02f, bloom))
            Rig.miniCottage?.rotate(0f, t * 0.06f, 0f)
            Rig.room.scale(if (bloom > 0.02f) lerp(0.22f, 1f, bloom) else 0.001f)
            Rig.room.place(ROOM_CENTER)
            Rig.room.rotate(0f, t * 0.018f, 0f)
            Rig.roomCottage?.rotate(0f, -t * 0.012f, 0f)
            Rig.lantern?.rotate(0f, t * 0.12f, 0f)

            // 球壳：摇醒时震颤，溢出时轻微膨胀并散开，反转时收束回来。
            val shake = if (phase == Phase.SHAKE) sin(t * 1.1f) * 0.03f * (1f - p) else 0f
            Rig.ball.rotate(0f, shake * 40f, shake * 15f)
            Rig.shell.scale(1f + bloom * 1.4f)
            Rig.shellMat.setOpacity(0.16f - bloom * 0.15f)
            Rig.shellMat.setRoughness(0.02f + bloom * 0.10f)
            Rig.equator.scale(1f + bloom * 0.5f)
            Rig.halo.scale(1f + bloom * 0.8f)
            Rig.equator.rotate(0f, t * 0.42f, 0f)
            Rig.halo.rotate(14f + sin(t * 0.01f) * 6f, -t * 0.68f, t * 0.23f)

            // 三盏动态光 + GPU 雪粒子：随阶段给出可读的因果反馈。
            // 光源移出球心并压低强度：点光贴着球内资产会把它烧成一片过曝黄球。
            val energy = when (phase) {
                Phase.SHAKE -> 0.35f + 0.65f * b
                Phase.OVERFLOW -> 1f
                Phase.REVEAL -> 1f - b
                else -> 0.12f
            }
            Rig.point.intensity = 1.0f + 2.2f * energy
            Rig.point.attenuationRadius = 2.4f + 2.0f * bloom
            Rig.spot.intensity = 0.8f + 1.8f * energy
            Rig.snow.scale(1f + bloom * 2.0f)
            Rig.simulation.vortexStrength = energy * 2.4f
            Rig.simulation.startSpeed = varying(0.02f + bloom * 0.10f)
            Rig.particles.birthRateFull = varying(60f + 300f * energy + 120f * bloom)
            Rig.particles.isEmitting = true

            // 整体淡入；反转阶段略收暗，给铭牌让出注意力。
            val arrive = if (phase == Phase.PLACING) ease(p) else 1f
            Rig.opacity.opacity = arrive * (1f - 0.18f * (if (phase == Phase.REVEAL) b else 0f))
        },
        attachments = {
            AttachmentPanel(
                id = "guide-panel",
                size = panelSize,
                alignment = com.pico.spatial.core.ecs.AttachmentPanelComponent.Alignment.CENTER_LEFT,
            ) {
                Column(
                    modifier = Modifier
                        .width(420.dp)
                        .clip(RoundedCornerShape(26.dp))
                        .background(Color(0xE60F2A28))
                        .padding(horizontal = 28.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(copy.title, fontSize = 32.sp, color = Color(0xFFF4F5F2))
                    Text(copy.body, fontSize = 22.sp, color = Color(0xFFB9CFC8))
                    Button(onClick = { clock.advance() }) {
                        Text(copy.action, fontSize = 24.sp, color = Color(0xFFF4F5F2))
                    }
                }
            }
        },
    ) { content, attachments ->
        if (!Rig.ready) {
            Rig.ball = ball
            Rig.mini = mini
            Rig.room = room
            ball.place(Rig.targetCenter)
            ball.addChild(mini)
            room.place(ROOM_CENTER)
            room.scale(0.001f)

            val group = DrawOrderGroup.create()

            // 车削金属底座 + 铭牌环：雪球是「有收件人的物件」，不是漂浮的球体。
            val plinthMat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.06f, 0.10f, 0.13f, 1f))
                setMetallic(0.92f)
                setRoughness(0.24f)
            }
            val plinth = ModelEntity(MeshResource.createCylinder(0.22f, 0.03f), plinthMat)
            plinth.place(0f, -0.235f, 0f)
            ball.addChild(plinth)
            val rim = ModelEntity(MeshResource.createTorus(0.22f, 0.006f), plinthMat)
            rim.place(0f, -0.22f, 0f)
            ball.addChild(rim)

            // 暖核：球内小屋的窗光来源。
            val coreMat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.06f, 0.16f, 0.20f, 1f))
                setMetallic(0.15f)
                setRoughness(0.32f)
                setEmissiveColor(Color4(0.06f, 0.14f, 0.18f, 1f))
            }
            val core = ModelEntity(MeshResource.createSphere(0.022f), coreMat)
            ball.addChild(core)

            // 液态玻璃球壳：透明排序组避免 MR 中前后层闪烁。
            val shellMat = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
                setBaseColor(Color4(0.70f, 0.90f, 0.93f, 1f))
                setMetallic(0.05f)
                setRoughness(0.02f)
                setOpacity(0.16f)
                // 双面渲染会让球壳内壁在 VST 合成下变成一颗过曝的琥珀实心球，遮住球内资产。
                setCullingMode(MaterialCullingMode.BACK)
                setDepthWrite(false)
                setEmissiveColor(Color4(0.01f, 0.03f, 0.04f, 1f))
            }
            val shell = ModelEntity(MeshResource.createSphere(GLOBE_R), shellMat)
            shell.components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(group, 2))

            // 交互命中体：CollisionComponent + InteractableComponent + HoverEffectComponent 缺一不可。
            shell.components.set(InteractableComponent())
            shell.components.set(
                CollisionComponent(
                    collisionShape = listOf(ShapeResource.createSphere(radius = GLOBE_R)),
                    physicsMaterial = PhysicsMaterialResource(),
                ),
            )
            shell.components.set(HoverEffectComponent())
            ball.addChild(shell)

            val goldMat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
                setBaseColor(Color4(0.98f, 0.72f, 0.40f, 1f))
                setMetallic(0.95f)
                setRoughness(0.16f)
                setEmissiveColor(Color4(0.22f, 0.12f, 0.03f, 1f))
            }
            val equator = ModelEntity(MeshResource.createTorus(0.205f, 0.003f), goldMat)
            ball.addChild(equator)

            val haloMat = UnlitMaterial.create(BlendingMode.ADD).apply {
                setBaseColor(Color4(0.36f, 0.91f, 0.82f, 1f))
                setOpacity(0.26f)
                setDepthWrite(false)
            }
            val halo = ModelEntity(MeshResource.createTorus(0.255f, 0.002f), haloMat)
            halo.components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(group, 1))
            ball.addChild(halo)

            // GPU 雪粒子：球形体积发射 + 涡旋 + 加色混合。
            val snow = Entity().apply { setName("SnowParticles") }
            val particles = ParticleComponent()
            particles.emitterShape = ParticleEmitterShape(
                ParticleEmitterShapeType.SPHERE,
                Vector3(0.34f),
                ParticleEmissionLocation.VOLUME,
                360f,
                0f,
            )
            val simulation = particles.mainSimulation
            simulation.material.blendingMode = ParticleBlendingMode.ADDITIVE
            simulation.maxParticleCount = 900
            simulation.lifetime = varying(5.5f)
            simulation.startSize = varying(0.022f)
            simulation.startSpeed = varying(0.02f)
            simulation.emitSpreadingAngle = 30f
            simulation.isVortexEnabled = true
            simulation.vortexStrength = 0f
            simulation.acceleration = Vector3(0f, -0.018f, 0f)
            particles.birthRateFull = varying(60f)
            particles.isLoop = true
            particles.isEmitting = true
            snow.components.set(ParticleComponent::class.java, particles)
            ball.addChild(snow)

            // 光源挂在球外偏上，而不是球心：贴着微缩资产的近距离高强度点光会过曝。
            val lightRig = Entity().apply { setName("WinterLights") }
            lightRig.place(0f, 0.55f, 0.35f)
            val point = PointLightComponent(Color4(1f, 0.72f, 0.42f, 1f), 1.0f, 2.4f)
            val spot = SpotLightComponent(Color4(0.55f, 0.88f, 1f, 1f), 0.8f, 8f, 18f, 42f, false)
            val moon = DirectionalLightComponent(Color4(0.48f, 0.70f, 0.92f, 1f), 0.7f, false)
            lightRig.components.set(PointLightComponent::class.java, point)
            lightRig.components.set(SpotLightComponent::class.java, spot)
            lightRig.components.set(DirectionalLightComponent::class.java, moon)
            ball.addChild(lightRig)

            // 初值必须为 1：OpacityControllerComponent(0f) 会让整个场景在真机不可见。
            val opacity = OpacityControllerComponent(1f)
            ball.components.set(OpacityControllerComponent::class.java, opacity)

            Rig.apply {
                this.shell = shell
                this.equator = equator
                this.halo = halo
                this.snow = snow
                this.shellMat = shellMat
                this.coreMat = coreMat
                this.point = point
                this.spot = spot
                this.particles = particles
                this.simulation = simulation
                this.opacity = opacity
                ready = true
            }
        }

        content.addEntity(ball)
        content.addEntity(room)
        attachments.entity("guide-panel")?.let { panel ->
            panel.components[TransformComponent::class.java]?.setPosition(Vector3(0.62f, 1.30f, -1.35f))
            content.addEntity(panel)
            Rig.panel = panel
        }
    }
}

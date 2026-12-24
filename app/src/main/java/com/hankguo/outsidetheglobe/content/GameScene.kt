package com.hankguo.outsidetheglobe.content

import android.util.Log
import com.pico.spatial.core.ecs.AccessibilityComponent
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
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlin.math.abs
import kotlin.math.sin

private const val SCENE_TAG = "OutsideTheGlobeScene"
internal val DEFAULT_TABLE_ANCHOR = Vector3(-0.04f, 1.20f, -1.08f)

private fun varying(value: Float) =
    ParticleFloatVaryingProperty(ParticleVaryingPropertyType.CONSTANT, value, 0f)

private fun Entity.transform(): TransformComponent? = components[TransformComponent::class.java]
private fun Entity.setScale(value: Float) = transform()?.setScaleVector(Vector3(value))
private fun Entity.setPos(value: Vector3) = transform()?.setPosition(value)
private fun Entity.setPos(x: Float, y: Float, z: Float) = setPos(Vector3(x, y, z))
private fun Entity.setEuler(pitch: Float, yaw: Float, roll: Float) =
    transform()?.setEulerAngles(EulerAngles(pitch, yaw, roll))

private suspend fun <T> loadAsset(label: String, loader: suspend () -> T): T? =
    try {
        loader()
    } catch (error: CancellationException) {
        throw error
    } catch (error: Throwable) {
        Log.e(SCENE_TAG, "asset_failed label=$label message=${error.message}", error)
        null
    }

private fun Entity.bindIblRecursively(iblEntity: Entity) {
    runCatching {
        components.set(
            ImageBasedLightReceiverComponent::class.java,
            ImageBasedLightReceiverComponent(iblEntity),
        )
    }
    getChildren().forEach { it.bindIblRecursively(iblEntity) }
}

internal class SceneRig {
    var ready = false
    var disposed = false

    val sceneRoot = Entity().apply { setName("SceneRoot") }
    val globeRoot = Entity().apply { setName("GlobeRoot") }
    val fallbackTableRoot = Entity().apply { setName("FallbackTable") }
    val miniWorldRoot = Entity().apply { setName("MiniWorldRoot") }
    val roomWorldRoot = Entity().apply { setName("RoomWorldRoot") }
    val reversalDomeRoot = Entity().apply { setName("ReversalDomeRoot") }
    val lanternRoot = Entity().apply { setName("HeldLantern") }
    val memoryRoot = Entity().apply { setName("LostMemory") }
    val musicBoxRoot = Entity().apply { setName("MusicBox") }
    val memories = mutableListOf<Entity>()
    val stations = mutableListOf<Entity>()
    val windows = mutableListOf<Entity>()
    val laneLights = mutableListOf<Entity>()
    val trail = mutableListOf<Entity>()
    var ember: Entity? = null
    var warmPane: Entity? = null
    var award: Entity? = null
    var snowBank: Entity? = null
    var lastExpansion = -1f
    val eyeGazeRoot = Entity().apply { setName("EyeGazeGlow") }
    val taskGuideRoot = Entity().apply { setName("TaskGuide") }
    val guideDots = mutableListOf<Entity>()
    var guideMat: UnlitMaterial? = null
    val iblEntity = Entity().apply { setName("ChristmasStudioIBL") }
    val ambientAudioEntity = Entity().apply { setName("AmbientAudioHost") }
    val lightRigEntity = Entity().apply { setName("GameLightRig") }

    var globeHitEntity: Entity? = null
    var lanternHitEntity: Entity? = null
    var memoryHitEntity: Entity? = null
    var musicBoxHitEntity: Entity? = null
    var storyPanel: Entity? = null
    var miniVillageHolder: Entity? = null
    var snowFloorPad: Entity? = null
    var roomVillageHolder: Entity? = null
    var roomTreeMainHolder: Entity? = null
    var roomTreeSideHolder: Entity? = null
    var musicBoxCrank: Entity? = null
    var lanternFlame: Entity? = null
    var roomSnowEntity: Entity? = null
    var outerSnowEntity: Entity? = null

    var glassDomeMat: PhysicallyBasedMaterial? = null
    var reversalGlassMat: UnlitMaterial? = null
    var lanternFlameMat: UnlitMaterial? = null
    var snowGroundMat: PhysicallyBasedMaterial? = null

    var globeOpacity: OpacityControllerComponent? = null
    var miniWorldOpacity: OpacityControllerComponent? = null
    var roomOpacity: OpacityControllerComponent? = null
    var reversalOpacity: OpacityControllerComponent? = null
    var memoryOpacity: OpacityControllerComponent? = null
    var lanternOpacity: OpacityControllerComponent? = null

    var keyDirLight: DirectionalLightComponent? = null
    var hearthPointLight: PointLightComponent? = null
    var accentSpotLight: SpotLightComponent? = null

    var globeParticles: ParticleComponent? = null
    var roomParticles: ParticleComponent? = null
    var outerParticles: ParticleComponent? = null
    var globeSnowSim: ParticleSimulation? = null
    var roomSnowSim: ParticleSimulation? = null

    var iblTexture: TextureResource? = null
    var frostDomeTex: TextureResource? = null
    var snowflakeTex: TextureResource? = null
    var snowDiffTex: TextureResource? = null
    var snowNormTex: TextureResource? = null
    var snowRoughTex: TextureResource? = null
    var iblReady = false

    val audio = SpatialAudioController()

    @Volatile
    var targetAnchor = DEFAULT_TABLE_ANCHOR
    var currentAnchor = DEFAULT_TABLE_ANCHOR

    @Volatile
    var planeFound = false
    var worldPlacementActive = false

    var eyeEnabled = false
    var eyePosition: Vector3? = null
    var eyeRotation: Quat? = null

    private var lastPhase: GamePhase? = null
    private var lastChapter = -1
    private var lastCompleted = -1
    private var lastRoomMix = -1f
    private var lastRevealMix = -1f
    private var lastSnowRate = -1
    private var lastRoomRate = -1
    private var lastOuterRate = -1
    var firstFrameLogged = false
    var lastDiagnosticBucket = -1

    fun resetFrameCache() {
        lastPhase = null
        lastChapter = -1
        lastCompleted = -1
        lastRoomMix = -1f
        lastRevealMix = -1f
    }

    fun destroyAll() {
        if (disposed) return
        disposed = true
        ready = false
        audio.release()
        runCatching { sceneRoot.destroy(true) }
        listOf(
            iblTexture,
            frostDomeTex,
            snowflakeTex,
            snowDiffTex,
            snowNormTex,
            snowRoughTex,
        ).forEach { runCatching { it?.close() } }
        iblTexture = null
        frostDomeTex = null
        snowflakeTex = null
        snowDiffTex = null
        snowNormTex = null
        snowRoughTex = null
    }

    fun updateCachedState(phase: GamePhase, chapter: Int, completed: Int) {
        lastPhase = phase
        lastChapter = chapter
        lastCompleted = completed
    }

    fun stateChanged(phase: GamePhase, chapter: Int, completed: Int) =
        lastPhase != phase || lastChapter != chapter || lastCompleted != completed

    fun shouldUpdateRoom(mix: Float): Boolean {
        val changed = abs(lastRoomMix - mix) > 0.001f
        if (changed) lastRoomMix = mix
        return changed
    }

    fun shouldUpdateReveal(mix: Float): Boolean {
        val changed = abs(lastRevealMix - mix) > 0.001f
        if (changed) lastRevealMix = mix
        return changed
    }

    fun updateSnowRates(globe: Int, room: Int, outer: Int) {
        if (globe != lastSnowRate) {
            globeParticles?.birthRateFull = varying(globe.toFloat())
            globeParticles?.isEmitting = globe > 0
            lastSnowRate = globe
        }
        if (room != lastRoomRate) {
            roomParticles?.birthRateFull = varying(room.toFloat())
            roomParticles?.isEmitting = room > 0
            lastRoomRate = room
        }
        if (outer != lastOuterRate) {
            outerParticles?.birthRateFull = varying(outer.toFloat())
            outerParticles?.isEmitting = outer > 0
            lastOuterRate = outer
        }
    }
}

private fun interactable(
    name: String,
    label: String,
    shape: ShapeResource,
): Entity = Entity().apply {
    setName(name)
    components.set(InteractableComponent::class.java, InteractableComponent())
    components.set(
        CollisionComponent::class.java,
        CollisionComponent(
            collisionShape = listOf(shape),
            physicsMaterial = PhysicsMaterialResource(),
        ),
    )
    components.set(HoverEffectComponent::class.java, HoverEffectComponent())
    components.set(
        AccessibilityComponent::class.java,
        AccessibilityComponent(label).apply { isAccessibilityElement = true },
    )
}

private fun pbr(
    color: Color4,
    roughness: Float = 0.55f,
    metallic: Float = 0f,
    emissive: Color4? = null,
): PhysicallyBasedMaterial = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
    setBaseColor(color)
    setRoughness(roughness)
    setMetallic(metallic)
    emissive?.let(::setEmissiveColor)
}

private fun glow(color: Color4, opacity: Float = 1f): UnlitMaterial =
    UnlitMaterial.create(BlendingMode.ADD).apply {
        setBaseColor(color)
        setOpacity(opacity)
        setDepthWrite(false)
    }

// Mesh creation synchronously waits on the spatial runtime. Keep ECS mutations on Main.
private suspend fun sphere(radius: Float) = withContext(Dispatchers.IO) {
    MeshResource.createSphere(radius)
}
private suspend fun cylinder(height: Float, radius: Float) = withContext(Dispatchers.IO) {
    MeshResource.createCylinder(height, radius)
}

internal suspend fun buildInitialScene(rig: SceneRig) {
    val transparentOrder = DrawOrderGroup.create()
    rig.sceneRoot.addChild(rig.iblEntity)
    rig.sceneRoot.addChild(rig.ambientAudioEntity)
    rig.sceneRoot.addChild(rig.fallbackTableRoot)
    rig.sceneRoot.addChild(rig.globeRoot)
    rig.sceneRoot.addChild(rig.roomWorldRoot)
    rig.sceneRoot.addChild(rig.reversalDomeRoot)
    rig.sceneRoot.addChild(rig.lanternRoot)
    rig.sceneRoot.addChild(rig.memoryRoot)
    rig.sceneRoot.addChild(rig.musicBoxRoot)
    rig.sceneRoot.addChild(rig.eyeGazeRoot)
    rig.sceneRoot.addChild(rig.taskGuideRoot)
    rig.sceneRoot.addChild(rig.lightRigEntity)
    rig.sceneRoot.enabled = true

    rig.globeRoot.setPos(DEFAULT_TABLE_ANCHOR)
    rig.globeRoot.setScale(1f)
    rig.globeRoot.enabled = true
    rig.lanternRoot.enabled = true
    rig.musicBoxRoot.enabled = true
    rig.globeOpacity = OpacityControllerComponent(1f)
    rig.globeRoot.components.set(OpacityControllerComponent::class.java, rig.globeOpacity!!)
    rig.miniWorldRoot.setPos(0f, 0.068f, 0f)
    rig.miniWorldOpacity = OpacityControllerComponent(1f)
    rig.miniWorldRoot.components.set(OpacityControllerComponent::class.java, rig.miniWorldOpacity!!)
    rig.globeRoot.addChild(rig.miniWorldRoot)

    val glassMat = PhysicallyBasedMaterial.create(BlendingMode.FADE).apply {
        setBaseColor(Color4(0.88f, 0.96f, 1f, 1f))
        setMetallic(0.05f)
        setRoughness(0.04f)
        setOpacity(0.095f)
        setCullingMode(MaterialCullingMode.BACK)
        setDepthWrite(false)
        setEmissiveColor(Color4(0.02f, 0.04f, 0.07f, 1f))
    }
    rig.glassDomeMat = glassMat
    ModelEntity(sphere(0.24f), glassMat).apply {
        setName("CrystalGlassDome")
        setPos(0f, 0.235f, 0f)
        components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(transparentOrder, 2))
        rig.globeRoot.addChild(this)
    }
    rig.globeHitEntity = interactable(
        "GlobeInteractable",
        "雪球。轻触开局或补光，最终章拖动选择结局",
        ShapeResource.createSphere(0.29f),
    ).apply {
        setPos(0f, 0.235f, 0f)
        rig.globeRoot.addChild(this)
    }

    val globeSnow = createSnow(
        parent = rig.globeRoot,
        name = "GlobeInnerSnow",
        position = Vector3(0f, 0.255f, 0f),
        shape = ParticleEmitterShape(
            ParticleEmitterShapeType.SPHERE,
            Vector3(0.145f),
            ParticleEmissionLocation.VOLUME,
            360f,
            0f,
        ),
        maxParticles = 220,
        lifetime = 2.6f,
        size = 0.014f,
        speed = 0.018f,
        acceleration = Vector3(0f, -0.015f, 0f),
        initialRate = 55,
        local = true,
    )
    rig.globeParticles = globeSnow.component
    rig.globeSnowSim = globeSnow.component.mainSimulation

    rig.roomWorldRoot.enabled = false
    rig.roomOpacity = OpacityControllerComponent(0f)
    rig.roomWorldRoot.components.set(OpacityControllerComponent::class.java, rig.roomOpacity!!)
    rig.snowGroundMat = pbr(Color4(0.94f, 0.97f, 1f, 1f), 0.90f)
    ModelEntity(cylinder(0.012f, 1.25f), rig.snowGroundMat!!).apply {
        setName("LivingRoomSnowPad")
        setPos(0f, 0.006f, -1.05f)
        rig.roomWorldRoot.addChild(this)
        rig.snowFloorPad = this
    }

    rig.lanternOpacity = OpacityControllerComponent(1f)
    rig.lanternRoot.components.set(OpacityControllerComponent::class.java, rig.lanternOpacity!!)
    rig.lanternHitEntity = interactable(
        "LanternInteractable",
        "黄铜提灯。捏住拖到未点亮的物件旁",
        ShapeResource.createSphere(0.17f),
    ).apply {
        setPos(0f, 0.127f, 0f)
        rig.lanternRoot.addChild(this)
    }
    rig.lanternFlameMat = glow(Color4(1f, 0.68f, 0.24f, 1f), 0.90f)
    rig.lanternFlame = ModelEntity(sphere(0.012f), rig.lanternFlameMat!!).apply {
        setName("LanternFlame")
        setPos(0f, 0.052f, 0f)
        rig.lanternRoot.addChild(this)
    }
    rig.lanternRoot.addChild(Entity().apply {
        setName("LanternWarmthLight")
        setPos(0f, 0.06f, 0f)
        components.set(
            PointLightComponent::class.java,
            PointLightComponent(Color4(1f, 0.62f, 0.26f, 1f), 65f, 0.90f),
        )
    })

    rig.memoryOpacity = OpacityControllerComponent(0.12f)
    rig.memoryRoot.components.set(OpacityControllerComponent::class.java, rig.memoryOpacity!!)
    rig.memoryHitEntity = interactable(
        "MemoryInteractable",
        "捏住物件，拖到木屋的微光处",
        ShapeResource.createSphere(0.17f),
    ).apply { rig.memoryRoot.addChild(this) }
    rig.memoryRoot.enabled = false

    rig.musicBoxHitEntity = interactable(
        "Workshop", "拖动摇柄、推窗或向上拨火",
        ShapeResource.createBox(Vector3(0.34f, 0.30f, 0.28f)),
    ).apply { rig.musicBoxRoot.addChild(this) }

    ModelEntity(
        sphere(0.018f),
        glow(Color4(0.50f, 0.90f, 1f, 1f), 0.72f),
    ).apply {
        setPos(0f, 0f, -0.38f)
        rig.eyeGazeRoot.addChild(this)
    }
    rig.eyeGazeRoot.enabled = false

    rig.guideMat = glow(Color4(1f, 0.80f, 0.38f, 1f), 0.72f)
    val spark = sphere(0.0035f)
    repeat(6) { index ->
        ModelEntity(spark, rig.guideMat!!).apply {
            setName("TaskGuideDot$index")
            rig.taskGuideRoot.addChild(this)
            rig.guideDots += this
        }
    }
    rig.taskGuideRoot.enabled = false

    val roomSnow = createSnow(
        parent = rig.sceneRoot,
        name = "LivingRoomSnow",
        position = Vector3(0f, 1.85f, -1.20f),
        shape = ParticleEmitterShape(
            ParticleEmitterShapeType.BOX,
            Vector3(2.6f, 0.25f, 2.2f),
            ParticleEmissionLocation.VOLUME,
            360f,
            0f,
        ),
        maxParticles = 280,
        lifetime = 5.5f,
        size = 0.022f,
        speed = 0.030f,
        acceleration = Vector3(0f, -0.045f, 0f),
        initialRate = 0,
        local = false,
    )
    rig.roomParticles = roomSnow.component
    rig.roomSnowEntity = roomSnow.entity
    rig.roomSnowSim = roomSnow.component.mainSimulation
    roomSnow.entity.enabled = false

    rig.reversalDomeRoot.enabled = false
    rig.reversalOpacity = OpacityControllerComponent(0f)
    rig.reversalDomeRoot.components.set(OpacityControllerComponent::class.java, rig.reversalOpacity!!)
    rig.reversalGlassMat = UnlitMaterial.create(BlendingMode.ADD).apply {
        setBaseColor(Color4(0.92f, 0.96f, 1f, 1f))
        setOpacity(0f)
        setCullingMode(MaterialCullingMode.FRONT)
        setDepthWrite(false)
    }
    ModelEntity(sphere(2.70f), rig.reversalGlassMat!!).apply {
        setName("ReversalGlassDome")
        components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(transparentOrder, 3))
        rig.reversalDomeRoot.addChild(this)
    }
    val outerSnow = createSnow(
        parent = rig.reversalDomeRoot,
        name = "ReversalOuterSnow",
        position = Vector3(0f, 1.25f, 0f),
        shape = ParticleEmitterShape(
            ParticleEmitterShapeType.SPHERE,
            Vector3(2.65f),
            ParticleEmissionLocation.SURFACE,
            360f,
            0f,
        ),
        maxParticles = 200,
        lifetime = 5.0f,
        size = 0.030f,
        speed = 0.028f,
        acceleration = Vector3(0f, -0.040f, 0f),
        initialRate = 0,
        local = false,
    )
    rig.outerParticles = outerSnow.component
    rig.outerSnowEntity = outerSnow.entity

    buildLights(rig)
}

private fun buildLights(rig: SceneRig) {
    val key = DirectionalLightComponent(Color4(1f, 0.94f, 0.84f, 1f), 360f, false)
    val hearth = PointLightComponent(Color4(1f, 0.62f, 0.28f, 1f), 95f, 6.0f)
    val rim = SpotLightComponent(Color4(0.60f, 0.82f, 1f, 1f), 110f, 9f, 32f, 58f, false)
    rig.keyDirLight = key
    rig.hearthPointLight = hearth
    rig.accentSpotLight = rim
    rig.lightRigEntity.addChild(Entity().apply {
        setName("WinterKey")
        setEuler(-42f, -24f, 0f)
        components.set(DirectionalLightComponent::class.java, key)
    })
    rig.lightRigEntity.addChild(Entity().apply {
        setName("WarmFill")
        setPos(-0.42f, 0.92f, 0.15f)
        components.set(PointLightComponent::class.java, hearth)
    })
    rig.lightRigEntity.addChild(Entity().apply {
        setName("SnowRim")
        setPos(0.95f, 1.65f, -0.40f)
        setEuler(-38f, 24f, 0f)
        components.set(SpotLightComponent::class.java, rim)
    })
}

private class SnowHandle(
    val entity: Entity,
    val component: ParticleComponent,
)

private fun createSnow(
    parent: Entity,
    name: String,
    position: Vector3,
    shape: ParticleEmitterShape,
    maxParticles: Int,
    lifetime: Float,
    size: Float,
    speed: Float,
    acceleration: Vector3,
    initialRate: Int,
    local: Boolean,
): SnowHandle {
    val entity = Entity().apply {
        setName(name)
        setPos(position)
    }
    val particles = ParticleComponent().apply {
        emitterShape = shape
        mainSimulation.material.blendingMode = ParticleBlendingMode.ADDITIVE
        mainSimulation.simulationSpace = if (local) ParticleSpace.LOCAL else ParticleSpace.WORLD
        mainSimulation.descriptionSpace = ParticleSpace.LOCAL
        mainSimulation.maxParticleCount = maxParticles
        mainSimulation.lifetime = varying(lifetime)
        mainSimulation.startSize = varying(size)
        mainSimulation.startSpeed = varying(speed)
        mainSimulation.isVortexEnabled = true
        mainSimulation.vortexStrength = 0.45f
        mainSimulation.acceleration = acceleration
        birthRateFull = varying(initialRate.toFloat())
        isLoop = true
        isEmitting = initialRate > 0
    }
    entity.components.set(ParticleComponent::class.java, particles)
    parent.addChild(entity)
    return SnowHandle(entity, particles)
}

internal suspend fun loadSceneAssets(rig: SceneRig) = coroutineScope {
    val hdrJob = async(Dispatchers.IO) {
        loadAsset("christmas_studio_1k.hdr") {
            val options = ImageBasedLightingGenerationOption().apply {
                name = "ChristmasStudioIBL"
                textureEncoding = TextureEncoding.LINEAR
                colorSpace = TextureColorSpace.SRGB
                desiredCubemapFaceSize = 256L
                sampleQuality = ImageBasedLightingSampleQuality.NORMAL
            }
            TextureResource.load("env/christmas_studio_1k.hdr", LoadType.FROM_ASSETS, options)
        }
    }
    val frostJob = async(Dispatchers.IO) {
        loadAsset("frost_dome_360.jpg") {
            TextureResource.load("textures/frost_dome_360.jpg", LoadType.FROM_ASSETS)
        }
    }
    val flakeJob = async(Dispatchers.IO) {
        loadAsset("snowflake_crystal.png") {
            TextureResource.load("textures/snowflake_crystal.png", LoadType.FROM_ASSETS)
        }
    }
    val snowDiffJob = async(Dispatchers.IO) {
        loadAsset("snow_diff") {
            TextureResource.load("textures/snow_02_diff_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val snowNormJob = async(Dispatchers.IO) {
        loadAsset("snow_norm") {
            TextureResource.load("textures/snow_02_nor_gl_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val snowRoughJob = async(Dispatchers.IO) {
        loadAsset("snow_rough") {
            TextureResource.load("textures/snow_02_rough_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val pedestalJob = async {
        loadAsset("AtelierBase.glb") { Entity.loadSuspend("asset://models/AtelierBase.glb") }
    }
    val miniVillageJob = async {
        loadAsset("mini_village") { Entity.loadSuspend("asset://models/christmas_village.glb") }
    }
    val roomVillageJob = async {
        loadAsset("room_village") { Entity.loadSuspend("asset://models/christmas_village.glb") }
    }
    val treeMainJob = async {
        loadAsset("tree_main") { Entity.loadSuspend("asset://models/christmas_tree.glb") }
    }
    val treeSideJob = async {
        loadAsset("tree_side") { Entity.loadSuspend("asset://models/christmas_tree.glb") }
    }
    val lanternJob = async {
        loadAsset("Lantern_01.glb") { Entity.loadSuspend("asset://models/Lantern_01.glb") }
    }

    hdrJob.await()?.let { texture ->
        if (!rig.disposed) {
            rig.iblTexture = texture
            runCatching {
                rig.iblEntity.components.set(
                    ImageBasedLightComponent::class.java,
                    ImageBasedLightComponent(ImageBasedLightSource.Single(texture), 1.35f),
                )
                rig.iblReady = true
                rig.globeRoot.bindIblRecursively(rig.iblEntity)
                rig.fallbackTableRoot.bindIblRecursively(rig.iblEntity)
                rig.roomWorldRoot.bindIblRecursively(rig.iblEntity)
                rig.lanternRoot.bindIblRecursively(rig.iblEntity)
                rig.memoryRoot.bindIblRecursively(rig.iblEntity)
                rig.musicBoxRoot.bindIblRecursively(rig.iblEntity)
            }.onFailure { Log.w(SCENE_TAG, "IBL fallback: ${it.message}") }
        }
    }
    frostJob.await()?.let { texture ->
        rig.frostDomeTex = texture
        runCatching { rig.reversalGlassMat?.setBaseColorTexture(texture) }
    }
    flakeJob.await()?.let { texture ->
        rig.snowflakeTex = texture
        rig.globeSnowSim?.material?.baseColorMap = texture
        rig.roomSnowSim?.material?.baseColorMap = texture
        rig.outerParticles?.mainSimulation?.material?.baseColorMap = texture
    }
    val diff = snowDiffJob.await()
    val norm = snowNormJob.await()
    val rough = snowRoughJob.await()
    rig.snowDiffTex = diff
    rig.snowNormTex = norm
    rig.snowRoughTex = rough
    rig.snowGroundMat?.apply {
        diff?.let { runCatching { setBaseColorTexture(it) } }
        norm?.let { runCatching { setNormalTexture(it); setNormalScale(0.55f) } }
        rough?.let { runCatching { setRoughnessTexture(it) } }
    }

    pedestalJob.await()?.let { model ->
        val holder = Entity().apply {
            setName("PedestalHolder")
            setScale(1f)
            setEuler(0f, 42f, 0f)
            addChild(model)
            rig.globeRoot.addChild(this)
        }
        if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
    } ?: addPedestalFallback(rig)

    miniVillageJob.await()?.let { model ->
        val holder = Entity().apply {
            setName("MiniVillageHolder")
            setScale(0.38f)
            setEuler(0f, -35f, 0f)
            addChild(model)
            rig.miniWorldRoot.addChild(this)
            rig.miniVillageHolder = this
        }
        if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
    }

    roomVillageJob.await()?.let { model ->
        val holder = Entity().apply {
            setName("RoomVillageHolder")
            setPos(0f, 0.008f, -1.05f)
            setScale(1.45f)
            setEuler(0f, -28f, 0f)
            addChild(model)
            rig.roomWorldRoot.addChild(this)
            rig.roomVillageHolder = this
        }
        if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
    }
    treeMainJob.await()?.let { model ->
        val holder = Entity().apply {
            setName("RoomTreeMainHolder")
            setPos(1.02f, 0f, -1.23f)
            setScale(0.95f)
            setEuler(0f, -20f, 0f)
            addChild(model)
            rig.roomWorldRoot.addChild(this)
            rig.roomTreeMainHolder = this
        }
        if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
    }
    treeSideJob.await()?.let { model ->
        val holder = Entity().apply {
            setName("RoomTreeSideHolder")
            setPos(-0.96f, 0f, -1.15f)
            setScale(0.74f)
            setEuler(0f, 28f, 0f)
            addChild(model)
            rig.roomWorldRoot.addChild(this)
            rig.roomTreeSideHolder = this
        }
        if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
    }
    lanternJob.await()?.let { model ->
        val holder = Entity().apply {
            setName("LanternModelHolder")
            setPos(0f, -0.015f, 0f)
            setScale(0.70f)
            setEuler(0f, -20f, 0f)
            addChild(model)
            rig.lanternRoot.addChild(this)
        }
        if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
    } ?: addLanternFallback(rig)

    // Load small props in order. Bound simultaneous native uploads during cold boot.
    suspend fun attach(name: String, parent: Entity, pos: Vector3 = Vector3.ZERO, scale: Float = 1f): Entity {
        val model = Entity.loadSuspend("asset://models/$name.glb")
        val holder = Entity()
        holder.setName(name)
        holder.setPos(pos)
        holder.setScale(scale)
        holder.addChild(model)
        parent.addChild(holder)
        if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
        return holder
    }
    attach("MarquetryTable", rig.fallbackTableRoot)
    for (name in listOf("SolsticeBell", "FrostPane", "Ember")) {
        rig.memories += attach(name, rig.memoryRoot)
    }
    val box = attach("WinterBox", rig.musicBoxRoot)
    rig.stations += box
    rig.musicBoxCrank = attach("Winder", box, Vector3(0f, 0.176f, 0f))
    rig.stations += attach("FrostPane", rig.musicBoxRoot)
    rig.warmPane = attach("LitPane", rig.musicBoxRoot, Vector3(0f, 0f, 0.003f))
    rig.stations += attach("Stove", rig.musicBoxRoot)
    rig.ember = attach("Ember", rig.musicBoxRoot, Vector3(0f, -0.012f, 0.032f))
    rig.award = attach("SolsticeBell", rig.globeRoot, Vector3(0f, 0.47f, 0f), 0.56f)
    for (side in listOf(-1f, 1f)) {
        rig.windows += attach("LitPane", rig.globeRoot, Vector3(side * 0.048f, 0.136f, 0.114f), 0.23f)
    }
    for (side in listOf(-1f, 1f)) {
        val house = attach("Gatehouse", rig.roomWorldRoot,
            Vector3(side * 0.65f, 0.012f, if (side < 0f) -0.50f else -0.62f), 0.89f)
        house.setEuler(0f, -side * 22f, 0f)
        for (x in listOf(-0.105f, 0.105f)) {
            rig.laneLights += attach("LitPane", house, Vector3(x, 0.157f, 0.164f), 0.76f)
                .also { it.enabled = false }
        }
    }
    // Paths and village share the same local floor rather than separate screen offsets.
    val pathMesh = cylinder(0.017f, 0.087f)
    val stone = pbr(Color4(0.28f, 0.20f, 0.14f, 1f), 0.82f)
    for (i in 0..7) {
        val pad = ModelEntity(pathMesh, stone)
        pad.setPos(sin(i * 0.92f) * 0.19f, 0.018f, 0.12f - i * 0.145f)
        rig.roomWorldRoot.addChild(pad)
        rig.trail += pad
    }
    rig.snowBank = ModelEntity(cylinder(0.014f, 0.49f), rig.snowGroundMat!!).apply {
        rig.sceneRoot.addChild(this)
    }
    if (!rig.disposed) {
        rig.audio.attachAndStart(rig.ambientAudioEntity, rig.globeRoot)
        rig.resetFrameCache()
        Log.i(SCENE_TAG, "ASSETS_READY ibl=${rig.iblReady} anchor=${rig.currentAnchor}")
    }
}

private suspend fun addPedestalFallback(rig: SceneRig) {
    ModelEntity(
        cylinder(0.14f, 0.16f),
        pbr(Color4(0.20f, 0.10f, 0.06f, 1f), 0.35f),
    ).apply {
        setPos(0f, 0.07f, 0f)
        rig.globeRoot.addChild(this)
    }
}

private suspend fun addLanternFallback(rig: SceneRig) {
    val metal = pbr(Color4(0.58f, 0.36f, 0.13f, 1f), 0.28f, 0.75f)
    ModelEntity(cylinder(0.12f, 0.07f), metal).apply {
        setPos(0f, 0.04f, 0f)
        rig.lanternRoot.addChild(this)
    }
    ModelEntity(withContext(Dispatchers.IO) { MeshResource.createTorus(0.14f, 0.132f) }, metal).apply {
        setPos(0f, 0.19f, 0f)
        setEuler(90f, 0f, 0f)
        rig.lanternRoot.addChild(this)
    }
}

internal fun updateSceneFrame(rig: SceneRig, game: SnowGlobeGame, dtSec: Float) {
    if (!rig.firstFrameLogged) {
        rig.firstFrameLogged = true
        Log.i(
            SCENE_TAG,
            "FRAME_READY anchor=${rig.currentAnchor} phase=${game.phase} arrival=${game.arrival}",
        )
    }
    val diagnosticBucket = (game.animTimeSec / 5f).toInt()
    if (diagnosticBucket != rig.lastDiagnosticBucket) {
        rig.lastDiagnosticBucket = diagnosticBucket
        Log.i(
            SCENE_TAG,
            "FRAME_STATUS t=${game.animTimeSec} arrival=${game.arrival} phase=${game.phase} " +
                "mode=${game.mode} completed=${game.completedCount} ending=${game.ending} " +
                "globe=${rig.globeRoot.transform()?.position} globeEnabled=${rig.globeRoot.enabled} " +
                "rootEnabled=${rig.sceneRoot.enabled} lantern=${rig.lanternRoot.transform()?.position}",
        )
    }
    val target = rig.targetAnchor
    val anchorBlend = 1f - kotlin.math.exp(-dtSec * 3.2f)
    rig.currentAnchor = Vector3.lerp(rig.currentAnchor, target, anchorBlend)
    val anchor = rig.currentAnchor
    val arrive = game.arrival
    val shake = sin(game.animTimeSec * 24f) * (game.shakeImpulseSec / 1.8f) * 7f
    rig.globeRoot.setPos(anchor + game.globeOffset + Vector3(0f, (1f - arrive) * 0.20f, 0f))
    rig.globeRoot.setEuler(shake * 0.25f, shake * 0.35f, shake)
    rig.globeOpacity?.opacity = arrive.coerceIn(0.02f, 1f)
    rig.miniVillageHolder?.setEuler(0f, -35f + sin(game.animTimeSec * 0.35f) * 8f, 0f)
    val miniMix = if (game.phase == GamePhase.ENDING && game.ending == Ending.RELEASED) {
        1f - smoothStep((game.endingTimeSec - 0.50f) / 0.90f)
    } else {
        1f
    }
    rig.miniWorldRoot.enabled = miniMix > 0.01f
    rig.miniWorldOpacity?.opacity = miniMix

    val lift = smoothStep((game.lanternPosition - SnowGlobeGame.LANTERN_HOME).length() / 0.11f)
    val lamp = game.lanternPosition + Vector3(0f, -0.104f * (1f - lift), 0f)
    rig.lanternRoot.setPos(anchor + lamp)
    rig.lanternRoot.setScale(if (game.activeDrag == DragTarget.LANTERN) 1.12f else 1f)
    rig.lanternRoot.setEuler(0f, if (game.activeDrag == DragTarget.LANTERN) 0f else -12f, 0f)
    rig.lanternFlame?.setScale(
        0.92f + game.warmth / 100f * 0.30f + game.lanternFlareSec * 0.30f,
    )
    rig.lanternFlameMat?.setOpacity(
        (0.30f + game.warmth / 100f * 0.65f + game.lanternFlareSec * 0.20f).coerceAtMost(1f),
    )

    val memoryVisible = game.phase == GamePhase.SEEK ||
        game.phase == GamePhase.RETURN
    val hunting = game.challenge && game.phase == GamePhase.SEEK
    val proximity = (game.lanternPosition - game.currentMemory.position).length()
    rig.memoryRoot.enabled = memoryVisible && (!hunting || (lift > 0.5f && proximity < 0.52f))
    rig.memoryRoot.setPos(anchor + game.memoryPosition)
    rig.memoryRoot.setScale(
        when {
            game.phase == GamePhase.WIND -> 0.60f
            game.activeDrag == DragTarget.MEMORY -> 1.20f
            game.currentMemoryRevealed -> 1f + sin(game.animTimeSec * 4f) * 0.06f
            else -> 0.72f
        },
    )
    rig.memoryRoot.setEuler(0f, sin(game.animTimeSec * 1.5f) * 14f, 0f)
    if (game.phase == GamePhase.WIND) {
        rig.musicBoxRoot.setPos(anchor + game.station)
        rig.musicBoxRoot.setScale(if (game.chapterIndex == 0) 0.80f else 0.76f)
        rig.musicBoxRoot.setEuler(0f, -game.station.x * 55f, 0f)
        rig.musicBoxHitEntity?.setPos(0f, if (game.chapterIndex == 0) 0.1f else 0f, 0f)
        rig.musicBoxCrank?.setEuler(0f, game.musicBoxAngle, 0f)
        val direction = if (game.sweepRight) 1f else -1f
        rig.stations.getOrNull(1)?.setPos(direction * 0.13f * game.musicWind, 0f, 0.02f)
        rig.ember?.setScale(0.32f + game.musicWind * 0.82f + 0.04f * sin(game.animTimeSec * 12f))
    }

    val guide = when (game.phase) {
        GamePhase.SEEK -> if (hunting) null else lamp to game.currentMemory.position
        GamePhase.RETURN -> game.memoryPosition to game.socket
        GamePhase.WIND -> null
        else -> null
    }
    rig.taskGuideRoot.enabled = guide != null
    if (guide != null) {
        rig.guideMat?.setBaseColor(game.currentMemory.color)
        val bend = Vector3(
            (guide.first.x + guide.second.x) / 2f,
            maxOf(guide.first.y, guide.second.y) + 0.06f,
            maxOf(guide.first.z, guide.second.z, 0.38f),
        )
        rig.guideDots.forEachIndexed { index, dot ->
            val progress = (index + 1) / 7f
            val point = if (progress <= 0.5f) {
                lerp(guide.first, bend, progress * 2f)
            } else {
                lerp(bend, guide.second, (progress - 0.5f) * 2f)
            }
            dot.setPos(anchor + point)
            dot.setScale(0.85f + sin(game.animTimeSec * 4f - index * 0.55f) * 0.15f)
        }
    }

    rig.fallbackTableRoot.setPos(anchor)
    rig.fallbackTableRoot.enabled = !rig.planeFound && !rig.worldPlacementActive &&
        game.ending != Ending.RELEASED
    val released = game.ending == Ending.RELEASED && game.phase == GamePhase.ENDING
    val freezing = game.phase == GamePhase.FAILED
    val expand = if (released) smoothStep(game.endingTimeSec / 2.4f) else 0f
    // In untracked fallback space the origin isn't the detected room floor.
    val floor = if (rig.planeFound || rig.worldPlacementActive) 0.02f else anchor.y - 0.40f
    rig.roomWorldRoot.setPos(anchor.x, lerp(anchor.y, floor, expand), anchor.z)
    rig.snowBank?.apply {
        enabled = (released && expand < 0.98f) || freezing
        setPos(anchor.x, lerp(anchor.y, floor, expand) + 0.004f, anchor.z - expand * 0.35f)
        setScale(if (freezing) game.revealMix else smoothStep(game.endingTimeSec / 0.85f))
    }
    if (expand != rig.lastExpansion) {
        rig.lastExpansion = expand
        rig.laneLights.forEachIndexed { i, light -> light.enabled = expand >= 0.49f + i * 0.15f }
        if (expand == 1f) Log.i(SCENE_TAG, "VILLAGE_READY windows=${rig.laneLights.size} floor=$floor")
        rig.roomWorldRoot.setScale(0.02f + 0.98f * expand)
        rig.trail.forEachIndexed { i, e -> e.setScale(smoothStep(expand * 3f - i * 0.21f)) }
        rig.roomTreeMainHolder?.setScale(0.94f * smoothStep((expand - 0.35f) * 1.6f))
        rig.roomTreeSideHolder?.setScale(0.74f * smoothStep((expand - 0.50f) * 2f))
    }
    if (released) {
        rig.lanternRoot.setPos(anchor.x - 0.29f, lerp(anchor.y, floor, expand) + 0.027f, anchor.z - 0.20f)
        rig.globeRoot.setScale(1f - 0.84f * expand)
        rig.globeRoot.setPos(anchor.x + expand * 0.27f, lerp(anchor.y, floor + 0.014f, expand), anchor.z - expand * 0.14f)
    } else rig.globeRoot.setScale(1f)
    rig.globeRoot.enabled = expand < 1f
    rig.glassDomeMat?.setOpacity(if (freezing) 0.12f + 0.58f * game.revealMix else 0.095f)
    rig.windows.forEachIndexed { i, pane ->
        pane.enabled = game.completedCount >= 2 && !freezing && !released
        if (pane.selfEnabled) pane.setScale(0.23f + 0.016f * sin(game.animTimeSec * 3f + i))
    }
    rig.reversalDomeRoot.setPos(anchor.x, 0.85f, anchor.z - 0.10f)
    rig.lightRigEntity.setPos(anchor)
    rig.storyPanel?.setPos(anchor + Vector3(0.46f, 0.635f, -0.50f))
    rig.storyPanel?.setEuler(0f, -12f, 0f)
    rig.roomSnowEntity?.setPos(anchor.x, 1.85f, anchor.z - 0.20f)

    val roomMix = game.roomMix
    if (rig.shouldUpdateRoom(roomMix)) {
        rig.roomSnowEntity?.enabled = roomMix > 0.10f && game.ending != Ending.SEALED
    }
    val reveal = game.revealMix
    if (rig.shouldUpdateReveal(reveal)) {
        rig.reversalDomeRoot.enabled = reveal > 0.01f
        rig.reversalOpacity?.opacity = reveal
        rig.reversalGlassMat?.setOpacity((if (rig.frostDomeTex != null) (if (freezing) 0.47f else 0.2f) else 0.03f) * reveal)
    }

    if (rig.stateChanged(game.phase, game.chapterIndex, game.completedCount)) {
        Log.i(
            SCENE_TAG,
            "VISIBILITY phase=${game.phase} root=${rig.sceneRoot.enabledInHierarchy} " +
                "rootParent=${rig.sceneRoot.getParent()} globe=${rig.globeRoot.enabledInHierarchy} " +
                "mini=${rig.miniWorldRoot.enabledInHierarchy} room=${rig.roomWorldRoot.enabledInHierarchy} " +
                "globeOpacity=${rig.globeOpacity?.opacity} miniOpacity=${rig.miniWorldOpacity?.opacity} " +
                "panel=${rig.storyPanel?.enabledInHierarchy} panelPosition=${rig.storyPanel?.transform()?.position}",
        )
        rig.roomWorldRoot.enabled = released
        rig.roomOpacity?.opacity = 1f
        val memoryColor = game.currentMemory.color
        rig.memories.forEachIndexed { index, entity -> entity.enabled = index == game.chapterIndex }
        rig.stations.forEachIndexed { index, entity -> entity.enabled = index == game.chapterIndex }
        rig.ember?.enabled = game.chapterIndex == 2
        rig.warmPane?.enabled = game.chapterIndex == 1
        rig.award?.enabled = game.challenge && game.phase == GamePhase.ENDING
        rig.memoryOpacity?.opacity = if (game.phase == GamePhase.SEEK) 0.68f else 1f
        rig.lanternRoot.enabled = game.phase == GamePhase.DORMANT || game.phase == GamePhase.SEEK || released
        rig.musicBoxRoot.enabled = game.phase == GamePhase.WIND
        rig.globeHitEntity?.enabled = game.phase == GamePhase.DORMANT ||
            game.phase == GamePhase.SEEK ||
            game.phase == GamePhase.CHOICE
        rig.lanternHitEntity?.enabled = game.phase == GamePhase.SEEK
        rig.memoryHitEntity?.enabled = game.phase == GamePhase.RETURN
        rig.musicBoxHitEntity?.enabled = game.phase == GamePhase.WIND
        rig.hearthPointLight?.color = when (game.ending) {
            Ending.SEALED -> Color4(0.65f, 0.82f, 1f, 1f)
            Ending.RELEASED -> Color4(1f, 0.58f, 0.24f, 1f)
            null -> if (freezing) Color4(0.11f, 0.35f, 1f, 1f) else memoryColor
        }
        rig.updateCachedState(game.phase, game.chapterIndex, game.completedCount)
        Log.i(
            SCENE_TAG,
            "INTERACTABLES_READY phase=${game.phase} chapter=${game.chapterIndex + 1} " +
                "mode=${game.mode} globe=${rig.globeHitEntity?.enabledInHierarchy} " +
                "lantern=${rig.lanternHitEntity?.enabledInHierarchy} memory=${rig.memoryHitEntity?.enabledInHierarchy} " +
                "musicBox=${rig.musicBoxHitEntity?.enabledInHierarchy}",
        )
    }

    val snow = game.snowIntensity
    rig.globeSnowSim?.vortexStrength = if (game.shakeImpulseSec > 0f) 1.35f else 0.48f
    rig.roomSnowSim?.vortexStrength = 0.20f + reveal * 0.30f
    rig.updateSnowRates(
        globe = if (released) 0 else (24f + snow * 55f).toInt(),
        room = if (roomMix > 0.08f) (25f + snow * 45f).toInt() else 0,
        outer = if (reveal > 0.12f) (60f * reveal).toInt() else 0,
    )

    val eyePosition = rig.eyePosition
    val eyeRotation = rig.eyeRotation
    rig.eyeGazeRoot.enabled = rig.eyeEnabled && eyePosition != null && eyeRotation != null
    if (rig.eyeGazeRoot.enabled) {
        rig.eyeGazeRoot.setPos(eyePosition!!)
        rig.eyeGazeRoot.transform()?.setQuaternion(eyeRotation!!)
    }
}

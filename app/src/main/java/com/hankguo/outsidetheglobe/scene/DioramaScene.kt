package com.hankguo.outsidetheglobe.scene

import android.util.Log
import com.hankguo.outsidetheglobe.content.SpatialAudioController
import com.hankguo.outsidetheglobe.input.GrabbableTarget
import com.hankguo.outsidetheglobe.world.InteractTarget
import com.hankguo.outsidetheglobe.world.SecretSpec
import com.hankguo.outsidetheglobe.world.SnowGlobeWorld
import com.hankguo.outsidetheglobe.world.SpreadDirection
import com.hankguo.outsidetheglobe.world.WinterMood
import com.hankguo.outsidetheglobe.world.WorldViewMode
import com.pico.spatial.core.ecs.AccessibilityComponent
import com.pico.spatial.core.ecs.BoundingBox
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
import com.pico.spatial.core.ecs.resource.MaterialTextureParameter
import com.pico.spatial.core.ecs.resource.MaterialTextureSampler
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.SamplerWrapMode
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureColorSpace
import com.pico.spatial.core.ecs.resource.TextureEncoding
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.ecs.simulation.CollisionResponseMode
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.core.math.Vector4
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

private const val SCENE_TAG = "OutsideTheGlobeScene"

internal val DEFAULT_TABLE_ANCHOR = Vector3(0f, 1.12f, -0.64f)
internal const val DEFAULT_FLOOR_Y = 0f

private const val PEDESTAL_SCALE = 0.26f
private const val MINI_VILLAGE_SCALE = 0.23f
private const val MINI_VILLAGE_Y = 0.095f
private const val MINI_ROOM_SCALE = 0.21f
private const val MINI_ROOM_Y = 0.095f
private const val DOME_RADIUS = 0.165f
private const val DOME_CENTER_Y = 0.230f

private const val LANTERN_SCALE = 0.62f
internal const val LANTERN_CENTER_Y = 0.091f

private const val BRIDGE_SCALE = 0.23f
private const val BAKERY_TABLE_SCALE = 0.22f
private const val BAKERY_ROOM_SCALE = 0.58f
private const val CLOCKTOWER_TABLE_SCALE = 0.24f
private const val CLOCKTOWER_ROOM_SCALE = 0.64f
private const val COCOA_STALL_TABLE_SCALE = 0.17f
private const val COCOA_STALL_ROOM_SCALE = 0.46f
private const val SLEIGH_TABLE_SCALE = 0.135f
private const val SLEIGH_ROOM_SCALE = 0.36f
private const val CREATURES_TABLE_SCALE = 0.125f
private const val MUSIC_BOX_TABLE_SCALE = 0.105f
private const val COMPASS_TABLE_SCALE = 0.50f
private const val POCKET_WATCH_TABLE_SCALE = 0.82f
private const val OIL_LAMP_TABLE_SCALE = 0.165f
private const val FLOOR_VILLAGE_SCALE = 1.15f

private const val COASTER_RADIUS = 0.18f
private const val COASTER_HEIGHT = 0.012f

private const val REVERSAL_DOME_RADIUS = 2.65f

private const val MAX_TABLE_EXTENT_PAD_M = 0.09f

private fun varying(value: Float) =
    ParticleFloatVaryingProperty(ParticleVaryingPropertyType.CONSTANT, value, 0f)

private fun Entity.transform(): TransformComponent? = components[TransformComponent::class.java]
private fun Entity.setScale(value: Float) = transform()?.setScaleVector(Vector3(value))
private fun Entity.setScale(x: Float, y: Float, z: Float) = transform()?.setScaleVector(Vector3(x, y, z))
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
            collisionResponseMode = CollisionResponseMode.TRIGGER_LITE,
        ),
    )
    components.set(HoverEffectComponent::class.java, HoverEffectComponent())
    components.set(
        AccessibilityComponent::class.java,
        AccessibilityComponent(label).apply { isAccessibilityElement = true },
    )
}

private fun pbrOpaque(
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

private fun pbrTransparent(
    color: Color4,
    opacity: Float,
    roughness: Float = 0.85f,
    metallic: Float = 0f,
    depthWrite: Boolean = false,
): PhysicallyBasedMaterial = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
    setBaseColor(color)
    setRoughness(roughness)
    setMetallic(metallic)
    setOpacity(opacity)
    setDepthWrite(depthWrite)
}

private fun unlitTransparent(
    color: Color4,
    opacity: Float,
    depthWrite: Boolean = false,
): UnlitMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
    setBaseColor(color)
    setOpacity(opacity)
    setDepthWrite(depthWrite)
}

private fun unlitAdd(
    color: Color4,
    opacity: Float,
    depthWrite: Boolean = false,
): UnlitMaterial = UnlitMaterial.create(BlendingMode.ADD).apply {
    setBaseColor(color)
    setOpacity(opacity)
    setDepthWrite(depthWrite)
}

private fun repeatSampler(): MaterialTextureSampler = MaterialTextureSampler().apply {
    sWrapMode = SamplerWrapMode.REPEAT
    tWrapMode = SamplerWrapMode.REPEAT
}

private suspend fun sphereMesh(radius: Float) = withContext(Dispatchers.IO) {
    MeshResource.createSphere(radius)
}

private suspend fun cylinderMesh(height: Float, radius: Float) = withContext(Dispatchers.IO) {
    MeshResource.createCylinder(height, radius)
}

private suspend fun coneMesh(height: Float, radius: Float) = withContext(Dispatchers.IO) {
    MeshResource.createCone(height, radius)
}

private suspend fun torusMesh(majorRadius: Float, minorRadius: Float) = withContext(Dispatchers.IO) {
    MeshResource.createTorus(majorRadius, minorRadius)
}

/**
 * Guaranteed horizontal XZ quad facing +Y with exact [0, 1] UVs and +X tangents.
 */
private suspend fun horizontalQuadMesh(width: Float, depth: Float, name: String) =
    withContext(Dispatchers.IO) {
        val hw = width * 0.5f
        val hd = depth * 0.5f
        val positions = listOf(
            Vector3(-hw, 0f, -hd),
            Vector3(-hw, 0f, hd),
            Vector3(hw, 0f, hd),
            Vector3(hw, 0f, -hd),
        )
        val indices = listOf(0, 1, 2, 0, 2, 3)
        val normals = List(4) { Vector3(0f, 1f, 0f) }
        val tangents = List(4) { Vector4(1f, 0f, 0f, 1f) }
        val uvs = listOf(
            Vector2(0f, 0f),
            Vector2(0f, 1f),
            Vector2(1f, 1f),
            Vector2(1f, 0f),
        )
        val model = MeshModel(positions, indices, normals, tangents, uvs)
        MeshResource.createWithMeshModel(
            model,
            BoundingBox(Vector3.ZERO, Vector3(hw, 0.005f, hd)),
            name,
        )
    }

/**
 * Guaranteed horizontal XZ disc facing +Y with planar UVs for walnut coaster and cobblestone pads.
 */
private suspend fun horizontalDiscMesh(radius: Float, segments: Int, name: String) =
    withContext(Dispatchers.IO) {
        val positions = ArrayList<Vector3>(segments + 1)
        val normals = ArrayList<Vector3>(segments + 1)
        val tangents = ArrayList<Vector4>(segments + 1)
        val uvs = ArrayList<Vector2>(segments + 1)
        val indices = ArrayList<Int>(segments * 3)

        positions.add(Vector3.ZERO)
        normals.add(Vector3(0f, 1f, 0f))
        tangents.add(Vector4(1f, 0f, 0f, 1f))
        uvs.add(Vector2(0.5f, 0.5f))

        for (i in 0 until segments) {
            val angle = (2.0 * PI * i) / segments
            val cx = cos(angle).toFloat()
            val sz = sin(angle).toFloat()
            positions.add(Vector3(cx * radius, 0f, sz * radius))
            normals.add(Vector3(0f, 1f, 0f))
            tangents.add(Vector4(1f, 0f, 0f, 1f))
            uvs.add(Vector2(0.5f + cx * 0.5f, 0.5f + sz * 0.5f))
        }
        for (i in 0 until segments) {
            val next = (i + 1) % segments
            // Right-handed Y-up CCW order looking from +Y down
            indices.add(0)
            indices.add(1 + next)
            indices.add(1 + i)
        }
        val model = MeshModel(positions, indices, normals, tangents, uvs)
        MeshResource.createWithMeshModel(
            model,
            BoundingBox(Vector3.ZERO, Vector3(radius, 0.005f, radius)),
            name,
        )
    }

internal class SecretBeaconVisual(
    val spec: SecretSpec,
    val hitEntity: Entity,
    val orbEntity: Entity,
    val orbMaterial: UnlitMaterial,
)

internal class LightingPalette(
    val keyColor: Color4,
    val keyIntensity: Float,
    val hearthColor: Color4,
    val hearthIntensity: Float,
    val lanternColor: Color4,
    val lanternIntensity: Float,
    val frostTint: Color4,
)

private val MOOD_AMBER = LightingPalette(
    keyColor = Color4(1.00f, 0.90f, 0.74f, 1f),
    keyIntensity = 360f,
    hearthColor = Color4(1.00f, 0.62f, 0.28f, 1f),
    hearthIntensity = 95f,
    lanternColor = Color4(1.00f, 0.68f, 0.30f, 1f),
    lanternIntensity = 62f,
    frostTint = Color4(0.95f, 0.97f, 1.00f, 1f),
)

private val MOOD_AURORA = LightingPalette(
    keyColor = Color4(0.58f, 0.84f, 1.00f, 1f),
    keyIntensity = 275f,
    hearthColor = Color4(0.32f, 0.92f, 0.78f, 1f),
    hearthIntensity = 88f,
    lanternColor = Color4(1.00f, 0.74f, 0.40f, 1f),
    lanternIntensity = 68f,
    frostTint = Color4(0.68f, 0.98f, 0.96f, 1f),
)

private val MOOD_CANDLE = LightingPalette(
    keyColor = Color4(1.00f, 0.82f, 0.56f, 1f),
    keyIntensity = 315f,
    hearthColor = Color4(1.00f, 0.54f, 0.20f, 1f),
    hearthIntensity = 112f,
    lanternColor = Color4(1.00f, 0.60f, 0.22f, 1f),
    lanternIntensity = 76f,
    frostTint = Color4(1.00f, 0.92f, 0.78f, 1f),
)

private val BEACON_UNDISCOVERED_COLOR = Color4(0.76f, 0.90f, 1.00f, 1f)
private val BEACON_WARM_COLOR = Color4(1.00f, 0.78f, 0.34f, 1f)
private val BEACON_DISCOVERED_COLOR = Color4(1.00f, 0.68f, 0.28f, 1f)

internal class DioramaSceneRig {
    var ready = false
    var disposed = false

    val sceneRoot = Entity().apply { setName("SceneRoot") }
    val anchorRoot = Entity().apply { setName("AnchorRoot") }
    val fallbackCoasterRoot = Entity().apply { setName("FallbackCoaster") }
    val globeRoot = Entity().apply { setName("GlobeRoot") }
    val miniWorldRoot = Entity().apply { setName("MiniWorldRoot") }
    val tableOverflowRoot = Entity().apply { setName("TableOverflowRoot") }
    val floorOverflowRoot = Entity().apply { setName("FloorOverflowRoot") }
    val reversalDomeRoot = Entity().apply { setName("ReversalDomeRoot") }
    val lanternRoot = Entity().apply { setName("LanternRoot") }
    val iblEntity = Entity().apply { setName("ChristmasStudioIBL") }
    val ambientAudioEntity = Entity().apply { setName("AmbientAudioHost") }
    val lightRigEntity = Entity().apply { setName("DioramaLightRig") }

    var storyPanel: Entity? = null
    var globeHitEntity: Entity? = null
    var lanternHitEntity: Entity? = null

    var pedestalHolder: Entity? = null
    var miniVillageHolder: Entity? = null
    var miniRoomHolder: Entity? = null
    var miniVillageOpacity: OpacityControllerComponent? = null
    var miniRoomOpacity: OpacityControllerComponent? = null

    var bridgeHolder: Entity? = null
    var bakeryLeftHolder: Entity? = null
    var clocktowerHolder: Entity? = null
    var cocoaStallHolder: Entity? = null
    var sleighHolder: Entity? = null
    var creaturesHolder: Entity? = null
    var musicBoxHolder: Entity? = null
    var carvedPlateHolder: Entity? = null
    var compassHolder: Entity? = null
    var pocketWatchHolder: Entity? = null
    var oilLampHolder: Entity? = null
    var floorVillageHolder: Entity? = null
    var floorTreeMainHolder: Entity? = null
    var floorSignpostHolder: Entity? = null

    var pedestalShadow: Entity? = null
    var lanternShadow: Entity? = null
    var tableSnowDrift: Entity? = null
    var floorSnowDrift: Entity? = null
    var icicleCluster: Entity? = null
    var snowTrackCluster: Entity? = null
    val cobblePads = mutableListOf<Entity>()
    val secretVisuals = mutableListOf<SecretBeaconVisual>()
    val entityToTarget = HashMap<Entity, InteractTarget>(12)
    val grabbableTargets = ArrayList<GrabbableTarget>(10)

    var lanternFlame: Entity? = null
    var lanternFlameMat: UnlitMaterial? = null
    var glassDomeMat: PhysicallyBasedMaterial? = null
    var glassFrostMat: UnlitMaterial? = null
    var reversalGlassMat: UnlitMaterial? = null
    var contactShadowMat: UnlitMaterial? = null
    var lanternShadowMat: UnlitMaterial? = null
    var tableSnowMat: PhysicallyBasedMaterial? = null
    var floorSnowMat: PhysicallyBasedMaterial? = null
    var cobbleMat: PhysicallyBasedMaterial? = null
    var walnutMat: PhysicallyBasedMaterial? = null
    var iceMat: PhysicallyBasedMaterial? = null
    var brassTrimMat: PhysicallyBasedMaterial? = null

    var reversalOpacity: OpacityControllerComponent? = null
    var tableOverflowOpacity: OpacityControllerComponent? = null
    var floorOverflowOpacity: OpacityControllerComponent? = null

    // Strictly <= 3 dynamic lights for 90fps budget
    var keyDirLight: DirectionalLightComponent? = null
    var hearthPointLight: PointLightComponent? = null
    var lanternPointLight: PointLightComponent? = null

    var globeParticles: ParticleComponent? = null
    var roomParticles: ParticleComponent? = null
    var outerParticles: ParticleComponent? = null
    var globeSnowSim: ParticleSimulation? = null
    var roomSnowSim: ParticleSimulation? = null
    var outerSnowSim: ParticleSimulation? = null
    var roomSnowEntity: Entity? = null
    var outerSnowEntity: Entity? = null

    // Textures released cleanly in destroyAll()
    var iblTexture: TextureResource? = null
    var iblNightTexture: TextureResource? = null
    var contactShadowTex: TextureResource? = null
    var glassFrostTex: TextureResource? = null
    var frostDomeTex: TextureResource? = null
    var snowflakeTex: TextureResource? = null
    var snowDriftTex: TextureResource? = null
    var snowNormTex: TextureResource? = null
    var snowRoughTex: TextureResource? = null
    var cobbleDiffTex: TextureResource? = null
    var cobbleNormTex: TextureResource? = null
    var cobbleRoughTex: TextureResource? = null
    var walnutDiffTex: TextureResource? = null
    var walnutNormTex: TextureResource? = null
    var walnutRoughTex: TextureResource? = null
    var iceDiffTex: TextureResource? = null
    var iceNormTex: TextureResource? = null
    var iceRoughTex: TextureResource? = null
    var brassDiffTex: TextureResource? = null
    var brassMetalTex: TextureResource? = null
    var brassNormTex: TextureResource? = null
    var brassRoughTex: TextureResource? = null
    var iblReady = false
    private var activeNightIbl: Boolean? = null
    var compassYawNow = 0f

    val audio = SpatialAudioController()

    @Volatile
    var targetAnchor = DEFAULT_TABLE_ANCHOR
    var currentAnchor = DEFAULT_TABLE_ANCHOR

    @Volatile
    var targetAnchorYawDeg = 0f
    var currentAnchorYawDeg = 0f

    @Volatile
    var tableExtents = Vector2(0.86f, 0.56f)

    @Volatile
    var targetFloorY = DEFAULT_FLOOR_Y
    var currentFloorY = DEFAULT_FLOOR_Y

    @Volatile
    var planeFound = false
    var worldPlacementActive = false

    // Smoothed visual blend caches
    private var keyColorR = MOOD_AMBER.keyColor.red
    private var keyColorG = MOOD_AMBER.keyColor.green
    private var keyColorB = MOOD_AMBER.keyColor.blue
    private var keyIntensityNow = MOOD_AMBER.keyIntensity
    private var hearthColorR = MOOD_AMBER.hearthColor.red
    private var hearthColorG = MOOD_AMBER.hearthColor.green
    private var hearthColorB = MOOD_AMBER.hearthColor.blue
    private var hearthIntensityNow = MOOD_AMBER.hearthIntensity
    private var lanternColorR = MOOD_AMBER.lanternColor.red
    private var lanternColorG = MOOD_AMBER.lanternColor.green
    private var lanternColorB = MOOD_AMBER.lanternColor.blue
    private var lanternIntensityNow = MOOD_AMBER.lanternIntensity

    private var lastStage = -1
    private var lastSpread: SpreadDirection? = null
    private var lastMood: WinterMood? = null
    private var lastViewMode: WorldViewMode? = null
    private var lastGlobeRate = -1
    private var lastRoomRate = -1
    private var lastOuterRate = -1
    private var lastVortexGlobe = -1f
    private var lastVortexRoom = -1f
    private var lastDomeOpacity = -1f
    private var lastFrostOpacity = -1f
    private var lastReversalMix = -1f
    private var lastTableSnowOpacity = -1f
    private var lastFloorSnowOpacity = -1f
    private var lastMiniVillageAlpha = -1f
    private var lastMiniRoomAlpha = -1f

    var firstFrameLogged = false
    var lastDiagnosticBucket = -1

    fun resetFrameCache() {
        lastStage = -1
        lastSpread = null
        lastMood = null
        lastViewMode = null
        lastGlobeRate = -1
        lastRoomRate = -1
        lastOuterRate = -1
        lastReversalMix = -1f
        lastTableSnowOpacity = -1f
        lastFloorSnowOpacity = -1f
        lastMiniVillageAlpha = -1f
        lastMiniRoomAlpha = -1f
        activeNightIbl = null
    }

    fun syncIblForMood(mood: WinterMood) {
        if (disposed || !iblReady) return
        val wantNight = mood == WinterMood.AURORA_NIGHT && iblNightTexture != null
        if (wantNight == activeNightIbl) return
        val tex = if (wantNight) iblNightTexture else iblTexture
        if (tex == null) return
        runCatching {
            iblEntity.components.set(
                ImageBasedLightComponent::class.java,
                ImageBasedLightComponent(
                    ImageBasedLightSource.Single(tex),
                    if (wantNight) 1.24f else 1.35f,
                ),
            )
            activeNightIbl = wantNight
        }.onFailure { err ->
            Log.w(SCENE_TAG, "IBL mood swap skipped: ${err.message}")
        }
    }

    fun targetFor(entity: Entity?): InteractTarget? =
        if (entity == null) null else entityToTarget[entity]

    fun updateSnowRates(globe: Int, room: Int, outer: Int) {
        if (globe != lastGlobeRate) {
            globeParticles?.birthRateFull = varying(globe.toFloat())
            globeParticles?.isEmitting = globe > 0
            lastGlobeRate = globe
        }
        if (room != lastRoomRate) {
            roomParticles?.birthRateFull = varying(room.toFloat())
            roomParticles?.isEmitting = room > 0
            roomSnowEntity?.enabled = room > 0
            lastRoomRate = room
        }
        if (outer != lastOuterRate) {
            outerParticles?.birthRateFull = varying(outer.toFloat())
            outerParticles?.isEmitting = outer > 0
            outerSnowEntity?.enabled = outer > 0
            lastOuterRate = outer
        }
    }

    fun updateLightingBlend(palette: LightingPalette, dt: Float) {
        val alpha = 1f - exp(-dt * 2.8f)
        keyColorR = lerp(keyColorR, palette.keyColor.red, alpha)
        keyColorG = lerp(keyColorG, palette.keyColor.green, alpha)
        keyColorB = lerp(keyColorB, palette.keyColor.blue, alpha)
        keyIntensityNow = lerp(keyIntensityNow, palette.keyIntensity, alpha)

        hearthColorR = lerp(hearthColorR, palette.hearthColor.red, alpha)
        hearthColorG = lerp(hearthColorG, palette.hearthColor.green, alpha)
        hearthColorB = lerp(hearthColorB, palette.hearthColor.blue, alpha)
        hearthIntensityNow = lerp(hearthIntensityNow, palette.hearthIntensity, alpha)

        lanternColorR = lerp(lanternColorR, palette.lanternColor.red, alpha)
        lanternColorG = lerp(lanternColorG, palette.lanternColor.green, alpha)
        lanternColorB = lerp(lanternColorB, palette.lanternColor.blue, alpha)
        lanternIntensityNow = lerp(lanternIntensityNow, palette.lanternIntensity, alpha)

        keyDirLight?.color = Color4(keyColorR, keyColorG, keyColorB, 1f)
        keyDirLight?.intensity = keyIntensityNow
        hearthPointLight?.color = Color4(hearthColorR, hearthColorG, hearthColorB, 1f)
        hearthPointLight?.intensity = hearthIntensityNow
        lanternPointLight?.color = Color4(lanternColorR, lanternColorG, lanternColorB, 1f)
        lanternPointLight?.intensity = lanternIntensityNow
    }

    fun shouldUpdateReversal(mix: Float): Boolean {
        val changed = abs(lastReversalMix - mix) > 0.002f
        if (changed) lastReversalMix = mix
        return changed
    }

    fun shouldUpdateVortexGlobe(v: Float): Boolean {
        val changed = abs(lastVortexGlobe - v) > 0.02f
        if (changed) lastVortexGlobe = v
        return changed
    }

    fun shouldUpdateVortexRoom(v: Float): Boolean {
        val changed = abs(lastVortexRoom - v) > 0.02f
        if (changed) lastVortexRoom = v
        return changed
    }

    fun shouldUpdateDomeOpacity(v: Float): Boolean {
        val changed = abs(lastDomeOpacity - v) > 0.004f
        if (changed) lastDomeOpacity = v
        return changed
    }

    fun shouldUpdateFrostOpacity(v: Float): Boolean {
        val changed = abs(lastFrostOpacity - v) > 0.005f
        if (changed) lastFrostOpacity = v
        return changed
    }

    fun shouldUpdateTableSnowOpacity(v: Float): Boolean {
        val changed = abs(lastTableSnowOpacity - v) > 0.005f
        if (changed) lastTableSnowOpacity = v
        return changed
    }

    fun shouldUpdateFloorSnowOpacity(v: Float): Boolean {
        val changed = abs(lastFloorSnowOpacity - v) > 0.005f
        if (changed) lastFloorSnowOpacity = v
        return changed
    }

    fun shouldUpdateMiniCrossfade(villageAlpha: Float, roomAlpha: Float): Boolean {
        val changed = abs(lastMiniVillageAlpha - villageAlpha) > 0.004f ||
            abs(lastMiniRoomAlpha - roomAlpha) > 0.004f
        if (changed) {
            lastMiniVillageAlpha = villageAlpha
            lastMiniRoomAlpha = roomAlpha
        }
        return changed
    }

    fun stateSignatureChanged(stage: Int, spread: SpreadDirection, mood: WinterMood, mode: WorldViewMode): Boolean {
        val changed = stage != lastStage || spread != lastSpread || mood != lastMood || mode != lastViewMode
        if (changed) {
            lastStage = stage
            lastSpread = spread
            lastMood = mood
            lastViewMode = mode
        }
        return changed
    }

    /**
     * Rebuilds the reusable [grabbableTargets] list in anchorRoot-local space (zero allocations).
     */
    fun refreshGrabbableTargets(world: SnowGlobeWorld): List<GrabbableTarget> {
        grabbableTargets.clear()
        val globeCenter = Vector3(
            world.globeOffset.x,
            DOME_CENTER_Y + world.globeOffset.y,
            world.globeOffset.z,
        )
        val halfYawRad = world.globeYawDeg * (PI / 360.0)
        val globeRot = Quat(0f, sin(halfYawRad).toFloat(), 0f, cos(halfYawRad).toFloat())
        grabbableTargets.add(
            GrabbableTarget(
                target = InteractTarget.GLOBE,
                position = globeCenter,
                rotation = globeRot,
                directRadius = 0.205f,
                gazeRadius = 0.175f,
                enabled = true,
            ),
        )
        val lanternCenter = Vector3(
            world.lanternOffset.x,
            world.lanternOffset.y.coerceAtLeast(LANTERN_CENTER_Y),
            world.lanternOffset.z,
        )
        grabbableTargets.add(
            GrabbableTarget(
                target = InteractTarget.LANTERN,
                position = lanternCenter,
                rotation = Quat.identity(),
                directRadius = 0.145f,
                gazeRadius = 0.115f,
                enabled = true,
            ),
        )
        for (spec in SnowGlobeWorld.ALL_SECRETS) {
            val available = world.isSecretAvailable(spec)
            grabbableTargets.add(
                GrabbableTarget(
                    target = spec.target,
                    position = world.secretWorldPosition(spec),
                    rotation = if (spec.attachedToGlobe) globeRot else Quat.identity(),
                    directRadius = 0.068f,
                    gazeRadius = 0.056f,
                    enabled = available,
                ),
            )
        }
        return grabbableTargets
    }

    fun destroyAll() {
        if (disposed) return
        disposed = true
        ready = false
        audio.release()
        runCatching { sceneRoot.destroy(true) }
        listOf(
            iblTexture,
            iblNightTexture,
            contactShadowTex,
            glassFrostTex,
            frostDomeTex,
            snowflakeTex,
            snowDriftTex,
            snowNormTex,
            snowRoughTex,
            cobbleDiffTex,
            cobbleNormTex,
            cobbleRoughTex,
            walnutDiffTex,
            walnutNormTex,
            walnutRoughTex,
            iceDiffTex,
            iceNormTex,
            iceRoughTex,
            brassDiffTex,
            brassMetalTex,
            brassNormTex,
            brassRoughTex,
        ).forEach { runCatching { it?.close() } }
        iblTexture = null
        iblNightTexture = null
        contactShadowTex = null
        glassFrostTex = null
        frostDomeTex = null
        snowflakeTex = null
        snowDriftTex = null
        snowNormTex = null
        snowRoughTex = null
        cobbleDiffTex = null
        cobbleNormTex = null
        cobbleRoughTex = null
        walnutDiffTex = null
        walnutNormTex = null
        walnutRoughTex = null
        iceDiffTex = null
        iceNormTex = null
        iceRoughTex = null
        brassDiffTex = null
        brassMetalTex = null
        brassNormTex = null
        brassRoughTex = null
        entityToTarget.clear()
        secretVisuals.clear()
        grabbableTargets.clear()
        cobblePads.clear()
    }
}

private class SnowHandle(
    val entity: Entity,
    val component: ParticleComponent,
)

private fun createSnowEmitter(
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
        mainSimulation.vortexStrength = 0.42f
        mainSimulation.acceleration = acceleration
        birthRateFull = varying(initialRate.toFloat())
        isLoop = true
        isEmitting = initialRate > 0
    }
    entity.components.set(ParticleComponent::class.java, particles)
    parent.addChild(entity)
    return SnowHandle(entity, particles)
}

internal suspend fun buildInitialScene(rig: DioramaSceneRig) {
    val transparentOrder = DrawOrderGroup.create()

    rig.sceneRoot.addChild(rig.iblEntity)
    rig.sceneRoot.addChild(rig.ambientAudioEntity)
    rig.sceneRoot.addChild(rig.anchorRoot)
    rig.sceneRoot.addChild(rig.floorOverflowRoot)
    rig.sceneRoot.addChild(rig.reversalDomeRoot)
    rig.sceneRoot.enabled = true

    rig.anchorRoot.setPos(DEFAULT_TABLE_ANCHOR)
    rig.anchorRoot.addChild(rig.fallbackCoasterRoot)
    rig.anchorRoot.addChild(rig.tableOverflowRoot)
    rig.anchorRoot.addChild(rig.globeRoot)
    rig.anchorRoot.addChild(rig.lanternRoot)
    rig.anchorRoot.addChild(rig.lightRigEntity)

    // Contact shadow material shared across grounded props
    val shadowMat = unlitTransparent(Color4(0f, 0f, 0f, 1f), opacity = 0.56f, depthWrite = false)
    rig.contactShadowMat = shadowMat
    val lanternShadowMat = unlitTransparent(Color4(0f, 0f, 0f, 1f), opacity = 0.46f, depthWrite = false)
    rig.lanternShadowMat = lanternShadowMat

    val shadowQuad = horizontalQuadMesh(1f, 1f, "ContactShadowQuad")
    rig.pedestalShadow = ModelEntity(shadowQuad, shadowMat).apply {
        setName("PedestalContactShadow")
        setPos(0f, 0.002f, 0f)
        setScale(0.35f, 1f, 0.35f)
        components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(transparentOrder, 0))
        rig.anchorRoot.addChild(this)
    }

    // Mini diorama container inside the snow globe (village <-> mini living room cross-fade)
    rig.globeRoot.addChild(rig.miniWorldRoot)
    rig.globeHitEntity = interactable(
        "GlobeInteractable",
        "雪球。轻触唤醒，轻摇起雪，转到背面或捏住反转视角",
        ShapeResource.createSphere(0.185f),
    ).apply {
        setPos(0f, 0.215f, 0f)
        rig.globeRoot.addChild(this)
        rig.entityToTarget[this] = InteractTarget.GLOBE
    }

    // Crystal glass dome (PhysicallyBasedMaterial TRANSPARENT — NOT dull gray FADE!)
    val domeMat = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(Color4(0.95f, 0.98f, 1.0f, 1f))
        setMetallic(0.05f)
        setRoughness(0.03f)
        setOpacity(0.14f)
        setCullingMode(MaterialCullingMode.BACK)
        setDepthWrite(false)
    }
    rig.glassDomeMat = domeMat
    ModelEntity(sphereMesh(DOME_RADIUS), domeMat).apply {
        setName("CrystalGlassDome")
        setPos(0f, DOME_CENTER_Y, 0f)
        components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(transparentOrder, 2))
        rig.globeRoot.addChild(this)
    }

    // Delicate rim frost & specular catchlight accent shell
    val frostMat = unlitAdd(Color4(0.95f, 0.98f, 1.0f, 1f), opacity = 0.24f, depthWrite = false).apply {
        setCullingMode(MaterialCullingMode.BACK)
    }
    rig.glassFrostMat = frostMat
    ModelEntity(sphereMesh(DOME_RADIUS + 0.002f), frostMat).apply {
        setName("GlassFrostShell")
        setPos(0f, DOME_CENTER_Y, 0f)
        components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(transparentOrder, 3))
        rig.globeRoot.addChild(this)
    }

    // Inner snow emitter (tightly nested inside 0.165m crystal dome)
    val globeSnow = createSnowEmitter(
        parent = rig.globeRoot,
        name = "GlobeInnerSnow",
        position = Vector3(0f, DOME_CENTER_Y + 0.01f, 0f),
        shape = ParticleEmitterShape(
            ParticleEmitterShapeType.SPHERE,
            Vector3(0.13f),
            ParticleEmissionLocation.VOLUME,
            360f,
            0f,
        ),
        maxParticles = 220,
        lifetime = 2.6f,
        size = 0.011f,
        speed = 0.016f,
        acceleration = Vector3(0f, -0.014f, 0f),
        initialRate = 42,
        local = true,
    )
    rig.globeParticles = globeSnow.component
    rig.globeSnowSim = globeSnow.component.mainSimulation

    // Handheld Lantern (visual bottom sits at y=0, center at y=0.091m, ZERO -0.104 lift hack!)
    rig.lanternRoot.setPos(SnowGlobeWorld.LANTERN_HOME.x, 0f, SnowGlobeWorld.LANTERN_HOME.z)
    rig.lanternHitEntity = interactable(
        "LanternInteractable",
        "黄铜提灯。移近木屋点亮暖窗，轻触切换冬夜光色",
        ShapeResource.createSphere(0.115f),
    ).apply {
        setPos(0f, LANTERN_CENTER_Y, 0f)
        rig.lanternRoot.addChild(this)
        rig.entityToTarget[this] = InteractTarget.LANTERN
    }
    rig.lanternFlameMat = unlitAdd(Color4(1.00f, 0.72f, 0.28f, 1f), opacity = 0.92f, depthWrite = false)
    rig.lanternFlame = ModelEntity(sphereMesh(0.011f), rig.lanternFlameMat!!).apply {
        setName("LanternFlame")
        setPos(0f, 0.072f, 0f)
        rig.lanternRoot.addChild(this)
    }
    rig.lanternShadow = ModelEntity(shadowQuad, lanternShadowMat).apply {
        setName("LanternContactShadow")
        setPos(SnowGlobeWorld.LANTERN_HOME.x, 0.002f, SnowGlobeWorld.LANTERN_HOME.z)
        setScale(0.18f, 1f, 0.18f)
        components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(transparentOrder, 0))
        rig.anchorRoot.addChild(this)
    }

    // Fallback coaster materials (Poly Haven carved_wooden_plate.glb replaces the cylinder when loaded)
    val walnutMat = pbrOpaque(Color4(0.24f, 0.14f, 0.09f, 1f), roughness = 0.42f, metallic = 0.04f)
    rig.walnutMat = walnutMat
    val brassTrimMat = pbrOpaque(Color4(0.76f, 0.58f, 0.28f, 1f), roughness = 0.30f, metallic = 0.85f)
    rig.brassTrimMat = brassTrimMat

    // Table Overflow root (soft snow drift, cobblestones, bridge, cottages, market stall, sleigh, creatures)
    rig.tableOverflowOpacity = OpacityControllerComponent(0f)
    rig.tableOverflowRoot.components.set(OpacityControllerComponent::class.java, rig.tableOverflowOpacity!!)
    rig.tableOverflowRoot.enabled = false

    val tableSnowMat = pbrTransparent(
        color = Color4(0.95f, 0.98f, 1.0f, 1f),
        opacity = 0f,
        roughness = 0.88f,
        depthWrite = false,
    )
    rig.tableSnowMat = tableSnowMat
    rig.tableSnowDrift = ModelEntity(horizontalQuadMesh(1.16f, 0.84f, "TableSnowDriftQuad"), tableSnowMat).apply {
        setName("TableSnowDrift")
        setPos(0f, 0.003f, -0.04f)
        components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(transparentOrder, 1))
        rig.tableOverflowRoot.addChild(this)
    }

    val cobbleMat = pbrOpaque(Color4(0.84f, 0.82f, 0.80f, 1f), roughness = 0.86f)
    rig.cobbleMat = cobbleMat
    val padTopMesh = horizontalDiscMesh(0.026f, 18, "CobblePadTop")
    val padRimMesh = cylinderMesh(0.004f, 0.028f)
    repeat(8) { index ->
        val pad = Entity().apply {
            setName("CobblePad$index")
            enabled = false
            addChild(ModelEntity(padRimMesh, cobbleMat).apply { setPos(0f, 0.002f, 0f) })
            addChild(ModelEntity(padTopMesh, cobbleMat).apply { setPos(0f, 0.0045f, 0f) })
        }
        rig.tableOverflowRoot.addChild(pad)
        rig.cobblePads.add(pad)
    }

    // Subtle translucent ambientCG ice_003 crystalline frost sheen framing the music box (zero opaque puddle!)
    val iceMat = pbrTransparent(
        color = Color4(0.92f, 0.97f, 1.0f, 1f),
        opacity = 0.26f,
        roughness = 0.14f,
        metallic = 0.04f,
        depthWrite = false,
    )
    rig.iceMat = iceMat
    val iceRimDisc = horizontalDiscMesh(0.072f, 24, "TableIceFrostPlate")
    rig.icicleCluster = Entity().apply {
        setName("TableIcicleCluster")
        setPos(-0.26f, 0.0045f, 0.12f)
        enabled = false
        addChild(ModelEntity(iceRimDisc, iceMat).apply {
            setName("IceFrostRimMain")
            setPos(0f, 0f, 0f)
            components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(transparentOrder, 1))
        })
        rig.tableOverflowRoot.addChild(this)
    }

    // Soft snow footprints leading toward the miniature reindeer & cat at morning_tracks (Visit 2+)
    val trackMat = unlitAdd(Color4(0.88f, 0.95f, 1.0f, 1f), opacity = 0.34f, depthWrite = false)
    val trackDisc = horizontalDiscMesh(0.011f, 12, "SnowTrackPrint")
    rig.snowTrackCluster = Entity().apply {
        setName("MorningSnowTracks")
        setPos(0.24f, 0.004f, 0.10f)
        enabled = false
        for (i in 0..4) {
            addChild(ModelEntity(trackDisc, trackMat).apply {
                setPos(-0.07f + i * 0.020f, 0f, 0.05f + (if (i % 2 == 0) 0.010f else -0.010f) - i * 0.012f)
                setScale(1.20f, 1f, 0.72f)
            })
        }
        rig.tableOverflowRoot.addChild(this)
    }

    // Floor Overflow root (blooms at Stage 4-5 & Scale Reversal)
    rig.floorOverflowOpacity = OpacityControllerComponent(0f)
    rig.floorOverflowRoot.components.set(OpacityControllerComponent::class.java, rig.floorOverflowOpacity!!)
    rig.floorOverflowRoot.setPos(DEFAULT_TABLE_ANCHOR.x, DEFAULT_FLOOR_Y, DEFAULT_TABLE_ANCHOR.z)
    rig.floorOverflowRoot.enabled = false

    val floorSnowMat = pbrTransparent(
        color = Color4(0.95f, 0.98f, 1.0f, 1f),
        opacity = 0f,
        roughness = 0.90f,
        depthWrite = false,
    )
    rig.floorSnowMat = floorSnowMat
    rig.floorSnowDrift = ModelEntity(horizontalQuadMesh(3.4f, 3.4f, "FloorSnowDriftQuad"), floorSnowMat).apply {
        setName("FloorSnowDrift")
        setPos(0f, 0.004f, -0.55f)
        components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(transparentOrder, 1))
        rig.floorOverflowRoot.addChild(this)
    }

    // Room snow emitter (falls OUTSIDE the glass onto the real table starting Stage 1!)
    val roomSnow = createSnowEmitter(
        parent = rig.anchorRoot,
        name = "TableRoomSnow",
        position = Vector3(0f, 0.72f, -0.04f),
        shape = ParticleEmitterShape(
            ParticleEmitterShapeType.BOX,
            Vector3(1.15f, 0.16f, 0.85f),
            ParticleEmissionLocation.VOLUME,
            360f,
            0f,
        ),
        maxParticles = 260,
        lifetime = 4.6f,
        size = 0.016f,
        speed = 0.024f,
        acceleration = Vector3(0f, -0.042f, 0f),
        initialRate = 0,
        local = false,
    )
    rig.roomParticles = roomSnow.component
    rig.roomSnowEntity = roomSnow.entity
    rig.roomSnowSim = roomSnow.component.mainSimulation
    roomSnow.entity.enabled = false

    // 360-degree Scale-Reversal Glass Dome + outer falling blizzard
    rig.reversalDomeRoot.enabled = false
    rig.reversalOpacity = OpacityControllerComponent(0f)
    rig.reversalDomeRoot.components.set(OpacityControllerComponent::class.java, rig.reversalOpacity!!)
    rig.reversalGlassMat = unlitAdd(Color4(0.92f, 0.96f, 1f, 1f), opacity = 0f, depthWrite = false).apply {
        setCullingMode(MaterialCullingMode.FRONT)
    }
    ModelEntity(sphereMesh(REVERSAL_DOME_RADIUS), rig.reversalGlassMat!!).apply {
        setName("ReversalGlassDome")
        components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(transparentOrder, 4))
        rig.reversalDomeRoot.addChild(this)
    }
    val outerSnow = createSnowEmitter(
        parent = rig.reversalDomeRoot,
        name = "ReversalOuterSnow",
        position = Vector3(0f, 1.35f, 0f),
        shape = ParticleEmitterShape(
            ParticleEmitterShapeType.SPHERE,
            Vector3(2.55f),
            ParticleEmissionLocation.SURFACE,
            360f,
            0f,
        ),
        maxParticles = 200,
        lifetime = 5.2f,
        size = 0.028f,
        speed = 0.026f,
        acceleration = Vector3(0f, -0.038f, 0f),
        initialRate = 0,
        local = false,
    )
    rig.outerParticles = outerSnow.component
    rig.outerSnowEntity = outerSnow.entity
    rig.outerSnowSim = outerSnow.component.mainSimulation
    outerSnow.entity.enabled = false

    // 8 Secret hotspot hit proxies + whisper-subtle firefly glint motes (enhancing 3D props, not UI dots)
    val beaconOrbMesh = sphereMesh(0.0046f)
    val secretHitShape = ShapeResource.createSphere(0.055f)
    for (spec in SnowGlobeWorld.ALL_SECRETS) {
        val parent = if (spec.attachedToGlobe) rig.globeRoot else rig.tableOverflowRoot
        val hit = interactable(
            "SecretHit_${spec.id}",
            "${spec.title}。${spec.discoveryMethod}",
            secretHitShape,
        ).apply {
            setPos(spec.localPos)
            enabled = false
            parent.addChild(this)
            rig.entityToTarget[this] = spec.target
        }
        val orbMat = unlitAdd(BEACON_UNDISCOVERED_COLOR, opacity = 0.55f, depthWrite = false)
        val orb = ModelEntity(beaconOrbMesh, orbMat).apply {
            setName("SecretOrb_${spec.id}")
            setPos(spec.localPos)
            enabled = false
            components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(transparentOrder, 3))
            parent.addChild(this)
        }
        rig.secretVisuals.add(SecretBeaconVisual(spec, hit, orb, orbMat))
    }

    // Strictly <= 3 Dynamic Lights:
    // 1. DirectionalLight (WinterKey)
    // 2. PointLight (HearthGlow)
    // 3. PointLight (LanternLight — child of lanternRoot)
    val keyLight = DirectionalLightComponent(MOOD_AMBER.keyColor, MOOD_AMBER.keyIntensity, false)
    val hearthLight = PointLightComponent(MOOD_AMBER.hearthColor, MOOD_AMBER.hearthIntensity, 5.2f)
    val lanternLight = PointLightComponent(MOOD_AMBER.lanternColor, MOOD_AMBER.lanternIntensity, 1.35f)
    rig.keyDirLight = keyLight
    rig.hearthPointLight = hearthLight
    rig.lanternPointLight = lanternLight

    rig.lightRigEntity.addChild(Entity().apply {
        setName("WinterKey")
        setEuler(-42f, -26f, 0f)
        components.set(DirectionalLightComponent::class.java, keyLight)
    })
    rig.lightRigEntity.addChild(Entity().apply {
        setName("HearthGlow")
        setPos(0f, 0.34f, 0.22f)
        components.set(PointLightComponent::class.java, hearthLight)
    })
    rig.lanternRoot.addChild(Entity().apply {
        setName("LanternLight")
        setPos(0f, 0.085f, 0f)
        components.set(PointLightComponent::class.java, lanternLight)
    })
}

internal suspend fun loadSceneAssets(rig: DioramaSceneRig) = coroutineScope {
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
    val hdrNightJob = async(Dispatchers.IO) {
        loadAsset("blaubeuren_night_1k.hdr") {
            val options = ImageBasedLightingGenerationOption().apply {
                name = "BlaubeurenNightIBL"
                textureEncoding = TextureEncoding.LINEAR
                colorSpace = TextureColorSpace.SRGB
                desiredCubemapFaceSize = 256L
                sampleQuality = ImageBasedLightingSampleQuality.NORMAL
            }
            TextureResource.load("env/blaubeuren_night_1k.hdr", LoadType.FROM_ASSETS, options)
        }
    }
    val contactShadowJob = async(Dispatchers.IO) {
        loadAsset("contact_shadow.png") {
            TextureResource.load("textures/contact_shadow.png", LoadType.FROM_ASSETS)
        }
    }
    val glassFrostJob = async(Dispatchers.IO) {
        loadAsset("globe_glass_frost.jpg") {
            TextureResource.load("textures/globe_glass_frost.jpg", LoadType.FROM_ASSETS)
        }
    }
    val frostDomeJob = async(Dispatchers.IO) {
        loadAsset("frost_dome_360.jpg") {
            TextureResource.load("textures/frost_dome_360.jpg", LoadType.FROM_ASSETS)
        }
    }
    val flakeJob = async(Dispatchers.IO) {
        loadAsset("snowflake_crystal.png") {
            TextureResource.load("textures/snowflake_crystal.png", LoadType.FROM_ASSETS)
        }
    }
    val snowDriftJob = async(Dispatchers.IO) {
        loadAsset("snow_drift_soft.png") {
            TextureResource.load("textures/snow_drift_soft.png", LoadType.FROM_ASSETS)
        }
    }
    val snowNormJob = async(Dispatchers.IO) {
        loadAsset("snow_02_nor_gl_1k.jpg") {
            TextureResource.load("textures/snow_02_nor_gl_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val snowRoughJob = async(Dispatchers.IO) {
        loadAsset("snow_02_rough_1k.jpg") {
            TextureResource.load("textures/snow_02_rough_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val cobbleDiffJob = async(Dispatchers.IO) {
        loadAsset("cobble_pavement_diff_1k.jpg") {
            TextureResource.load("textures/cobble_pavement_diff_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val cobbleNormJob = async(Dispatchers.IO) {
        loadAsset("cobble_pavement_nor_gl_1k.jpg") {
            TextureResource.load("textures/cobble_pavement_nor_gl_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val cobbleRoughJob = async(Dispatchers.IO) {
        loadAsset("cobble_pavement_rough_1k.jpg") {
            TextureResource.load("textures/cobble_pavement_rough_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val walnutDiffJob = async(Dispatchers.IO) {
        loadAsset("walnut_wood_diff_1k.jpg") {
            TextureResource.load("textures/walnut_wood_diff_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val walnutNormJob = async(Dispatchers.IO) {
        loadAsset("walnut_wood_nor_gl_1k.jpg") {
            TextureResource.load("textures/walnut_wood_nor_gl_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val walnutRoughJob = async(Dispatchers.IO) {
        loadAsset("walnut_wood_rough_1k.jpg") {
            TextureResource.load("textures/walnut_wood_rough_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val iceDiffJob = async(Dispatchers.IO) {
        loadAsset("ice_003_diff_1k.jpg") {
            TextureResource.load("textures/ice_003_diff_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val iceNormJob = async(Dispatchers.IO) {
        loadAsset("ice_003_nor_gl_1k.jpg") {
            TextureResource.load("textures/ice_003_nor_gl_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val iceRoughJob = async(Dispatchers.IO) {
        loadAsset("ice_003_rough_1k.jpg") {
            TextureResource.load("textures/ice_003_rough_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val brassDiffJob = async(Dispatchers.IO) {
        loadAsset("brass_aged_diff_1k.jpg") {
            TextureResource.load("textures/brass_aged_diff_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val brassMetalJob = async(Dispatchers.IO) {
        loadAsset("brass_aged_metal_1k.jpg") {
            TextureResource.load("textures/brass_aged_metal_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val brassNormJob = async(Dispatchers.IO) {
        loadAsset("brass_aged_nor_gl_1k.jpg") {
            TextureResource.load("textures/brass_aged_nor_gl_1k.jpg", LoadType.FROM_ASSETS)
        }
    }
    val brassRoughJob = async(Dispatchers.IO) {
        loadAsset("brass_aged_rough_1k.jpg") {
            TextureResource.load("textures/brass_aged_rough_1k.jpg", LoadType.FROM_ASSETS)
        }
    }

    val pedestalJob = async { loadAsset("globe_pedestal.glb") { Entity.loadSuspend("asset://models/globe_pedestal.glb") } }
    val carvedPlateJob = async { loadAsset("carved_wooden_plate.glb") { Entity.loadSuspend("asset://models/carved_wooden_plate.glb") } }
    val miniVillageJob = async { loadAsset("mini_village") { Entity.loadSuspend("asset://models/christmas_village.glb") } }
    val miniRoomJob = async { loadAsset("mini_living_room.glb") { Entity.loadSuspend("asset://models/mini_living_room.glb") } }
    val lanternJob = async { loadAsset("Lantern_01.glb") { Entity.loadSuspend("asset://models/Lantern_01.glb") } }

    // Bind IBL & textures first so models look jewel-like immediately
    hdrJob.await()?.let { texture ->
        if (!rig.disposed) {
            rig.iblTexture = texture
            runCatching {
                rig.iblEntity.components.set(
                    ImageBasedLightComponent::class.java,
                    ImageBasedLightComponent(ImageBasedLightSource.Single(texture), 1.35f),
                )
                rig.iblReady = true
                rig.anchorRoot.bindIblRecursively(rig.iblEntity)
                rig.floorOverflowRoot.bindIblRecursively(rig.iblEntity)
            }.onFailure { Log.w(SCENE_TAG, "IBL fallback: ${it.message}") }
        }
    }
    hdrNightJob.await()?.let { texture ->
        if (!rig.disposed) {
            rig.iblNightTexture = texture
        }
    }
    contactShadowJob.await()?.let { tex ->
        rig.contactShadowTex = tex
        runCatching {
            rig.contactShadowMat?.setBaseColorTexture(tex)
            rig.lanternShadowMat?.setBaseColorTexture(tex)
        }
    }
    glassFrostJob.await()?.let { tex ->
        rig.glassFrostTex = tex
        runCatching { rig.glassFrostMat?.setBaseColorTexture(tex) }
    }
    frostDomeJob.await()?.let { tex ->
        rig.frostDomeTex = tex
        runCatching { rig.reversalGlassMat?.setBaseColorTexture(tex) }
    }
    flakeJob.await()?.let { tex ->
        rig.snowflakeTex = tex
        rig.globeSnowSim?.material?.baseColorMap = tex
        rig.roomSnowSim?.material?.baseColorMap = tex
        rig.outerSnowSim?.material?.baseColorMap = tex
    }
    val drift = snowDriftJob.await()
    val sNorm = snowNormJob.await()
    val sRough = snowRoughJob.await()
    rig.snowDriftTex = drift
    rig.snowNormTex = sNorm
    rig.snowRoughTex = sRough
    listOf(rig.tableSnowMat, rig.floorSnowMat).forEach { mat ->
        mat?.apply {
            drift?.let { runCatching { setBaseColorTexture(it) } }
            sNorm?.let { runCatching { setNormalTexture(it); setNormalScale(0.55f) } }
            sRough?.let { runCatching { setRoughnessTexture(it) } }
        }
    }
    val cDiff = cobbleDiffJob.await()
    val cNorm = cobbleNormJob.await()
    val cRough = cobbleRoughJob.await()
    rig.cobbleDiffTex = cDiff
    rig.cobbleNormTex = cNorm
    rig.cobbleRoughTex = cRough
    val sampler = repeatSampler()
    rig.cobbleMat?.apply {
        cDiff?.let { runCatching { setBaseColorTextureParameter(MaterialTextureParameter(it, sampler, 0)) } }
        cNorm?.let { runCatching { setNormalTextureParameter(MaterialTextureParameter(it, sampler, 0)); setNormalScale(0.60f) } }
        cRough?.let { runCatching { setRoughnessTextureParameter(MaterialTextureParameter(it, sampler, 0)) } }
    }
    val wDiff = walnutDiffJob.await()
    val wNorm = walnutNormJob.await()
    val wRough = walnutRoughJob.await()
    rig.walnutDiffTex = wDiff
    rig.walnutNormTex = wNorm
    rig.walnutRoughTex = wRough
    rig.walnutMat?.apply {
        wDiff?.let { runCatching { setBaseColorTexture(it) } }
        wNorm?.let { runCatching { setNormalTexture(it); setNormalScale(0.45f) } }
        wRough?.let { runCatching { setRoughnessTexture(it) } }
    }
    val iDiff = iceDiffJob.await()
    val iNorm = iceNormJob.await()
    val iRough = iceRoughJob.await()
    rig.iceDiffTex = iDiff
    rig.iceNormTex = iNorm
    rig.iceRoughTex = iRough
    rig.iceMat?.apply {
        iDiff?.let { runCatching { setBaseColorTexture(it) } }
        iNorm?.let { runCatching { setNormalTexture(it); setNormalScale(0.65f) } }
        iRough?.let { runCatching { setRoughnessTexture(it) } }
    }
    val bDiff = brassDiffJob.await()
    val bMetal = brassMetalJob.await()
    val bNorm = brassNormJob.await()
    val bRough = brassRoughJob.await()
    rig.brassDiffTex = bDiff
    rig.brassMetalTex = bMetal
    rig.brassNormTex = bNorm
    rig.brassRoughTex = bRough
    rig.brassTrimMat?.apply {
        bDiff?.let { runCatching { setBaseColorTexture(it) } }
        bMetal?.let { runCatching { setMetallicTexture(it) } }
        bNorm?.let { runCatching { setNormalTexture(it); setNormalScale(0.50f) } }
        bRough?.let { runCatching { setRoughnessTexture(it) } }
    }

    val shadowQuad = horizontalQuadMesh(1f, 1f, "PropContactShadowQuad")
    val brassPlinthMesh = cylinderMesh(0.0025f, 0.046f)
    val transparentOrder = DrawOrderGroup.create()

    fun makeShadowChild(parent: Entity, name: String, width: Float, depth: Float, yOffset: Float = 0.002f) {
        val mat = rig.contactShadowMat ?: return
        ModelEntity(shadowQuad, mat).apply {
            setName(name)
            setPos(0f, yOffset, 0f)
            setScale(width, 1f, depth)
            components.set(DrawOrderGroupComponent::class.java, DrawOrderGroupComponent(transparentOrder, 0))
            parent.addChild(this)
        }
    }

    // Core hero assets (pedestal, carved wooden display plate, village, mini living room, lantern)
    pedestalJob.await()?.let { model ->
        val holder = Entity().apply {
            setName("PedestalHolder")
            setScale(PEDESTAL_SCALE)
            setEuler(0f, 42f, 0f)
            addChild(model)
            rig.globeRoot.addChild(this)
            rig.pedestalHolder = this
        }
        if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
    } ?: addPedestalFallback(rig)

    carvedPlateJob.await()?.let { model ->
        val holder = Entity().apply {
            setName("CarvedWoodenPlateHolder")
            setPos(0f, -0.015f, 0f)
            setScale(1.42f, 0.45f, 1.42f)
            addChild(model)
            rig.fallbackCoasterRoot.addChild(this)
            rig.carvedPlateHolder = this
        }
        if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
    } ?: addCoasterFallback(rig)

    miniVillageJob.await()?.let { model ->
        val holder = Entity().apply {
            setName("MiniVillageHolder")
            setPos(0f, MINI_VILLAGE_Y, 0f)
            setScale(MINI_VILLAGE_SCALE)
            setEuler(0f, 145f, 0f)
            addChild(model)
            rig.miniWorldRoot.addChild(this)
            rig.miniVillageHolder = this
        }
        rig.miniVillageOpacity = OpacityControllerComponent(1f)
        holder.components.set(OpacityControllerComponent::class.java, rig.miniVillageOpacity!!)
        if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
    }

    miniRoomJob.await()?.let { model ->
        val holder = Entity().apply {
            setName("MiniLivingRoomHolder")
            setPos(0f, MINI_ROOM_Y, 0f)
            setScale(MINI_ROOM_SCALE)
            setEuler(0f, 180f, 0f)
            enabled = false
            addChild(model)
            rig.miniWorldRoot.addChild(this)
            rig.miniRoomHolder = this
        }
        rig.miniRoomOpacity = OpacityControllerComponent(0f)
        holder.components.set(OpacityControllerComponent::class.java, rig.miniRoomOpacity!!)
        if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
    }

    lanternJob.await()?.let { model ->
        val holder = Entity().apply {
            setName("LanternModelHolder")
            setScale(LANTERN_SCALE)
            addChild(model)
            rig.lanternRoot.addChild(this)
        }
        if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
    } ?: addLanternFallback(rig)

    // Poly Haven CC0 antique study tabletop keepsakes (compass, pocket watch, glowing oil lamp)
    if (!rig.disposed) {
        loadAsset("seadogs_compass.glb") { Entity.loadSuspend("asset://models/seadogs_compass.glb") }?.let { model ->
            val holder = Entity().apply {
                setName("AntiqueCompassHolder")
                setPos(0.13f, 0f, 0.16f)
                setScale(COMPASS_TABLE_SCALE)
                enabled = true
                rig.brassTrimMat?.let { bm ->
                    addChild(ModelEntity(brassPlinthMesh, bm).apply {
                        setName("CompassBrassPlinth")
                        setPos(0f, 0.0012f, 0f)
                        setScale(1.30f, 1f, 1.30f)
                    })
                }
                addChild(model)
                makeShadowChild(this, "CompassShadow", 0.14f, 0.16f, 0.002f)
                rig.anchorRoot.addChild(this)
                rig.compassHolder = this
            }
            if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
        }
    }
    if (!rig.disposed) {
        loadAsset("vintage_pocket_watch.glb") { Entity.loadSuspend("asset://models/vintage_pocket_watch.glb") }?.let { model ->
            val holder = Entity().apply {
                setName("PocketWatchHolder")
                setPos(-0.14f, 0.003f, 0.155f)
                setScale(POCKET_WATCH_TABLE_SCALE)
                enabled = true
                rig.brassTrimMat?.let { bm ->
                    addChild(ModelEntity(brassPlinthMesh, bm).apply {
                        setName("PocketWatchBrassPlinth")
                        setPos(0f, -0.0015f, 0f)
                        setScale(0.78f, 1f, 0.78f)
                    })
                }
                val tiltedWatch = Entity().apply {
                    setName("PocketWatchTilted")
                    setPos(0f, 0.004f, 0f)
                    setEuler(-68f, 24f, 0f)
                    addChild(model)
                }
                addChild(tiltedWatch)
                rig.anchorRoot.addChild(this)
                rig.pocketWatchHolder = this
            }
            if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
        }
    }
    if (!rig.disposed) {
        loadAsset("vintage_oil_lamp.glb") { Entity.loadSuspend("asset://models/vintage_oil_lamp.glb") }?.let { model ->
            val holder = Entity().apply {
                setName("VintageOilLampHolder")
                setPos(0.32f, 0f, -0.24f)
                setScale(0.01f)
                enabled = false
                addChild(model)
                makeShadowChild(this, "OilLampShadow", 0.36f, 0.36f, 0.004f)
                rig.tableOverflowRoot.addChild(this)
                rig.oilLampHolder = this
            }
            if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
        }
    }

    // Progressive overflow props loaded sequentially to keep native upload peak gentle (ZERO duplicate models!)
    if (!rig.disposed) {
        loadAsset("snow_bridge_lamp.glb") { Entity.loadSuspend("asset://models/snow_bridge_lamp.glb") }?.let { model ->
            val holder = Entity().apply {
                setName("SnowBridgeLampHolder")
                setScale(0.01f)
                enabled = false
                addChild(model)
                makeShadowChild(this, "BridgeShadow", 0.92f, 1.24f, 0.008f)
                rig.tableOverflowRoot.addChild(this)
                rig.bridgeHolder = this
            }
            if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
        }
    }
    if (!rig.disposed) {
        loadAsset("mini_brass_music_box.glb") { Entity.loadSuspend("asset://models/mini_brass_music_box.glb") }?.let { model ->
            val holder = Entity().apply {
                setName("MiniMusicBoxHolder")
                setPos(-0.26f, 0f, 0.12f)
                setEuler(0f, -26f, 0f)
                setScale(0.01f)
                enabled = false
                addChild(model)
                makeShadowChild(this, "MusicBoxShadow", 1.12f, 1.12f, 0.008f)
                rig.tableOverflowRoot.addChild(this)
                rig.musicBoxHolder = this
            }
            if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
        }
    }
    if (!rig.disposed) {
        loadAsset("mini_winter_creatures.glb") { Entity.loadSuspend("asset://models/mini_winter_creatures.glb") }?.let { model ->
            val holder = Entity().apply {
                setName("MiniWinterCreaturesHolder")
                setPos(0.24f, 0f, 0.10f)
                setEuler(0f, -148f, 0f)
                setScale(0.01f)
                enabled = false
                addChild(model)
                makeShadowChild(this, "CreaturesShadow", 1.15f, 1.15f, 0.008f)
                rig.tableOverflowRoot.addChild(this)
                rig.creaturesHolder = this
            }
            if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
        }
    }
    if (!rig.disposed) {
        loadAsset("overflow_bakery.glb") { Entity.loadSuspend("asset://models/overflow_bakery.glb") }?.let { model ->
            val holder = Entity().apply {
                setName("OverflowBakeryLeft")
                setScale(0.01f)
                enabled = false
                addChild(model)
                makeShadowChild(this, "BakeryLeftShadow", 1.28f, 1.28f, 0.008f)
                rig.tableOverflowRoot.addChild(this)
                rig.bakeryLeftHolder = this
            }
            if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
        }
    }
    if (!rig.disposed) {
        loadAsset("overflow_clocktower.glb") { Entity.loadSuspend("asset://models/overflow_clocktower.glb") }?.let { model ->
            val holder = Entity().apply {
                setName("OverflowClocktowerRight")
                setScale(0.01f)
                enabled = false
                addChild(model)
                makeShadowChild(this, "ClocktowerShadow", 1.26f, 1.26f, 0.008f)
                rig.tableOverflowRoot.addChild(this)
                rig.clocktowerHolder = this
            }
            if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
        }
    }
    if (!rig.disposed) {
        loadAsset("mini_cocoa_stall.glb") { Entity.loadSuspend("asset://models/mini_cocoa_stall.glb") }?.let { model ->
            val holder = Entity().apply {
                setName("MiniCocoaStallHolder")
                setScale(0.01f)
                enabled = false
                addChild(model)
                makeShadowChild(this, "CocoaStallShadow", 1.18f, 1.18f, 0.008f)
                rig.tableOverflowRoot.addChild(this)
                rig.cocoaStallHolder = this
            }
            if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
        }
    }
    if (!rig.disposed) {
        loadAsset("mini_sleigh_gifts.glb") { Entity.loadSuspend("asset://models/mini_sleigh_gifts.glb") }?.let { model ->
            val holder = Entity().apply {
                setName("MiniSleighGiftsHolder")
                setScale(0.01f)
                enabled = false
                addChild(model)
                makeShadowChild(this, "SleighShadow", 1.14f, 1.14f, 0.008f)
                rig.tableOverflowRoot.addChild(this)
                rig.sleighHolder = this
            }
            if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
        }
    }
    if (!rig.disposed) {
        loadAsset("room_village") { Entity.loadSuspend("asset://models/christmas_village.glb") }?.let { model ->
            val holder = Entity().apply {
                setName("FloorVillageHolder")
                setPos(0f, 0f, -1.18f)
                setScale(0.01f)
                setEuler(0f, 145f, 0f)
                enabled = false
                addChild(model)
                makeShadowChild(this, "FloorVillageShadow", 1.22f, 1.22f, 0.005f)
                rig.floorOverflowRoot.addChild(this)
                rig.floorVillageHolder = this
            }
            if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
        }
    }
    if (!rig.disposed) {
        loadAsset("tree_main") { Entity.loadSuspend("asset://models/christmas_tree.glb") }?.let { model ->
            val holder = Entity().apply {
                setName("FloorTreeMain")
                setPos(0.92f, 0f, -0.96f)
                setScale(0.01f)
                setEuler(0f, -18f, 0f)
                enabled = false
                addChild(model)
                makeShadowChild(this, "TreeMainShadow", 0.96f, 0.96f, 0.005f)
                rig.floorOverflowRoot.addChild(this)
                rig.floorTreeMainHolder = this
            }
            if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
        }
    }
    if (!rig.disposed) {
        loadAsset("nordic_pine_signpost.glb") { Entity.loadSuspend("asset://models/nordic_pine_signpost.glb") }?.let { model ->
            val holder = Entity().apply {
                setName("FloorNordicPineSignpost")
                setPos(-0.92f, 0f, -0.92f)
                setScale(0.01f)
                setEuler(0f, -22f, 0f)
                enabled = false
                addChild(model)
                makeShadowChild(this, "PineSignpostShadow", 1.04f, 1.04f, 0.005f)
                rig.floorOverflowRoot.addChild(this)
                rig.floorSignpostHolder = this
            }
            if (rig.iblReady) holder.bindIblRecursively(rig.iblEntity)
        }
    }

    if (!rig.disposed) {
        rig.audio.attachAndStart(rig.ambientAudioEntity, rig.globeRoot)
        rig.resetFrameCache()
        Log.i(SCENE_TAG, "ASSETS_READY ibl=${rig.iblReady} anchor=${rig.currentAnchor}")
    }
}

private suspend fun addCoasterFallback(rig: DioramaSceneRig) {
    val walnut = rig.walnutMat ?: return
    ModelEntity(cylinderMesh(COASTER_HEIGHT, COASTER_RADIUS), walnut).apply {
        setName("CoasterBodyFallback")
        setPos(0f, -COASTER_HEIGHT * 0.5f, 0f)
        rig.fallbackCoasterRoot.addChild(this)
    }
    ModelEntity(horizontalDiscMesh(COASTER_RADIUS - 0.002f, 36, "CoasterTopCapFallback"), walnut).apply {
        setName("CoasterTopCapFallback")
        setPos(0f, 0.0005f, 0f)
        rig.fallbackCoasterRoot.addChild(this)
    }
}

private suspend fun addPedestalFallback(rig: DioramaSceneRig) {
    ModelEntity(
        cylinderMesh(0.105f, 0.13f),
        pbrOpaque(Color4(0.24f, 0.13f, 0.08f, 1f), roughness = 0.36f),
    ).apply {
        setPos(0f, 0.052f, 0f)
        rig.globeRoot.addChild(this)
    }
}

private suspend fun addLanternFallback(rig: DioramaSceneRig) {
    val brass = pbrOpaque(Color4(0.68f, 0.46f, 0.18f, 1f), roughness = 0.28f, metallic = 0.80f)
    ModelEntity(cylinderMesh(0.14f, 0.045f), brass).apply {
        setPos(0f, 0.07f, 0f)
        rig.lanternRoot.addChild(this)
    }
}

internal fun updateSceneFrame(
    rig: DioramaSceneRig,
    world: SnowGlobeWorld,
    gazedTarget: InteractTarget?,
    hoveredTarget: InteractTarget?,
    dtSec: Float,
) {
    val dt = dtSec.coerceIn(0f, 0.05f)
    if (!rig.firstFrameLogged) {
        rig.firstFrameLogged = true
        Log.i(
            SCENE_TAG,
            "FRAME_READY anchor=${rig.currentAnchor} awakened=${world.awakened} stage=${world.overflowStage}",
        )
    }
    val diagnosticBucket = (world.animTimeSec / 5f).toInt()
    if (diagnosticBucket != rig.lastDiagnosticBucket) {
        rig.lastDiagnosticBucket = diagnosticBucket
        Log.i(
            SCENE_TAG,
            "FRAME_STATUS t=${"%.1f".format(world.animTimeSec)} awakened=${world.awakened} " +
                "stage=${world.overflowStage} discovered=${world.discoveredCount} " +
                "mood=${world.mood.id} spread=${world.spreadDirection.id} view=${world.viewMode} " +
                "anchor=${rig.currentAnchor} floorY=${"%.3f".format(rig.currentFloorY)}",
        )
    }

    // Smoothly track anchor, yaw, and floor height
    val anchorAlpha = 1f - exp(-dt * 3.8f)
    rig.currentAnchor = Vector3.lerp(rig.currentAnchor, rig.targetAnchor, anchorAlpha)
    rig.currentAnchorYawDeg = lerpAngleDeg(rig.currentAnchorYawDeg, rig.targetAnchorYawDeg, anchorAlpha)
    rig.currentFloorY = lerp(rig.currentFloorY, rig.targetFloorY, anchorAlpha)

    val anchor = rig.currentAnchor
    val floorY = rig.currentFloorY
    rig.anchorRoot.setPos(anchor)
    rig.anchorRoot.setEuler(0f, rig.currentAnchorYawDeg, 0f)
    rig.floorOverflowRoot.setPos(anchor.x, floorY, anchor.z)
    rig.floorOverflowRoot.setEuler(0f, rig.currentAnchorYawDeg, 0f)

    // Lighting blend (<= 3 lights total) + dynamic warm/snowy-night IBL swap
    val palette = when (world.mood) {
        WinterMood.AMBER_HEARTH -> MOOD_AMBER
        WinterMood.AURORA_NIGHT -> MOOD_AURORA
        WinterMood.CANDLE_GOLD -> MOOD_CANDLE
    }
    rig.updateLightingBlend(palette, dt)
    rig.syncIblForMood(world.mood)

    val arrive = world.arrival
    val overflow = world.overflowMix
    val reversal = world.reversalMix
    val stage = world.overflowStage
    val spread = world.spreadDirection
    val spreadBiasX = when (spread) {
        SpreadDirection.LEFT_TABLE -> -1f
        SpreadDirection.RIGHT_TABLE -> 1f
        SpreadDirection.WRAP_ROOM -> 0f
    }

    // Globe pose: gentle arrival drop + shake impulse + direct user yaw (ZERO grab jumps!)
    val shakeWave = sin(world.animTimeSec * 26f) * (world.shakeImpulseSec / 2.0f).coerceIn(0f, 1f) * 6.5f
    val arrivalOffsetY = (1f - arrive) * 0.14f
    rig.globeRoot.setPos(
        world.globeOffset.x,
        world.globeOffset.y + arrivalOffsetY,
        world.globeOffset.z,
    )
    rig.globeRoot.setEuler(shakeWave * 0.28f, world.globeYawDeg + shakeWave * 0.35f, shakeWave)

    // Contact shadow stays flat on tabletop and softens subtly when globe lifts
    val globeLift = (world.globeOffset.y + arrivalOffsetY).coerceAtLeast(0f)
    val globeShadowScale = 0.35f + globeLift * 0.45f
    rig.pedestalShadow?.setPos(world.globeOffset.x, 0.002f, world.globeOffset.z)
    rig.pedestalShadow?.setScale(globeShadowScale, 1f, globeShadowScale)

    // Inside-globe Scale Reversal cross-fade: village <-> mini living room!
    val villageAlpha = (1f - smoothStep((reversal - 0.12f) / 0.52f)).coerceIn(0f, 1f)
    val roomAlpha = smoothStep((reversal - 0.28f) / 0.52f).coerceIn(0f, 1f)
    if (rig.shouldUpdateMiniCrossfade(villageAlpha, roomAlpha)) {
        rig.miniVillageHolder?.enabled = villageAlpha > 0.01f
        rig.miniVillageOpacity?.opacity = villageAlpha
        rig.miniRoomHolder?.enabled = roomAlpha > 0.01f
        rig.miniRoomOpacity?.opacity = roomAlpha
    }

    // Crystal dome specular frost shimmer
    val storm = world.snowStormMix
    val frostOpacity = (0.18f + (if (!world.awakened) 0.12f else 0.04f) + storm * 0.10f +
        sin(world.animTimeSec * 1.4f) * 0.02f).coerceIn(0.18f, 0.34f)
    if (rig.shouldUpdateFrostOpacity(frostOpacity)) {
        rig.glassFrostMat?.setOpacity(frostOpacity)
        rig.glassFrostMat?.setBaseColor(palette.frostTint)
    }
    val domeOpacity = (0.13f + storm * 0.04f - reversal * 0.03f).coerceIn(0.10f, 0.18f)
    if (rig.shouldUpdateDomeOpacity(domeOpacity)) {
        rig.glassDomeMat?.setOpacity(domeOpacity)
    }

    // Handheld Lantern: world.lanternOffset IS the exact 1:1 grab center; bottom sits at y - LANTERN_CENTER_Y (ZERO deadzone/jump!)
    val lanternLift = (world.lanternOffset.y - LANTERN_CENTER_Y).coerceAtLeast(0f)
    rig.lanternRoot.setPos(world.lanternOffset.x, lanternLift, world.lanternOffset.z)
    rig.lanternRoot.setEuler(0f, 0f, 0f)
    val lanternHovered = hoveredTarget == InteractTarget.LANTERN || gazedTarget == InteractTarget.LANTERN
    val flamePulse = 0.96f + sin(world.animTimeSec * 6.5f) * 0.08f + (if (lanternHovered) 0.16f else 0f)
    rig.lanternFlame?.setScale(flamePulse)
    rig.lanternFlameMat?.setOpacity((0.82f + sin(world.animTimeSec * 5.2f) * 0.12f).coerceIn(0.68f, 1.0f))
    val lShadowScale = 0.18f + lanternLift * 0.36f
    rig.lanternShadow?.setPos(world.lanternOffset.x, 0.002f, world.lanternOffset.z)
    rig.lanternShadow?.setScale(lShadowScale, 1f, lShadowScale)
    rig.lanternShadowMat?.setOpacity((0.46f - lanternLift * 0.85f).coerceIn(0.12f, 0.46f))

    // Carved wooden display plate ONLY when no real table plane detected
    rig.fallbackCoasterRoot.enabled = !rig.planeFound && !rig.worldPlacementActive && reversal < 0.42f

    // Antique brass compass smoothly rotates to point toward the active winter spread direction!
    val targetCompassYaw = when (spread) {
        SpreadDirection.LEFT_TABLE -> -44f
        SpreadDirection.WRAP_ROOM -> 0f
        SpreadDirection.RIGHT_TABLE -> 44f
    }
    rig.compassYawNow = lerpAngleDeg(rig.compassYawNow, targetCompassYaw, 1f - exp(-dt * 4.5f))
    rig.compassHolder?.let { compass ->
        compass.enabled = reversal < 0.55f
        if (compass.selfEnabled) {
            compass.setEuler(0f, rig.compassYawNow, 0f)
        }
    }
    rig.pocketWatchHolder?.enabled = reversal < 0.55f

    // Progressive 5-stage tabletop overflow (respecting detected table extents)
    val halfW = (rig.tableExtents.x * 0.5f - MAX_TABLE_EXTENT_PAD_M).coerceAtLeast(0.24f)
    val halfD = (rig.tableExtents.y * 0.5f - MAX_TABLE_EXTENT_PAD_M).coerceAtLeast(0.18f)

    rig.tableOverflowRoot.enabled = overflow > 0.01f
    val tableSnowOpacity = smoothStep((overflow - 0.04f) / 0.38f) * 0.88f
    if (rig.shouldUpdateTableSnowOpacity(tableSnowOpacity)) {
        rig.tableOverflowOpacity?.opacity = smoothStep(overflow / 0.25f)
        rig.tableSnowMat?.setOpacity(tableSnowOpacity)
    }
    rig.tableSnowDrift?.setPos(spreadBiasX * 0.16f, 0.003f, -0.04f)
    val driftScale = 0.42f + overflow * 0.68f + reversal * 0.25f
    rig.tableSnowDrift?.setScale(driftScale, 1f, driftScale * 0.90f)

    // Stage >= 1: Warm glowing antique Poly Haven oil lamp balances the tabletop silhouette cleanly
    val lampGrowth = if (stage >= 1) smoothStep(overflow / 0.22f) else 0f
    rig.oilLampHolder?.let { oil ->
        oil.enabled = lampGrowth > 0.01f && reversal < 0.55f
        if (oil.selfEnabled) {
            val ox = (0.24f + spreadBiasX * 0.04f).coerceIn(-halfW, halfW)
            val oz = (-0.25f).coerceAtLeast(-halfD)
            oil.setPos(ox, 0f, oz)
            oil.setScale(OIL_LAMP_TABLE_SCALE * lampGrowth)
        }
    }

    // Stage >= 2: Cobblestone stepping path, handcrafted snow bridge, antique brass music box & winter creatures!
    val bridgeGrowth = if (stage >= 2) smoothStep((overflow - 0.22f) / 0.24f) else 0f
    rig.bridgeHolder?.let { bridge ->
        bridge.enabled = bridgeGrowth > 0.01f
        if (bridge.selfEnabled) {
            val bx = when (spread) {
                SpreadDirection.LEFT_TABLE -> (-0.26f).coerceAtLeast(-halfW)
                SpreadDirection.RIGHT_TABLE -> 0.26f.coerceAtMost(halfW)
                SpreadDirection.WRAP_ROOM -> 0.26f.coerceAtMost(halfW)
            }
            val bz = (-0.05f).coerceIn(-halfD, halfD)
            val yaw = when (spread) {
                SpreadDirection.LEFT_TABLE -> 34f
                SpreadDirection.RIGHT_TABLE -> -34f
                SpreadDirection.WRAP_ROOM -> -26f
            }
            bridge.setPos(bx, 0f, bz)
            bridge.setEuler(0f, yaw, 0f)
            bridge.setScale(BRIDGE_SCALE * bridgeGrowth)
        }
    }
    rig.musicBoxHolder?.let { mbox ->
        mbox.enabled = bridgeGrowth > 0.01f && reversal < 0.60f
        if (mbox.selfEnabled) {
            mbox.setPos(-0.26f, 0f, 0.12f)
            mbox.setScale(MUSIC_BOX_TABLE_SCALE * bridgeGrowth)
        }
    }
    rig.creaturesHolder?.let { cr ->
        val showCreatures = bridgeGrowth > 0.01f || (world.visitCount >= 2 && world.awakened)
        cr.enabled = showCreatures && reversal < 0.65f
        if (cr.selfEnabled) {
            val baseGrow = if (world.visitCount >= 2 && world.awakened) maxOf(bridgeGrowth, arrive) else bridgeGrowth
            val breathe = 1f + sin(world.animTimeSec * 2.1f) * 0.014f
            cr.setPos(0.24f, 0f, 0.10f)
            cr.setScale(CREATURES_TABLE_SCALE * baseGrow * breathe)
        }
    }
    rig.cobblePads.forEachIndexed { idx, pad ->
        val pGrow = if (stage >= 2) smoothStep((overflow - 0.18f) / 0.28f - idx * 0.04f) else 0f
        pad.enabled = pGrow > 0.01f && reversal < 0.35f
        if (pad.selfEnabled) {
            val t = (idx + 1) / 8f
            val px = when (spread) {
                SpreadDirection.LEFT_TABLE -> (-0.16f - t * 0.34f).coerceAtLeast(-halfW)
                SpreadDirection.RIGHT_TABLE -> (0.16f + t * 0.34f).coerceAtMost(halfW)
                SpreadDirection.WRAP_ROOM -> sin(t * PI.toFloat() * 1.4f) * 0.28f
            }
            val pz = when (spread) {
                SpreadDirection.WRAP_ROOM -> 0.10f - t * 0.36f
                else -> 0.10f - sin(t * PI.toFloat()) * 0.14f
            }.coerceIn(-halfD, halfD)
            pad.setPos(px, 0.001f, pz)
            pad.setScale(pGrow)
        }
    }
    rig.icicleCluster?.let { icicles ->
        icicles.enabled = stage >= 2 && reversal < 0.35f
        if (icicles.selfEnabled) {
            icicles.setScale(0.35f + 0.65f * bridgeGrowth)
        }
    }
    rig.snowTrackCluster?.let { tracks ->
        tracks.enabled = world.visitCount >= 2 && world.awakened && reversal < 0.35f
    }

    // Stage >= 3: Unique handcrafted European overflow architecture & Christmas sleigh (ZERO duplicates!)
    // Left = overflow_bakery.glb, Right = overflow_clocktower.glb, Center-Back = mini_cocoa_stall.glb, Mid-Left = mini_sleigh_gifts.glb
    val bakeryGrowth = if (stage >= 3) smoothStep((overflow - 0.42f) / 0.26f) else 0f
    val localFloorY = floorY - anchor.y
    val bakeryY = lerp(0f, localFloorY, reversal)
    val bakeryScaleBase = lerp(BAKERY_TABLE_SCALE, BAKERY_ROOM_SCALE, reversal)
    rig.bakeryLeftHolder?.let { left ->
        left.enabled = bakeryGrowth > 0.01f || reversal > 0.05f
        if (left.selfEnabled) {
            val tableX = (-0.42f + spreadBiasX * 0.08f).coerceAtLeast(-halfW - 0.05f)
            val tableZ = (-0.18f).coerceAtLeast(-halfD)
            val x = lerp(tableX, -1.12f, reversal)
            val z = lerp(tableZ, -0.78f, reversal)
            left.setPos(x, bakeryY, z)
            // Turn golden bread bay window & wreathed arched door toward viewer
            left.setEuler(0f, lerp(165f, 158f, reversal), 0f)
            left.setScale(bakeryScaleBase * maxOf(bakeryGrowth, reversal))
        }
    }
    val clockScaleBase = lerp(CLOCKTOWER_TABLE_SCALE, CLOCKTOWER_ROOM_SCALE, reversal)
    rig.clocktowerHolder?.let { right ->
        right.enabled = bakeryGrowth > 0.01f || reversal > 0.05f
        if (right.selfEnabled) {
            val tableX = (0.43f + spreadBiasX * 0.06f).coerceAtMost(halfW + 0.06f)
            val tableZ = (-0.20f).coerceAtLeast(-halfD)
            val x = lerp(tableX, 1.12f, reversal)
            val z = lerp(tableZ, -0.82f, reversal)
            right.setPos(x, bakeryY, z)
            // Turn stone clocktower golden clock face & arched glowing windows directly toward viewer
            right.setEuler(0f, lerp(-28f, -24f, reversal), 0f)
            right.setScale(clockScaleBase * maxOf(bakeryGrowth, reversal))
        }
    }
    val stallScaleBase = lerp(COCOA_STALL_TABLE_SCALE, COCOA_STALL_ROOM_SCALE, reversal)
    rig.cocoaStallHolder?.let { stall ->
        stall.enabled = bakeryGrowth > 0.01f || reversal > 0.05f
        if (stall.selfEnabled) {
            val tableX = (-0.19f + spreadBiasX * 0.05f).coerceIn(-halfW, halfW)
            val tableZ = (-0.25f).coerceAtLeast(-halfD)
            val x = lerp(tableX, -0.56f, reversal)
            val z = lerp(tableZ, -1.04f, reversal)
            stall.setPos(x, bakeryY, z)
            // Face open glowing cocoa counter, fairy lights & brass kettle directly toward viewer
            stall.setEuler(0f, lerp(-18f, -22f, reversal), 0f)
            stall.setScale(stallScaleBase * maxOf(bakeryGrowth, reversal))
        }
    }
    val sleighScaleBase = lerp(SLEIGH_TABLE_SCALE, SLEIGH_ROOM_SCALE, reversal)
    rig.sleighHolder?.let { sleigh ->
        sleigh.enabled = bakeryGrowth > 0.01f || reversal > 0.05f
        if (sleigh.selfEnabled) {
            val tableX = (-0.34f + spreadBiasX * 0.05f).coerceAtLeast(-halfW - 0.02f)
            val tableZ = (-0.02f).coerceIn(-halfD, halfD)
            val x = lerp(tableX, -0.70f, reversal)
            val z = lerp(tableZ, -0.50f, reversal)
            sleigh.setPos(x, bakeryY, z)
            sleigh.setEuler(0f, lerp(128f, 122f, reversal), 0f)
            sleigh.setScale(sleighScaleBase * maxOf(bakeryGrowth, reversal))
        }
    }

    // Stage >= 4: Tall decorated Christmas tree (right) + unique Nordic pine signpost & lantern (left) on real floorY
    val treeGrowth = if (stage >= 4 || reversal > 0.05f) {
        maxOf(smoothStep((overflow - 0.62f) / 0.25f), reversal)
    } else {
        0f
    }
    val villageGrowth = if (stage >= 5 || reversal > 0.05f) {
        maxOf(smoothStep((overflow - 0.80f) / 0.20f), reversal)
    } else {
        0f
    }
    rig.floorOverflowRoot.enabled = treeGrowth > 0.01f || villageGrowth > 0.01f || reversal > 0.01f
    val floorSnowOpacity = maxOf(treeGrowth * 0.65f, reversal * 0.88f)
    if (rig.shouldUpdateFloorSnowOpacity(floorSnowOpacity)) {
        rig.floorOverflowOpacity?.opacity = maxOf(treeGrowth, reversal)
        rig.floorSnowMat?.setOpacity(floorSnowOpacity)
    }
    rig.floorTreeMainHolder?.let { tree ->
        tree.enabled = treeGrowth > 0.01f
        if (tree.selfEnabled) {
            tree.setScale(lerp(1.10f, 1.68f, reversal) * treeGrowth)
        }
    }
    rig.floorSignpostHolder?.let { pine ->
        pine.enabled = treeGrowth > 0.01f
        if (pine.selfEnabled) {
            pine.setScale(lerp(1.06f, 1.64f, reversal) * treeGrowth)
        }
    }
    rig.floorVillageHolder?.let { fv ->
        fv.enabled = villageGrowth > 0.01f
        if (fv.selfEnabled) {
            fv.setPos(spreadBiasX * 0.35f, 0f, -1.32f)
            fv.setScale(lerp(FLOOR_VILLAGE_SCALE, 1.38f, reversal) * villageGrowth)
        }
    }

    // 360-degree Scale-Reversal Glass Dome envelops living room smoothly
    rig.reversalDomeRoot.setPos(anchor.x, floorY + 1.15f, anchor.z - 0.10f)
    if (rig.shouldUpdateReversal(reversal)) {
        rig.reversalDomeRoot.enabled = reversal > 0.01f
        rig.reversalOpacity?.opacity = reversal
        val glassAlpha = (if (rig.frostDomeTex != null) 0.32f else 0.08f) * reversal
        rig.reversalGlassMat?.setOpacity(glassAlpha)
    }

    // Ergonomic desk-adjacent floating pill panel cleanly clear of right clocktower steeple AND inside viewport margin!
    val panelYawRad = rig.currentAnchorYawDeg * (PI / 180.0)
    val rightX = cos(panelYawRad).toFloat()
    val rightZ = -sin(panelYawRad).toFloat()
    val fwdX = sin(panelYawRad).toFloat()
    val fwdZ = cos(panelYawRad).toFloat()
    rig.storyPanel?.setPos(
        anchor.x + rightX * 0.29f - fwdX * 0.14f,
        anchor.y + 0.31f,
        anchor.z + rightZ * 0.29f - fwdZ * 0.14f,
    )
    rig.storyPanel?.setEuler(0f, rig.currentAnchorYawDeg - 16f, 0f)

    // 8 Secret hotspot hit proxies + breathing glowing beacons (zero ugly cyan eye dot!)
    for (visual in rig.secretVisuals) {
        val spec = visual.spec
        val available = world.isSecretAvailable(spec)
        val discovered = world.discoveredIds.contains(spec.id)
        val isFocused = gazedTarget == spec.target || hoveredTarget == spec.target
        val bloom = world.secretBloom(spec.id)

        visual.hitEntity.enabled = available
        val showOrb = available || discovered
        visual.orbEntity.enabled = showOrb
        if (!showOrb) continue

        val isHeartReady = spec.target == InteractTarget.SECRET_HEART &&
            world.isReversalUnlocked && world.viewMode == WorldViewMode.TABLETOP
        val pulse = 0.84f + 0.16f * sin(world.animTimeSec * (if (isHeartReady) 3.8f else 2.2f) + spec.id.hashCode() * 0.2f)
        val scale = when {
            discovered -> 1.18f + sin(world.animTimeSec * 2.5f + spec.id.length) * 0.06f
            isFocused -> 1.35f * (0.95f + bloom * 0.18f)
            isHeartReady -> 1.24f * pulse
            else -> pulse
        }
        visual.orbEntity.setScale(scale)
        val color = when {
            discovered -> BEACON_DISCOVERED_COLOR
            isFocused || isHeartReady -> BEACON_WARM_COLOR
            else -> BEACON_UNDISCOVERED_COLOR
        }
        val opacity = when {
            discovered -> 0.34f
            isFocused -> 0.86f
            isHeartReady -> 0.82f
            else -> 0.28f + 0.14f * pulse
        }
        visual.orbMaterial.setBaseColor(color)
        visual.orbMaterial.setOpacity(opacity)
    }

    // Snowfall particles: Stage 1 IMMEDIATELY releases snow OUTSIDE the glass onto the real table!
    val snow = world.snowIntensity
    val vortexGlobe = if (world.shakeImpulseSec > 0f) 1.38f else 0.44f
    val vortexRoom = 0.18f + storm * 0.32f + reversal * 0.22f
    if (rig.shouldUpdateVortexGlobe(vortexGlobe)) {
        rig.globeSnowSim?.vortexStrength = vortexGlobe
    }
    if (rig.shouldUpdateVortexRoom(vortexRoom)) {
        rig.roomSnowSim?.vortexStrength = vortexRoom
    }
    val globeRate = (26f + snow * 62f).toInt().coerceIn(22, 130)
    val roomRate = if (world.awakened || overflow > 0.02f) {
        (28f + overflow * 58f + storm * 36f).toInt().coerceIn(28, 150)
    } else {
        0
    }
    val outerRate = if (reversal > 0.05f) (92f * reversal).toInt().coerceIn(12, 120) else 0
    rig.updateSnowRates(globeRate, roomRate, outerRate)

    // Cache transition log for key stage changes
    if (rig.stateSignatureChanged(stage, spread, world.mood, world.viewMode)) {
        Log.i(
            SCENE_TAG,
            "STAGE_STATE awakened=${world.awakened} stage=$stage spread=${spread.id} " +
                "mood=${world.mood.id} view=${world.viewMode} roomRate=$roomRate outerRate=$outerRate",
        )
    }
}

private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

private fun lerpAngleDeg(a: Float, b: Float, t: Float): Float {
    var diff = (b - a) % 360f
    if (diff > 180f) diff -= 360f
    if (diff < -180f) diff += 360f
    return a + diff * t
}

private fun smoothStep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

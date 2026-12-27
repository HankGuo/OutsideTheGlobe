package com.hankguo.outsidetheglobe.world

import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Three living-room lighting & particle moods. Never punitive; always cozy.
 */
enum class WinterMood(val id: String, val label: String) {
    AMBER_HEARTH("amber_hearth", "壁炉琥珀"),
    AURORA_NIGHT("aurora_night", "极光静夜"),
    CANDLE_GOLD("candle_gold", "烛光童话");

    fun next(): WinterMood {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    companion object {
        fun fromId(id: String?): WinterMood? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Where escaped snow and miniature frost drift across the user's real table and room.
 */
enum class SpreadDirection(val id: String, val label: String) {
    LEFT_TABLE("left_table", "向左桌蔓延"),
    WRAP_ROOM("wrap_room", "环绕客厅"),
    RIGHT_TABLE("right_table", "向右桌蔓延");

    fun next(): SpreadDirection {
        val list = entries
        return list[(ordinal + 1) % list.size]
    }

    companion object {
        fun fromId(id: String?): SpreadDirection? = entries.firstOrNull { it.id == id }
    }
}

/**
 * Ambient time-of-day flavor derived from local hour (0..23), injected for deterministic testing.
 */
enum class DayPeriod {
    MORNING,
    DUSK,
    NIGHT;

    companion object {
        fun fromHour(hourOfDay: Int): DayPeriod {
            val h = ((hourOfDay % 24) + 24) % 24
            return when {
                h in 5..16 -> MORNING
                h in 17..19 -> DUSK
                else -> NIGHT
            }
        }
    }
}

/**
 * Core visual twist: tabletop snow globe vs. standing inside the snow globe looking out.
 */
enum class WorldViewMode {
    TABLETOP,
    INSIDE_GLOBE,
}

/**
 * Every interactive object / secret hotspot in the scene.
 */
enum class InteractTarget {
    GLOBE,
    LANTERN,
    SECRET_BELFRY,
    SECRET_ATTIC,
    SECRET_BAKERY,
    SECRET_PORCH,
    SECRET_ICICLES,
    SECRET_HEART,
    SECRET_AURORA_COMET,
    SECRET_MORNING_TRACKS,
}

/**
 * Metadata and spatial anchor point for a discoverable detail inside or around the globe.
 */
data class SecretSpec(
    val id: String,
    val target: InteractTarget,
    val title: String,
    val whisper: String,
    val localPos: Vector3,
    val discoveryMethod: String,
    val minVisit: Int = 1,
    val requiresNight: Boolean = false,
    val attachedToGlobe: Boolean = true,
    val warmthSensitive: Boolean = false,
)

/**
 * Persistable snapshot of the living winter world.
 */
data class WorldSnapshot(
    val awakened: Boolean,
    val discoveredIds: Set<String>,
    val mood: WinterMood,
    val spreadDirection: SpreadDirection,
    val viewMode: WorldViewMode,
    val visitCount: Int,
    val globeYawDeg: Float,
    val lanternOffset: Vector3,
    val completedReversals: Int,
)

/**
 * Structured event emitted on state changes for audio cues, persistence, and telemetry.
 */
data class WorldEvent(
    val sequence: Long,
    val action: String,
    val detail: String,
    val awakened: Boolean,
    val discoveredCount: Int,
    val overflowStage: Int,
    val mood: WinterMood,
    val spreadDirection: SpreadDirection,
    val viewMode: WorldViewMode,
)

/**
 * Pure Kotlin deterministic simulation for OutsideTheGlobe V7.
 * Zero Android dependencies, zero countdown timers, zero fail states, zero lantern repulsion.
 */
class SnowGlobeWorld(
    initialDayPeriod: DayPeriod = DayPeriod.DUSK,
) {
    companion object {
        val GLOBE_CENTER = Vector3(0f, 0.230f, 0f)
        val LANTERN_HOME = Vector3(-0.27f, 0.091f, 0.08f)
        val LEFT_SPREAD_BEACON = Vector3(-0.56f, 0.05f, 0.10f)
        val RIGHT_SPREAD_BEACON = Vector3(0.56f, 0.05f, 0.10f)

        const val SPREAD_BEACON_RADIUS = 0.16f
        const val LANTERN_WARM_RADIUS = 0.20f
        const val LANTERN_CLOSE_RADIUS = 0.115f
        const val LANTERN_WARM_DWELL_SEC = 0.25f
        const val LANTERN_WAKE_RADIUS = 0.30f

        const val GAZE_DWELL_SEC = 0.75f
        const val CLOSE_VIEW_DISTANCE_M = 0.50f
        const val CLOSE_GAZE_SPEED_MULT = 1.35f

        const val REVERSAL_UNLOCK_CORE_COUNT = 3
        const val BACK_SIDE_VISIBLE_YAW_DEG = 105f
        const val BACK_SIDE_DISCOVER_YAW_DEG = 135f
        const val BACK_SIDE_VIEWER_Z = -0.18f

        const val LANTERN_MIN_X = -0.95f
        const val LANTERN_MAX_X = 0.95f
        const val LANTERN_MIN_Y = 0.091f
        const val LANTERN_MAX_Y = 0.72f
        const val LANTERN_MIN_Z = -0.75f
        const val LANTERN_MAX_Z = 0.55f

        const val GLOBE_MAX_OFFSET_XZ = 0.55f
        const val GLOBE_MAX_LIFT_Y = 0.48f

        val ALL_SECRETS: List<SecretSpec> = listOf(
            SecretSpec(
                id = "belfry",
                target = InteractTarget.SECRET_BELFRY,
                title = "风铃屋顶",
                whisper = "轻摇一下，屋顶铜铃就把第一片雪摇出了玻璃。",
                localPos = Vector3(0f, 0.255f, 0.01f),
                discoveryMethod = "轻摇雪球、凝视或轻触",
                minVisit = 1,
                attachedToGlobe = true,
                warmthSensitive = false,
            ),
            SecretSpec(
                id = "attic_window",
                target = InteractTarget.SECRET_ATTIC,
                title = "阁楼暖窗",
                whisper = "凑近看了半秒，窗帘后有人拨亮了台灯。",
                localPos = Vector3(-0.045f, 0.195f, 0.075f),
                discoveryMethod = "俯身凝视 0.75 秒或提灯靠近",
                minVisit = 1,
                attachedToGlobe = true,
                warmthSensitive = true,
            ),
            SecretSpec(
                id = "bakery_back",
                target = InteractTarget.SECRET_BAKERY,
                title = "背街面包坊",
                whisper = "转到背面才知道，雪球后面一直藏着热可可炉。",
                localPos = Vector3(0.02f, 0.145f, -0.095f),
                discoveryMethod = "旋转雪球或绕到背面发现",
                minVisit = 1,
                attachedToGlobe = true,
                warmthSensitive = true,
            ),
            SecretSpec(
                id = "porch_lantern",
                target = InteractTarget.SECRET_PORCH,
                title = "门廊冬青灯",
                whisper = "两盏小灯隔着玻璃对望，门廊亮了起来。",
                localPos = Vector3(0.065f, 0.125f, 0.085f),
                discoveryMethod = "将黄铜提灯靠近或凝视捏合",
                minVisit = 1,
                attachedToGlobe = true,
                warmthSensitive = true,
            ),
            SecretSpec(
                id = "table_icicles",
                target = InteractTarget.SECRET_ICICLES,
                title = "桌沿冰棱",
                whisper = "冬天已经悄悄漫到桌面，玻璃再也关不住它。",
                localPos = Vector3(-0.26f, 0.025f, 0.12f),
                discoveryMethod = "寒意溢出至第 2 阶段后凝视或轻触",
                minVisit = 1,
                attachedToGlobe = false,
                warmthSensitive = false,
            ),
            SecretSpec(
                id = "reversal_heart",
                target = InteractTarget.SECRET_HEART,
                title = "球心反转镜",
                whisper = "再往前一步，你就在雪球里面了。",
                localPos = Vector3(0f, 0.175f, 0.045f),
                discoveryMethod = "发现 3 个核心细节后，轻捏触发空间反转",
                minVisit = 1,
                attachedToGlobe = true,
                warmthSensitive = false,
            ),
            SecretSpec(
                id = "aurora_comet",
                target = InteractTarget.SECRET_AURORA_COMET,
                title = "夜窗流星",
                whisper = "第二次回来时，雪球上的夜空多了一道拖尾微光。",
                localPos = Vector3(0.08f, 0.275f, -0.02f),
                discoveryMethod = "第 2 次及以后拜访时凝视或轻触",
                minVisit = 2,
                requiresNight = false,
                attachedToGlobe = true,
                warmthSensitive = false,
            ),
            SecretSpec(
                id = "morning_tracks",
                target = InteractTarget.SECRET_MORNING_TRACKS,
                title = "新客雪印",
                whisper = "桌面多了一串新鲜脚印，风铃也换了一层和声。",
                localPos = Vector3(0.24f, 0.025f, 0.10f),
                discoveryMethod = "第 2 次及以后拜访时凝视或轻触",
                minVisit = 2,
                requiresNight = false,
                attachedToGlobe = false,
                warmthSensitive = false,
            ),
        )

        private val SECRETS_BY_ID: Map<String, SecretSpec> = ALL_SECRETS.associateBy { it.id }
        private val SECRETS_BY_TARGET: Map<InteractTarget, SecretSpec> = ALL_SECRETS.associateBy { it.target }

        fun secretById(id: String): SecretSpec? = SECRETS_BY_ID[id]
        fun secretByTarget(target: InteractTarget): SecretSpec? = SECRETS_BY_TARGET[target]

        fun normalizeYawDeg(yawDeg: Float): Float {
            if (!yawDeg.isFinite()) return 0f
            var y = yawDeg % 360f
            if (y >= 180f) y -= 360f
            if (y < -180f) y += 360f
            return y
        }
    }

    var awakened: Boolean = false
        private set
    var mood: WinterMood = WinterMood.AMBER_HEARTH
        private set
    var spreadDirection: SpreadDirection = SpreadDirection.WRAP_ROOM
        private set
    var viewMode: WorldViewMode = WorldViewMode.TABLETOP
        private set
    var dayPeriod: DayPeriod = initialDayPeriod
        private set
    var visitCount: Int = 1
        private set
    var globeYawDeg: Float = 0f
        private set
    var globeOffset: Vector3 = Vector3.ZERO
        private set
    var globeHeld: Boolean = false
        private set
    var lanternOffset: Vector3 = LANTERN_HOME
        private set
    var completedReversals: Int = 0
        private set

    var gazedTarget: InteractTarget? = null
        private set
    var gazeDwellSec: Float = 0f
        private set
    var lastAction: String = "launch"
        private set

    // Smooth visual interpolation state
    var animTimeSec: Float = 0f
        private set
    var arrival: Float = 0f
        private set
    var overflowMix: Float = 0f
        private set
    var reversalMix: Float = 0f
        private set
    var shakeImpulseSec: Float = 0f
        private set
    var snowStormMix: Float = 0f
        private set
    var snowIntensity: Float = 0.16f
        private set

    var eventListener: ((WorldEvent) -> Unit)? = null

    private val discoveredSet = linkedSetOf<String>()
    private val collectionSet = linkedSetOf<String>()
    private val warmthDwellSec = mutableMapOf<String, Float>()
    private val secretBloomMap = mutableMapOf<String, Float>()
    private var eventSequence = 0L

    val discoveredIds: Set<String> get() = discoveredSet.toSet()
    val collectionIds: Set<String> get() = collectionSet.toSet()
    val discoveredCount: Int get() = discoveredSet.size

    val coreDiscoveredCount: Int
        get() = discoveredSet.count { id -> SECRETS_BY_ID[id]?.minVisit == 1 }

    val bonusChimeLayerUnlocked: Boolean
        get() = discoveredSet.contains("morning_tracks") || visitCount >= 2

    val isReversalUnlocked: Boolean
        get() = awakened && coreDiscoveredCount >= REVERSAL_UNLOCK_CORE_COUNT

    val isBackSideFacingViewer: Boolean
        get() = abs(globeYawDeg) >= BACK_SIDE_VISIBLE_YAW_DEG

    /**
     * Progressive 0..5 winter overflow:
     * 0 = dormant inside glass
     * 1 = awakened (first snowflakes immediately escape onto real table within 2s)
     * 2 = 1 core secret (table icicles emerge)
     * 3 = 2 core secrets
     * 4 = 3..4 core secrets (reversal mirror heart unlocks)
     * 5 = 5+ core secrets or inside-globe view active
     */
    val overflowStage: Int
        get() = when {
            !awakened -> 0
            viewMode == WorldViewMode.INSIDE_GLOBE ||
                discoveredSet.contains("reversal_heart") ||
                coreDiscoveredCount >= 5 -> 5
            coreDiscoveredCount >= 3 -> 4
            coreDiscoveredCount == 2 -> 3
            coreDiscoveredCount == 1 -> 2
            else -> 1
        }

    fun secretBloom(id: String): Float = secretBloomMap[id] ?: 0f

    fun isSecretAvailable(spec: SecretSpec): Boolean {
        if (!awakened && spec.id != "belfry") return false
        if (visitCount < spec.minVisit) return false
        if (spec.requiresNight && dayPeriod != DayPeriod.NIGHT) return false
        if (spec.id == "table_icicles" && overflowStage < 2) return false
        if (spec.id == "reversal_heart" && coreDiscoveredCount < REVERSAL_UNLOCK_CORE_COUNT) return false
        return true
    }

    fun availableSecrets(): List<SecretSpec> = ALL_SECRETS.filter(::isSecretAvailable)

    fun secretWorldPosition(spec: SecretSpec): Vector3 {
        if (!spec.attachedToGlobe) return spec.localPos
        val rad = globeYawDeg * (PI / 180.0)
        val c = cos(rad).toFloat()
        val s = sin(rad).toFloat()
        val rx = spec.localPos.x * c + spec.localPos.z * s
        val rz = -spec.localPos.x * s + spec.localPos.z * c
        return Vector3(
            rx + globeOffset.x,
            spec.localPos.y + globeOffset.y,
            rz + globeOffset.z,
        )
    }

    fun wakeUp(trigger: String = "tap"): Boolean {
        if (awakened) return false
        awakened = true
        shakeImpulseSec = maxOf(shakeImpulseSec, 2.0f)
        snowStormMix = maxOf(snowStormMix, 0.85f)
        emit("wake_up", trigger)
        return true
    }

    fun applyShake(intensity: Float): Boolean {
        if (!intensity.isFinite() || intensity <= 0.05f) return false
        val clamped = intensity.coerceIn(0.2f, 2.0f)
        val woke = if (!awakened) wakeUp("shake") else false
        shakeImpulseSec = maxOf(shakeImpulseSec, 1.4f + clamped * 0.75f)
        snowStormMix = maxOf(snowStormMix, (0.65f + clamped * 0.25f).coerceAtMost(1f))
        val discoveredBelfry = if (awakened) discoverSecret("belfry", "shake") else false
        emit("shake", "intensity=${"%.2f".format(clamped)} woke=$woke belfry=$discoveredBelfry")
        return true
    }

    fun rotateGlobeBy(deltaYawDeg: Float): Boolean {
        if (!deltaYawDeg.isFinite() || abs(deltaYawDeg) < 0.01f) return false
        globeYawDeg = normalizeYawDeg(globeYawDeg + deltaYawDeg)
        if (!awakened && abs(deltaYawDeg) >= 1.5f) {
            wakeUp("rotate")
        }
        if (awakened && abs(globeYawDeg) >= BACK_SIDE_DISCOVER_YAW_DEG) {
            discoverSecret("bakery_back", "rotate_back")
        }
        return true
    }

    fun setGlobePose(offset: Vector3, yawDeg: Float) {
        if (!offset.isFinite() || !yawDeg.isFinite()) return
        globeHeld = true
        globeOffset = Vector3(
            offset.x.coerceIn(-GLOBE_MAX_OFFSET_XZ, GLOBE_MAX_OFFSET_XZ),
            offset.y.coerceIn(0f, GLOBE_MAX_LIFT_Y),
            offset.z.coerceIn(-GLOBE_MAX_OFFSET_XZ, GLOBE_MAX_OFFSET_XZ),
        )
        globeYawDeg = normalizeYawDeg(yawDeg)
        if (!awakened && (globeOffset.length() > 0.006f || abs(globeYawDeg) >= 1.5f)) {
            wakeUp("grab_globe")
        }
        if (awakened && abs(globeYawDeg) >= BACK_SIDE_DISCOVER_YAW_DEG) {
            discoverSecret("bakery_back", "rotate_back")
        }
    }

    /**
     * Releases the globe gently. It springs smoothly back to table center (ZERO Z=0.34 snap).
     */
    fun releaseGlobe() {
        if (!globeHeld) return
        globeHeld = false
        emit("globe_released", "yaw=${"%.1f".format(globeYawDeg)}")
    }

    /**
     * Moves the handheld brass lantern freely inside the ergonomic living-room workspace.
     * STRICTLY ZERO 0.42m repulsion and ZERO vertical lift hack.
     */
    fun moveLanternTo(localPos: Vector3, dtSec: Float = 0.016f): Boolean {
        if (!localPos.isFinite()) return false
        val clamped = Vector3(
            localPos.x.coerceIn(LANTERN_MIN_X, LANTERN_MAX_X),
            localPos.y.coerceIn(LANTERN_MIN_Y, LANTERN_MAX_Y),
            localPos.z.coerceIn(LANTERN_MIN_Z, LANTERN_MAX_Z),
        )
        lanternOffset = clamped
        val dt = dtSec.coerceIn(0f, 0.25f)

        val globeCenterNow = Vector3(
            GLOBE_CENTER.x + globeOffset.x,
            GLOBE_CENTER.y + globeOffset.y,
            GLOBE_CENTER.z + globeOffset.z,
        )
        if (!awakened && distance(clamped, globeCenterNow) <= LANTERN_WAKE_RADIUS) {
            wakeUp("lantern_approach")
        }

        // Warmth-sensitive secret discovery via close handheld lantern presence
        for (spec in ALL_SECRETS) {
            if (!spec.warmthSensitive || !isSecretAvailable(spec)) {
                warmthDwellSec[spec.id] = 0f
                continue
            }
            val dist = distance(clamped, secretWorldPosition(spec))
            when {
                dist < LANTERN_CLOSE_RADIUS -> {
                    warmthDwellSec[spec.id] = 0f
                    discoverSecret(spec.id, "lantern_close")
                }
                dist <= LANTERN_WARM_RADIUS -> {
                    val acc = (warmthDwellSec[spec.id] ?: 0f) + dt
                    warmthDwellSec[spec.id] = acc
                    if (acc >= LANTERN_WARM_DWELL_SEC) {
                        warmthDwellSec[spec.id] = 0f
                        discoverSecret(spec.id, "lantern_warm")
                    }
                }
                else -> warmthDwellSec[spec.id] = 0f
            }
        }

        // Optional physical spread beacons on left/right edges of the table
        if (distance(clamped, LEFT_SPREAD_BEACON) <= SPREAD_BEACON_RADIUS) {
            setSpreadDirection(SpreadDirection.LEFT_TABLE)
        } else if (distance(clamped, RIGHT_SPREAD_BEACON) <= SPREAD_BEACON_RADIUS) {
            setSpreadDirection(SpreadDirection.RIGHT_TABLE)
        }
        return true
    }

    /**
     * Allows walking behind the globe in room-scale MR to discover the back-side bakery naturally.
     */
    fun updateViewerPosition(viewerLocalPos: Vector3) {
        if (!awakened || !viewerLocalPos.isFinite()) return
        val relZ = viewerLocalPos.z - globeOffset.z
        if (relZ < BACK_SIDE_VIEWER_Z) {
            discoverSecret("bakery_back", "walk_behind")
        }
    }

    fun updateGaze(target: InteractTarget?, dtSec: Float, viewerDistance: Float = 0.65f) {
        if (target != gazedTarget) {
            gazedTarget = target
            gazeDwellSec = 0f
        }
        if (target == null || dtSec <= 0f || !dtSec.isFinite()) return
        val speed = if (viewerDistance.isFinite() && viewerDistance < CLOSE_VIEW_DISTANCE_M) {
            CLOSE_GAZE_SPEED_MULT
        } else {
            1.0f
        }
        gazeDwellSec += dtSec.coerceIn(0f, 0.25f) * speed
        val spec = SECRETS_BY_TARGET[target] ?: return
        if (gazeDwellSec >= GAZE_DWELL_SEC && isSecretAvailable(spec)) {
            val wasNew = discoverSecret(spec.id, "gaze_dwell")
            if (wasNew && spec.target == InteractTarget.SECRET_HEART && viewMode == WorldViewMode.TABLETOP) {
                setViewMode(WorldViewMode.INSIDE_GLOBE, "heart_gaze")
            }
        }
    }

    fun pinchTarget(target: InteractTarget): Boolean {
        return when (target) {
            InteractTarget.GLOBE -> {
                if (!awakened) {
                    wakeUp("tap")
                } else {
                    shakeImpulseSec = maxOf(shakeImpulseSec, 1.6f)
                    snowStormMix = maxOf(snowStormMix, 0.72f)
                    emit("globe_tap", "stage=$overflowStage")
                    true
                }
            }
            InteractTarget.LANTERN -> {
                cycleMood()
                true
            }
            InteractTarget.SECRET_HEART -> {
                val spec = SECRETS_BY_TARGET[target] ?: return false
                if (!isSecretAvailable(spec)) return false
                discoverSecret(spec.id, "pinch")
                toggleReversal()
            }
            else -> {
                val spec = SECRETS_BY_TARGET[target] ?: return false
                if (!awakened) wakeUp("secret_tap")
                if (!isSecretAvailable(spec)) return false
                discoverSecret(spec.id, "pinch")
            }
        }
    }

    fun discoverSecret(id: String, method: String = "manual"): Boolean {
        val spec = SECRETS_BY_ID[id] ?: return false
        if (!isSecretAvailable(spec)) return false
        if (!discoveredSet.add(id)) return false
        collectionSet.add(id)
        secretBloomMap[id] = maxOf(secretBloomMap[id] ?: 0f, 0.55f)
        shakeImpulseSec = maxOf(shakeImpulseSec, 0.9f)
        emit("secret_discovered", "id=$id method=$method")
        return true
    }

    fun cycleMood(): WinterMood = setMood(mood.next())

    fun setMood(newMood: WinterMood): WinterMood {
        if (mood == newMood) return mood
        mood = newMood
        emit("mood_changed", newMood.id)
        return mood
    }

    fun cycleSpread(): SpreadDirection = setSpreadDirection(spreadDirection.next())

    fun setSpreadDirection(dir: SpreadDirection): SpreadDirection {
        if (spreadDirection == dir) return dir
        spreadDirection = dir
        emit("spread_changed", dir.id)
        return spreadDirection
    }

    fun toggleReversal(): Boolean {
        if (viewMode == WorldViewMode.TABLETOP && !isReversalUnlocked) return false
        val next = if (viewMode == WorldViewMode.TABLETOP) {
            WorldViewMode.INSIDE_GLOBE
        } else {
            WorldViewMode.TABLETOP
        }
        if (next == WorldViewMode.INSIDE_GLOBE) {
            discoverSecret("reversal_heart", "reversal")
        }
        return setViewMode(next, "toggle")
    }

    private fun setViewMode(next: WorldViewMode, reason: String): Boolean {
        if (viewMode == next) return false
        viewMode = next
        if (next == WorldViewMode.INSIDE_GLOBE) {
            completedReversals += 1
        }
        shakeImpulseSec = maxOf(shakeImpulseSec, 1.5f)
        snowStormMix = maxOf(snowStormMix, 0.90f)
        emit("view_mode_changed", "mode=${next.name} reason=$reason reversals=$completedReversals")
        return true
    }

    /**
     * Resets the room to a pristine dormant snow globe for showing a friend,
     * while preserving lifetime visitCount, collectionIds, and completedReversals.
     */
    fun startFreshVisitorTour() {
        collectionSet.addAll(discoveredSet)
        awakened = false
        discoveredSet.clear()
        viewMode = WorldViewMode.TABLETOP
        globeYawDeg = 0f
        globeOffset = Vector3.ZERO
        globeHeld = false
        lanternOffset = LANTERN_HOME
        gazedTarget = null
        gazeDwellSec = 0f
        warmthDwellSec.clear()
        secretBloomMap.clear()
        overflowMix = 0f
        reversalMix = 0f
        shakeImpulseSec = 0f
        snowStormMix = 0f
        snowIntensity = 0.16f
        emit("visitor_tour_reset", "preservedCollection=${collectionSet.size} visits=$visitCount")
    }

    /**
     * Called on fresh app launch. Increments visitCount only if the previous visit was awakened,
     * unlocking visit 2+ secrets without wiping the player's customized living room.
     */
    fun beginNewVisit(period: DayPeriod) {
        dayPeriod = period
        if (awakened) {
            visitCount += 1
            emit("new_visit", "visit=$visitCount period=${period.name}")
        }
    }

    fun advanceFrame(dtSec: Float) {
        val dt = dtSec.coerceIn(0f, 0.05f)
        animTimeSec += dt
        arrival = smoothStep(animTimeSec / 1.2f)
        shakeImpulseSec = (shakeImpulseSec - dt).coerceAtLeast(0f)

        val stormTarget = if (shakeImpulseSec > 0f) 1f else 0f
        snowStormMix = lerp(snowStormMix, stormTarget, expAlpha(dt, 4.5f))

        val overflowTarget = if (!awakened) 0f else (overflowStage / 5f).coerceIn(0.2f, 1f)
        overflowMix = lerp(overflowMix, overflowTarget, expAlpha(dt, 1.85f))

        val reversalTarget = if (viewMode == WorldViewMode.INSIDE_GLOBE) 1f else 0f
        reversalMix = lerp(reversalMix, reversalTarget, expAlpha(dt, 2.2f))

        val baseSnow = if (!awakened) 0.16f else 0.34f
        val snowTarget = baseSnow + overflowMix * 0.62f + snowStormMix * 0.45f
        snowIntensity = lerp(snowIntensity, snowTarget, expAlpha(dt, 2.8f))

        if (!globeHeld && globeOffset.length() > 0.0005f) {
            val k = expAlpha(dt, 5.5f)
            globeOffset = lerp(globeOffset, Vector3.ZERO, k)
            if (globeOffset.length() < 0.001f) {
                globeOffset = Vector3.ZERO
            }
        }

        val bloomAlpha = expAlpha(dt, 4.0f)
        for (spec in ALL_SECRETS) {
            val targetBloom = when {
                discoveredSet.contains(spec.id) -> 1f
                gazedTarget == spec.target && isSecretAvailable(spec) -> 0.40f
                else -> 0f
            }
            val current = secretBloomMap[spec.id] ?: 0f
            secretBloomMap[spec.id] = lerp(current, targetBloom, bloomAlpha)
        }
    }

    /**
     * Single poetic Chinese line matching the live state of the world.
     */
    fun whisperCopy(): String = when {
        !awakened -> "一颗装不下客厅的雪球——轻触或摇一摇。"
        viewMode == WorldViewMode.INSIDE_GLOBE -> "你站在雪球里，窗外的客厅正在落雪。"
        discoveredSet.contains("aurora_comet") && dayPeriod == DayPeriod.NIGHT ->
            "第 $visitCount 次重逢，夜窗流星替你点亮了屋脊。"
        visitCount >= 2 && !discoveredSet.contains("morning_tracks") ->
            "欢迎回来——桌边好像多了一串新鲜雪印。"
        overflowStage == 1 -> "第一片雪刚逃出玻璃，试试凑近看或轻摇雪球。"
        overflowStage == 2 -> "桌沿结出了冰棱，把黄铜提灯慢慢移近木屋吧。"
        overflowStage == 3 && !discoveredSet.contains("bakery_back") ->
            "雪球背面还藏着一扇亮着暖光的窗。"
        overflowStage == 4 && !discoveredSet.contains("reversal_heart") ->
            "球心反转镜亮了，轻捏就能走进雪球里面。"
        mood == WinterMood.AURORA_NIGHT -> "极光静夜正漫过${spreadDirection.label}。"
        mood == WinterMood.CANDLE_GOLD -> "烛光童话已铺开，慢慢转看每一个角落。"
        else -> "壁炉琥珀正暖着客厅，随时可以再走进球里。"
    }

    fun snapshot(): WorldSnapshot = WorldSnapshot(
        awakened = awakened,
        discoveredIds = discoveredIds,
        mood = mood,
        spreadDirection = spreadDirection,
        viewMode = viewMode,
        visitCount = visitCount,
        globeYawDeg = globeYawDeg,
        lanternOffset = lanternOffset,
        completedReversals = completedReversals,
    )

    fun restore(snapshot: WorldSnapshot, savedCollectionIds: Set<String> = emptySet()) {
        awakened = snapshot.awakened
        mood = snapshot.mood
        spreadDirection = snapshot.spreadDirection
        viewMode = snapshot.viewMode
        visitCount = snapshot.visitCount.coerceAtLeast(1)
        globeYawDeg = normalizeYawDeg(snapshot.globeYawDeg)
        lanternOffset = if (snapshot.lanternOffset.isFinite()) {
            Vector3(
                snapshot.lanternOffset.x.coerceIn(LANTERN_MIN_X, LANTERN_MAX_X),
                snapshot.lanternOffset.y.coerceIn(LANTERN_MIN_Y, LANTERN_MAX_Y),
                snapshot.lanternOffset.z.coerceIn(LANTERN_MIN_Z, LANTERN_MAX_Z),
            )
        } else {
            LANTERN_HOME
        }
        completedReversals = snapshot.completedReversals.coerceAtLeast(0)
        discoveredSet.clear()
        for (id in snapshot.discoveredIds) {
            if (SECRETS_BY_ID.containsKey(id)) discoveredSet.add(id)
        }
        collectionSet.clear()
        for (id in savedCollectionIds) {
            if (SECRETS_BY_ID.containsKey(id)) collectionSet.add(id)
        }
        collectionSet.addAll(discoveredSet)
        if (viewMode == WorldViewMode.INSIDE_GLOBE && !isReversalUnlocked) {
            viewMode = WorldViewMode.TABLETOP
        }
        secretBloomMap.clear()
        for (id in discoveredSet) {
            secretBloomMap[id] = 1f
        }
        overflowMix = if (!awakened) 0f else (overflowStage / 5f).coerceIn(0.2f, 1f)
        reversalMix = if (viewMode == WorldViewMode.INSIDE_GLOBE) 1f else 0f
        emit("state_restored", "awakened=$awakened discovered=${discoveredSet.size} visits=$visitCount")
    }

    private fun emit(action: String, detail: String = "") {
        lastAction = action
        eventListener?.invoke(
            WorldEvent(
                sequence = ++eventSequence,
                action = action,
                detail = detail,
                awakened = awakened,
                discoveredCount = discoveredCount,
                overflowStage = overflowStage,
                mood = mood,
                spreadDirection = spreadDirection,
                viewMode = viewMode,
            ),
        )
    }

    private fun expAlpha(dt: Float, rate: Float): Float = 1f - exp(-dt * rate)

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun lerp(a: Vector3, b: Vector3, t: Float): Vector3 =
        Vector3(lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.z, b.z, t))

    private fun smoothStep(t: Float): Float {
        val x = t.coerceIn(0f, 1f)
        return x * x * (3f - 2f * x)
    }

    private fun distance(a: Vector3, b: Vector3): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        val dz = a.z - b.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }
}

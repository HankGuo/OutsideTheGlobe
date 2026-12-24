package com.hankguo.outsidetheglobe.content

import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.sqrt

internal enum class GameMode { STORY, CHALLENGE }

internal enum class GamePhase {
    DORMANT,
    SEEK,
    RETURN,
    WIND,
    CHOICE,
    ENDING,
    FAILED,
}

internal enum class Ending(val label: String) {
    SEALED("把冬天关回球里"),
    RELEASED("让冬天留在客厅"),
}

internal enum class DragTarget { LANTERN, MEMORY, MUSIC_BOX, GLOBE }

internal data class MemorySpec(
    val id: String,
    val title: String,
    val clue: String,
    val position: Vector3,
    val color: Color4,
)

internal data class GameSnapshot(
    val mode: GameMode,
    val phase: GamePhase,
    val chapterIndex: Int,
    val completedIds: Set<String>,
    val stability: Int,
    val warmth: Float,
    val seed: Int,
    val ending: Ending?,
    val completedRuns: Int,
    val bestChallengeMs: Long?,
    val remainingChallengeMs: Long,
    val mistakes: Int,
    val reviewingEnding: Boolean = false,
)

internal data class GameEvent(
    val sequence: Long,
    val action: String,
    val phase: GamePhase,
    val mode: GameMode,
    val chapter: Int,
    val completed: Int,
    val detail: String = "",
)

internal class SnowGlobeGame {
    companion object {
        const val CHALLENGE_LIMIT_MS = 90_000L
        const val REVEAL_COST = 20f
        const val REVEAL_RADIUS = 0.38f
        const val DROP_RADIUS = 0.34f
        const val ENDING_RADIUS = 0.20f
        const val ENDING_MIN_TRAVEL = 0.24f
        const val MAX_STABILITY = 4

        val GLOBE_CENTER = Vector3(0f, 0.235f, 0f)
        val LANTERN_HOME = Vector3(-0.40f, 0.12f, 0.18f)
        val MUSIC_BOX_HOME = Vector3(0.32f, 0.06f, 0.08f)
        val SEAL_TARGET = Vector3(-0.46f, 0.025f, 0.34f)
        val RELEASE_TARGET = Vector3(0.46f, 0.025f, 0.34f)
        val MEMORY_IDS = listOf("bell", "window", "hearth")
    }

    var mode = GameMode.STORY
        private set
    var phase = GamePhase.DORMANT
        private set
    var chapterIndex = 0
        private set
    var seed = 1
        private set
    var stability = MAX_STABILITY
        private set
    var warmth = 70f
        private set
    var mistakes = 0
        private set
    var ending: Ending? = null
        private set
    var reviewingEnding = false
        private set
    var completedRuns = 0
        private set
    var bestChallengeMs: Long? = null
        private set
    var remainingChallengeMs = CHALLENGE_LIMIT_MS
        private set
    var currentMemoryRevealed = false
        private set
    var currentMemoryReturned = false
        private set
    var activeDrag: DragTarget? = null
        private set
    var lanternPosition = LANTERN_HOME
        private set
    var memoryPosition = Vector3.ZERO
        private set
    var globeOffset = Vector3.ZERO
        private set
    var musicWind = 0f
        private set
    var musicBoxAngle = 0f
        private set
    var failureReason = ""
        private set
    var lastAction = "launch"
        private set

    private val completedMemoryIds = linkedSetOf<String>()
    private var eventSequence = 0L
    private var lastTickMs = 0L

    var animTimeSec = 0f
        private set
    var shakeImpulseSec = 0f
        private set
    var lanternFlareSec = 0f
        private set
    var arrival = 0f
        private set
    var roomMix = 0f
        private set
    var revealMix = 0f
        private set
    var endingTimeSec = 0f
        private set
    var snowIntensity = 0.20f
        private set

    var eventListener: ((GameEvent) -> Unit)? = null

    val completedIds: Set<String> get() = completedMemoryIds.toSet()
    val completedCount: Int get() = completedMemoryIds.size
    private var layoutSeed = -1
    private var layout = emptyList<MemorySpec>()
    val currentMemory: MemorySpec get() {
        if (layoutSeed != seed) {
            layout = memorySpecs()
            layoutSeed = seed
        }
        return layout[chapterIndex]
    }
    val socket get() = when (chapterIndex) {
        0 -> Vector3(0f, 0.340f, 0.10f)
        1 -> Vector3(-0.038f, 0.205f, 0.135f)
        else -> Vector3(0.038f, 0.149f, 0.18f)
    }
    val challenge get() = mode == GameMode.CHALLENGE
    val sweepRight get() = currentMemory.position.x < 0f
    val station get() = when (chapterIndex) {
        0 -> MUSIC_BOX_HOME
        1 -> Vector3(if (sweepRight) -0.26f else 0.26f, 0.23f, 0.14f)
        else -> Vector3(0.26f, 0.16f, 0.14f)
    }
    val isChallengeRunning: Boolean
        get() = challenge && !reviewingEnding && when (phase) {
            GamePhase.SEEK, GamePhase.RETURN, GamePhase.WIND, GamePhase.CHOICE -> true
            else -> false
        }

    init {
        memoryPosition = currentMemory.position
    }

    fun memorySpecs(): List<MemorySpec> {
        val mirror = if (seed % 2 == 0) -1f else 1f
        val raised = if (mode == GameMode.CHALLENGE) 0.075f else 0f
        val depthShift = ((seed / 2) % 3 - 1) * 0.06f
        return listOf(
            MemorySpec(
                id = "bell",
                title = "铃音",
                clue = "轻触雪球。半首八音盒，正等着第一个音符。",
                position = Vector3(0.36f * mirror, 0.28f + raised, 0.12f + depthShift),
                color = Color4(1.00f, 0.72f, 0.28f, 1f),
            ),
            MemorySpec(
                id = "window",
                title = "窗光",
                clue = "铭牌上的日期是明天。第二束光落在了房间另一侧。",
                position = Vector3(-0.36f * mirror, 0.32f + raised, 0.12f - depthShift),
                color = Color4(0.42f, 0.86f, 1.00f, 1f),
            ),
            MemorySpec(
                id = "hearth",
                title = "炉火",
                clue = "木屋窗里的人影有了轮廓。找回最后一炉火，就能看清明天。",
                position = Vector3(0.30f * mirror, 0.58f, 0.28f + depthShift),
                color = Color4(1.00f, 0.40f, 0.20f, 1f),
            ),
        )
    }

    fun tapGlobe(nowMs: Long): Boolean {
        return when (phase) {
        GamePhase.DORMANT -> start(nowMs)
        GamePhase.SEEK, GamePhase.RETURN -> {
            warmth = (warmth + 35f).coerceAtMost(100f)
            shakeImpulseSec = 1.8f
            if (mode == GameMode.CHALLENGE) {
                remainingChallengeMs = (remainingChallengeMs - 5_000L).coerceAtLeast(0L)
                if (remainingChallengeMs == 0L) {
                    fail("补光用尽了最后的时间", nowMs)
                    return true
                }
            }
            emit("shake_recharge", "warmth=${warmth.toInt()}")
            true
        }
            else -> false
        }
    }

    fun start(nowMs: Long): Boolean {
        if (phase != GamePhase.DORMANT) return false
        phase = GamePhase.SEEK
        lastTickMs = nowMs
        resetCurrentMemory()
        shakeImpulseSec = 1.8f
        emit("player_start")
        return true
    }

    fun beginDrag(target: DragTarget): Boolean {
        if (activeDrag != null) return false
        val allowed = when (target) {
            DragTarget.LANTERN -> phase == GamePhase.SEEK
            DragTarget.MEMORY -> phase == GamePhase.RETURN && currentMemoryRevealed
            DragTarget.MUSIC_BOX -> phase == GamePhase.WIND
            DragTarget.GLOBE -> phase == GamePhase.CHOICE
        }
        if (!allowed) return false
        activeDrag = target
        if (target == DragTarget.LANTERN) lanternFlareSec = 0.8f
        emit("drag_start", target.name)
        return true
    }

    fun dragLanternBy(delta: Vector3): Boolean {
        if (activeDrag != DragTarget.LANTERN || phase != GamePhase.SEEK) return false
        if (!delta.x.isFinite() || !delta.y.isFinite() || !delta.z.isFinite()) return false
        val steps = ceil(delta.length() / 0.025f).toInt().coerceAtLeast(1)
        val step = delta / steps.toFloat()
        repeat(steps) {
            if (phase != GamePhase.SEEK) return@repeat
            val movedOnRay = step.z == 0f && lanternPosition.z > LANTERN_HOME.z
            val next = bounded(lanternPosition + step)
            val candidate = if (movedOnRay) {
                Vector3(next.x, next.y, maxOf(LANTERN_HOME.z, next.z - step.length()))
            } else next
            val fromCenter = candidate - GLOBE_CENTER
            val distanceToGlobe = fromCenter.length()
            val constrained = if (distanceToGlobe < 0.42f && distanceToGlobe > 0.001f) {
                // The ray only moves in XY. Slide across the front hemisphere
                // instead of projecting X back towards the near edge on each step.
                val normal = fromCenter * (0.42f / distanceToGlobe)
                if (fromCenter.z > 0f && step.z <= 0f) {
                    val x = lerp(normal.x, fromCenter.x, 0.88f)
                    val y = lerp(normal.y, fromCenter.y, 0.88f)
                    val z = sqrt((0.42f * 0.42f - x*x - y*y).coerceAtLeast(0f))
                    GLOBE_CENTER + Vector3(x, y, z)
                } else GLOBE_CENTER + normal
            } else {
                candidate
            }
            val moved = constrained - lanternPosition
            lanternPosition = constrained
            warmth = (warmth - moved.length() * 12f).coerceAtLeast(0f)
            lanternFlareSec = 0.5f
            val beamAligned = when (chapterIndex) {
                1 -> lanternPosition.y >= if (challenge) 0.19f else 0.18f
                2 -> lanternPosition.y >= 0.34f
                else -> !challenge || lanternPosition.y >= 0.185f
            }
            if (beamAligned && distance(lanternPosition, currentMemory.position) <= REVEAL_RADIUS &&
                warmth >= REVEAL_COST
            ) {
                warmth -= REVEAL_COST
                currentMemoryRevealed = true
                phase = GamePhase.RETURN
                emit("memory_revealed", currentMemory.id)
            }
        }
        return true
    }

    fun dragMemoryBy(delta: Vector3): Boolean {
        if (activeDrag != DragTarget.MEMORY || phase != GamePhase.RETURN) return false
        memoryPosition = bounded(memoryPosition + delta)
        return true
    }

    fun windMusicBoxBy(delta: Vector3): Boolean {
        if (activeDrag != DragTarget.MUSIC_BOX || phase != GamePhase.WIND) return false
        // A quarter metre of travel. Only the barrel accepts either direction.
        val travel = when (chapterIndex) {
            0 -> abs(delta.x)
            1 -> if (sweepRight) delta.x else -delta.x
            else -> delta.y
        }
        val amount = travel.coerceAtLeast(0f) * 4f
        if (amount <= 0f) return true
        musicWind = (musicWind + amount).coerceAtMost(1f)
        musicBoxAngle += amount * 300f
        if (musicWind >= 1f) completeWinding()
        return true
    }

    fun dragGlobeBy(delta: Vector3): Boolean {
        if (activeDrag != DragTarget.GLOBE || phase != GamePhase.CHOICE) return false
        globeOffset = Vector3(
            (globeOffset.x + delta.x).coerceIn(-0.65f, 0.65f),
            0f,
            SEAL_TARGET.z,
        )
        return true
    }

    fun endDrag(target: DragTarget, nowMs: Long): Boolean {
        if (activeDrag != target) return false
        activeDrag = null
        when (target) {
            DragTarget.LANTERN -> emit(
                "lantern_released",
                "position=$lanternPosition distance=${distance(lanternPosition, currentMemory.position)} warmth=$warmth",
            )
            DragTarget.MEMORY -> finishMemoryDrop(nowMs)
            DragTarget.MUSIC_BOX -> emit("winding_paused", "progress=$musicWind")
            DragTarget.GLOBE -> finishEndingDrop(nowMs)
        }
        return true
    }

    fun cancelDrag() {
        val target = activeDrag ?: return
        activeDrag = null
        when (target) {
            DragTarget.MEMORY -> memoryPosition = currentMemory.position
            DragTarget.GLOBE -> globeOffset = Vector3.ZERO
            else -> Unit
        }
        emit("drag_cancelled", target.name)
    }

    fun assistReturn(nowMs: Long): Boolean {
        if (phase != GamePhase.RETURN || activeDrag != null) return false
        activeDrag = DragTarget.MEMORY
        memoryPosition = socket
        return endDrag(DragTarget.MEMORY, nowMs)
    }

    fun assistWind(nowMs: Long): Boolean {
        if (phase != GamePhase.WIND || activeDrag != null) return false
        activeDrag = DragTarget.MUSIC_BOX
        musicWind = (musicWind + 0.5f).coerceAtMost(1f)
        musicBoxAngle += 150f
        if (musicWind >= 1f) {
            completeWinding()
        } else {
            endDrag(DragTarget.MUSIC_BOX, nowMs)
        }
        return true
    }

    fun chooseEnding(choice: Ending, nowMs: Long): Boolean {
        if (phase != GamePhase.CHOICE || completedCount != 3) return false
        // Charge through the actual release, even if the last frame was late.
        if (isChallengeRunning) tick(nowMs)
        if (phase != GamePhase.CHOICE) return false
        val score = challenge && !reviewingEnding
        ending = choice
        phase = GamePhase.ENDING
        completedRuns += 1
        if (score) {
            val elapsed = CHALLENGE_LIMIT_MS - remainingChallengeMs
            bestChallengeMs = bestChallengeMs?.let { minOf(it, elapsed) } ?: elapsed
        }
        globeOffset = Vector3.ZERO
        endingTimeSec = 0f
        shakeImpulseSec = 1.8f
        emit("ending_selected", choice.name)
        if (score) {
            emit("challenge_record", "best=${bestChallengeMs ?: 0L}")
        }
        lastTickMs = nowMs
        return true
    }

    fun replayChoice(nowMs: Long): Boolean {
        if (phase != GamePhase.ENDING || completedCount != 3) return false
        reviewingEnding = challenge
        phase = GamePhase.CHOICE
        ending = null
        globeOffset = Vector3.ZERO
        lastTickMs = nowMs
        emit("replay_choice")
        return true
    }

    fun retry(nowMs: Long): Boolean {
        if (phase != GamePhase.FAILED) return false
        if (mode == GameMode.CHALLENGE) {
            resetRun(GameMode.CHALLENGE, seed, nowMs)
            phase = GamePhase.SEEK
            emit("retry_challenge")
            return true
        }
        phase = GamePhase.SEEK
        stability = MAX_STABILITY
        warmth = warmth.coerceAtLeast(60f)
        failureReason = ""
        chapterIndex = completedCount.coerceAtMost(2)
        currentMemoryReturned = false
        currentMemoryRevealed = false
        resetCurrentMemory()
        lastTickMs = nowMs
        emit("retry_chapter", currentMemory.id)
        return true
    }

    fun restartStory(remix: Boolean, nowMs: Long): Boolean {
        resetRun(GameMode.STORY, if (remix) seed + 1 else 1, nowMs)
        emit("restart_story", "seed=$seed")
        return true
    }

    fun startChallenge(nowMs: Long): Boolean {
        if (completedRuns == 0) return false
        resetRun(GameMode.CHALLENGE, seed + 1, nowMs)
        phase = GamePhase.SEEK
        emit("challenge_start", "seed=$seed")
        return true
    }

    fun tick(nowMs: Long) {
        val elapsed = (nowMs - lastTickMs).coerceAtLeast(0L)
        lastTickMs = nowMs
        if (!isChallengeRunning) return
        remainingChallengeMs = (remainingChallengeMs - elapsed).coerceAtLeast(0L)
        if (remainingChallengeMs == 0L) fail("时间到了，霜花封住了小屋", nowMs)
    }

    fun resumeClock(nowMs: Long) {
        lastTickMs = nowMs
    }

    fun advanceFrame(dtSec: Float) {
        val dt = dtSec.coerceIn(0f, 0.05f)
        animTimeSec += dt
        shakeImpulseSec = (shakeImpulseSec - dt).coerceAtLeast(0f)
        lanternFlareSec = (lanternFlareSec - dt).coerceAtLeast(0f)
        arrival = smoothStep(animTimeSec / 1.4f)
        val roomTarget = when {
            phase == GamePhase.FAILED -> 1f
            phase == GamePhase.ENDING && ending == Ending.SEALED -> 0f
            phase == GamePhase.ENDING -> 1f
            completedCount == 0 -> 0f
            else -> completedCount / 3f
        }
        roomMix = lerp(roomMix, roomTarget, 1f - kotlin.math.exp(-dt * 2.4f))
        endingTimeSec = if (phase == GamePhase.ENDING && ending == Ending.RELEASED) {
            // Timed reveal follows elapsed time even on slow frames.
            endingTimeSec + dtSec.coerceAtLeast(0f)
        } else {
            0f
        }
        revealMix = when {
            phase == GamePhase.FAILED -> lerp(revealMix, 1f, dt * 3f)
            phase != GamePhase.ENDING || ending != Ending.RELEASED -> 0f
            endingTimeSec < 0.55f -> smoothStep(endingTimeSec / 0.55f)
            endingTimeSec < 1.10f -> 1f
            else -> 1f - smoothStep((endingTimeSec - 1.10f) / 0.70f)
        }
        val targetSnow = when (phase) {
            GamePhase.DORMANT -> 0.18f
            GamePhase.FAILED -> 1.05f
            GamePhase.ENDING -> if (ending == Ending.RELEASED) 0.95f else 0.35f
            else -> 0.35f + completedCount * 0.12f
        } + if (shakeImpulseSec > 0f) 0.35f else 0f
        snowIntensity = lerp(snowIntensity, targetSnow, 1f - kotlin.math.exp(-dt * 2.1f))
    }

    fun snapshot(nowMs: Long): GameSnapshot {
        val liveRemaining = if (isChallengeRunning) {
            (remainingChallengeMs - (nowMs - lastTickMs).coerceAtLeast(0L)).coerceAtLeast(0L)
        } else {
            remainingChallengeMs
        }
        return GameSnapshot(
            mode = mode,
            phase = phase,
            chapterIndex = chapterIndex,
            completedIds = completedIds,
            stability = stability,
            warmth = warmth,
            seed = seed,
            ending = ending,
            completedRuns = completedRuns,
            bestChallengeMs = bestChallengeMs,
            remainingChallengeMs = liveRemaining,
            mistakes = mistakes,
            reviewingEnding = reviewingEnding,
        )
    }

    fun restore(snapshot: GameSnapshot, nowMs: Long) {
        mode = snapshot.mode
        seed = snapshot.seed
        stability = snapshot.stability.coerceIn(0, MAX_STABILITY)
        warmth = snapshot.warmth.coerceIn(0f, 100f)
        mistakes = snapshot.mistakes.coerceAtLeast(0)
        completedRuns = snapshot.completedRuns.coerceAtLeast(0)
        bestChallengeMs = snapshot.bestChallengeMs
        remainingChallengeMs = snapshot.remainingChallengeMs.coerceIn(0L, CHALLENGE_LIMIT_MS)
        completedMemoryIds.clear()
        MEMORY_IDS.forEach { id ->
            if (snapshot.completedIds.contains(id)) completedMemoryIds += id
        }
        chapterIndex = snapshot.chapterIndex.coerceIn(0, 2)
        ending = snapshot.ending
        phase = when {
            snapshot.phase == GamePhase.FAILED -> GamePhase.FAILED
            completedCount == 3 && snapshot.phase == GamePhase.ENDING && ending != null -> GamePhase.ENDING
            completedCount == 3 && snapshot.phase == GamePhase.ENDING -> GamePhase.CHOICE
            completedCount == 3 -> GamePhase.CHOICE
            snapshot.phase == GamePhase.DORMANT -> GamePhase.DORMANT
            snapshot.phase == GamePhase.WIND -> GamePhase.WIND
            snapshot.phase == GamePhase.RETURN -> GamePhase.RETURN
            else -> GamePhase.SEEK
        }
        reviewingEnding = snapshot.reviewingEnding && challenge && completedCount == 3 &&
            (phase == GamePhase.ENDING || phase == GamePhase.CHOICE) && bestChallengeMs != null
        if (phase != GamePhase.DORMANT) chapterIndex = completedCount.coerceAtMost(2)
        currentMemoryReturned = phase == GamePhase.WIND
        currentMemoryRevealed = phase == GamePhase.RETURN || phase == GamePhase.WIND
        failureReason = if (phase == GamePhase.FAILED) "上次游戏在中断处等待重试" else ""
        resetCurrentMemory()
        if (phase == GamePhase.WIND) memoryPosition = socket
        lastTickMs = nowMs
        emit("state_restored", "phase=$phase")
    }

    private fun finishMemoryDrop(nowMs: Long) {
        if (phase != GamePhase.RETURN) return
        val dropDistance = distance(memoryPosition, socket)
        if (dropDistance <= DROP_RADIUS && distance(currentMemory.position, memoryPosition) >= 0.09f) {
            memoryPosition = socket
            currentMemoryReturned = true
            phase = GamePhase.WIND
            warmth = (warmth + 15f).coerceAtMost(100f)
            emit("memory_returned", currentMemory.id)
        } else {
            mistakes += 1
            stability = (stability - 1).coerceAtLeast(0)
            memoryPosition = currentMemory.position
            shakeImpulseSec = 0.8f
            if (stability == 0) {
                fail("连续错位让雪球失去了平衡", nowMs)
            } else {
                emit("wrong_drop", "stability=$stability position=$memoryPosition distance=$dropDistance")
            }
        }
        lastTickMs = nowMs
    }

    private fun completeWinding() {
        if (phase != GamePhase.WIND || !currentMemoryReturned) return
        activeDrag = null
        completedMemoryIds += currentMemory.id
        currentMemoryReturned = false
        currentMemoryRevealed = false
        musicWind = 0f
        warmth = (warmth + 10f).coerceAtMost(100f)
        stability = (stability + 1).coerceAtMost(MAX_STABILITY)
        shakeImpulseSec = 1.2f
        if (completedCount == 3) {
            phase = GamePhase.CHOICE
            globeOffset = Vector3.ZERO
            emit("all_memories_restored")
        } else {
            chapterIndex = completedCount
            phase = GamePhase.SEEK
            resetCurrentMemory()
            emit("chapter_unlocked", currentMemory.id)
        }
    }

    private fun finishEndingDrop(nowMs: Long) {
        if (abs(globeOffset.x) < ENDING_MIN_TRAVEL) {
            globeOffset = Vector3.ZERO
            emit("ending_drop_cancelled")
            return
        }
        val sealDistance = horizontalDistance(globeOffset, SEAL_TARGET)
        val releaseDistance = horizontalDistance(globeOffset, RELEASE_TARGET)
        when {
            sealDistance <= ENDING_RADIUS && sealDistance <= releaseDistance ->
                chooseEnding(Ending.SEALED, nowMs)
            releaseDistance <= ENDING_RADIUS -> chooseEnding(Ending.RELEASED, nowMs)
            else -> {
                globeOffset = Vector3.ZERO
                emit("ending_drop_cancelled")
            }
        }
    }

    private fun fail(reason: String, nowMs: Long) {
        if (phase == GamePhase.FAILED || phase == GamePhase.ENDING) return
        activeDrag = null
        phase = GamePhase.FAILED
        failureReason = reason
        shakeImpulseSec = 0.8f
        lastTickMs = nowMs
        emit("game_failed", reason)
    }

    private fun resetRun(newMode: GameMode, newSeed: Int, nowMs: Long) {
        reviewingEnding = false
        mode = newMode
        seed = newSeed
        phase = GamePhase.DORMANT
        chapterIndex = 0
        stability = MAX_STABILITY
        warmth = 70f
        mistakes = 0
        ending = null
        remainingChallengeMs = CHALLENGE_LIMIT_MS
        failureReason = ""
        activeDrag = null
        musicWind = 0f
        globeOffset = Vector3.ZERO
        completedMemoryIds.clear()
        currentMemoryReturned = false
        currentMemoryRevealed = false
        resetCurrentMemory()
        lastTickMs = nowMs
    }

    private fun resetCurrentMemory() {
        activeDrag = null
        memoryPosition = if (phase == GamePhase.WIND) socket else currentMemory.position
        lanternPosition = LANTERN_HOME
        globeOffset = Vector3.ZERO
        musicWind = 0f
    }

    private fun emit(action: String, detail: String = "") {
        lastAction = action
        val event = GameEvent(
            sequence = ++eventSequence,
            action = action,
            phase = phase,
            mode = mode,
            chapter = chapterIndex + 1,
            completed = completedCount,
            detail = detail,
        )
        eventListener?.invoke(event)
    }

    private fun bounded(value: Vector3) = Vector3(
        value.x.coerceIn(-1.05f, 1.05f),
        value.y.coerceIn(0.02f, 0.85f),
        value.z.coerceIn(-0.90f, 0.55f),
    )

    private fun distance(a: Vector3, b: Vector3): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        val dz = a.z - b.z
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    private fun horizontalDistance(a: Vector3, b: Vector3): Float {
        val dx = a.x - b.x
        val dz = a.z - b.z
        return sqrt(dx * dx + dz * dz)
    }
}

internal data class GameCopy(
    val badge: String,
    val title: String,
    val subtitle: String,
    val primaryAction: String?,
)

internal fun copyFor(game: SnowGlobeGame): GameCopy {
    val step = game.chapterIndex + 1
    val direction = when {
        game.currentMemory.position.y > 0.40f -> "雪球上方"
        game.currentMemory.position.x > 0f -> "雪球右侧"
        else -> "雪球左侧"
    }
    return when (game.phase) {
        GamePhase.DORMANT -> GameCopy(
            badge = "一颗装不下客厅的雪球",
            title = "轻触雪球，开始",
            subtitle = "小屋正在降温。先找回屋顶的铃。",
            primaryAction = "轻触雪球开始",
        )
        GamePhase.SEEK -> GameCopy(
            badge = "寻找 $step/3 · ${game.currentMemory.title}",
            title = when (step) {
                1 -> "提灯寻铃"
                2 -> "举灯照亮冰窗"
                else -> "举灯接住火种"
            },
            subtitle = if (game.warmth < SnowGlobeGame.REVEAL_COST) {
                "火光不足。先轻触中央雪球补光，再继续寻找。"
            } else {
                if (game.challenge) "举灯扫过${direction}，靠近时物件才会显现。" else "把提灯拖到${direction}，靠近${game.currentMemory.title}。"
            },
            primaryAction = if (game.mode == GameMode.CHALLENGE) "雪球补光 · 扣 5 秒" else "雪球补光",
        )
        GamePhase.RETURN -> GameCopy(
            badge = "归位 $step/3 · ${game.currentMemory.title}",
            title = listOf("把铃挂上屋顶", "将冰窗装回木屋", "把火种送到炉口")[step - 1],
            subtitle = "捏住物件，沿着微光拖回小屋再松手。",
            primaryAction = "辅助归位",
        )
        GamePhase.WIND -> GameCopy(
            badge = "唤醒 $step/3 · ${game.currentMemory.title}",
            title = when (step) {
                1 -> "转动右侧八音盒"
                2 -> if (game.sweepRight) "向右推开冰窗 →" else "← 向左推开冰窗"
                else -> "向上拨旺炉火 ↑"
            },
            subtitle = when (step) {
                1 -> "左右拖动摇柄，听第一声铃响。"
                2 -> "顺着窗缝横扫，让灯光透进来。"
                else -> "从炉口向上划，让火苗升起来。"
            },
            primaryAction = listOf("辅助上弦","辅助开窗","辅助生火")[step - 1],
        )
        GamePhase.CHOICE -> GameCopy(
            badge = "小屋暖了 · 最后一个选择",
            title = "把冬天留在哪里？",
            subtitle = "雪球向左：封存冬天。  雪球向右：让客厅成为雪村。",
            primaryAction = null,
        )
        GamePhase.ENDING -> GameCopy(
            badge = if (game.ending == Ending.SEALED) "结局 · 封存" else "结局 · 释放",
            title = if (game.ending == Ending.SEALED) "明天，雪球还会在桌上" else "今晚，客厅就是你的雪村",
            subtitle = if (game.mode == GameMode.CHALLENGE) {
                "金铃徽记 · 本次 ${(SnowGlobeGame.CHALLENGE_LIMIT_MS - game.remainingChallengeMs) / 1000}s · " +
                    "最佳 ${game.bestChallengeMs?.let { it / 1000 } ?: 0}s。可以再快一点，也可以改写结局。"
            } else {
                "小屋重获温暖。已解锁房间重组。"
            },
            primaryAction = "房间重组 · 90 秒",
        )
        GamePhase.FAILED -> GameCopy(
            badge = "雪球失去平衡",
            title = "这一段可以马上重来",
            subtitle = game.failureReason,
            primaryAction = if (game.mode == GameMode.CHALLENGE) "重试挑战" else "重试本章",
        )
    }
}

internal fun smoothStep(t: Float): Float {
    val x = t.coerceIn(0f, 1f)
    return x * x * (3f - 2f * x)
}

internal fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

internal fun lerp(a: Vector3, b: Vector3, t: Float): Vector3 =
    Vector3(lerp(a.x, b.x, t), lerp(a.y, b.y, t), lerp(a.z, b.z, t))

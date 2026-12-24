package com.hankguo.outsidetheglobe.content

import com.pico.spatial.core.math.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnowGlobeGameTest {
    @Test
    fun noFrameOrElapsedTimeStartsTheGameWithoutPlayerInput() {
        val game = SnowGlobeGame()
        repeat(2_000) { game.advanceFrame(1f / 60f) }
        game.tick(30_000L)
        assertEquals(GamePhase.DORMANT, game.phase)
        assertEquals(0, game.completedCount)
        assertTrue(game.tapGlobe(30_000L))
        assertEquals(GamePhase.SEEK, game.phase)
    }

    @Test
    fun threeSpatialLoopsLeadToChoiceAndBothEndings() {
        val game = SnowGlobeGame()
        game.tapGlobe(0L)

        revealCurrent(game)
        assertEquals("bell", game.currentMemory.id)
        wrongDrop(game)
        assertEquals(GamePhase.RETURN, game.phase)
        assertEquals(SnowGlobeGame.MAX_STABILITY - 1, game.stability)
        returnCurrent(game)
        windCurrent(game)
        assertEquals(1, game.completedCount)
        assertEquals(GamePhase.SEEK, game.phase)

        completeCurrent(game)
        assertEquals(2, game.completedCount)
        completeCurrent(game)
        assertEquals(3, game.completedCount)
        assertEquals(GamePhase.CHOICE, game.phase)

        dragGlobeTo(game, SnowGlobeGame.SEAL_TARGET)
        assertEquals(GamePhase.ENDING, game.phase)
        assertEquals(Ending.SEALED, game.ending)
        assertEquals(1, game.completedRuns)

        assertTrue(game.replayChoice(10_000L))
        dragGlobeTo(game, SnowGlobeGame.RELEASE_TARGET)
        assertEquals(Ending.RELEASED, game.ending)
        assertEquals(2, game.completedRuns)
    }

    @Test
    fun storyRetryKeepsCompletedChaptersAndRestoresStability() {
        val game = SnowGlobeGame()
        game.tapGlobe(0L)
        completeCurrent(game)
        assertEquals(1, game.completedCount)

        revealCurrent(game)
        repeat(SnowGlobeGame.MAX_STABILITY) { wrongDrop(game) }
        assertEquals(GamePhase.FAILED, game.phase)
        assertNull(game.activeDrag)

        assertTrue(game.retry(1_000L))
        assertEquals(GamePhase.SEEK, game.phase)
        assertEquals(1, game.completedCount)
        assertEquals(1, game.chapterIndex)
        assertEquals(SnowGlobeGame.MAX_STABILITY, game.stability)
        assertFalse(game.currentMemoryRevealed)
    }

    @Test
    fun challengeUnlocksOnlyAfterAnEndingAndUsesMonotonicElapsedTime() {
        val game = SnowGlobeGame()
        assertFalse(game.startChallenge(0L))
        completeStory(game)
        game.chooseEnding(Ending.SEALED, 1_000L)
        assertTrue(game.startChallenge(2_000L))

        game.tick(3_000L)
        game.advanceFrame(0.05f)
        game.tick(4_000L)
        assertEquals(88_000L, game.remainingChallengeMs)

        game.resumeClock(50_000L)
        game.tick(51_000L)
        assertEquals(87_000L, game.remainingChallengeMs)
        game.tick(137_000L)
        assertEquals(GamePhase.SEEK, game.phase)
        game.tick(138_000L)
        assertEquals(GamePhase.FAILED, game.phase)
        assertTrue(game.retry(94_000L))
        assertEquals(SnowGlobeGame.CHALLENGE_LIMIT_MS, game.remainingChallengeMs)
        assertEquals(GamePhase.SEEK, game.phase)
    }

    @Test
    fun challengeRechargeTradesFiveSecondsAndNeverRunsInStory() {
        val story = SnowGlobeGame()
        story.tapGlobe(0L)
        story.tick(1_000L)
        assertTrue(story.tapGlobe(1_000L))
        assertEquals(SnowGlobeGame.CHALLENGE_LIMIT_MS, story.remainingChallengeMs)

        val challenge = SnowGlobeGame()
        completeStory(challenge)
        challenge.chooseEnding(Ending.RELEASED, 0L)
        challenge.startChallenge(1_000L)
        challenge.tick(2_000L)
        assertTrue(challenge.tapGlobe(2_000L))
        assertEquals(84_000L, challenge.remainingChallengeMs)
    }

    @Test
    fun snapshotsRestoreMidChapterChoiceAndEnding() {
        val game = SnowGlobeGame()
        game.tapGlobe(100L)
        completeCurrent(game)
        revealCurrent(game)
        val restored = SnowGlobeGame()
        restored.restore(game.snapshot(500L), 1_000L)
        assertEquals(GamePhase.RETURN, restored.phase)
        assertEquals(1, restored.completedCount)
        assertTrue(restored.currentMemoryRevealed)
        assertEquals(game.seed, restored.seed)

        returnCurrent(restored)
        windCurrent(restored)
        completeCurrent(restored)
        dragGlobeTo(restored, SnowGlobeGame.RELEASE_TARGET)
        val endingRestore = SnowGlobeGame()
        endingRestore.restore(restored.snapshot(2_000L), 3_000L)
        assertEquals(GamePhase.ENDING, endingRestore.phase)
        assertEquals(Ending.RELEASED, endingRestore.ending)
        assertEquals(3, endingRestore.completedCount)
        assertTrue(endingRestore.replayChoice(4_000L))
        assertEquals(GamePhase.CHOICE, endingRestore.phase)
    }

    @Test
    fun roomSeedsAreDeterministicAndRemixChangesLayout() {
        val first = SnowGlobeGame()
        val same = SnowGlobeGame()
        assertEquals(first.memorySpecs(), same.memorySpecs())
        completeStory(first)
        first.chooseEnding(Ending.SEALED, 0L)
        first.startChallenge(1_000L)
        assertNotEquals(first.memorySpecs()[0].position, same.memorySpecs()[0].position)
        val restored = SnowGlobeGame()
        restored.restore(first.snapshot(1_500L), 2_000L)
        assertEquals(first.memorySpecs(), restored.memorySpecs())
    }

    @Test
    fun storyRestartRestoresOriginalRoomLayout() {
        val game = SnowGlobeGame()
        completeStory(game)
        game.chooseEnding(Ending.SEALED, 0L)
        game.startChallenge(1_000L)
        assertEquals(2, game.seed)

        assertTrue(game.restartStory(remix = false, 2_000L))
        assertEquals(1, game.seed)
        assertEquals(SnowGlobeGame().memorySpecs(), game.memorySpecs())
        assertTrue(game.restartStory(remix = true, 3_000L))
        assertEquals(2, game.seed)
    }

    @Test
    fun wrongPhaseInputCannotSkipTheSpatialLoop() {
        val game = SnowGlobeGame()
        assertFalse(game.beginDrag(DragTarget.MEMORY))
        assertFalse(game.beginDrag(DragTarget.MUSIC_BOX))
        assertFalse(game.assistWind(0L))
        assertFalse(game.chooseEnding(Ending.SEALED, 0L))
        assertFalse(game.startChallenge(0L))
        assertEquals(GamePhase.DORMANT, game.phase)
        game.tapGlobe(0L)
        assertFalse(game.beginDrag(DragTarget.MUSIC_BOX))
        assertFalse(game.chooseEnding(Ending.RELEASED, 0L))
    }

    @Test
    fun lanternMovementConsumesWarmthAndShakePreventsSoftlock() {
        val game = SnowGlobeGame()
        game.tapGlobe(0L)
        assertTrue(game.beginDrag(DragTarget.LANTERN))
        repeat(24) { index ->
            game.dragLanternBy(Vector3(if (index % 2 == 0) 0.20f else -0.20f, 0f, 0f))
        }
        assertTrue(game.warmth < SnowGlobeGame.REVEAL_COST)
        game.dragLanternBy(delta(game.lanternPosition, game.currentMemory.position))
        assertEquals(GamePhase.SEEK, game.phase)
        assertTrue(game.tapGlobe(1_000L))
        game.dragLanternBy(Vector3.ZERO)
        assertEquals(GamePhase.RETURN, game.phase)
    }

    @Test
    fun cancellingDragRestoresTheCurrentMemoryWithoutPenalty() {
        val game = SnowGlobeGame()
        game.tapGlobe(0L)
        revealCurrent(game)
        assertTrue(game.beginDrag(DragTarget.MEMORY))
        game.dragMemoryBy(delta(game.memoryPosition, SnowGlobeGame.GLOBE_CENTER))
        game.cancelDrag()
        assertNull(game.activeDrag)
        assertEquals(game.currentMemory.position, game.memoryPosition)
        assertEquals(SnowGlobeGame.MAX_STABILITY, game.stability)
        assertEquals(GamePhase.RETURN, game.phase)
    }

    @Test
    fun endingRequiresAnIntentionalHorizontalChoice() {
        listOf(
            Vector3.ZERO,
            Vector3(0f, 0.60f, 0f),
            Vector3(0f, 0f, 0.60f),
            Vector3(0.15f, 0f, 0f),
        ).forEach { movement ->
            val game = SnowGlobeGame()
            completeStory(game)
            assertTrue(game.beginDrag(DragTarget.GLOBE))
            game.dragGlobeBy(movement)
            assertTrue(game.endDrag(DragTarget.GLOBE, 1_000L))
            assertEquals(GamePhase.CHOICE, game.phase)
            assertNull(game.ending)
            assertEquals(0, game.completedRuns)
            assertEquals("ending_drop_cancelled", game.lastAction)
        }
    }

    @Test
    fun windingUsesOnlyHorizontalTravel() {
        val game = SnowGlobeGame()
        game.tapGlobe(0L)
        revealCurrent(game)
        returnCurrent(game)
        assertEquals(GamePhase.WIND, game.phase)
        assertNull(game.activeDrag)
        assertTrue(game.beginDrag(DragTarget.MUSIC_BOX))
        game.windMusicBoxBy(Vector3(0f, 0.50f, 0f))
        game.windMusicBoxBy(Vector3(0f, 0f, 0.50f))
        assertEquals(0f, game.musicWind)
        game.windMusicBoxBy(Vector3(0.10f, 0f, 0f))
        assertEquals(0.40f, game.musicWind)
        assertTrue(game.endDrag(DragTarget.MUSIC_BOX, 1_000L))
        assertTrue(game.beginDrag(DragTarget.MUSIC_BOX))
        game.windMusicBoxBy(Vector3(-0.20f, 0f, 0f))
        assertEquals(1, game.completedCount)
    }

    @Test
    fun lanternAtTheBoundaryDoesNotConsumeWarmthWithoutMoving() {
        val game = SnowGlobeGame()
        game.tapGlobe(0L)
        assertTrue(game.beginDrag(DragTarget.LANTERN))
        game.dragLanternBy(Vector3(-2f, 0f, 0f))
        val remaining = game.warmth
        game.dragLanternBy(Vector3(-2f, 0f, 0f))
        assertEquals(remaining, game.warmth)
    }

    @Test
    fun memoryDropRejectsRemoteReleaseButAcceptsTheGlobe() {
        val game = SnowGlobeGame()
        game.tapGlobe(0L)
        revealCurrent(game)
        assertTrue(game.beginDrag(DragTarget.MEMORY))
        game.dragMemoryBy(Vector3(0.50f, 0f, 0f))
        assertTrue(game.endDrag(DragTarget.MEMORY, 0L))
        assertEquals(GamePhase.RETURN, game.phase)
        assertEquals(SnowGlobeGame.MAX_STABILITY - 1, game.stability)
        returnCurrent(game)
        assertEquals(GamePhase.WIND, game.phase)
    }

    @Test
    fun endingsSeparateSnowGlobeFromTheExpandedRoom() {
        val sealed = SnowGlobeGame()
        completeStory(sealed)
        sealed.chooseEnding(Ending.SEALED, 0L)
        repeat(240) { sealed.advanceFrame(1f / 60f) }
        assertEquals(0f, sealed.roomMix, 0.01f)
        assertEquals(0f, sealed.revealMix, 0.01f)

        val released = SnowGlobeGame()
        completeStory(released)
        released.chooseEnding(Ending.RELEASED, 0L)
        repeat(240) { released.advanceFrame(1f / 60f) }
        assertEquals(1f, released.roomMix, 0.01f)
        assertEquals(0f, released.revealMix, 0.01f)
    }

    @Test
    fun lanternLargeDragCannotTunnelThroughTheGlobe() {
        val game = SnowGlobeGame()
        game.tapGlobe(0L)
        assertTrue(game.beginDrag(DragTarget.LANTERN))
        game.dragLanternBy(Vector3(0.40f, 0f, 0f))
        assertTrue(game.lanternPosition.x < 0f)
        assertEquals(0.42f, (game.lanternPosition - SnowGlobeGame.GLOBE_CENTER).length(), 0.0001f)
    }

    @Test
    fun windowRejectsReverseSweepAndHearthRejectsHorizontalMotion() {
        val game = SnowGlobeGame()
        game.tapGlobe(0L)
        completeCurrent(game)
        for (wrong in listOf(Vector3(-0.4f, 0f, 0f), Vector3(0.4f, 0f, 0f))) {
            revealCurrent(game)
            returnCurrent(game)
            assertTrue(game.beginDrag(DragTarget.MUSIC_BOX))
            game.windMusicBoxBy(wrong)
            assertEquals(0f, game.musicWind, 0.001f)
            assertEquals(GamePhase.WIND, game.phase)
            game.endDrag(DragTarget.MUSIC_BOX, 0L)
            windCurrent(game)
        }
        assertEquals(GamePhase.CHOICE, game.phase)
    }

    @Test
    fun challengeReplayCannotTurnAWonGameIntoATimeoutOrRescoreIt() {
        val game = SnowGlobeGame()
        completeStory(game)
        game.chooseEnding(Ending.SEALED, 0L)
        assertTrue(game.startChallenge(0L))
        repeat(3) { completeCurrent(game) }
        assertTrue(game.chooseEnding(Ending.SEALED, 89_999L))
        assertEquals(89_999L, game.bestChallengeMs)
        assertTrue(game.replayChoice(92_000L))
        val restored = SnowGlobeGame()
        restored.restore(game.snapshot(100_000L), 101_000L)
        restored.tick(200_000L)
        assertEquals(GamePhase.CHOICE, restored.phase)
        assertFalse(restored.isChallengeRunning)
        assertTrue(restored.chooseEnding(Ending.RELEASED, 201_000L))
        assertEquals(89_999L, restored.bestChallengeMs)
        assertTrue(restored.startChallenge(202_000L))
        assertTrue(restored.isChallengeRunning)
    }

    @Test
    fun finalChoiceStillHasADeadlineAndFailureSurvivesRestart() {
        val game = SnowGlobeGame()
        completeStory(game)
        game.chooseEnding(Ending.SEALED, 0L)
        game.startChallenge(0L)
        repeat(3) { completeCurrent(game) }
        assertFalse(game.chooseEnding(Ending.SEALED, 90_001L))
        val restored = SnowGlobeGame()
        restored.restore(game.snapshot(90_002L), 0L)
        assertEquals(GamePhase.FAILED, restored.phase)
        assertNull(restored.bestChallengeMs)
    }

    @Test
    fun releaseDurationDoesNotStretchAtLowFrameRates() {
        val game = SnowGlobeGame()
        completeStory(game)
        game.chooseEnding(Ending.RELEASED, 0L)
        repeat(12) { game.advanceFrame(0.2f) }
        assertEquals(2.4f, game.endingTimeSec, 0.001f)
    }

    private fun completeStory(game: SnowGlobeGame) {
        game.tapGlobe(0L)
        repeat(3) { completeCurrent(game) }
        assertEquals(GamePhase.CHOICE, game.phase)
    }

    private fun completeCurrent(game: SnowGlobeGame) {
        revealCurrent(game)
        returnCurrent(game)
        windCurrent(game)
    }

    private fun revealCurrent(game: SnowGlobeGame) {
        assertTrue(game.beginDrag(DragTarget.LANTERN))
        game.dragLanternBy(delta(game.lanternPosition, game.currentMemory.position))
        assertTrue(game.endDrag(DragTarget.LANTERN, 0L))
        assertEquals(GamePhase.RETURN, game.phase)
        assertTrue(game.currentMemoryRevealed)
    }

    private fun returnCurrent(game: SnowGlobeGame) {
        assertTrue(game.beginDrag(DragTarget.MEMORY))
        game.dragMemoryBy(delta(game.memoryPosition, SnowGlobeGame.GLOBE_CENTER))
        assertTrue(game.endDrag(DragTarget.MEMORY, 0L))
        assertEquals(GamePhase.WIND, game.phase)
    }

    private fun wrongDrop(game: SnowGlobeGame) {
        if (game.activeDrag == null) assertTrue(game.beginDrag(DragTarget.MEMORY))
        game.dragMemoryBy(delta(game.memoryPosition, Vector3(0.98f, 0.82f, 0.52f)))
        assertTrue(game.endDrag(DragTarget.MEMORY, 0L))
    }

    private fun windCurrent(game: SnowGlobeGame) {
        assertTrue(game.beginDrag(DragTarget.MUSIC_BOX))
        val stroke = when (game.chapterIndex) {
            2 -> Vector3(0f, 0.26f, 0f)
            1 -> Vector3(if (game.sweepRight) 0.26f else -0.26f, 0f, 0f)
            else -> Vector3(0.26f, 0f, 0f)
        }
        game.windMusicBoxBy(stroke)
        assertNull(game.activeDrag)
    }

    private fun dragGlobeTo(game: SnowGlobeGame, target: Vector3) {
        assertTrue(game.beginDrag(DragTarget.GLOBE))
        game.dragGlobeBy(delta(game.globeOffset, target))
        assertTrue(game.endDrag(DragTarget.GLOBE, 10_000L))
        assertEquals(GamePhase.ENDING, game.phase)
    }

    private fun delta(from: Vector3, to: Vector3) =
        Vector3(to.x - from.x, to.y - from.y, to.z - from.z)
}

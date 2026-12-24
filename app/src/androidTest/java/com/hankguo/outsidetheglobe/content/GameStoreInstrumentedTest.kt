package com.hankguo.outsidetheglobe.content

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GameStoreInstrumentedTest {
    @Test
    fun sharedPreferencesRoundTripRestoresMidChapterState() {
        withStore { store ->
            val game = SnowGlobeGame()
            game.tapGlobe(100L)
            revealCurrent(game)
            returnCurrent(game)
            store.save(game, 500L)

            val restored = SnowGlobeGame()
            restored.restore(store.load()!!, 1_000L)
            assertEquals(GamePhase.WIND, restored.phase)
            assertEquals("bell", restored.currentMemory.id)
            assertEquals(0, restored.completedCount)
            assertTrue(restored.currentMemoryReturned)

            windCurrent(restored)
            assertEquals(GamePhase.SEEK, restored.phase)
            assertEquals(1, restored.completedCount)
        }
    }

    @Test
    fun endingUnlockAndChallengeRemainingTimeSurviveReload() {
        withStore { store ->
            val game = SnowGlobeGame()
            game.tapGlobe(0L)
            repeat(3) {
                revealCurrent(game)
                returnCurrent(game)
                windCurrent(game)
            }
            game.chooseEnding(Ending.RELEASED, 1_000L)
            store.save(game, 1_000L)

            val restored = SnowGlobeGame()
            restored.restore(store.load()!!, 2_000L)
            assertEquals(GamePhase.ENDING, restored.phase)
            assertEquals(Ending.RELEASED, restored.ending)
            assertEquals(1, restored.completedRuns)
            assertTrue(restored.startChallenge(3_000L))
            restored.tick(33_000L)
            store.save(restored, 33_000L)

            val challenge = SnowGlobeGame()
            challenge.restore(store.load()!!, 40_000L)
            assertEquals(GameMode.CHALLENGE, challenge.mode)
            assertEquals(60_000L, challenge.remainingChallengeMs)
            challenge.tick(40_000L)
            assertEquals(60_000L, challenge.remainingChallengeMs)
        }
    }

    @Test
    fun corruptSnapshotReturnsNullInsteadOfCrashing() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "game-store-corrupt-${System.nanoTime()}"
        try {
            context.getSharedPreferences(name, Context.MODE_PRIVATE).edit()
                .putInt("schema", 1)
                .putString("phase", "NOT_A_PHASE")
                .commit()
            assertNull(GameStore(context, name).load())
        } finally {
            context.deleteSharedPreferences(name)
        }
    }

    @Test
    fun spatialPermissionPromptIsMarkedOnlyOnce() {
        withStore { store ->
            assertEquals(false, store.hasRequestedSpatialPermission())
            store.markSpatialPermissionRequested()
            store.markSpatialPermissionRequested()
            assertTrue(store.hasRequestedSpatialPermission())
        }
    }

    @Test
    fun anchorSupportSourceSurvivesSaveAndReset() {
        withStore { store ->
            assertEquals(false, store.anchorHasPlane())
            store.saveAnchorUuid("fallback-anchor", hasTablePlane = false)
            assertEquals(false, store.anchorHasPlane())
            store.saveAnchorUuid("table-anchor", hasTablePlane = true)
            assertTrue(store.anchorHasPlane())
            store.clearAnchorUuid()
            assertNull(store.loadAnchorUuid())
            assertEquals(false, store.anchorHasPlane())
        }
    }

    private fun withStore(block: (GameStore) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "game-store-test-${System.nanoTime()}"
        try {
            block(GameStore(context, name))
        } finally {
            context.deleteSharedPreferences(name)
        }
    }

    @Test
    fun replayAfterChallengeCompletionIsUntimedAcrossProcessDeath() {
        withStore { store ->
            val game = SnowGlobeGame()
            game.tapGlobe(0L)
            repeat(2) { run ->
                if (run == 1) assertTrue(game.startChallenge(0L))
                repeat(3) {
                    revealCurrent(game)
                    returnCurrent(game)
                    windCurrent(game)
                }
                assertTrue(game.chooseEnding(Ending.SEALED, 89_999L))
            }
            assertTrue(game.replayChoice(90_000L))
            store.save(game, 95_000L)
            val restored = SnowGlobeGame()
            restored.restore(store.load()!!, 100_000L)
            restored.tick(190_000L)
            assertEquals(GamePhase.CHOICE, restored.phase)
            assertTrue(restored.chooseEnding(Ending.RELEASED, 190_001L))
            assertEquals(89_999L, restored.bestChallengeMs)
        }
    }

    private fun revealCurrent(game: SnowGlobeGame) {
        assertTrue(game.beginDrag(DragTarget.LANTERN))
        game.dragLanternBy(delta(game.lanternPosition, game.currentMemory.position))
        game.endDrag(DragTarget.LANTERN, 0L)
        assertEquals(GamePhase.RETURN, game.phase)
    }

    private fun returnCurrent(game: SnowGlobeGame) {
        assertTrue(game.beginDrag(DragTarget.MEMORY))
        game.dragMemoryBy(delta(game.memoryPosition, SnowGlobeGame.GLOBE_CENTER))
        game.endDrag(DragTarget.MEMORY, 0L)
        assertEquals(GamePhase.WIND, game.phase)
    }

    private fun windCurrent(game: SnowGlobeGame) {
        assertTrue(game.beginDrag(DragTarget.MUSIC_BOX))
        val stroke = when (game.chapterIndex) {
            2 -> com.pico.spatial.core.math.Vector3(0f, 0.26f, 0f)
            1 -> com.pico.spatial.core.math.Vector3(if (game.sweepRight) 0.26f else -0.26f, 0f, 0f)
            else -> com.pico.spatial.core.math.Vector3(0.26f, 0f, 0f)
        }
        game.windMusicBoxBy(stroke)
    }

    private fun delta(from: com.pico.spatial.core.math.Vector3, to: com.pico.spatial.core.math.Vector3) =
        com.pico.spatial.core.math.Vector3(to.x - from.x, to.y - from.y, to.z - from.z)
}

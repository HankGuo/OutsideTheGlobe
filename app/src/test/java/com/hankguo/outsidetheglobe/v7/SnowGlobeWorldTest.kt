package com.hankguo.outsidetheglobe.v7

import com.hankguo.outsidetheglobe.world.DayPeriod
import com.hankguo.outsidetheglobe.world.InteractTarget
import com.hankguo.outsidetheglobe.world.SnowGlobeWorld
import com.hankguo.outsidetheglobe.world.SpreadDirection
import com.hankguo.outsidetheglobe.world.WinterMood
import com.hankguo.outsidetheglobe.world.WorldViewMode
import com.pico.spatial.core.math.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class SnowGlobeWorldTest {
    @Test
    fun wakeUpImmediateAndOverflowStartsWithinTwoSeconds() {
        val world = SnowGlobeWorld(DayPeriod.DUSK)
        assertFalse(world.awakened)
        assertEquals(0, world.overflowStage)
        assertEquals(0f, world.overflowMix, 1e-4f)

        // Idle frames never start without player input
        repeat(120) { world.advanceFrame(1f / 60f) }
        assertFalse(world.awakened)

        assertTrue(world.wakeUp("tap"))
        assertTrue(world.awakened)
        assertEquals(1, world.overflowStage)
        assertEquals(2.0f, world.shakeImpulseSec, 1e-4f)

        // Advance 1.8s (< 2.0s) — escaped snow mix rises immediately
        repeat(108) { world.advanceFrame(1f / 60f) }
        assertTrue("Expected overflowMix > 0.18 within 1.8s, got ${world.overflowMix}", world.overflowMix > 0.18f)
        assertTrue(world.snowIntensity > 0.35f)
    }

    @Test
    fun shakeWakesDormantGlobeAndDiscoversBelfry() {
        val world = SnowGlobeWorld()
        assertTrue(world.applyShake(0.9f))
        assertTrue(world.awakened)
        assertTrue(world.discoveredIds.contains("belfry"))
        assertEquals(2, world.overflowStage)
        assertTrue(world.snowStormMix > 0.6f)
    }

    @Test
    fun backSideBakeryDiscoveredByRotatingOrWalkingBehind() {
        val w1 = SnowGlobeWorld()
        w1.wakeUp("tap")
        assertFalse(w1.discoveredIds.contains("bakery_back"))
        w1.rotateGlobeBy(90f)
        assertFalse(w1.isBackSideFacingViewer)
        assertFalse(w1.discoveredIds.contains("bakery_back"))

        w1.rotateGlobeBy(60f) // total 150°
        assertTrue(w1.isBackSideFacingViewer)
        assertTrue(w1.discoveredIds.contains("bakery_back"))

        // Walking behind also discovers it without rotating
        val w2 = SnowGlobeWorld()
        w2.wakeUp("tap")
        w2.updateViewerPosition(Vector3(0f, 0.3f, -0.35f))
        assertTrue(w2.discoveredIds.contains("bakery_back"))
    }

    @Test
    fun lanternMovesWithoutRepulsionAndWarmsSecrets() {
        val world = SnowGlobeWorld()
        world.wakeUp("tap")

        val attic = SnowGlobeWorld.secretById("attic_window")!!
        // Place lantern directly at 0.08m from globe center — ZERO 0.42m repulsion!
        val rightNextToGlass = Vector3(-0.045f, 0.195f, 0.08f)
        assertTrue(world.moveLanternTo(rightNextToGlass, dtSec = 0.016f))
        assertEquals(rightNextToGlass.x, world.lanternOffset.x, 1e-4f)
        assertEquals(rightNextToGlass.y, world.lanternOffset.y, 1e-4f)
        assertEquals(rightNextToGlass.z, world.lanternOffset.z, 1e-4f)
        // Close pass (< 0.16m) discovers attic immediately
        assertTrue(world.discoveredIds.contains("attic_window"))

        // Dwell warmth discovery on a fresh world (between 0.16m and 0.22m for >= 0.25s)
        val wDwell = SnowGlobeWorld()
        wDwell.wakeUp("tap")
        val porch = SnowGlobeWorld.secretById("porch_lantern")!!
        val warmPos = Vector3(porch.localPos.x + 0.19f, porch.localPos.y, porch.localPos.z)
        wDwell.moveLanternTo(warmPos, dtSec = 0.10f)
        assertFalse(wDwell.discoveredIds.contains("porch_lantern"))
        wDwell.moveLanternTo(warmPos, dtSec = 0.16f)
        assertTrue(wDwell.discoveredIds.contains("porch_lantern"))

        // Workspace clamp bounds
        world.moveLanternTo(Vector3(5f, 5f, -5f))
        assertEquals(SnowGlobeWorld.LANTERN_MAX_X, world.lanternOffset.x, 1e-4f)
        assertEquals(SnowGlobeWorld.LANTERN_MAX_Y, world.lanternOffset.y, 1e-4f)
        assertEquals(SnowGlobeWorld.LANTERN_MIN_Z, world.lanternOffset.z, 1e-4f)
        assertTrue(attic.warmthSensitive)
    }

    @Test
    fun gazeDwellDiscoversFasterWhenLeaningIn() {
        val world = SnowGlobeWorld()
        world.wakeUp("tap")

        // Normal distance: 0.6s is not yet 0.75s
        world.updateGaze(InteractTarget.SECRET_ATTIC, dtSec = 0.20f, viewerDistance = 0.70f)
        world.updateGaze(InteractTarget.SECRET_ATTIC, dtSec = 0.20f, viewerDistance = 0.70f)
        world.updateGaze(InteractTarget.SECRET_ATTIC, dtSec = 0.20f, viewerDistance = 0.70f)
        assertFalse(world.discoveredIds.contains("attic_window"))

        // Lean in close (< 0.50m): 1.35x speedup triggers discovery quickly
        world.updateGaze(InteractTarget.SECRET_ATTIC, dtSec = 0.15f, viewerDistance = 0.38f)
        assertTrue(world.discoveredIds.contains("attic_window"))
    }

    @Test
    fun progressiveFiveStagesMoodsSpreadsAndReversal() {
        val world = SnowGlobeWorld()
        assertEquals(0, world.overflowStage)
        assertFalse(world.toggleReversal()) // locked until 3 core secrets

        world.wakeUp("tap")
        assertEquals(1, world.overflowStage)
        // Table icicles gated on stage >= 2
        assertFalse(world.discoverSecret("table_icicles", "early"))

        assertTrue(world.discoverSecret("belfry", "pinch"))
        assertEquals(2, world.overflowStage)
        assertTrue(world.discoverSecret("table_icicles", "gaze"))
        assertEquals(3, world.overflowStage)

        assertTrue(world.discoverSecret("attic_window", "lantern"))
        assertEquals(4, world.overflowStage)
        assertTrue(world.isReversalUnlocked)

        // Toggle into globe and back
        assertTrue(world.toggleReversal())
        assertEquals(WorldViewMode.INSIDE_GLOBE, world.viewMode)
        assertEquals(5, world.overflowStage)
        assertEquals(1, world.completedReversals)
        assertTrue(world.discoveredIds.contains("reversal_heart"))

        assertTrue(world.toggleReversal())
        assertEquals(WorldViewMode.TABLETOP, world.viewMode)

        // 3 moods & 3 spreads cycle cleanly
        assertEquals(WinterMood.AURORA_NIGHT, world.cycleMood())
        assertEquals(WinterMood.CANDLE_GOLD, world.cycleMood())
        assertEquals(WinterMood.AMBER_HEARTH, world.cycleMood())

        assertEquals(SpreadDirection.RIGHT_TABLE, world.cycleSpread())
        assertEquals(SpreadDirection.LEFT_TABLE, world.cycleSpread())
        assertEquals(SpreadDirection.WRAP_ROOM, world.cycleSpread())
    }

    @Test
    fun globeReleaseSpringsBackUprightWithoutZSnap() {
        val world = SnowGlobeWorld()
        world.setGlobePose(Vector3(0.20f, 0.15f, -0.10f), 45f)
        assertTrue(world.awakened)
        assertTrue(world.globeHeld)
        world.releaseGlobe()
        assertFalse(world.globeHeld)
        // Immediately after release, offset does NOT jump to Z = 0.34f
        assertTrue("Globe must not snap to Z=0.34", abs(world.globeOffset.z - (-0.10f)) < 1e-3f)

        repeat(120) { world.advanceFrame(1f / 60f) }
        assertTrue(world.globeOffset.length() < 0.01f)
    }

    @Test
    fun crossVisitSecretsFriendTourResetAndSnapshotRoundTrip() {
        val world = SnowGlobeWorld(DayPeriod.fromHour(21))
        assertEquals(DayPeriod.NIGHT, world.dayPeriod)
        assertEquals(DayPeriod.MORNING, DayPeriod.fromHour(10))
        assertEquals(DayPeriod.DUSK, DayPeriod.fromHour(18))

        world.wakeUp("tap")
        // Visit 2 secrets unavailable on visit 1
        assertFalse(world.discoverSecret("aurora_comet", "early"))
        assertFalse(world.discoverSecret("morning_tracks", "early"))

        // Second visit unlocks them while keeping room customization
        world.setMood(WinterMood.AURORA_NIGHT)
        world.setSpreadDirection(SpreadDirection.LEFT_TABLE)
        world.beginNewVisit(DayPeriod.fromHour(9))
        assertEquals(2, world.visitCount)
        assertEquals(WinterMood.AURORA_NIGHT, world.mood)
        assertEquals(SpreadDirection.LEFT_TABLE, world.spreadDirection)
        assertTrue(world.discoverSecret("aurora_comet", "gaze"))
        assertTrue(world.discoverSecret("morning_tracks", "gaze"))
        assertTrue(world.bonusChimeLayerUnlocked)

        // Snapshot round-trip
        val snap = world.snapshot()
        val restored = SnowGlobeWorld()
        restored.restore(snap, world.collectionIds)
        assertEquals(snap.awakened, restored.awakened)
        assertEquals(snap.discoveredIds, restored.discoveredIds)
        assertEquals(snap.mood, restored.mood)
        assertEquals(snap.spreadDirection, restored.spreadDirection)
        assertEquals(snap.visitCount, restored.visitCount)
        assertEquals(snap.lanternOffset, restored.lanternOffset)

        // Friend tour reset keeps lifetime collection & visitCount
        restored.startFreshVisitorTour()
        assertFalse(restored.awakened)
        assertEquals(0, restored.discoveredCount)
        assertEquals(2, restored.visitCount)
        assertTrue(restored.collectionIds.contains("aurora_comet"))
        assertTrue(restored.collectionIds.contains("morning_tracks"))
        assertEquals(WorldViewMode.TABLETOP, restored.viewMode)
    }
}

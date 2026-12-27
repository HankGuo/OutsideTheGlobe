package com.hankguo.outsidetheglobe.content

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.hankguo.outsidetheglobe.world.DayPeriod
import com.hankguo.outsidetheglobe.world.SnowGlobeWorld
import com.hankguo.outsidetheglobe.world.SpreadDirection
import com.hankguo.outsidetheglobe.world.WinterMood
import com.hankguo.outsidetheglobe.world.WorldStore
import com.hankguo.outsidetheglobe.world.WorldViewMode
import com.pico.spatial.core.math.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class GameStoreInstrumentedTest {
    @Test
    fun fullWorldSnapshotRoundTripRestoresState() {
        withStore { store ->
            val world = SnowGlobeWorld(DayPeriod.NIGHT)
            world.wakeUp("tap")
            world.applyShake(1.0f) // discovers belfry
            world.moveLanternTo(Vector3(-0.045f, 0.195f, 0.08f)) // discovers attic_window
            world.rotateGlobeBy(152f) // discovers bakery_back
            world.setMood(WinterMood.AURORA_NIGHT)
            world.setSpreadDirection(SpreadDirection.LEFT_TABLE)
            assertTrue(world.isReversalUnlocked)
            assertTrue(world.toggleReversal()) // enters INSIDE_GLOBE + discovers reversal_heart
            store.save(world)

            val snap = store.load()!!
            val collection = store.loadCollectionIds()
            val restored = SnowGlobeWorld(DayPeriod.DUSK)
            restored.restore(snap, collection)

            assertTrue(restored.awakened)
            assertEquals(WinterMood.AURORA_NIGHT, restored.mood)
            assertEquals(SpreadDirection.LEFT_TABLE, restored.spreadDirection)
            assertEquals(WorldViewMode.INSIDE_GLOBE, restored.viewMode)
            assertEquals(1, restored.completedReversals)
            assertEquals(152f, restored.globeYawDeg, 1e-2f)
            assertEquals(-0.045f, restored.lanternOffset.x, 1e-4f)
            assertEquals(0.195f, restored.lanternOffset.y, 1e-4f)
            assertEquals(0.08f, restored.lanternOffset.z, 1e-4f)
            assertTrue(restored.discoveredIds.contains("belfry"))
            assertTrue(restored.discoveredIds.contains("attic_window"))
            assertTrue(restored.discoveredIds.contains("bakery_back"))
            assertTrue(restored.discoveredIds.contains("reversal_heart"))
            assertTrue(restored.collectionIds.containsAll(restored.discoveredIds))
        }
    }

    @Test
    fun lifetimeCollectionAndVisitsSurviveFreshVisitorTour() {
        withStore { store ->
            val world = SnowGlobeWorld(DayPeriod.DUSK)
            world.wakeUp("tap")
            world.applyShake(0.9f) // belfry
            world.moveLanternTo(Vector3(-0.045f, 0.195f, 0.08f)) // attic_window
            world.beginNewVisit(DayPeriod.NIGHT)
            assertEquals(2, world.visitCount)
            assertTrue(world.discoverSecret("aurora_comet", "tap"))
            store.save(world)

            world.startFreshVisitorTour()
            assertFalse(world.awakened)
            assertTrue(world.discoveredIds.isEmpty())
            assertEquals(WorldViewMode.TABLETOP, world.viewMode)
            assertEquals(2, world.visitCount)
            assertTrue(world.collectionIds.contains("belfry"))
            assertTrue(world.collectionIds.contains("attic_window"))
            assertTrue(world.collectionIds.contains("aurora_comet"))
            store.save(world)

            val restored = SnowGlobeWorld()
            restored.restore(store.load()!!, store.loadCollectionIds())
            assertFalse(restored.awakened)
            assertTrue(restored.discoveredIds.isEmpty())
            assertEquals(2, restored.visitCount)
            assertTrue(restored.collectionIds.contains("aurora_comet"))
            assertTrue(restored.collectionIds.contains("belfry"))
        }
    }

    @Test
    fun visitCounterIncrementsOnlyAfterAwakenedSession() {
        withStore { store ->
            val world = SnowGlobeWorld(DayPeriod.MORNING)
            world.beginNewVisit(DayPeriod.NIGHT)
            assertEquals(1, world.visitCount)

            world.wakeUp("tap")
            store.save(world)

            val visitTwo = SnowGlobeWorld()
            visitTwo.restore(store.load()!!, store.loadCollectionIds())
            visitTwo.beginNewVisit(DayPeriod.NIGHT)
            assertEquals(2, visitTwo.visitCount)
            store.save(visitTwo)

            val visitThree = SnowGlobeWorld()
            visitThree.restore(store.load()!!, store.loadCollectionIds())
            visitThree.beginNewVisit(DayPeriod.MORNING)
            assertEquals(3, visitThree.visitCount)
            assertTrue(visitThree.bonusChimeLayerUnlocked)
        }
    }

    @Test
    fun corruptPreferencesGracefullyReturnNullOrDefaults() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "world-store-corrupt-${System.nanoTime()}"
        try {
            val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)
            prefs.edit()
                .putInt("schema", WorldStore.SCHEMA)
                .putString("view_mode", "NOT_A_VIEW_MODE")
                .commit()
            assertNull(WorldStore(context, name).load())

            // Schema mismatch also returns null cleanly
            prefs.edit()
                .putInt("schema", 1)
                .putString("view_mode", WorldViewMode.TABLETOP.name)
                .commit()
            assertNull(WorldStore(context, name).load())

            // Unknown mood/spread/NaN coordinates fall back safely
            prefs.edit()
                .putInt("schema", WorldStore.SCHEMA)
                .putBoolean("awakened", true)
                .putString("mood", "invalid_mood")
                .putString("spread_direction", "invalid_spread")
                .putString("view_mode", WorldViewMode.TABLETOP.name)
                .putFloat("globe_yaw_deg", Float.NaN)
                .putFloat("lantern_x", Float.POSITIVE_INFINITY)
                .commit()
            val recovered = WorldStore(context, name).load()!!
            assertEquals(WinterMood.AMBER_HEARTH, recovered.mood)
            assertEquals(SpreadDirection.WRAP_ROOM, recovered.spreadDirection)
            assertEquals(0f, recovered.globeYawDeg, 1e-4f)
            assertEquals(SnowGlobeWorld.LANTERN_HOME.x, recovered.lanternOffset.x, 1e-4f)
        } finally {
            context.deleteSharedPreferences(name)
        }
    }

    @Test
    fun anchorUuidAndPlaneFlagPersistAndClear() {
        withStore { store ->
            assertNull(store.loadAnchorUuid())
            assertFalse(store.anchorHasPlane())
            store.saveAnchorUuid("anchor-fallback", hasTablePlane = false)
            assertEquals("anchor-fallback", store.loadAnchorUuid())
            assertFalse(store.anchorHasPlane())
            store.saveAnchorUuid("anchor-plane", hasTablePlane = true)
            assertEquals("anchor-plane", store.loadAnchorUuid())
            assertTrue(store.anchorHasPlane())
            store.clearAnchorUuid()
            assertNull(store.loadAnchorUuid())
            assertFalse(store.anchorHasPlane())
        }
    }

    @Test
    fun spatialAndEyePermissionFlagsPersist() {
        withStore { store ->
            assertFalse(store.hasRequestedSpatialPermission())
            assertFalse(store.hasRequestedEyePermission())
            store.markSpatialPermissionRequested()
            assertTrue(store.hasRequestedSpatialPermission())
            assertFalse(store.hasRequestedEyePermission())
            store.markEyePermissionRequested()
            assertTrue(store.hasRequestedEyePermission())
        }
    }

    private fun withStore(block: (WorldStore) -> Unit) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "world-store-test-${System.nanoTime()}"
        try {
            block(WorldStore(context, name))
        } finally {
            context.deleteSharedPreferences(name)
        }
    }
}

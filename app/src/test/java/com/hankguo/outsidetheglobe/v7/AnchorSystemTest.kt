package com.hankguo.outsidetheglobe.v7

import com.hankguo.outsidetheglobe.spatial.AnchorSystem
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class AnchorSystemTest {
    @Test
    fun ergonomicFallbackWorksForSeatedAndStandingPoses() {
        val seatedHmd = Vector3(1.2f, 0.72f, -0.5f)
        val fwd = Vector3(0.707f, 0f, -0.707f)
        val seated = AnchorSystem.computeErgonomicFallback(seatedHmd, fwd)
        val sdx = seated.position.x - seatedHmd.x
        val sdz = seated.position.z - seatedHmd.z
        assertEquals(0.54f, sqrt(sdx * sdx + sdz * sdz), 0.01f)
        assertEquals(seatedHmd.y - 0.32f, seated.position.y, 1e-4f)
        assertEquals(seatedHmd.y - 1.18f, AnchorSystem.computeFallbackFloorY(seatedHmd), 1e-4f)

        val standingHmd = Vector3(-0.8f, 1.62f, 1.4f)
        val standing = AnchorSystem.computeErgonomicFallback(standingHmd, Vector3(0f, 0f, 1f))
        assertEquals(standingHmd.y - 0.32f, standing.position.y, 1e-4f)
        assertEquals(0f, AnchorSystem.computeFallbackFloorY(standingHmd), 1e-4f)
    }

    @Test
    fun hmdRelativeTableScoringIgnoresStageOriginAndRoomRotation() {
        // Place user arbitrarily at (3.0, 1.5, -2.0) rotated 120° yaw
        val hmdPos = Vector3(3.0f, 1.5f, -2.0f)
        val angle = Math.toRadians(120.0)
        val fwdXZ = Vector3(sin(angle).toFloat(), 0f, -cos(angle).toFloat())

        val tableInFront = Vector3(
            hmdPos.x + fwdXZ.x * 0.60f,
            hmdPos.y - 0.45f,
            hmdPos.z + fwdXZ.z * 0.60f,
        )
        val tableScore = AnchorSystem.scoreTablePlane(
            planePos = tableInFront,
            extents = Vector2(0.80f, 0.50f),
            isTable = true,
            hmdPos = hmdPos,
            hmdForwardXZ = fwdXZ,
        )
        val unknownScore = AnchorSystem.scoreTablePlane(
            planePos = tableInFront,
            extents = Vector2(0.80f, 0.50f),
            isTable = false,
            hmdPos = hmdPos,
            hmdForwardXZ = fwdXZ,
        )
        assertNotNull(tableScore)
        assertNotNull(unknownScore)
        assertTrue("Semantic TABLE must outscore UNKNOWN", tableScore!! > unknownScore!!)

        // Plane behind user rejected
        val behind = Vector3(
            hmdPos.x - fwdXZ.x * 0.60f,
            hmdPos.y - 0.45f,
            hmdPos.z - fwdXZ.z * 0.60f,
        )
        assertNull(AnchorSystem.scoreTablePlane(behind, Vector2(0.8f, 0.5f), true, hmdPos, fwdXZ))

        // Too small / too low / too high rejected
        assertNull(AnchorSystem.scoreTablePlane(tableInFront, Vector2(0.2f, 0.2f), true, hmdPos, fwdXZ))
        assertNull(AnchorSystem.scoreTablePlane(Vector3(tableInFront.x, hmdPos.y - 1.2f, tableInFront.z), Vector2(1.0f, 1.0f), true, hmdPos, fwdXZ))
        assertNull(AnchorSystem.scoreTablePlane(Vector3(tableInFront.x, hmdPos.y - 0.05f, tableInFront.z), Vector2(1.0f, 1.0f), true, hmdPos, fwdXZ))
    }

    @Test
    fun tablePlacementClampsInwardFromBoundingBoxEdge() {
        val hmdPos = Vector3(0f, 1.15f, 0f)
        val fwdXZ = Vector3(0f, 0f, -1f)
        // Table center shifted right so ideal point (0, y, -0.54) falls near edge of 0.50m x 0.40m plane
        val planePos = Vector3(0.30f, 0.75f, -0.55f)
        val extents = Vector2(0.50f, 0.40f) // halfX=0.25 -> max local X = 0.25 - 0.14 = 0.11

        val placed = AnchorSystem.computeTablePlacementPoint(
            planePos = planePos,
            extents = extents,
            planeYawDeg = 0f,
            hmdPos = hmdPos,
            hmdForwardXZ = fwdXZ,
        )
        assertEquals(0.75f, placed.y, 1e-4f)
        // Local X from planePos.x must be <= halfX - 0.14 = 0.11
        assertTrue(
            "Expected inward margin >= 0.14m, got localX=${placed.x - planePos.x}",
            abs(placed.x - planePos.x) <= 0.1105f,
        )
        assertTrue(abs(placed.z - planePos.z) <= 0.0605f)
    }

    @Test
    fun floorScoringAndWalkAwayRecallTrigger() {
        val hmdPos = Vector3(0f, 1.55f, 0f)
        val floorScore = AnchorSystem.scoreFloorPlane(
            planePos = Vector3(0f, 0.0f, 0f),
            extents = Vector2(3.0f, 3.0f),
            isFloor = true,
            hmdPos = hmdPos,
        )
        assertNotNull(floorScore)
        // Table height plane rejected as floor
        assertNull(
            AnchorSystem.scoreFloorPlane(
                planePos = Vector3(0f, 0.85f, 0f),
                extents = Vector2(2.0f, 2.0f),
                isFloor = false,
                hmdPos = hmdPos,
            ),
        )
        // Walk-away recall trigger at > 2.2m horizontally
        assertFalse(AnchorSystem.needsRecallPrompt(Vector3(0f, 0.7f, 0f), Vector3(1.8f, 1.5f, 0f)))
        assertTrue(AnchorSystem.needsRecallPrompt(Vector3(0f, 0.7f, 0f), Vector3(2.3f, 1.5f, 0f)))
    }
}

package com.hankguo.outsidetheglobe.v7

import com.hankguo.outsidetheglobe.input.GrabbableTarget
import com.hankguo.outsidetheglobe.input.HandSample
import com.hankguo.outsidetheglobe.input.HandSide
import com.hankguo.outsidetheglobe.input.InputChannel
import com.hankguo.outsidetheglobe.input.ManipulationRig
import com.hankguo.outsidetheglobe.input.ShakeDetector
import com.hankguo.outsidetheglobe.world.InteractTarget
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class ManipulationRigTest {
    private val globeTarget = GrabbableTarget(
        target = InteractTarget.GLOBE,
        position = Vector3(0f, 0.175f, 0f),
        rotation = Quat.identity(),
        directRadius = 0.18f,
        gazeRadius = 0.16f,
    )
    private val lanternTarget = GrabbableTarget(
        target = InteractTarget.LANTERN,
        position = Vector3(-0.34f, 0.09f, 0.16f),
        rotation = Quat.identity(),
        directRadius = 0.14f,
        gazeRadius = 0.12f,
    )
    private val allTargets = listOf(globeTarget, lanternTarget)

    @Test
    fun directPinchHasZeroJumpGrabOffsetAndSmoothYaw() {
        val rig = ManipulationRig()
        val pinchStart = Vector3(0.08f, 0.20f, 0.05f) // offset from globe center (0, 0.175, 0)
        val out1 = rig.updateDirectHands(
            samples = listOf(
                HandSample(
                    side = HandSide.RIGHT,
                    pinchPos = pinchStart,
                    pinchRot = Quat.identity(),
                    pinchValue = 0.82f,
                    pinchReady = true,
                ),
            ),
            targets = allTargets,
            dtSec = 1f / 90f,
            nowSec = 1.0,
        )

        assertEquals(InputChannel.DIRECT_HAND, out1.activeChannel)
        assertEquals(InteractTarget.GLOBE, out1.grabbedTarget)
        assertNotNull(out1.globePos)
        // Zero jump on grab frame: target stays exactly at its original center
        assertEquals(0f, out1.globePos!!.x, 1e-4f)
        assertEquals(0.175f, out1.globePos!!.y, 1e-4f)
        assertEquals(0f, out1.globePos!!.z, 1e-4f)

        // Rotate hand +30° around Y axis
        val rot30 = Quat(Vector3.UP, (30.0 * PI / 180.0).toFloat())
        val out2 = rig.updateDirectHands(
            samples = listOf(
                HandSample(
                    side = HandSide.RIGHT,
                    pinchPos = pinchStart,
                    pinchRot = rot30,
                    pinchValue = 0.85f,
                    pinchReady = true,
                ),
            ),
            targets = allTargets,
            dtSec = 1f / 90f,
            nowSec = 1.011,
        )
        assertEquals(30f, out2.globeYawDeltaDeg, 1.0f)
    }

    @Test
    fun pinchHysteresisPreventsChatterAndRequiresThreeReleaseFrames() {
        val rig = ManipulationRig()
        val pos = Vector3(-0.34f, 0.10f, 0.16f)

        // Enter pinch
        rig.updateDirectHands(
            listOf(HandSample(HandSide.LEFT, pos, Quat.identity(), 0.72f, true)),
            allTargets,
            1f / 90f,
            0.0,
        )
        assertEquals(InteractTarget.LANTERN, rig.grabbedTarget)

        // Hover in deadband (0.45 is between 0.36 and 0.68) — MUST stay grabbed
        rig.updateDirectHands(
            listOf(HandSample(HandSide.LEFT, pos, Quat.identity(), 0.45f, true)),
            allTargets,
            1f / 90f,
            0.02,
        )
        assertEquals(InputChannel.DIRECT_HAND, rig.activeChannel)

        // 2 frames below exit threshold — MUST still stay grabbed
        rig.updateDirectHands(
            listOf(HandSample(HandSide.LEFT, pos, Quat.identity(), 0.25f, true)),
            allTargets,
            1f / 90f,
            0.04,
        )
        rig.updateDirectHands(
            listOf(HandSample(HandSide.LEFT, pos, Quat.identity(), 0.25f, true)),
            allTargets,
            1f / 90f,
            0.06,
        )
        assertEquals(InputChannel.DIRECT_HAND, rig.activeChannel)

        // 3rd consecutive frame below threshold — releases cleanly
        rig.updateDirectHands(
            listOf(HandSample(HandSide.LEFT, pos, Quat.identity(), 0.20f, true)),
            allTargets,
            1f / 90f,
            0.08,
        )
        assertEquals(InputChannel.NONE, rig.activeChannel)
        assertNull(rig.grabbedTarget)
    }

    @Test
    fun trackingLossOver300msReleasesDirectGrab() {
        val rig = ManipulationRig()
        val pos = Vector3(0f, 0.175f, 0.05f)
        rig.updateDirectHands(
            listOf(HandSample(HandSide.RIGHT, pos, Quat.identity(), 0.9f, true)),
            allTargets,
            1f / 90f,
            1.0,
        )
        assertEquals(InputChannel.DIRECT_HAND, rig.activeChannel)

        rig.updateDirectHands(emptyList(), allTargets, 1f / 90f, 1.25)
        assertEquals(InputChannel.DIRECT_HAND, rig.activeChannel)

        rig.updateDirectHands(emptyList(), allTargets, 1f / 90f, 1.35)
        assertEquals(InputChannel.NONE, rig.activeChannel)
    }

    @Test
    fun farRayCannotHijackActiveDirectHandGrabAndKindLocks() {
        val rig = ManipulationRig()
        val pos = Vector3(-0.34f, 0.10f, 0.16f)
        rig.updateDirectHands(
            listOf(HandSample(HandSide.LEFT, pos, Quat.identity(), 0.9f, true)),
            allTargets,
            1f / 90f,
            0.0,
        )
        assertEquals(InputChannel.DIRECT_HAND, rig.activeChannel)

        // Far-ray start & tap must be ignored during direct grab
        assertFalse(
            rig.onFarDragStart(
                interactionKind = InteractionKind.RayBasedPinch,
                rawDevicePos = Vector3.ZERO,
                hitTarget = InteractTarget.GLOBE,
                targets = allTargets,
                nowSec = 0.05,
            ),
        )
        assertNull(rig.onFarTap(InteractionKind.RayBasedPinch, InteractTarget.GLOBE, 0.05))
        assertEquals(InputChannel.DIRECT_HAND, rig.activeChannel)
        assertEquals(InteractTarget.LANTERN, rig.grabbedTarget)

        // Release direct hand, start far drag with RayBasedPinch, confirm mid-drag kind change rejected
        repeat(3) { i ->
            rig.updateDirectHands(
                listOf(HandSample(HandSide.LEFT, pos, Quat.identity(), 0.1f, true)),
                allTargets,
                1f / 90f,
                0.10 + i * 0.02,
            )
        }
        assertTrue(
            rig.onFarDragStart(
                interactionKind = InteractionKind.RayBasedPinch,
                rawDevicePos = Vector3.ZERO,
                hitTarget = InteractTarget.LANTERN,
                targets = allTargets,
                nowSec = 0.20,
            ),
        )
        assertFalse(
            rig.onFarDrag(
                interactionKind = InteractionKind.DirectPinch,
                dragAmountPx = Vector3(100f, 0f, 0f),
                rawDevicePos = Vector3(0.5f, 0f, 0f),
                pixelDeltaToMeters = { it * 0.001f },
                dtSec = 1f / 90f,
            ),
        )
    }

    @Test
    fun thousandXUnitInvariantForDirectPinchMeterFallbackVsRayPixels() {
        val rig = ManipulationRig()
        var convertCalls = 0
        val meterConverter: (Vector3) -> Vector3 = { px ->
            convertCalls++
            px * 0.001f // 1000 px = 1m
        }

        // DirectPinch fallback uses rawDevicePos meters directly — MUST NEVER call convertSize!
        assertTrue(
            rig.onFarDragStart(
                interactionKind = InteractionKind.DirectPinch,
                rawDevicePos = Vector3(0f, 0f, 0f),
                hitTarget = InteractTarget.LANTERN,
                targets = allTargets,
                nowSec = 0.0,
            ),
        )
        assertTrue(
            rig.onFarDrag(
                interactionKind = InteractionKind.DirectPinch,
                dragAmountPx = Vector3(500f, 0f, 0f), // bogus large pixel payload
                rawDevicePos = Vector3(0.05f, 0f, 0f), // true 5cm hand move
                pixelDeltaToMeters = meterConverter,
                dtSec = 1f / 60f,
            ),
        )
        assertEquals("DirectPinch must NEVER pass through convertSize", 0, convertCalls)
        val outDirect = rig.updateDirectHands(emptyList(), allTargets, 1f / 60f, 0.016)
        assertNotNull(outDirect.lanternPos)
        // Must move ~<= 0.05m (NOT 0.00005m or 500m!)
        val dxDirect = outDirect.lanternPos!!.x - lanternTarget.position.x
        assertTrue("Expected direct move in (0.005, 0.055), got $dxDirect", dxDirect in 0.005f..0.055f)
        rig.onFarDragEnd(0.05)

        // RayBasedPinch converts pixels ONCE
        assertTrue(
            rig.onFarDragStart(
                interactionKind = InteractionKind.RayBasedPinch,
                rawDevicePos = Vector3.ZERO,
                hitTarget = InteractTarget.LANTERN,
                targets = allTargets,
                nowSec = 0.1,
            ),
        )
        assertTrue(
            rig.onFarDrag(
                interactionKind = InteractionKind.RayBasedPinch,
                dragAmountPx = Vector3(50f, 0f, 0f), // 50px * 0.001 = 0.05m
                rawDevicePos = Vector3.ZERO,
                pixelDeltaToMeters = meterConverter,
                dtSec = 1f / 60f,
            ),
        )
        assertEquals("RayBasedPinch must call convertSize ONCE", 1, convertCalls)
        val outRay = rig.updateDirectHands(emptyList(), allTargets, 1f / 60f, 0.12)
        assertNotNull(outRay.lanternPos)
        val dxRay = outRay.lanternPos!!.x - lanternTarget.position.x
        assertTrue("Expected ray move in (0.005, 0.08), got $dxRay", dxRay in 0.005f..0.08f)
    }

    @Test
    fun shakeDetectorTriggersOnFastReversalsAndIgnoresSlowDrift() {
        val detector = ShakeDetector()

        // Slow drift must not trigger
        for (i in 0..40) {
            val t = i * 0.016
            val x = (sin(t * 1.5) * 0.06).toFloat()
            assertEquals(0f, detector.update(Vector3(x, 0.2f, 0f), t), 1e-5f)
        }

        // Fast back-and-forth shaking triggers with positive intensity
        var triggered = 0f
        for (i in 0..30) {
            val t = 2.0 + i * 0.016
            val x = (sin(t * 28.0) * 0.10).toFloat() // peak speed ~2.8 m/s
            val s = detector.update(Vector3(x, 0.2f, 0f), t)
            if (s > 0f) triggered = s
        }
        assertTrue("Expected shake trigger > 0.4, got $triggered", triggered > 0.4f)
    }

    @Test
    fun gazeBlinkGracePreselectionAndHmdFallbackWithoutEyeTracking() {
        val rig = ManipulationRig()
        // No eye data -> HMD center cone fallback ray hits lantern
        val hmdOrigin = Vector3(-0.34f, 0.15f, 0.70f)
        val dirToLantern = Vector3(0f, -0.06f, -0.54f)
        val g1 = rig.updateGazeFromRay(
            rayOrigin = hmdOrigin,
            rayDir = dirToLantern,
            source = "hmd",
            coneHalfAngleDeg = ManipulationRig.HMD_CONE_HALF_ANGLE_DEG,
            targets = allTargets,
            dtSec = 0.05f,
            nowSec = 1.00,
        )
        assertEquals("hmd", g1.source)
        assertEquals(InteractTarget.LANTERN, g1.target)

        // Blink frame: ray drops to null, 100ms later sticky pre-selection MUST still hold
        rig.updateGazeFromRay(null, null, "none", 0f, allTargets, 0.016f, 1.05)
        assertEquals(InteractTarget.LANTERN, rig.effectivePreselectedTarget(1.10))
        // GazePinch starts on sticky pre-selected lantern!
        assertTrue(
            rig.onFarDragStart(
                interactionKind = InteractionKind.GazePinch,
                rawDevicePos = Vector3.ZERO,
                hitTarget = null,
                targets = allTargets,
                nowSec = 1.12,
            ),
        )
        assertEquals(InteractTarget.LANTERN, rig.grabbedTarget)
        rig.onFarDragEnd(1.15)

        // After 180ms grace expires, pre-selection clears
        assertNull(rig.effectivePreselectedTarget(1.25))
    }
}

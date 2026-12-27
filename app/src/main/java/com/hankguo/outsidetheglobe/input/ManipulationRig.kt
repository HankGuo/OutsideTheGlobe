package com.hankguo.outsidetheglobe.input

import com.hankguo.outsidetheglobe.world.InteractTarget
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.Scene
import com.pico.spatial.core.ecs.simulation.CollisionCastHitMode
import com.pico.spatial.core.ecs.simulation.CollisionFilter
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.eye.EyeTrackingData
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandPinch
import com.pico.spatial.tracking.hand.HandPose
import com.pico.spatial.tracking.hand.HandTrackingData
import com.pico.spatial.tracking.hmd.HMDTrackingData
import com.pico.spatial.ui.foundation.gesture.SpatialDragValue
import com.pico.spatial.ui.foundation.gesture.SpatialTapValue
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sqrt

enum class InputChannel {
    NONE,
    DIRECT_HAND,
    FAR_RAY,
}

enum class HandSide {
    LEFT,
    RIGHT,
}

data class GrabbableTarget(
    val target: InteractTarget,
    val position: Vector3,
    val rotation: Quat,
    val directRadius: Float,
    val gazeRadius: Float,
    val enabled: Boolean = true,
)

data class GazeState(
    val target: InteractTarget?,
    val dwellSec: Float,
    val source: String,
    val viewerDistance: Float,
)

data class ManipulationOutput(
    val activeChannel: InputChannel,
    val grabbedTarget: InteractTarget?,
    val hoveredTarget: InteractTarget?,
    val gazeState: GazeState,
    val globePos: Vector3?,
    val globeYawDeltaDeg: Float,
    val lanternPos: Vector3?,
    val shakeIntensity: Float,
    val tappedTarget: InteractTarget?,
)

/**
 * Pure Kotlin hand sample converted into sceneRoot coordinate space (unit-testable).
 */
data class HandSample(
    val side: HandSide,
    val pinchPos: Vector3,
    val pinchRot: Quat,
    val pinchValue: Float,
    val pinchReady: Boolean,
    val thumbTip: Vector3? = null,
    val indexTip: Vector3? = null,
)

/**
 * Dual-channel manipulation + Eye/HMD gaze pre-selection engine for OutsideTheGlobe V7.
 *
 * Channel 1 (DIRECT_HAND): Polled from HandTrackingProvider.latestData in withFrameNanos.
 *   Uses pinch hysteresis, zero-jump grab offsets, One-Euro smoothing, and ShakeDetector.
 * Channel 2 (FAR_RAY): Compose SpatialDrag/SpatialTap fallback. Completely blocked while
 *   DIRECT_HAND holds a target. Locks InteractionKind on drag start and eliminates the 1000x
 *   meter-vs-pixel bug by never passing meter-space rawPosition deltas through convertSize.
 *
 * Note: Scene.rayCast(...) MUST be called on the main thread.
 */
class ManipulationRig(
    private val onLog: (String) -> Unit = {},
) {
    private data class HandTrackerState(
        var pinched: Boolean = false,
        var releaseBelowFrames: Int = 0,
        var lastSeenSec: Double = Double.NEGATIVE_INFINITY,
        var lastPinchPos: Vector3? = null,
    )

    var activeChannel: InputChannel = InputChannel.NONE
        private set
    var grabbedTarget: InteractTarget? = null
        private set
    var hoveredTarget: InteractTarget? = null
        private set
    var lockedInteractionKind: InteractionKind? = null
        private set
    var gazeState: GazeState = GazeState(
        target = null,
        dwellSec = 0f,
        source = "none",
        viewerDistance = DEFAULT_VIEWER_DISTANCE_M,
    )
        private set

    private val handStates = mapOf(
        HandSide.LEFT to HandTrackerState(),
        HandSide.RIGHT to HandTrackerState(),
    )
    private var grabbingHand: HandSide? = null
    private var grabPosOffset: Vector3 = Vector3.ZERO
    private var grabRotOffset: Quat = Quat.identity()
    private var lastGrabYawDeg: Float = 0f

    private val directPosFilter = OneEuroFilterVector3(minCutoff = 1.4f, beta = 0.06f, dCutoff = 1.0f)
    private val farPosFilter = OneEuroFilterVector3(minCutoff = 1.2f, beta = 0.04f, dCutoff = 1.0f)
    private val shakeDetector = ShakeDetector()

    // Far-ray drag session state
    private var farTargetStartPos: Vector3 = Vector3.ZERO
    private var farUnfilteredPos: Vector3 = Vector3.ZERO
    private var farPrevRawDevicePos: Vector3? = null
    private var farAccumMeterDelta: Vector3 = Vector3.ZERO
    private var farStartedMoving: Boolean = false
    private var farFrameCounter: Int = 0
    private var farPendingGlobePos: Vector3? = null
    private var farPendingGlobeYawDeltaDeg: Float = 0f
    private var farPendingLanternPos: Vector3? = null
    private var pendingTapTarget: InteractTarget? = null

    // Gaze tracking & blink-grace sticky pre-selection
    private var lastEyeDataRef: EyeTrackingData? = null
    private var lastEyeTimestamp: Long = Long.MIN_VALUE
    private var lastEyeChangeSec: Double = Double.NEGATIVE_INFINITY
    private var lastGazeNonNullTarget: InteractTarget? = null
    private var lastGazeNonNullSec: Double = Double.NEGATIVE_INFINITY
    private var lastCameraRight: Vector3 = Vector3.RIGHT
    private var lastCameraUp: Vector3 = Vector3.UP
    private var lastCameraForward: Vector3 = Vector3.FORWARD
    private var lastViewerDistance: Float = DEFAULT_VIEWER_DISTANCE_M

    // Telemetry snapshot of last known hand pinch pose
    private var lastAnyHandPinchPos: Vector3? = null
    private var lastTargetPosForDiag: Vector3? = null

    /**
     * Convenience SDK adapter: converts HandTrackingData into sceneRoot space and runs direct hands.
     * Caller should poll provider.latestData inside withFrameNanos after checking supportState.
     */
    fun updateDirectHands(
        handData: HandTrackingData?,
        targets: List<GrabbableTarget>,
        toScenePos: (Vector3) -> Vector3,
        toSceneRot: (Quat) -> Quat,
        dtSec: Float,
        nowSec: Double,
    ): ManipulationOutput {
        val samples = buildList(2) {
            handData?.let { data ->
                toHandSample(HandSide.LEFT, data.left, data.leftPinch, toScenePos, toSceneRot)?.let(::add)
                toHandSample(HandSide.RIGHT, data.right, data.rightPinch, toScenePos, toSceneRot)?.let(::add)
            }
        }
        return updateDirectHands(samples, targets, dtSec, nowSec)
    }

    /**
     * Pure testable direct-hand update pipeline using scene-space [HandSample]s.
     */
    fun updateDirectHands(
        samples: List<HandSample>,
        targets: List<GrabbableTarget>,
        dtSec: Float,
        nowSec: Double,
    ): ManipulationOutput {
        val dt = if (dtSec.isFinite() && dtSec > 0f) dtSec.coerceAtMost(0.1f) else DEFAULT_DT_SEC
        val seenSides = mutableSetOf<HandSide>()
        val freshPinchDownSides = mutableListOf<HandSample>()

        var outGlobePos: Vector3? = farPendingGlobePos
        var outGlobeYawDelta = farPendingGlobeYawDeltaDeg
        var outLanternPos: Vector3? = farPendingLanternPos
        var outShake = 0f
        var outTap = pendingTapTarget

        farPendingGlobePos = null
        farPendingGlobeYawDeltaDeg = 0f
        farPendingLanternPos = null
        pendingTapTarget = null

        for (sample in samples) {
            if (!sample.pinchPos.isFinite() || !sample.pinchRot.isFinite()) continue
            seenSides.add(sample.side)
            lastAnyHandPinchPos = sample.pinchPos

            val st = handStates.getValue(sample.side)
            st.lastSeenSec = nowSec
            st.lastPinchPos = sample.pinchPos

            val hasTips = sample.thumbTip != null && sample.indexTip != null &&
                sample.thumbTip.isFinite() && sample.indexTip.isFinite()
            val tipDist = if (hasTips) {
                Vector3.distance(sample.thumbTip!!, sample.indexTip!!)
            } else {
                Float.POSITIVE_INFINITY
            }

            if (!st.pinched) {
                val enter = (sample.pinchReady && sample.pinchValue >= PINCH_ENTER_VALUE) ||
                    (hasTips && tipDist <= PINCH_ENTER_DIST_M)
                if (enter) {
                    st.pinched = true
                    st.releaseBelowFrames = 0
                    freshPinchDownSides.add(sample)
                }
            } else {
                val releaseSignal = if (hasTips) {
                    tipDist >= PINCH_EXIT_DIST_M && (!sample.pinchReady || sample.pinchValue <= PINCH_EXIT_VALUE)
                } else {
                    !sample.pinchReady || sample.pinchValue <= PINCH_EXIT_VALUE
                }
                if (releaseSignal) {
                    st.releaseBelowFrames++
                    if (st.releaseBelowFrames >= PINCH_RELEASE_FRAMES) {
                        st.pinched = false
                        st.releaseBelowFrames = 0
                        if (activeChannel == InputChannel.DIRECT_HAND && grabbingHand == sample.side) {
                            releaseDirectHand("pinch_release", sample.side)
                        }
                    }
                } else {
                    st.releaseBelowFrames = 0
                }
            }
        }

        // Check tracking loss > 300ms for unseen hands
        for ((side, st) in handStates) {
            if (side !in seenSides && st.pinched) {
                if (nowSec - st.lastSeenSec > TRACKING_LOSS_RELEASE_SEC) {
                    st.pinched = false
                    st.releaseBelowFrames = 0
                    if (activeChannel == InputChannel.DIRECT_HAND && grabbingHand == side) {
                        releaseDirectHand("tracking_lost", side)
                    }
                }
            }
        }

        // Handle new direct pinch grabs (preempts NONE, and if currently FAR_RAY we do NOT silently steal mid-far-drag
        // unless we explicitly stay clean: wait - direct hand takes priority over far ray if idle).
        if (activeChannel == InputChannel.NONE && freshPinchDownSides.isNotEmpty()) {
            val preselected = effectivePreselectedTarget(nowSec)
            for (sample in freshPinchDownSides) {
                val chosen = pickDirectTarget(sample.pinchPos, targets, preselected)
                if (chosen != null) {
                    if (chosen.target != InteractTarget.GLOBE && chosen.target != InteractTarget.LANTERN) {
                        // Direct hand pinch on a secret hotspot immediately awakens/activates it!
                        outTap = chosen.target
                        hoveredTarget = chosen.target
                        logDiag(
                            "channel=DIRECT_HAND event=secret_pinch side=${sample.side} " +
                                "target=${chosen.target} handPinchPos=${fmt(sample.pinchPos)}",
                        )
                        break
                    }
                    activeChannel = InputChannel.DIRECT_HAND
                    grabbedTarget = chosen.target
                    grabbingHand = sample.side
                    lockedInteractionKind = null
                    grabPosOffset = chosen.position - sample.pinchPos
                    // Quat has conjugate(), NOT inverse()
                    grabRotOffset = sample.pinchRot.conjugate().times(chosen.rotation).normalize()
                    lastGrabYawDeg = yawDegFromQuat(chosen.rotation)
                    lastTargetPosForDiag = chosen.position
                    directPosFilter.reset()
                    shakeDetector.reset()
                    directPosFilter.filter(chosen.position, dt)
                    logDiag(
                        "channel=DIRECT_HAND event=grab_start side=${sample.side} " +
                            "target=${chosen.target} handPinchPos=${fmt(sample.pinchPos)} " +
                            "targetPos=${fmt(chosen.position)}",
                    )
                    break
                }
            }
        }

        // Drive currently grabbed direct target
        if (activeChannel == InputChannel.DIRECT_HAND) {
            val side = grabbingHand
            val activeSample = samples.firstOrNull { it.side == side }
            val currentTarget = grabbedTarget
            if (activeSample != null && currentTarget != null) {
                val rawPos = activeSample.pinchPos + grabPosOffset
                val filteredPos = directPosFilter.filter(rawPos, dt)
                val targetRot = activeSample.pinchRot.times(grabRotOffset).normalize()
                val newYaw = yawDegFromQuat(targetRot)
                val yawDelta = normalizeAngleDeg(newYaw - lastGrabYawDeg)
                lastGrabYawDeg = newYaw
                lastTargetPosForDiag = filteredPos

                when (currentTarget) {
                    InteractTarget.GLOBE -> {
                        outGlobePos = filteredPos
                        outGlobeYawDelta = yawDelta
                        outShake = shakeDetector.update(activeSample.pinchPos, nowSec)
                    }
                    InteractTarget.LANTERN -> {
                        outLanternPos = filteredPos
                    }
                    else -> {
                        outShake = shakeDetector.update(activeSample.pinchPos, nowSec)
                    }
                }
                hoveredTarget = currentTarget
            }
        } else if (activeChannel == InputChannel.NONE) {
            // Gentle open-hand proximity hover (never pushes object away)
            hoveredTarget = pickHoverTarget(samples, targets)
        }

        val output = ManipulationOutput(
            activeChannel = activeChannel,
            grabbedTarget = grabbedTarget,
            hoveredTarget = hoveredTarget,
            gazeState = gazeState,
            globePos = outGlobePos,
            globeYawDeltaDeg = outGlobeYawDelta,
            lanternPos = outLanternPos,
            shakeIntensity = outShake,
            tappedTarget = outTap,
        )
        return output
    }

    /**
     * SDK overload for far-ray Compose drag start. Completely ignored when DIRECT_HAND is active.
     */
    fun onFarDragStart(
        value: SpatialDragValue,
        hitTarget: InteractTarget?,
        targets: List<GrabbableTarget>,
        nowSec: Double,
        toAnchorPos: (Vector3) -> Vector3 = { it },
    ): Boolean {
        val raw = value.inputDevicePose.rawPosition
        val converted = runCatching { toAnchorPos(Vector3(raw.x, raw.y, raw.z)) }
            .getOrElse { Vector3(raw.x, raw.y, raw.z) }
        return onFarDragStart(
            interactionKind = value.interactionKind,
            rawDevicePos = converted,
            hitTarget = hitTarget,
            targets = targets,
            nowSec = nowSec,
        )
    }

    /**
     * Pure testable far-ray drag start. Locks [lockedInteractionKind] so channels cannot flip mid-drag.
     */
    fun onFarDragStart(
        interactionKind: InteractionKind,
        rawDevicePos: Vector3,
        hitTarget: InteractTarget?,
        targets: List<GrabbableTarget>,
        nowSec: Double,
    ): Boolean {
        if (activeChannel == InputChannel.DIRECT_HAND) {
            logDiag("channel=DIRECT_HAND event=far_drag_start_ignored kind=$interactionKind")
            return false
        }
        val resolvedTarget = hitTarget ?: effectivePreselectedTarget(nowSec) ?: return false

        val spec = targets.firstOrNull { it.target == resolvedTarget && it.enabled } ?: return false
        activeChannel = InputChannel.FAR_RAY
        lockedInteractionKind = interactionKind
        grabbedTarget = resolvedTarget
        hoveredTarget = resolvedTarget
        farTargetStartPos = spec.position
        farUnfilteredPos = spec.position
        farPrevRawDevicePos = rawDevicePos.takeIf { it.isFinite() }
        farAccumMeterDelta = Vector3.ZERO
        farStartedMoving = false
        farFrameCounter = 0
        lastTargetPosForDiag = spec.position
        farPosFilter.reset()
        farPosFilter.filter(spec.position, DEFAULT_DT_SEC)

        logDiag(
            "channel=FAR_RAY event=drag_start kind=$interactionKind target=$resolvedTarget " +
                "rawPos=${fmt(rawDevicePos)} handPinchPos=${fmt(lastAnyHandPinchPos)} " +
                "targetPos=${fmt(spec.position)}",
        )
        return true
    }

    /**
     * SDK overload for far-ray Compose drag update.
     */
    fun onFarDrag(
        value: SpatialDragValue,
        pixelDeltaToMeters: (Vector3) -> Vector3,
        dtSec: Float,
        toAnchorPos: (Vector3) -> Vector3 = { it },
    ): Boolean {
        val raw = value.inputDevicePose.rawPosition
        val drag = value.dragAmount
        val converted = runCatching { toAnchorPos(Vector3(raw.x, raw.y, raw.z)) }
            .getOrElse { Vector3(raw.x, raw.y, raw.z) }
        return onFarDrag(
            interactionKind = value.interactionKind,
            dragAmountPx = Vector3(drag.x, drag.y, drag.z),
            rawDevicePos = converted,
            pixelDeltaToMeters = pixelDeltaToMeters,
            dtSec = dtSec,
        )
    }

    /**
     * Pure testable far-ray drag update with the 1000x unit fix:
     * - RayBasedPinch / Pointer / GazePinch: converts view-pixel (dx, -dy, 0) via [pixelDeltaToMeters] ONCE,
     *   projects onto camera-facing plane scaled by depthGain in [0.85, 2.0].
     * - DirectPinch / Poke fallback: uses meter-space [rawDevicePos] delta DIRECTLY (never convertSize!).
     */
    fun onFarDrag(
        interactionKind: InteractionKind,
        dragAmountPx: Vector3,
        rawDevicePos: Vector3,
        pixelDeltaToMeters: (Vector3) -> Vector3,
        dtSec: Float,
    ): Boolean {
        if (activeChannel != InputChannel.FAR_RAY) return false
        if (lockedInteractionKind != null && interactionKind != lockedInteractionKind) return false

        val dt = if (dtSec.isFinite() && dtSec > 0f) dtSec.coerceAtMost(0.1f) else DEFAULT_DT_SEC
        val usesMeterPose = interactionKind == InteractionKind.DirectPinch ||
            interactionKind == InteractionKind.Poke

        val worldDelta: Vector3 = if (usesMeterPose) {
            val prev = farPrevRawDevicePos
            if (rawDevicePos.isFinite()) {
                farPrevRawDevicePos = rawDevicePos
            }
            val rawDiff = if (prev != null && rawDevicePos.isFinite()) rawDevicePos - prev else Vector3.ZERO
            if (rawDiff.length() <= 0.35f) {
                clampStep(rawDiff, MAX_STEP_METERS)
            } else {
                // Guard against runtimes emitting pixel-scale rawDevicePos in DirectPinch/Poke
                val viewVec = Vector3(dragAmountPx.x, -dragAmountPx.y, 0f)
                val meters = pixelDeltaToMeters(viewVec)
                if (!meters.isFinite()) Vector3.ZERO else clampStep(
                    lastCameraRight * meters.x + lastCameraUp * meters.y,
                    MAX_STEP_METERS,
                )
            }
        } else {
            // Convert (dx, -dy, 0) from view pixels to meters ONCE — never double-convert!
            val viewVec = Vector3(dragAmountPx.x, -dragAmountPx.y, 0f)
            val meters = pixelDeltaToMeters(viewVec)
            if (!meters.isFinite()) {
                Vector3.ZERO
            } else {
                val depthGain = (lastViewerDistance / REFERENCE_DISTANCE_M).coerceIn(0.85f, 2.0f)
                val projected = (lastCameraRight * meters.x + lastCameraUp * meters.y) * depthGain
                clampStep(projected, MAX_STEP_METERS)
            }
        }

        farAccumMeterDelta = farAccumMeterDelta + worldDelta
        if (!farStartedMoving) {
            if (farAccumMeterDelta.length() < FAR_START_DEADZONE_M) {
                return true
            }
            farStartedMoving = true
        }

        farUnfilteredPos = farUnfilteredPos + worldDelta
        val smoothed = farPosFilter.filter(farUnfilteredPos, dt)
        lastTargetPosForDiag = smoothed

        when (grabbedTarget) {
            InteractTarget.GLOBE -> {
                farPendingGlobePos = smoothed
                farPendingGlobeYawDeltaDeg += worldDelta.x * GLOBE_YAW_DEG_PER_METER
            }
            InteractTarget.LANTERN -> {
                farPendingLanternPos = smoothed
            }
            else -> Unit
        }

        farFrameCounter++
        if (farFrameCounter % DIAG_THROTTLE_FRAMES == 0) {
            logDiag(
                "channel=FAR_RAY event=drag kind=$interactionKind frame=$farFrameCounter " +
                    "rawPos=${fmt(rawDevicePos)} dragPx=${fmt(dragAmountPx)} " +
                    "handPinchPos=${fmt(lastAnyHandPinchPos)} targetPos=${fmt(smoothed)}",
            )
        }
        return true
    }

    fun onFarDragEnd(nowSec: Double): InteractTarget? {
        if (activeChannel != InputChannel.FAR_RAY) return null
        val target = grabbedTarget
        val treatedAsTap = if (!farStartedMoving && target != null) target else null
        if (treatedAsTap != null) {
            pendingTapTarget = treatedAsTap
        }
        logDiag(
            "channel=FAR_RAY event=drag_end kind=$lockedInteractionKind target=$target " +
                "moved=$farStartedMoving totalDelta=${fmt(farAccumMeterDelta)} " +
                "targetPos=${fmt(lastTargetPosForDiag)} t=${"%.3f".format(nowSec)}",
        )
        clearFarState()
        return treatedAsTap
    }

    fun onFarDragCancel() {
        if (activeChannel != InputChannel.FAR_RAY) return
        logDiag(
            "channel=FAR_RAY event=drag_cancel kind=$lockedInteractionKind target=$grabbedTarget",
        )
        farPendingGlobePos = null
        farPendingGlobeYawDeltaDeg = 0f
        farPendingLanternPos = null
        clearFarState()
    }

    /**
     * SDK overload for far tap gestures. Ignored while DIRECT_HAND holds a target.
     */
    fun onFarTap(
        value: SpatialTapValue,
        hitTarget: InteractTarget?,
        nowSec: Double,
    ): InteractTarget? = onFarTap(value.interactionKind, hitTarget, nowSec)

    fun onFarTap(
        interactionKind: InteractionKind,
        hitTarget: InteractTarget?,
        nowSec: Double,
    ): InteractTarget? {
        if (activeChannel == InputChannel.DIRECT_HAND) {
            logDiag("channel=DIRECT_HAND event=far_tap_ignored kind=$interactionKind")
            return null
        }
        val resolved = hitTarget ?: effectivePreselectedTarget(nowSec) ?: return null
        pendingTapTarget = resolved
        logDiag("channel=FAR_RAY event=tap kind=$interactionKind target=$resolved")
        return resolved
    }

    /**
     * Main-thread gaze & raycast update using EyePose (when fresh < 250ms) or automatic HMDPose
     * center cone fallback (9 deg half-angle). Includes geometric ray-sphere/cone fallback.
     */
    fun updateGaze(
        scene: Scene?,
        eyeData: EyeTrackingData?,
        eyeActive: Boolean,
        hmdData: HMDTrackingData?,
        targets: List<GrabbableTarget>,
        entityToTarget: (Entity) -> InteractTarget?,
        toScenePos: (Vector3) -> Vector3,
        toSceneRot: (Quat) -> Quat,
        dtSec: Float,
        nowSec: Double,
        rayReferenceEntity: Entity? = null,
    ): GazeState {
        // Track eye tracking sample freshness independently of sensor clock domain
        if (eyeActive && eyeData != null) {
            val ts = eyeData.timestamp
            if (eyeData !== lastEyeDataRef || ts != lastEyeTimestamp) {
                lastEyeDataRef = eyeData
                lastEyeTimestamp = ts
                lastEyeChangeSec = nowSec
            }
        }
        val eyeFresh = eyeActive && eyeData != null && (nowSec - lastEyeChangeSec) < EYE_FRESHNESS_SEC

        val hmdOrigin = hmdData?.hmdPose?.position?.takeIf { it.isFinite() }?.let(toScenePos)
        val hmdRot = hmdData?.hmdPose?.rotation?.takeIf { it.isFinite() }?.let(toSceneRot)?.normalize()
        if (hmdRot != null) {
            lastCameraRight = hmdRot.rotateVector(Vector3.RIGHT).normalizeSafe(Vector3.RIGHT)
            lastCameraUp = hmdRot.rotateVector(Vector3.UP).normalizeSafe(Vector3.UP)
            lastCameraForward = hmdRot.rotateVector(FORWARD_DIR).normalizeSafe(FORWARD_DIR)
        }

        val rayOrigin: Vector3?
        val rayDir: Vector3?
        val source: String
        val coneHalfAngleDeg: Float

        if (eyeFresh) {
            val ep = eyeData!!.eyePose
            val o = toScenePos(ep.position)
            val r = toSceneRot(ep.rotation).normalize()
            rayOrigin = o.takeIf { it.isFinite() }
            rayDir = r.rotateVector(FORWARD_DIR).normalizeSafe(FORWARD_DIR)
            source = "eye"
            coneHalfAngleDeg = 0f
        } else if (hmdOrigin != null && hmdRot != null) {
            rayOrigin = hmdOrigin
            rayDir = lastCameraForward
            source = "hmd"
            coneHalfAngleDeg = HMD_CONE_HALF_ANGLE_DEG
        } else {
            rayOrigin = null
            rayDir = null
            source = "none"
            coneHalfAngleDeg = 0f
        }

        // Main-thread Scene.rayCast first, then geometric ray-sphere/cone fallback
        var hitTarget: InteractTarget? = null
        if (rayOrigin != null && rayDir != null) {
            if (scene != null) {
                val sceneHit = runCatching {
                    scene.rayCast(
                        rayOrigin,
                        rayDir,
                        RAY_MAX_DISTANCE_M,
                        CollisionCastHitMode.NEAREST,
                        CollisionFilter.COLLISION_FILTER_ALL.mask,
                        rayReferenceEntity,
                    ).results.firstOrNull()
                }.getOrNull()
                if (sceneHit != null) {
                    val mapped = entityToTarget(sceneHit.entity)
                    if (mapped != null && targets.any { it.target == mapped && it.enabled }) {
                        hitTarget = mapped
                    }
                }
            }
            if (hitTarget == null) {
                hitTarget = pickGeometricGazeTarget(rayOrigin, rayDir, targets, coneHalfAngleDeg)
            }
        }

        val viewerOrigin = hmdOrigin ?: rayOrigin
        val viewerDist = if (viewerOrigin != null) {
            val ref = targets.firstOrNull { it.target == hitTarget }?.position
                ?: targets.firstOrNull { it.target == InteractTarget.GLOBE }?.position
            if (ref != null) Vector3.distance(viewerOrigin, ref) else DEFAULT_VIEWER_DISTANCE_M
        } else {
            DEFAULT_VIEWER_DISTANCE_M
        }
        lastViewerDistance = viewerDist

        return updateGazeState(hitTarget, source, viewerDist, dtSec, nowSec)
    }

    /**
     * Pure testable gaze raycast helper (no Scene / Android dependencies).
     */
    fun updateGazeFromRay(
        rayOrigin: Vector3?,
        rayDir: Vector3?,
        source: String,
        coneHalfAngleDeg: Float,
        targets: List<GrabbableTarget>,
        dtSec: Float,
        nowSec: Double,
    ): GazeState {
        if (rayOrigin == null || rayDir == null || !rayOrigin.isFinite() || !rayDir.isFinite()) {
            return updateGazeState(null, "none", DEFAULT_VIEWER_DISTANCE_M, dtSec, nowSec)
        }
        val normDir = rayDir.normalizeSafe(FORWARD_DIR)
        val hit = pickGeometricGazeTarget(rayOrigin, normDir, targets, coneHalfAngleDeg)
        val ref = targets.firstOrNull { it.target == hit }?.position
            ?: targets.firstOrNull { it.target == InteractTarget.GLOBE }?.position
        val viewerDist = if (ref != null) Vector3.distance(rayOrigin, ref) else DEFAULT_VIEWER_DISTANCE_M
        lastViewerDistance = viewerDist
        return updateGazeState(hit, source, viewerDist, dtSec, nowSec)
    }

    /**
     * Returns current gaze target, or the last non-null target within the 180ms blink grace window.
     */
    fun effectivePreselectedTarget(nowSec: Double): InteractTarget? {
        gazeState.target?.let { return it }
        val prev = lastGazeNonNullTarget ?: return null
        return if (nowSec - lastGazeNonNullSec <= BLINK_GRACE_SEC) prev else null
    }

    /**
     * Resets all transient input state (e.g. when returning to background / pause).
     */
    fun reset() {
        activeChannel = InputChannel.NONE
        grabbedTarget = null
        hoveredTarget = null
        grabbingHand = null
        lockedInteractionKind = null
        handStates.values.forEach {
            it.pinched = false
            it.releaseBelowFrames = 0
            it.lastSeenSec = Double.NEGATIVE_INFINITY
            it.lastPinchPos = null
        }
        directPosFilter.reset()
        farPosFilter.reset()
        shakeDetector.reset()
        clearFarState()
        farPendingGlobePos = null
        farPendingGlobeYawDeltaDeg = 0f
        farPendingLanternPos = null
        pendingTapTarget = null
    }

    private fun updateGazeState(
        hitTarget: InteractTarget?,
        source: String,
        viewerDistance: Float,
        dtSec: Float,
        nowSec: Double,
    ): GazeState {
        val dt = if (dtSec.isFinite() && dtSec > 0f) dtSec.coerceAtMost(0.25f) else 0f
        if (hitTarget != null) {
            lastGazeNonNullTarget = hitTarget
            lastGazeNonNullSec = nowSec
        }
        val dwell = if (hitTarget != null && hitTarget == gazeState.target) {
            gazeState.dwellSec + dt
        } else if (hitTarget != null) {
            dt
        } else {
            0f
        }
        gazeState = GazeState(
            target = hitTarget,
            dwellSec = dwell,
            source = source,
            viewerDistance = viewerDistance,
        )
        return gazeState
    }

    private fun releaseDirectHand(reason: String, side: HandSide) {
        logDiag(
            "channel=DIRECT_HAND event=grab_end reason=$reason side=$side target=$grabbedTarget " +
                "targetPos=${fmt(lastTargetPosForDiag)}",
        )
        activeChannel = InputChannel.NONE
        grabbedTarget = null
        grabbingHand = null
        directPosFilter.reset()
        shakeDetector.reset()
    }

    private fun clearFarState() {
        activeChannel = InputChannel.NONE
        grabbedTarget = null
        lockedInteractionKind = null
        farPrevRawDevicePos = null
        farAccumMeterDelta = Vector3.ZERO
        farStartedMoving = false
        farFrameCounter = 0
        farPosFilter.reset()
    }

    private fun pickDirectTarget(
        pinchPos: Vector3,
        targets: List<GrabbableTarget>,
        preselected: InteractTarget?,
    ): GrabbableTarget? {
        val inRange = targets.filter {
            it.enabled && Vector3.distance(pinchPos, it.position) <= it.directRadius
        }
        if (inRange.isEmpty()) return null
        if (preselected != null) {
            inRange.firstOrNull { it.target == preselected }?.let { return it }
        }
        return inRange.minByOrNull { Vector3.distance(pinchPos, it.position) }
    }

    private fun pickHoverTarget(
        samples: List<HandSample>,
        targets: List<GrabbableTarget>,
    ): InteractTarget? {
        var bestTarget: InteractTarget? = null
        var bestDist = Float.POSITIVE_INFINITY
        for (sample in samples) {
            for (t in targets) {
                if (!t.enabled) continue
                val d = Vector3.distance(sample.pinchPos, t.position)
                if (d <= t.directRadius + HOVER_EXTRA_RADIUS_M && d < bestDist) {
                    bestDist = d
                    bestTarget = t.target
                }
            }
        }
        return bestTarget
    }

    private fun pickGeometricGazeTarget(
        origin: Vector3,
        dir: Vector3,
        targets: List<GrabbableTarget>,
        coneHalfAngleDeg: Float,
    ): InteractTarget? {
        val cosCone = cos(coneHalfAngleDeg * PI / 180.0).toFloat()
        var bestTarget: InteractTarget? = null
        var bestScore = Float.POSITIVE_INFINITY

        for (t in targets) {
            if (!t.enabled) continue
            val oc = t.position - origin
            val proj = Vector3.dot(oc, dir)
            if (proj <= 0.02f || proj > RAY_MAX_DISTANCE_M) continue

            val ocLen = oc.length()
            if (ocLen < 1e-4f) continue
            val perpSq = (ocLen * ocLen - proj * proj).coerceAtLeast(0f)
            val perp = sqrt(perpSq)

            val hitBySphere = perp <= t.gazeRadius
            val hitByCone = coneHalfAngleDeg > 0f && (proj / ocLen) >= cosCone
            if (hitBySphere || hitByCone) {
                // Prioritize closer perpendicular distance (tighter aim), tie-break by depth
                val score = perp + proj * 0.08f
                if (score < bestScore) {
                    bestScore = score
                    bestTarget = t.target
                }
            }
        }
        return bestTarget
    }

    private fun toHandSample(
        side: HandSide,
        pose: HandPose?,
        pinch: HandPinch?,
        toScenePos: (Vector3) -> Vector3,
        toSceneRot: (Quat) -> Quat,
    ): HandSample? {
        if (pinch == null && pose == null) return null
        val thumb = pose?.joint(HandJoint.Index.THUMB_TIP)?.position?.takeIf { it.isFinite() }?.let(toScenePos)
        val index = pose?.joint(HandJoint.Index.INDEX_TIP)?.position?.takeIf { it.isFinite() }?.let(toScenePos)

        val rawPinchPos = pinch?.pinchPose?.position?.takeIf { it.isFinite() }?.let(toScenePos)
        val rawPinchRot = pinch?.pinchPose?.rotation?.takeIf { it.isFinite() }?.let(toSceneRot)?.normalize()

        val fallbackMid = if (thumb != null && index != null) {
            (thumb + index) * 0.5f
        } else {
            pose?.joint(HandJoint.Index.PALM)?.position?.takeIf { it.isFinite() }?.let(toScenePos)
        }
        val pinchPos = rawPinchPos ?: fallbackMid ?: return null
        val pinchRot = rawPinchRot ?: Quat.identity()
        return HandSample(
            side = side,
            pinchPos = pinchPos,
            pinchRot = pinchRot,
            pinchValue = pinch?.pinchValue ?: 0f,
            pinchReady = pinch?.isReady ?: false,
            thumbTip = thumb,
            indexTip = index,
        )
    }

    private fun clampStep(delta: Vector3, maxMeters: Float): Vector3 {
        val len = delta.length()
        if (!len.isFinite() || len <= 0f) return Vector3.ZERO
        return if (len > maxMeters) delta * (maxMeters / len) else delta
    }

    private fun Vector3.normalizeSafe(fallback: Vector3): Vector3 {
        val len = length()
        return if (len.isFinite() && len > 1e-5f) this / len else fallback
    }

    private fun yawDegFromQuat(q: Quat): Float {
        // Right-handed Y-up yaw of forward vector (-Z) projected onto XZ
        val fwd = q.rotateVector(FORWARD_DIR)
        return (atan2(-fwd.x.toDouble(), -fwd.z.toDouble()) * 180.0 / PI).toFloat()
    }

    private fun normalizeAngleDeg(deg: Float): Float {
        var d = deg % 360f
        if (d > 180f) d -= 360f
        if (d < -180f) d += 360f
        return d
    }

    private fun fmt(v: Vector3?): String = if (v == null) {
        "null"
    } else {
        "(${"%.3f".format(v.x)},${"%.3f".format(v.y)},${"%.3f".format(v.z)})"
    }

    private fun logDiag(message: String) {
        onLog("OTG_DIAG $message")
    }

    companion object {
        val FORWARD_DIR = Vector3(0f, 0f, -1f)

        const val PINCH_ENTER_VALUE = 0.68f
        const val PINCH_EXIT_VALUE = 0.36f
        const val PINCH_ENTER_DIST_M = 0.028f
        const val PINCH_EXIT_DIST_M = 0.048f
        const val PINCH_RELEASE_FRAMES = 3
        const val TRACKING_LOSS_RELEASE_SEC = 0.300

        const val HOVER_EXTRA_RADIUS_M = 0.055f
        const val FAR_START_DEADZONE_M = 0.003f
        const val MAX_STEP_METERS = 0.12f
        const val REFERENCE_DISTANCE_M = 0.65f
        const val GLOBE_YAW_DEG_PER_METER = 220f

        const val EYE_FRESHNESS_SEC = 0.250
        const val BLINK_GRACE_SEC = 0.180
        const val HMD_CONE_HALF_ANGLE_DEG = 9.0f
        const val RAY_MAX_DISTANCE_M = 3.0f

        private const val DEFAULT_VIEWER_DISTANCE_M = 0.65f
        private const val DEFAULT_DT_SEC = 1f / 90f
        private const val DIAG_THROTTLE_FRAMES = 10
    }
}

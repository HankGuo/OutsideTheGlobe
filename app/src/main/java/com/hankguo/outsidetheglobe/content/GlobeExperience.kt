package com.hankguo.outsidetheglobe.content

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.os.SystemClock
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.hankguo.outsidetheglobe.input.ManipulationRig
import com.hankguo.outsidetheglobe.scene.DEFAULT_FLOOR_Y
import com.hankguo.outsidetheglobe.scene.DEFAULT_TABLE_ANCHOR
import com.hankguo.outsidetheglobe.scene.DioramaSceneRig
import com.hankguo.outsidetheglobe.scene.buildInitialScene
import com.hankguo.outsidetheglobe.scene.loadSceneAssets
import com.hankguo.outsidetheglobe.scene.updateSceneFrame
import com.hankguo.outsidetheglobe.spatial.AnchorSystem
import com.hankguo.outsidetheglobe.world.DayPeriod
import com.hankguo.outsidetheglobe.world.InteractTarget
import com.hankguo.outsidetheglobe.world.SnowGlobeWorld
import com.hankguo.outsidetheglobe.world.SpreadDirection
import com.hankguo.outsidetheglobe.world.WorldStore
import com.hankguo.outsidetheglobe.world.WorldViewMode
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.DataProvider
import com.pico.spatial.tracking.eye.EyeTrackingProvider
import com.pico.spatial.tracking.hand.HandTrackingProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs

private const val LOG_TAG = "OutsideTheGlobe"
private const val SPATIAL_DATA_PERMISSION = "com.picovr.permission.SPATIAL_DATA"
private const val HAND_TRACKING_PERMISSION = "com.picovr.permission.HAND_TRACKING"
private const val EYE_TRACKING_PERMISSION = "com.picovr.permission.EYE_TRACKING"
private const val RESOURCE_MAP_CLASS =
    "com.pico.spatial.foundation.extensions.spatial.resource.ResourceIdToAdapterMap"

private const val BRING_CLOSE_REVERSAL_M = 0.34f
private const val BRING_CLOSE_COOLDOWN_SEC = 3.0

// Ensures beginNewVisit runs at most once per fresh process launch (not mid-session recompositions).
private val freshProcessVisitConsumed = AtomicBoolean(false)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun GlobeExperience() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val store = remember { WorldStore(context) }
    val world = remember {
        SnowGlobeWorld(
            initialDayPeriod = DayPeriod.fromHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY)),
        )
    }
    val rig = remember { DioramaSceneRig() }
    val manip = remember {
        ManipulationRig(onLog = { msg -> Log.i(LOG_TAG, msg) })
    }
    val anchorSystem = remember {
        AnchorSystem(
            store = store,
            scope = scope,
            enableMeshRefinement = false,
            onLog = { msg -> Log.i(LOG_TAG, msg) },
        )
    }
    val hmdProvider = remember { HMDTrackingProvider() }
    val handProvider = remember { HandTrackingProvider() }
    val eyeProvider = remember { EyeTrackingProvider() }

    var pixelDeltaConverter by remember { mutableStateOf<((Vector3) -> Vector3)?>(null) }
    var uiTick by remember { mutableIntStateOf(0) }
    var handActive by remember { mutableStateOf(false) }
    var eyeActive by remember { mutableStateOf(false) }
    var eyeRequested by remember { mutableStateOf(false) }
    var showRecallPrompt by remember { mutableStateOf(false) }
    val panelSize = panelSize(236.dp, Dp.Unspecified)

    // Restore persisted snapshot once and advance visit count only on a real fresh process launch.
    remember {
        val saved = store.load()
        val savedCollection = store.loadCollectionIds()
        if (saved != null) {
            world.restore(saved, savedCollection)
        }
        val isFreshLaunch = freshProcessVisitConsumed.compareAndSet(false, true)
        if (isFreshLaunch && saved?.awakened == true) {
            val period = DayPeriod.fromHour(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
            world.beginNewVisit(period)
            store.save(world)
        }
        Log.i(
            LOG_TAG,
            "RESTORE_EVENT awakened=${world.awakened} discovered=${world.discoveredCount} " +
                "collection=${world.collectionIds.size} visit=${world.visitCount} " +
                "freshLaunch=$isFreshLaunch mood=${world.mood.id} " +
                "spread=${world.spreadDirection.id} view=${world.viewMode}",
        )
        true
    }

    fun tryStartHandProvider(reason: String) {
        if (handActive) return
        val granted = ContextCompat.checkSelfPermission(context, HAND_TRACKING_PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            Log.i(LOG_TAG, "HAND_EVENT support=WITHOUT_PERMISSION reason=$reason state=${handProvider.state}")
            return
        }
        runCatching {
            val support = handProvider.supportState
            if (support == DataProvider.SupportState.SUPPORTED) {
                val result = handProvider.start()
                handActive = true
                Log.i(LOG_TAG, "HAND_EVENT support=$support start=$result reason=$reason state=${handProvider.state}")
            } else {
                Log.i(LOG_TAG, "HAND_EVENT support=$support reason=$reason state=${handProvider.state}")
            }
        }.onFailure { err ->
            Log.w(LOG_TAG, "HAND_EVENT unavailable reason=$reason msg=${err.message}")
        }
    }

    fun requestSpatialPermission() {
        val missing = buildList {
            if (ContextCompat.checkSelfPermission(context, SPATIAL_DATA_PERMISSION) !=
                PackageManager.PERMISSION_GRANTED
            ) add(SPATIAL_DATA_PERMISSION)
            if (ContextCompat.checkSelfPermission(context, HAND_TRACKING_PERMISSION) !=
                PackageManager.PERMISSION_GRANTED
            ) add(HAND_TRACKING_PERMISSION)
        }
        if (missing.isEmpty()) return
        store.markSpatialPermissionRequested()
        context.findActivity()?.let { activity ->
            runCatching {
                ActivityCompat.requestPermissions(activity, missing.toTypedArray(), 1001)
            }
        }
    }

    fun tryStartEyeProvider(reason: String) {
        val granted = ContextCompat.checkSelfPermission(context, EYE_TRACKING_PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
        if (!granted) {
            Log.i(LOG_TAG, "EYE_EVENT action=not_granted reason=$reason")
            return
        }
        val support = runCatching { eyeProvider.supportState }.getOrNull()
        if (support != DataProvider.SupportState.SUPPORTED) {
            eyeActive = false
            eyeRequested = false
            Log.i(LOG_TAG, "EYE_EVENT action=unsupported support=$support reason=$reason")
            return
        }
        runCatching {
            val result = eyeProvider.start()
            eyeActive = true
            Log.i(LOG_TAG, "EYE_EVENT action=started reason=$reason result=$result state=${eyeProvider.state}")
        }.onFailure { err ->
            eyeActive = false
            eyeRequested = false
            Log.w(LOG_TAG, "EYE_EVENT action=start_failed reason=$reason msg=${err.message}")
        }
        uiTick++
    }

    fun setEyeEnabled(enabled: Boolean) {
        if (!enabled) {
            eyeRequested = false
            eyeActive = false
            runCatching { eyeProvider.stop() }
            Log.i(LOG_TAG, "EYE_EVENT action=disabled")
            uiTick++
            return
        }
        eyeRequested = true
        if (ContextCompat.checkSelfPermission(context, EYE_TRACKING_PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            tryStartEyeProvider("user_toggle")
        } else {
            store.markEyePermissionRequested()
            context.findActivity()?.let { activity ->
                runCatching {
                    ActivityCompat.requestPermissions(activity, arrayOf(EYE_TRACKING_PERMISSION), 1002)
                }
            }
            Log.i(LOG_TAG, "EYE_EVENT action=permission_requested")
        }
        uiTick++
    }

    fun currentHmdScenePose(): Pair<Vector3, Vector3>? {
        val data = runCatching { hmdProvider.latestData }.getOrNull() ?: return null
        val pose = data.hmdPose
        val pos = runCatching { rig.sceneRoot.convertPositionFrom(pose.position, null) }
            .getOrNull()?.takeIf { it.isFinite() && it.y > 0.35f } ?: return null
        val rot = runCatching { rig.sceneRoot.convertRotationFrom(pose.rotation, null) }
            .getOrNull()?.takeIf { it.isFinite() }?.normalize() ?: return null
        val fwd = rot.rotateVector(Vector3(0f, 0f, -1f))
        return pos to Vector3(fwd.x, 0f, fwd.z)
    }

    fun recenterOnViewer() {
        requestSpatialPermission()
        val hmd = currentHmdScenePose()
        val hmdPos = hmd?.first ?: Vector3(0f, 1.44f, 0f)
        val hmdFwdXZ = hmd?.second ?: Vector3(0f, 0f, -1f)
        anchorSystem.resetAnchor(hmdPos, hmdFwdXZ) { fallback, floorY ->
            rig.planeFound = false
            rig.worldPlacementActive = false
            rig.targetAnchor = fallback.position
            rig.currentAnchor = fallback.position
            rig.targetAnchorYawDeg = fallback.yawDeg
            rig.currentAnchorYawDeg = fallback.yawDeg
            rig.tableExtents = fallback.extents
            rig.targetFloorY = floorY
            rig.currentFloorY = floorY
            showRecallPrompt = false
        }
        uiTick++
    }

    fun onPrimaryAction() {
        when {
            !world.awakened -> world.wakeUp("panel")
            world.viewMode == WorldViewMode.INSIDE_GLOBE -> world.toggleReversal()
            world.isReversalUnlocked && !world.discoveredIds.contains("reversal_heart") ->
                world.toggleReversal()
            else -> {
                val nextSecret = world.availableSecrets().firstOrNull { !world.discoveredIds.contains(it.id) }
                if (nextSecret != null) {
                    if (nextSecret.target == InteractTarget.SECRET_HEART && world.isReversalUnlocked) {
                        world.toggleReversal()
                    } else {
                        world.discoverSecret(nextSecret.id, "gentle_assist")
                    }
                } else {
                    world.applyShake(0.85f)
                }
            }
        }
        uiTick++
    }

    DisposableEffect(Unit) {
        world.eventListener = { event ->
            Log.i(
                LOG_TAG,
                "WORLD_EVENT seq=${event.sequence} action=${event.action} " +
                    "awakened=${event.awakened} stage=${event.overflowStage} " +
                    "discovered=${event.discoveredCount} mood=${event.mood.id} " +
                    "spread=${event.spreadDirection.id} view=${event.viewMode} " +
                    "detail=${event.detail}",
            )
            when (event.action) {
                "wake_up", "shake", "globe_tap" -> rig.audio.playShakeChime()
                "secret_discovered" -> rig.audio.playSecretChime()
                "mood_changed", "spread_changed" -> rig.audio.playMoodShift()
                "view_mode_changed" -> rig.audio.playBloomChord()
            }
            store.save(world)
            uiTick++
        }

        val hasSpatialPerm = ContextCompat.checkSelfPermission(
            context,
            SPATIAL_DATA_PERMISSION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasSpatialPerm && !store.hasRequestedSpatialPermission()) {
            requestSpatialPermission()
        }

        // Safely start HMD & Hand providers (zero crashes on unsupported emulator runtimes)
        runCatching {
            val support = hmdProvider.supportState
            if (support == DataProvider.SupportState.SUPPORTED) {
                val result = hmdProvider.start()
                Log.i(LOG_TAG, "HMD_EVENT support=$support start=$result state=${hmdProvider.state}")
            } else {
                Log.i(LOG_TAG, "HMD_EVENT support=$support state=${hmdProvider.state}")
            }
        }.onFailure { err ->
            Log.w(LOG_TAG, "HMD_EVENT unavailable msg=${err.message}")
        }

        tryStartHandProvider("startup")

        // Auto-start eye tracking only if already granted; otherwise seamless HMD cone fallback.
        if (ContextCompat.checkSelfPermission(context, EYE_TRACKING_PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            eyeRequested = true
            tryStartEyeProvider("auto_granted")
        } else {
            Log.i(LOG_TAG, "EYE_EVENT action=hmd_fallback_ready")
        }

        rig.worldPlacementActive = store.anchorHasPlane()

        anchorSystem.start(
            toScenePos = { external -> rig.sceneRoot.convertPositionFrom(external, null) },
            toWorldPos = { local -> rig.sceneRoot.convertPositionTo(local, null) },
            hmdPoseProvider = ::currentHmdScenePose,
            onPlacement = { candidate ->
                rig.targetAnchor = candidate.position
                rig.targetAnchorYawDeg = candidate.yawDeg
                rig.tableExtents = candidate.extents
                rig.planeFound = anchorSystem.planeFound
                rig.worldPlacementActive = anchorSystem.worldPlacementActive
            },
            onFloorHeight = { y ->
                rig.targetFloorY = y
            },
        )

        onDispose {
            anchorSystem.stop()
            manip.reset()
            store.save(world)
            runCatching { eyeProvider.stop() }
            runCatching { handProvider.stop() }
            runCatching { hmdProvider.stop() }
            rig.destroyAll()
            world.eventListener = null
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    manip.reset()
                    world.releaseGlobe()
                    store.save(world)
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (!handActive) {
                        tryStartHandProvider("on_resume")
                    }
                    if (eyeRequested && !eyeActive) {
                        tryStartEyeProvider("on_resume")
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        val startedAt = SystemClock.elapsedRealtime()
        withContext(Dispatchers.IO) {
            Class.forName(RESOURCE_MAP_CLASS)
        }
        if (!rig.ready && !rig.disposed) {
            buildInitialScene(rig)
            rig.ready = true
        }
        Log.i(LOG_TAG, "RESOURCE_MAP_READY elapsedMs=${SystemClock.elapsedRealtime() - startedAt}")
    }

    LaunchedEffect(Unit) {
        while (!rig.ready && !rig.disposed) withFrameNanos { }
        if (!rig.disposed) {
            loadSceneAssets(rig)
        }
    }

    // Unified 90fps frame loop: polls latestData (NEVER unbuffered dataFlow.collect!)
    LaunchedEffect(Unit) {
        var lastFrameNs = 0L
        var lastEyePermPollMs = 0L
        var lastRecallCheckMs = 0L
        var initialPlacementDone = false
        var lastBringCloseReversalSec = Double.NEGATIVE_INFINITY
        var prevGrabbedTarget: InteractTarget? = null

        while (true) {
            withFrameNanos { frameNs ->
                val nowMs = SystemClock.elapsedRealtime()
                val nowSec = frameNs / 1_000_000_000.0
                val dt = if (lastFrameNs == 0L) 1f / 90f else {
                    ((frameNs - lastFrameNs) / 1_000_000_000f).coerceIn(0f, 0.05f)
                }
                lastFrameNs = frameNs

                if (nowMs - lastEyePermPollMs > 600L) {
                    lastEyePermPollMs = nowMs
                    if (!handActive && ContextCompat.checkSelfPermission(context, HAND_TRACKING_PERMISSION) ==
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        tryStartHandProvider("permission_poll")
                    }
                    if (eyeRequested && !eyeActive && ContextCompat.checkSelfPermission(context, EYE_TRACKING_PERMISSION) ==
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        tryStartEyeProvider("permission_poll")
                    }
                }

                val hmdData = runCatching { hmdProvider.latestData }.getOrNull()
                val handData = runCatching { handProvider.latestData }.getOrNull()
                val eyeData = if (eyeActive) runCatching { eyeProvider.latestData }.getOrNull() else null

                if (rig.ready && !rig.disposed) {
                    // Seat initial fallback placement relative to viewer pose before any table plane arrives
                    if (!initialPlacementDone && !rig.planeFound && !rig.worldPlacementActive && hmdData != null) {
                        currentHmdScenePose()?.let { (hmdPos, hmdFwdXZ) ->
                            val fallback = AnchorSystem.computeErgonomicFallback(hmdPos, hmdFwdXZ)
                            val floorY = AnchorSystem.computeFallbackFloorY(hmdPos)
                            rig.targetAnchor = fallback.position
                            rig.currentAnchor = fallback.position
                            rig.targetAnchorYawDeg = fallback.yawDeg
                            rig.currentAnchorYawDeg = fallback.yawDeg
                            rig.tableExtents = fallback.extents
                            rig.targetFloorY = floorY
                            rig.currentFloorY = floorY
                            initialPlacementDone = true
                            Log.i(
                                LOG_TAG,
                                "ANCHOR_EVENT action=initial_fallback pos=${fallback.position} " +
                                    "floorY=${"%.3f".format(floorY)}",
                            )
                        }
                    }

                    val toAnchorPos: (Vector3) -> Vector3 = { p -> rig.anchorRoot.convertPositionFrom(p, null) }
                    val toAnchorRot: (com.pico.spatial.core.math.Quat) -> com.pico.spatial.core.math.Quat =
                        { q -> rig.anchorRoot.convertRotationFrom(q, null) }

                    val targets = rig.refreshGrabbableTargets(world)
                    val gaze = manip.updateGaze(
                        scene = rig.sceneRoot.scene,
                        eyeData = eyeData,
                        eyeActive = eyeActive,
                        hmdData = hmdData,
                        targets = targets,
                        entityToTarget = rig::targetFor,
                        toScenePos = toAnchorPos,
                        toSceneRot = toAnchorRot,
                        dtSec = dt,
                        nowSec = nowSec,
                        rayReferenceEntity = rig.anchorRoot,
                    )

                    val out = manip.updateDirectHands(
                        handData = handData,
                        targets = targets,
                        toScenePos = toAnchorPos,
                        toSceneRot = toAnchorRot,
                        dtSec = dt,
                        nowSec = nowSec,
                    )

                    // Viewer position in anchorRoot-local space (for walk-behind bakery discovery & recall)
                    hmdData?.hmdPose?.position?.takeIf { it.isFinite() }?.let { rawHmdPos ->
                        runCatching { toAnchorPos(rawHmdPos) }.getOrNull()?.let { viewerLocal ->
                            world.updateViewerPosition(viewerLocal)
                        }
                        if (nowMs - lastRecallCheckMs > 500L) {
                            lastRecallCheckMs = nowMs
                            runCatching { rig.sceneRoot.convertPositionFrom(rawHmdPos, null) }
                                .getOrNull()?.let { hmdScene ->
                                    val recall = AnchorSystem.needsRecallPrompt(rig.currentAnchor, hmdScene)
                                    if (recall != showRecallPrompt) {
                                        showRecallPrompt = recall
                                    }
                                }
                        }
                    }

                    // Route manipulation outputs into SnowGlobeWorld
                    if (out.tappedTarget != null) {
                        world.pinchTarget(out.tappedTarget)
                    }
                    if (out.shakeIntensity > 0.05f) {
                        world.applyShake(out.shakeIntensity)
                    }
                    if (out.globePos != null || abs(out.globeYawDeltaDeg) > 0.01f) {
                        val nextOffset = out.globePos?.let { p ->
                            Vector3(p.x, p.y - 0.230f, p.z)
                        } ?: world.globeOffset
                        world.setGlobePose(nextOffset, world.globeYawDeg + out.globeYawDeltaDeg)
                    }
                    if (out.lanternPos != null) {
                        world.moveLanternTo(out.lanternPos, dt)
                    }
                    if (prevGrabbedTarget == InteractTarget.GLOBE && out.grabbedTarget != InteractTarget.GLOBE) {
                        world.releaseGlobe()
                    }
                    prevGrabbedTarget = out.grabbedTarget

                    // Bring-globe-close organic trigger for Scale Reversal
                    if (out.grabbedTarget == InteractTarget.GLOBE &&
                        world.isReversalUnlocked &&
                        world.viewMode == WorldViewMode.TABLETOP &&
                        gaze.viewerDistance < BRING_CLOSE_REVERSAL_M &&
                        nowSec - lastBringCloseReversalSec > BRING_CLOSE_COOLDOWN_SEC
                    ) {
                        lastBringCloseReversalSec = nowSec
                        world.toggleReversal()
                    }

                    world.updateGaze(gaze.target, dt, gaze.viewerDistance)
                    world.advanceFrame(dt)
                    updateSceneFrame(
                        rig = rig,
                        world = world,
                        gazedTarget = gaze.target,
                        hoveredTarget = out.hoveredTarget,
                        dtSec = dt,
                    )
                }
            }
        }
    }

    SpatialView(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectSpatialTapGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                ) { tap ->
                    val hit = rig.targetFor(tap.targetEntity)
                    val nowSec = SystemClock.elapsedRealtimeNanos() / 1_000_000_000.0
                    val resolved = manip.onFarTap(tap, hit, nowSec)
                    Log.i(
                        LOG_TAG,
                        "INPUT_EVENT action=tap hit=$hit resolved=$resolved kind=${tap.interactionKind}",
                    )
                    if (resolved != null) {
                        uiTick++
                    }
                }
            }
            .pointerInput(Unit) {
                detectSpatialDragGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                    onDragStart = { _, value ->
                        val hit = rig.targetFor(value.targetEntity)
                        val nowSec = SystemClock.elapsedRealtimeNanos() / 1_000_000_000.0
                        val targets = rig.refreshGrabbableTargets(world)
                        manip.onFarDragStart(
                            value = value,
                            hitTarget = hit,
                            targets = targets,
                            nowSec = nowSec,
                            toAnchorPos = { p -> rig.anchorRoot.convertPositionFrom(p, null) },
                        )
                    },
                    onDrag = { value ->
                        val converter = pixelDeltaConverter ?: { Vector3.ZERO }
                        manip.onFarDrag(
                            value = value,
                            pixelDeltaToMeters = converter,
                            dtSec = 1f / 90f,
                            toAnchorPos = { p -> rig.anchorRoot.convertPositionFrom(p, null) },
                        )
                    },
                    onDragEnd = { _ ->
                        val nowSec = SystemClock.elapsedRealtimeNanos() / 1_000_000_000.0
                        manip.onFarDragEnd(nowSec)
                        world.releaseGlobe()
                        uiTick++
                    },
                    onDragCancel = {
                        manip.onFarDragCancel()
                        world.releaseGlobe()
                    },
                )
            },
        attachments = {
            AttachmentPanel(
                id = "winter_pill",
                size = panelSize,
                alignment = AttachmentPanelComponent.Alignment.CENTER_LEFT,
            ) {
                val pillState = remember(uiTick, eyeActive, showRecallPrompt) {
                    PillUiState.from(world, eyeActive, showRecallPrompt)
                }
                WinterDiegeticPill(
                    state = pillState,
                    onPrimary = ::onPrimaryAction,
                    onRecall = ::recenterOnViewer,
                    onCycleMood = {
                        world.cycleMood()
                        uiTick++
                    },
                    onCycleSpread = {
                        world.cycleSpread()
                        uiTick++
                    },
                    onToggleReversal = {
                        world.toggleReversal()
                        uiTick++
                    },
                    onRecenter = ::recenterOnViewer,
                    onToggleEye = { setEyeEnabled(!eyeActive && !eyeRequested) },
                    onFreshTour = {
                        world.startFreshVisitorTour()
                        uiTick++
                    },
                )
            }
        },
    ) { content, attachments ->
        // Convert view pixel delta ONCE into pure meter magnitude (no double rotation;
        // ManipulationRig projects onto cameraRight/cameraUp already in anchorRoot space).
        pixelDeltaConverter = { delta ->
            content.convertSize(
                delta,
                ViewCoordinateSpace.Local,
                content.localSpatialCoordinateSpace,
            )
        }
        content.addEntity(rig.sceneRoot)
        attachments.entity("winter_pill")?.let { panel ->
            rig.storyPanel = panel
            content.addEntity(panel)
        }
    }
}

private data class PillUiState(
    val visitCount: Int,
    val whisper: String,
    val statusLine: String,
    val primaryLabel: String,
    val moodShort: String,
    val spreadShort: String,
    val reversalUnlocked: Boolean,
    val inReversal: Boolean,
    val eyeActive: Boolean,
    val showRecall: Boolean,
) {
    companion object {
        fun from(world: SnowGlobeWorld, eyeActive: Boolean, showRecall: Boolean): PillUiState {
            val shortSpread = when (world.spreadDirection) {
                SpreadDirection.LEFT_TABLE -> "左桌"
                SpreadDirection.WRAP_ROOM -> "环绕"
                SpreadDirection.RIGHT_TABLE -> "右桌"
            }
            val hasMoreAvailable = world.availableSecrets().any { !world.discoveredIds.contains(it.id) }
            val primaryLabel = when {
                !world.awakened -> "唤醒雪球"
                world.viewMode == WorldViewMode.INSIDE_GLOBE -> "回到桌面微缩"
                world.isReversalUnlocked && !world.discoveredIds.contains("reversal_heart") -> "进入球内反转"
                hasMoreAvailable -> "探寻下一处微光"
                else -> "轻摇雪球"
            }
            val totalGoal = if (world.visitCount >= 2) 8 else 6
            val statusSuffix = when {
                world.viewMode == WorldViewMode.INSIDE_GLOBE -> " · 球内视角"
                world.isReversalUnlocked -> " · 反转已解锁"
                else -> ""
            }
            return PillUiState(
                visitCount = world.visitCount,
                whisper = world.whisperCopy(),
                statusLine = "✦ ${world.discoveredCount}/$totalGoal$statusSuffix · ${world.mood.label} · $shortSpread",
                primaryLabel = primaryLabel,
                moodShort = world.mood.label.take(2),
                spreadShort = shortSpread,
                reversalUnlocked = world.isReversalUnlocked,
                inReversal = world.viewMode == WorldViewMode.INSIDE_GLOBE,
                eyeActive = eyeActive,
                showRecall = showRecall,
            )
        }
    }
}

@Composable
private fun WinterDiegeticPill(
    state: PillUiState,
    onPrimary: () -> Unit,
    onRecall: () -> Unit,
    onCycleMood: () -> Unit,
    onCycleSpread: () -> Unit,
    onToggleReversal: () -> Unit,
    onRecenter: () -> Unit,
    onToggleEye: () -> Unit,
    onFreshTour: () -> Unit,
) {
    val shape = RoundedCornerShape(20.dp)

    Column(
        modifier = Modifier
            .width(236.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xC810242C), Color(0xB409171E)),
                ),
            )
            .border(1.dp, Color(0x52DCEAF4), shape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp),
    ) {
        // Tiny poetic header + optional returning-visitor badge
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "一颗装不下客厅的雪球",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFEBD08B),
            )
            if (state.visitCount >= 2) {
                Text(
                    "第 ${state.visitCount} 次冬夜",
                    fontSize = 10.sp,
                    color = Color(0xFF9DD7E2),
                )
            }
        }

        // 1-line live poetic whisper copy
        Text(
            state.whisper,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = Color(0xFFF6F4EC),
            lineHeight = 17.sp,
        )

        // Star-bead discovery indicator + active mood/spread subtitle
        Text(
            state.statusLine,
            fontSize = 11.sp,
            color = Color(0xFFB3D7E2),
        )

        if (state.showRecall) {
            Button(
                onClick = onRecall,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text("唤回雪球", fontSize = 12.sp, color = Color(0xFFFFFCF3))
            }
        }

        // Context primary pill button
        Button(
            onClick = onPrimary,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(999.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(state.primaryLabel, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFFFFCF3))
        }

        // Row 1: Mood / Spread / Reversal
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Button(
                onClick = onCycleMood,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Text("光色:${state.moodShort}", fontSize = 10.sp)
            }
            Button(
                onClick = onCycleSpread,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Text("蔓延:${state.spreadShort}", fontSize = 10.sp)
            }
            if (state.reversalUnlocked) {
                Button(
                    onClick = onToggleReversal,
                    modifier = Modifier.weight(0.76f),
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                ) {
                    Text(if (state.inReversal) "出球" else "反转", fontSize = 10.sp)
                }
            }
        }

        // Row 2: Recenter / Eye / Fresh visitor tour
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Button(
                onClick = onRecenter,
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Text("重定桌面", fontSize = 10.sp)
            }
            Button(
                onClick = onToggleEye,
                modifier = Modifier.weight(0.85f),
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Text(if (state.eyeActive) "眼动:开" else "眼动", fontSize = 10.sp)
            }
            Button(
                onClick = onFreshTour,
                modifier = Modifier.weight(0.85f),
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
            ) {
                Text("初见", fontSize = 10.sp)
            }
        }
    }
}

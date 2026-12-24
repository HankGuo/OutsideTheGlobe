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
import com.pico.spatial.core.ecs.AttachmentPanelComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ViewCoordinateSpace
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import com.pico.spatial.sense.world.WorldTrackingManager
import com.pico.spatial.sense.world.WorldTrackingResult
import com.pico.spatial.tracking.eye.EyeTrackingProvider
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.content.panelSize
import com.pico.spatial.ui.foundation.gesture.SpatialDragValue
import com.pico.spatial.ui.foundation.gesture.data.InteractionKind
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

private const val LOG_TAG = "OutsideTheGlobe"
private const val SPATIAL_DATA_PERMISSION = "com.picovr.permission.SPATIAL_DATA"
private const val EYE_TRACKING_PERMISSION = "com.picovr.permission.EYE_TRACKING"
private const val RESOURCE_MAP_CLASS =
    "com.pico.spatial.foundation.extensions.spatial.resource.ResourceIdToAdapterMap"

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
fun GlobeExperience() {
    val context = LocalContext.current
    var dragDeltaConverter by remember { mutableStateOf<((Vector3) -> Vector3)?>(null) }
    var dragSessionTarget by remember { mutableStateOf<DragTarget?>(null) }
    var dragInteractionKind by remember { mutableStateOf<InteractionKind?>(null) }
    var dragDevicePosition by remember { mutableStateOf<Vector3?>(null) }
    var dragDisplacement by remember { mutableStateOf(Vector3.ZERO) }
    var dragRawAmount by remember { mutableStateOf(Vector3.ZERO) }
    var dragDeviceDelta by remember { mutableStateOf(Vector3.ZERO) }
    var dragTapCandidate by remember { mutableStateOf<DragTarget?>(null) }
    var lastGlobeTapAt = 0L
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val store = remember { GameStore(context) }
    val game = remember { SnowGlobeGame() }
    val rig = remember { SceneRig() }
    rig.worldPlacementActive = store.anchorHasPlane()
    val eyeProvider = remember { EyeTrackingProvider() }
    var activeAnchorUuid by remember {
        mutableStateOf(runCatching { store.loadAnchorUuid()?.let(UUID::fromString) }.getOrNull())
    }
    var placementGeneration by remember { mutableIntStateOf(0) }
    var uiTick by remember { mutableIntStateOf(0) }
    var eyeRequested by remember { mutableStateOf(false) }
    val panelSize = panelSize(326.dp, Dp.Unspecified)

    remember {
        store.load()?.let { game.restore(it, SystemClock.elapsedRealtime()) }
        Log.i(
            LOG_TAG,
            "RESTORE_EVENT phase=${game.phase} mode=${game.mode} " +
                "chapter=${game.chapterIndex + 1} completed=${game.completedCount} " +
                "ending=${game.ending ?: "NONE"} runs=${game.completedRuns}",
        )
        true
    }

    fun requestSpatialPermission() {
        if (ContextCompat.checkSelfPermission(context, SPATIAL_DATA_PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
        ) return
        store.markSpatialPermissionRequested()
        context.findActivity()?.let { activity ->
            runCatching {
                ActivityCompat.requestPermissions(
                    activity,
                    arrayOf(SPATIAL_DATA_PERMISSION),
                    1001,
                )
            }
        }
    }

    fun createPersistentAnchor() {
        val generation = placementGeneration
        val placement = rig.targetAnchor
        val worldPosition = rig.sceneRoot.convertPositionTo(placement, null)
        scope.launch {
            runCatching {
                when (
                    val result = WorldTrackingManager.createAnchor(
                        worldPosition,
                        EulerAngles(0f, 0f, 0f),
                        "outside-the-globe-room",
                    )
                ) {
                    is WorldTrackingResult.Success -> {
                        val anchor = result.data
                        if (generation != placementGeneration) {
                            if (anchor != null) WorldTrackingManager.removeAnchor(anchor.anchorUUID)
                            return@launch
                        }
                        if (anchor != null) {
                            store.saveAnchorUuid(anchor.anchorUUID.toString(), rig.planeFound)
                            activeAnchorUuid = anchor.anchorUUID
                            rig.worldPlacementActive = rig.planeFound
                            Log.i(
                                LOG_TAG,
                                "ANCHOR_EVENT action=created uuid=${anchor.anchorUUID} " +
                                    "source=${if (rig.planeFound) "PLANE" else "DEFAULT"} position=$placement",
                            )
                        }
                    }
                    is WorldTrackingResult.Error -> {
                        Log.w(LOG_TAG, "ANCHOR_EVENT action=create_failed code=${result.errorCode}")
                    }
                }
            }.onFailure {
                Log.w(LOG_TAG, "ANCHOR_EVENT action=create_unavailable message=${it.message}")
            }
        }
    }

    fun resetAnchor() {
        requestSpatialPermission()
        placementGeneration++
        val oldUuid = activeAnchorUuid
        activeAnchorUuid = null
        store.clearAnchorUuid()
        rig.planeFound = false
        rig.worldPlacementActive = false
        rig.targetAnchor = DEFAULT_TABLE_ANCHOR
        rig.currentAnchor = DEFAULT_TABLE_ANCHOR
        scope.launch {
            oldUuid?.let {
                runCatching { WorldTrackingManager.removeAnchor(it) }
            }
            if (game.phase != GamePhase.DORMANT) createPersistentAnchor()
        }
        Log.i(LOG_TAG, "ANCHOR_EVENT action=reset position=$DEFAULT_TABLE_ANCHOR")
        uiTick++
    }

    fun setEyeEnabled(enabled: Boolean) {
        eyeRequested = enabled
        if (!enabled) {
            runCatching { eyeProvider.stop() }
            rig.eyeEnabled = false
            rig.eyePosition = null
            rig.eyeRotation = null
            Log.i(LOG_TAG, "EYE_EVENT action=disabled")
        } else if (ContextCompat.checkSelfPermission(context, EYE_TRACKING_PERMISSION) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            context.findActivity()?.let { activity ->
                ActivityCompat.requestPermissions(activity, arrayOf(EYE_TRACKING_PERMISSION), 1002)
            }
            Log.i(LOG_TAG, "EYE_EVENT action=permission_requested")
        }
        uiTick++
    }

    DisposableEffect(Unit) {
        game.eventListener = { event ->
            Log.i(
                LOG_TAG,
                "GAME_EVENT seq=${event.sequence} action=${event.action} phase=${event.phase} " +
                    "mode=${event.mode} chapter=${event.chapter} completed=${event.completed} " +
                    "detail=${event.detail}",
            )
            when (event.action) {
                "player_start", "shake_recharge", "memory_revealed", "memory_returned",
                "wrong_drop", "game_failed" -> rig.audio.playShakeChime()
                "chapter_unlocked", "all_memories_restored", "ending_selected" ->
                    rig.audio.playBloomChord()
            }
            store.save(game, SystemClock.elapsedRealtime())
            uiTick++
            if (event.action == "player_start" || event.action == "restart_story") {
                createPersistentAnchor()
            }
        }

        val isSubscribed = AtomicBoolean(true)
        val hasSpatialPerm = ContextCompat.checkSelfPermission(
            context,
            SPATIAL_DATA_PERMISSION,
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasSpatialPerm && !store.hasRequestedSpatialPermission()) {
            requestSpatialPermission()
        }

        var tablePlaneFound = false
        val planeSub = runCatching {
            PlaneTrackingManager.subscribeAnchorUpdate { update ->
                if (!isSubscribed.get() || tablePlaneFound) return@subscribeAnchorUpdate
                if (update.event !in setOf(
                        AnchorUpdate.Event.ADDED,
                        AnchorUpdate.Event.UPDATED,
                        AnchorUpdate.Event.LOADED,
                    )
                ) return@subscribeAnchorUpdate
                val anchor = update.anchor
                val semantic = anchor.semantics
                if (anchor.planeOrientation != PlaneOrientation.HORIZONTAL_UPWARD ||
                    semantic !in setOf(SemanticLabelType.TABLE, SemanticLabelType.UNKNOWN)
                ) return@subscribeAnchorUpdate
                val external = anchor.transform.position
                if (external.x !in -0.45f..0.45f ||
                    external.z !in -1.85f..-0.75f ||
                    external.y !in 0.18f..0.95f
                ) return@subscribeAnchorUpdate
                val position = runCatching {
                    rig.sceneRoot.convertPositionFrom(external, null)
                }.getOrElse {
                    Log.w(LOG_TAG, "ANCHOR_EVENT action=plane_rejected message=${it.message}")
                    return@subscribeAnchorUpdate
                }
                rig.targetAnchor = position
                rig.planeFound = true
                tablePlaneFound = semantic == SemanticLabelType.TABLE
                Log.i(LOG_TAG, "ANCHOR_EVENT action=plane_found semantic=$semantic position=$position")
            }
        }.onFailure { Log.w(LOG_TAG, "PlaneTracking subscribe unavailable: ${it.message}") }
            .getOrNull()
        runCatching { PlaneTrackingManager.start() }
            .onFailure { Log.w(LOG_TAG, "PlaneTracking start skipped: ${it.message}") }

        val worldSub = runCatching {
            WorldTrackingManager.subscribeAnchorUpdate { update ->
                if (!store.anchorHasPlane()) return@subscribeAnchorUpdate
                val expected = activeAnchorUuid ?: return@subscribeAnchorUpdate
                val anchor = update.anchor
                if (!isSubscribed.get() || anchor.anchorUUID != expected ||
                    update.event !in setOf(AnchorUpdate.Event.LOADED, AnchorUpdate.Event.UPDATED)
                ) return@subscribeAnchorUpdate
                val position = runCatching {
                    rig.sceneRoot.convertPositionFrom(anchor.transform.position, null)
                }.getOrElse {
                    Log.w(LOG_TAG, "ANCHOR_EVENT action=world_rejected message=${it.message}")
                    return@subscribeAnchorUpdate
                }
                rig.targetAnchor = position
                rig.worldPlacementActive = store.anchorHasPlane()
                Log.i(LOG_TAG, "ANCHOR_EVENT action=world_updated uuid=$expected position=$position")
            }
        }.getOrNull()
        val savedUuid = activeAnchorUuid
        val loadGeneration = placementGeneration
        if (savedUuid != null && store.anchorHasPlane()) {
            scope.launch {
                runCatching {
                    when (
                        val result = WorldTrackingManager.loadAnchor(arrayOf(savedUuid))
                    ) {
                        is WorldTrackingResult.Success -> {
                            val anchor = result.data?.firstOrNull()
                            if (loadGeneration != placementGeneration || activeAnchorUuid != savedUuid) {
                                return@launch
                            }
                            if (anchor != null) {
                                val position = rig.sceneRoot.convertPositionFrom(
                                    anchor.transform.position,
                                    null,
                                )
                                rig.targetAnchor = position
                                rig.worldPlacementActive = store.anchorHasPlane()
                                Log.i(LOG_TAG, "ANCHOR_EVENT action=loaded uuid=$savedUuid position=$position")
                            } else {
                                Log.w(LOG_TAG, "ANCHOR_EVENT action=load_empty")
                            }
                        }
                        is WorldTrackingResult.Error -> {
                            Log.w(LOG_TAG, "ANCHOR_EVENT action=load_failed code=${result.errorCode}")
                        }
                    }
                }.onFailure {
                    Log.w(LOG_TAG, "ANCHOR_EVENT action=load_unavailable message=${it.message}")
                }
            }
        } else if (savedUuid != null) {
            Log.i(LOG_TAG, "ANCHOR_EVENT action=default_fallback_restored")
        }

        onDispose {
            isSubscribed.set(false)
            runCatching { planeSub?.cancel() }
            runCatching { worldSub?.cancel() }
            runCatching { PlaneTrackingManager.stop() }
            dragSessionTarget = null
            game.cancelDrag()
            store.save(game, SystemClock.elapsedRealtime())
            runCatching { eyeProvider.stop() }
            rig.destroyAll()
            game.eventListener = null
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    game.tick(SystemClock.elapsedRealtime())
                    store.save(game, SystemClock.elapsedRealtime())
                    dragSessionTarget = null
                    game.cancelDrag()
                }
                Lifecycle.Event.ON_RESUME -> game.resumeClock(SystemClock.elapsedRealtime())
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
        if (!rig.disposed) loadSceneAssets(rig)
    }

    LaunchedEffect(Unit) {
        eyeProvider.dataFlow.collect { data ->
            if (!rig.disposed && rig.eyeEnabled) {
                runCatching {
                    rig.eyePosition = rig.sceneRoot.convertPositionFrom(data.eyePose.position, null)
                    rig.eyeRotation = rig.sceneRoot.convertRotationFrom(data.eyePose.rotation, null)
                }.onFailure {
                    rig.eyePosition = null
                    rig.eyeRotation = null
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        var lastFrameNs = 0L
        var lastPermissionCheckMs = 0L
        var lastUiSecond = -1L
        while (true) {
            withFrameNanos { frameNs ->
                val now = SystemClock.elapsedRealtime()
                val dt = if (lastFrameNs == 0L) 0f else
                    ((frameNs - lastFrameNs) / 1_000_000_000f).coerceAtLeast(0f)
                lastFrameNs = frameNs
                if (eyeRequested && !rig.eyeEnabled && now - lastPermissionCheckMs > 500L) {
                    lastPermissionCheckMs = now
                    if (ContextCompat.checkSelfPermission(context, EYE_TRACKING_PERMISSION) ==
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        runCatching {
                            val result = eyeProvider.start()
                            rig.eyeEnabled = true
                            Log.i(LOG_TAG, "EYE_EVENT action=started result=$result")
                            uiTick++
                        }.onFailure {
                            eyeRequested = false
                            Log.w(LOG_TAG, "EYE_EVENT action=unavailable message=${it.message}")
                            uiTick++
                        }
                    }
                }
                game.tick(now)
                val secondsLeft = game.remainingChallengeMs / 1000L
                if (game.isChallengeRunning && secondsLeft != lastUiSecond) {
                    lastUiSecond = secondsLeft
                    uiTick++
                }
                if (rig.ready && !rig.disposed) {
                    game.advanceFrame(dt)
                    updateSceneFrame(rig, game, dt.coerceAtMost(0.05f))
                }
            }
        }
    }

    fun targetFor(entity: Entity?): DragTarget? = when (entity) {
        rig.lanternHitEntity -> DragTarget.LANTERN
        rig.memoryHitEntity -> DragTarget.MEMORY
        rig.musicBoxHitEntity -> DragTarget.MUSIC_BOX
        rig.globeHitEntity -> DragTarget.GLOBE
        else -> null
    }

    fun dragDelta(value: SpatialDragValue): Vector3 {
        if (value.interactionKind == InteractionKind.RayBasedPinch ||
            value.interactionKind == InteractionKind.Pointer
        ) {
            val raw = value.dragAmount
            val delta = Vector3(raw.x, -raw.y, 0f)
            return dragDeltaConverter?.invoke(delta) ?: Vector3.ZERO
        }
        val raw = value.inputDevicePose.rawPosition
        val current = Vector3(raw.x, raw.y, raw.z)
        if (value.interactionKind != dragInteractionKind) {
            dragDevicePosition = current
            dragInteractionKind = value.interactionKind
            Log.i(LOG_TAG, "INPUT_EVENT action=drag_kind_changed kind=${value.interactionKind}")
        }
        val delta = current - (dragDevicePosition ?: current)
        dragDevicePosition = current
        dragDeviceDelta += delta
        return dragDeltaConverter?.invoke(delta) ?: Vector3.ZERO
    }

    fun tapGlobeInput(): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (now - lastGlobeTapAt < 350L) return false
        val accepted = game.tapGlobe(now)
        if (accepted) lastGlobeTapAt = now
        uiTick++
        return accepted
    }

    fun onPrimary() {
        val now = SystemClock.elapsedRealtime()
        when (game.phase) {
            GamePhase.DORMANT, GamePhase.SEEK -> tapGlobeInput()
            GamePhase.RETURN -> game.assistReturn(now)
            GamePhase.WIND -> game.assistWind(now)
            GamePhase.ENDING -> game.startChallenge(now)
            GamePhase.FAILED -> game.retry(now)
            else -> Unit
        }
        uiTick++
    }

    SpatialView(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectSpatialTapGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                ) { tap ->
                    Log.i(
                        LOG_TAG,
                        "INPUT_EVENT action=tap target=${targetFor(tap.targetEntity)} " +
                            "phase=${game.phase} entity=${tap.targetEntity}",
                    )
                    when (tap.targetEntity) {
                        rig.globeHitEntity -> tapGlobeInput()
                        rig.musicBoxHitEntity -> game.assistWind(SystemClock.elapsedRealtime())
                        else -> Unit
                    }
                    uiTick++
                }
            }
            .pointerInput(Unit) {
                detectSpatialDragGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                    onDragStart = { _, value ->
                        val target = targetFor(value.targetEntity)
                        dragInteractionKind = value.interactionKind
                        val accepted = target?.let(game::beginDrag) == true
                        dragSessionTarget = if (accepted) target else null
                        dragTapCandidate = target?.takeIf {
                            it == DragTarget.GLOBE &&
                                (game.phase == GamePhase.DORMANT || game.phase == GamePhase.SEEK)
                        }
                        val raw = value.inputDevicePose.rawPosition
                        dragDevicePosition = Vector3(raw.x, raw.y, raw.z)
                        dragDisplacement = Vector3.ZERO
                        dragRawAmount = Vector3.ZERO
                        dragDeviceDelta = Vector3.ZERO
                        Log.i(
                            LOG_TAG,
                            "INPUT_EVENT action=drag_start target=$target accepted=$accepted " +
                                "phase=${game.phase} kind=${value.interactionKind} device=$raw",
                        )
                    },
                    onDragEnd = { value ->
                        val target = dragSessionTarget
                        val completedDuringDrag = target == DragTarget.MUSIC_BOX &&
                            game.activeDrag == null &&
                            game.lastAction in setOf("chapter_unlocked", "all_memories_restored")
                        val shortTap = target == null && dragTapCandidate == DragTarget.GLOBE &&
                            dragDisplacement.length() <= 0.08f
                        val accepted = when {
                            shortTap -> tapGlobeInput().also {
                                Log.i(LOG_TAG, "INPUT_EVENT action=short_poke_tap accepted=$it")
                            }
                            completedDuringDrag -> true
                            else -> target?.let { game.endDrag(it, SystemClock.elapsedRealtime()) } == true
                        }
                        Log.i(
                            LOG_TAG,
                            "INPUT_EVENT action=drag_end target=$target accepted=$accepted " +
                                "completedDuringDrag=$completedDuringDrag displacement=$dragDisplacement " +
                                "raw=$dragRawAmount deviceDelta=$dragDeviceDelta " +
                                "releaseEntity=${value.targetEntity}",
                        )
                        dragSessionTarget = null
                        dragInteractionKind = null
                        dragTapCandidate = null
                        uiTick++
                    },
                    onDragCancel = {
                        Log.i(
                            LOG_TAG,
                            "INPUT_EVENT action=drag_cancel target=$dragSessionTarget " +
                                "displacement=$dragDisplacement",
                        )
                        dragSessionTarget = null
                        dragInteractionKind = null
                        dragTapCandidate = null
                        game.cancelDrag()
                    },
                    onDrag = { value ->
                        dragRawAmount += Vector3(
                            value.dragAmount.x,
                            value.dragAmount.y,
                            value.dragAmount.z,
                        )
                        val delta = dragDelta(value)
                        dragDisplacement += delta
                        when (dragSessionTarget) {
                            DragTarget.LANTERN -> game.dragLanternBy(delta)
                            DragTarget.MEMORY -> game.dragMemoryBy(delta)
                            DragTarget.MUSIC_BOX -> game.windMusicBoxBy(delta)
                            DragTarget.GLOBE -> game.dragGlobeBy(delta)
                            null -> Unit
                        }
                        if (dragSessionTarget == DragTarget.MUSIC_BOX) uiTick++
                    },
                )
            },
        attachments = {
            AttachmentPanel(
                id = "game_dock",
                size = panelSize,
                alignment = AttachmentPanelComponent.Alignment.CENTER_LEFT,
            ) {
                val copy = remember(uiTick) { copyFor(game) }
                SpatialGameDock(
                    copy = copy,
                    game = game,
                    eyeEnabled = rig.eyeEnabled,
                    onPrimary = ::onPrimary,
                    onSeal = { game.chooseEnding(Ending.SEALED, SystemClock.elapsedRealtime()) },
                    onRelease = { game.chooseEnding(Ending.RELEASED, SystemClock.elapsedRealtime()) },
                    onRetryChoice = { game.replayChoice(SystemClock.elapsedRealtime()) },
                    onRestart = { game.restartStory(remix = false, SystemClock.elapsedRealtime()) },
                    onResetAnchor = ::resetAnchor,
                    onToggleEye = { setEyeEnabled(!rig.eyeEnabled && !eyeRequested) },
                )
            }
        },
    ) { content, attachments ->
        dragDeltaConverter = { delta ->
            val spatialDelta = content.convertSize(
                delta,
                ViewCoordinateSpace.Local,
                content.localSpatialCoordinateSpace,
            )
            val sceneOrigin = rig.sceneRoot.convertPositionFrom(Vector3.ZERO, null)
            val sceneEndpoint = rig.sceneRoot.convertPositionFrom(spatialDelta, null)
            sceneEndpoint - sceneOrigin
        }
        content.addEntity(rig.sceneRoot)
        attachments.entity("game_dock")?.let { panel ->
            rig.storyPanel = panel
            content.addEntity(panel)
        }
    }
}

@Composable
private fun SpatialGameDock(
    copy: GameCopy,
    game: SnowGlobeGame,
    eyeEnabled: Boolean,
    onPrimary: () -> Unit,
    onSeal: () -> Unit,
    onRelease: () -> Unit,
    onRetryChoice: () -> Unit,
    onRestart: () -> Unit,
    onResetAnchor: () -> Unit,
    onToggleEye: () -> Unit,
) {
    val shape = RoundedCornerShape(17.dp)
    Column(
        modifier = Modifier
            .width(326.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xD5143033), Color(0xBD0B2529)),
                ),
            )
            .border(1.2.dp, Color(0x80DABD78), shape)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(copy.badge, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFE6C77C))
        Text(copy.title, fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF8F6EE))
        Text(copy.subtitle, fontSize = 16.sp, color = Color(0xFFD1DFE8))

        val timer = when {
            game.mode != GameMode.CHALLENGE -> ""
            (game.phase == GamePhase.ENDING || game.reviewingEnding) && game.bestChallengeMs != null ->
                " · 最佳 ${game.bestChallengeMs!! / 1000}s"
            else -> " · ${game.remainingChallengeMs / 1000}s"
        }
        val wind = if (game.phase == GamePhase.WIND) {
            " · ${(game.musicWind * 100).toInt()}%"
        } else {
            ""
        }
        Text(
            "修复 ${game.completedCount}/3 · ❄ ${game.stability} · 火光 ${game.warmth.toInt()}$timer$wind",
            fontSize = 16.sp,
            color = Color(0xFF9FD7DC),
        )

        copy.primaryAction?.let { label ->
            Button(onClick = onPrimary, modifier = Modifier.fillMaxWidth()) {
                Text(label, fontSize = 16.sp, color = Color(0xFFFFFCF3))
            }
        }

        if (game.phase == GamePhase.CHOICE) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onSeal) { Text("辅助封存", fontSize = 15.sp) }
                Button(onClick = onRelease) { Text("辅助释放", fontSize = 15.sp) }
            }
        }
        if (game.phase == GamePhase.ENDING) {
            Button(onClick = onRetryChoice, modifier = Modifier.fillMaxWidth()) {
                Text("回到最终选择", fontSize = 16.sp)
            }
        }
        if (game.phase == GamePhase.ENDING) {
            Button(onClick = onRestart, modifier = Modifier.fillMaxWidth()) {
                Text("重玩故事", fontSize = 16.sp)
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Button(onClick = onResetAnchor) { Text("重新找桌面", fontSize = 13.sp) }
            Button(onClick = onToggleEye) {
                Text(if (eyeEnabled) "关闭眼动微光" else "启用眼动微光", fontSize = 13.sp)
            }
        }
    }
}

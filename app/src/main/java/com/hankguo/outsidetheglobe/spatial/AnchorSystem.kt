package com.hankguo.outsidetheglobe.spatial

import com.hankguo.outsidetheglobe.world.WorldStore
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.mesh.MeshTrackingManager
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import com.pico.spatial.sense.world.WorldTrackingManager
import com.pico.spatial.sense.world.WorldTrackingResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Candidate real-world surface placement computed in scene/world coordinates.
 */
data class PlacementCandidate(
    val uuid: UUID?,
    val position: Vector3,
    val yawDeg: Float,
    val extents: Vector2,
    val isTableSemantic: Boolean,
    val score: Float,
)

/**
 * HMD-relative tabletop + floor placement and persistent WorldAnchor manager.
 * Pure scoring & fallback functions are 100% JVM-unit-testable with zero Android dependencies.
 */
class AnchorSystem(
    private val store: WorldStore,
    private val scope: CoroutineScope,
    private val enableMeshRefinement: Boolean = false,
    private val onLog: (String) -> Unit = {},
) {
    var activeAnchorUuid: UUID? = runCatching {
        store.loadAnchorUuid()?.let(UUID::fromString)
    }.getOrNull()
        private set

    var planeFound: Boolean = false
        private set

    var worldPlacementActive: Boolean = store.anchorHasPlane()
        private set

    var bestTableCandidate: PlacementCandidate? = null
        private set

    var bestFloorY: Float? = null
        private set

    private val isSubscribed = AtomicBoolean(false)
    private var restoringSavedAnchor = false
    private var placementGeneration = 0
    private var planeSub: Cancellable? = null
    private var worldSub: Cancellable? = null
    private var meshSub: Cancellable? = null

    fun start(
        toScenePos: (Vector3) -> Vector3,
        toWorldPos: (Vector3) -> Vector3,
        hmdPoseProvider: () -> Pair<Vector3, Vector3>?,
        onPlacement: (PlacementCandidate) -> Unit,
        onFloorHeight: (Float) -> Unit = {},
    ) {
        if (!isSubscribed.compareAndSet(false, true)) return

        val savedUuid = activeAnchorUuid
        restoringSavedAnchor = savedUuid != null && store.anchorHasPlane()
        val loadGen = placementGeneration

        planeSub = runCatching {
            PlaneTrackingManager.subscribeAnchorUpdate { update ->
                if (!isSubscribed.get()) return@subscribeAnchorUpdate
                if (update.event !in ACTIVE_EVENTS) return@subscribeAnchorUpdate
                val anchor = update.anchor
                if (anchor.planeOrientation != PlaneOrientation.HORIZONTAL_UPWARD) return@subscribeAnchorUpdate

                val hmd = hmdPoseProvider() ?: return@subscribeAnchorUpdate
                val hmdPos = hmd.first
                val hmdFwdXZ = hmd.second

                val planeScenePos = runCatching {
                    toScenePos(anchor.transform.position)
                }.getOrElse {
                    onLog("ANCHOR_EVENT action=plane_convert_failed msg=${it.message}")
                    return@subscribeAnchorUpdate
                }
                val extents = anchor.boundingBoxSize
                val semantic = anchor.semantics

                when (semantic) {
                    SemanticLabelType.FLOOR -> {
                        val floorScore = scoreFloorPlane(planeScenePos, extents, isFloor = true, hmdPos = hmdPos)
                        if (floorScore != null && (bestFloorY == null || abs(planeScenePos.y - hmdPos.y + 1.25f) < abs(bestFloorY!! - hmdPos.y + 1.25f))) {
                            bestFloorY = planeScenePos.y
                            onFloorHeight(planeScenePos.y)
                            onLog("ANCHOR_EVENT action=floor_found y=${"%.3f".format(planeScenePos.y)}")
                        }
                    }
                    SemanticLabelType.TABLE, SemanticLabelType.UNKNOWN -> {
                        val isTable = semantic == SemanticLabelType.TABLE
                        val tableScore = scoreTablePlane(planeScenePos, extents, isTable, hmdPos, hmdFwdXZ)
                        if (tableScore != null) {
                            val currentBest = bestTableCandidate
                            // Do not override a restored persistent anchor with an unrelated first-time plane scan
                            if (restoringSavedAnchor && worldPlacementActive) return@subscribeAnchorUpdate
                            if (currentBest == null || tableScore > currentBest.score + 0.08f) {
                                val planeYawDeg = anchor.transform.rotation.yaw
                                val placedPos = computeTablePlacementPoint(
                                    planePos = planeScenePos,
                                    extents = extents,
                                    planeYawDeg = planeYawDeg,
                                    hmdPos = hmdPos,
                                    hmdForwardXZ = hmdFwdXZ,
                                )
                                val candidate = PlacementCandidate(
                                    uuid = anchor.anchorUUID,
                                    position = placedPos,
                                    yawDeg = facingYawDeg(placedPos, hmdPos),
                                    extents = extents,
                                    isTableSemantic = isTable,
                                    score = tableScore,
                                )
                                bestTableCandidate = candidate
                                planeFound = true
                                onPlacement(candidate)
                                onLog(
                                    "ANCHOR_EVENT action=table_found semantic=$semantic " +
                                        "score=${"%.2f".format(tableScore)} pos=$placedPos",
                                )
                                if (!restoringSavedAnchor && activeAnchorUuid == null) {
                                    persistAnchorIfPlane(placedPos, candidate.yawDeg, toWorldPos)
                                }
                            }
                        } else if (semantic == SemanticLabelType.UNKNOWN) {
                            // Allow large low unknown planes to act as floor fallback when no explicit FLOOR exists
                            val floorScore = scoreFloorPlane(planeScenePos, extents, isFloor = false, hmdPos = hmdPos)
                            if (floorScore != null && bestFloorY == null) {
                                bestFloorY = planeScenePos.y
                                onFloorHeight(planeScenePos.y)
                            }
                        }
                    }
                    else -> Unit
                }
            }
        }.onFailure {
            onLog("ANCHOR_EVENT action=plane_subscribe_unavailable msg=${it.message}")
        }.getOrNull()

        runCatching { PlaneTrackingManager.start() }
            .onFailure { onLog("ANCHOR_EVENT action=plane_start_skipped msg=${it.message}") }

        worldSub = runCatching {
            WorldTrackingManager.subscribeAnchorUpdate { update ->
                if (!isSubscribed.get() || !store.anchorHasPlane()) return@subscribeAnchorUpdate
                val expected = activeAnchorUuid ?: return@subscribeAnchorUpdate
                if (update.anchor.anchorUUID != expected) return@subscribeAnchorUpdate
                if (update.event !in setOf(AnchorUpdate.Event.LOADED, AnchorUpdate.Event.UPDATED)) {
                    return@subscribeAnchorUpdate
                }
                val pos = runCatching { toScenePos(update.anchor.transform.position) }
                    .getOrNull() ?: return@subscribeAnchorUpdate
                val hmdPos = hmdPoseProvider()?.first
                val yaw = if (hmdPos != null) facingYawDeg(pos, hmdPos) else update.anchor.transform.rotation.yaw
                val candidate = PlacementCandidate(
                    uuid = expected,
                    position = pos,
                    yawDeg = yaw,
                    extents = bestTableCandidate?.extents ?: Vector2(0.8f, 0.5f),
                    isTableSemantic = true,
                    score = 10f,
                )
                bestTableCandidate = candidate
                planeFound = true
                worldPlacementActive = true
                restoringSavedAnchor = false
                onPlacement(candidate)
                onLog("ANCHOR_EVENT action=world_updated uuid=$expected pos=$pos")
            }
        }.onFailure {
            onLog("ANCHOR_EVENT action=world_subscribe_unavailable msg=${it.message}")
        }.getOrNull()

        if (savedUuid != null && store.anchorHasPlane()) {
            scope.launch {
                runCatching {
                    when (val result = WorldTrackingManager.loadAnchor(arrayOf(savedUuid))) {
                        is WorldTrackingResult.Success -> {
                            if (loadGen != placementGeneration || activeAnchorUuid != savedUuid) return@launch
                            val loaded = result.data?.firstOrNull()
                            if (loaded != null) {
                                val pos = toScenePos(loaded.transform.position)
                                val hmdPos = hmdPoseProvider()?.first
                                val yaw = if (hmdPos != null) facingYawDeg(pos, hmdPos) else loaded.transform.rotation.yaw
                                val candidate = PlacementCandidate(
                                    uuid = savedUuid,
                                    position = pos,
                                    yawDeg = yaw,
                                    extents = Vector2(0.8f, 0.5f),
                                    isTableSemantic = true,
                                    score = 10f,
                                )
                                bestTableCandidate = candidate
                                planeFound = true
                                worldPlacementActive = true
                                onPlacement(candidate)
                                onLog("ANCHOR_EVENT action=world_restored uuid=$savedUuid pos=$pos")
                            } else {
                                onLog("ANCHOR_EVENT action=world_restore_empty uuid=$savedUuid")
                            }
                        }
                        is WorldTrackingResult.Error -> {
                            onLog("ANCHOR_EVENT action=world_restore_failed code=${result.errorCode}")
                        }
                    }
                }.onFailure {
                    onLog("ANCHOR_EVENT action=world_restore_unavailable msg=${it.message}")
                }.also {
                    if (loadGen == placementGeneration) restoringSavedAnchor = false
                }
            }
        }

        // Optional feature-flagged mesh refinement (surface elevation only; zero alpha=0 occlusion hacks)
        if (enableMeshRefinement) {
            meshSub = runCatching {
                MeshTrackingManager.subscribeAnchorUpdate { update ->
                    if (!isSubscribed.get() || update.event !in ACTIVE_EVENTS) return@subscribeAnchorUpdate
                    val target = bestTableCandidate ?: return@subscribeAnchorUpdate
                    val anchor = update.anchor
                    val base = anchor.transform.position
                    val refinedY = refineSurfaceYFromVertices(
                        anchorOrigin = runCatching { toScenePos(base) }.getOrNull() ?: return@subscribeAnchorUpdate,
                        vertices = anchor.vertices,
                        targetPos = target.position,
                    ) ?: return@subscribeAnchorUpdate
                    val refined = target.copy(
                        position = Vector3(target.position.x, refinedY, target.position.z),
                    )
                    bestTableCandidate = refined
                    onPlacement(refined)
                    onLog("ANCHOR_EVENT action=mesh_refined y=${"%.3f".format(refinedY)}")
                }
            }.onFailure {
                onLog("ANCHOR_EVENT action=mesh_subscribe_unavailable msg=${it.message}")
            }.getOrNull()
            runCatching { MeshTrackingManager.start() }
                .onFailure { onLog("ANCHOR_EVENT action=mesh_start_skipped msg=${it.message}") }
        }
    }

    /**
     * Persists a WorldAnchor ONLY when backed by a verified real-world plane ([planeFound] == true).
     */
    fun persistAnchorIfPlane(
        scenePosition: Vector3,
        yawDeg: Float,
        toWorldPos: (Vector3) -> Vector3,
    ) {
        if (!planeFound) {
            onLog("ANCHOR_EVENT action=persist_skipped reason=no_plane")
            return
        }
        val gen = placementGeneration
        val worldPos = toWorldPos(scenePosition)
        scope.launch {
            runCatching {
                when (
                    val result = WorldTrackingManager.createAnchor(
                        worldPos,
                        EulerAngles(0f, yawDeg, 0f),
                        PERSISTENT_ANCHOR_NAME,
                    )
                ) {
                    is WorldTrackingResult.Success -> {
                        val anchor = result.data
                        if (gen != placementGeneration) {
                            if (anchor != null) WorldTrackingManager.removeAnchor(anchor.anchorUUID)
                            return@launch
                        }
                        if (anchor != null) {
                            activeAnchorUuid = anchor.anchorUUID
                            worldPlacementActive = true
                            store.saveAnchorUuid(anchor.anchorUUID.toString(), hasTablePlane = true)
                            onLog("ANCHOR_EVENT action=created uuid=${anchor.anchorUUID} pos=$scenePosition")
                        }
                    }
                    is WorldTrackingResult.Error -> {
                        onLog("ANCHOR_EVENT action=create_failed code=${result.errorCode}")
                    }
                }
            }.onFailure {
                onLog("ANCHOR_EVENT action=create_unavailable msg=${it.message}")
            }
        }
    }

    fun resetAnchor(
        hmdPos: Vector3,
        hmdForwardXZ: Vector3,
        onFallbackPlaced: (PlacementCandidate, Float) -> Unit,
    ) {
        placementGeneration++
        val oldUuid = activeAnchorUuid
        activeAnchorUuid = null
        planeFound = false
        worldPlacementActive = false
        restoringSavedAnchor = false
        bestTableCandidate = null
        store.clearAnchorUuid()

        scope.launch {
            oldUuid?.let { runCatching { WorldTrackingManager.removeAnchor(it) } }
        }
        val fallback = computeErgonomicFallback(hmdPos, hmdForwardXZ)
        val floorY = computeFallbackFloorY(hmdPos)
        onFallbackPlaced(fallback, floorY)
        onLog("ANCHOR_EVENT action=reset fallback=${fallback.position} floorY=${"%.3f".format(floorY)}")
    }

    fun stop() {
        if (!isSubscribed.compareAndSet(true, false)) return
        planeSub?.cancel()
        worldSub?.cancel()
        meshSub?.cancel()
        planeSub = null
        worldSub = null
        meshSub = null
        runCatching { PlaneTrackingManager.stop() }
        if (enableMeshRefinement) {
            runCatching { MeshTrackingManager.stop() }
        }
    }

    companion object {
        private const val PERSISTENT_ANCHOR_NAME = "outside-the-globe-v7-table"
        private const val IDEAL_DISTANCE_M = 0.54f
        private const val MIN_PLACEMENT_DIST_M = 0.44f
        private const val MAX_PLACEMENT_DIST_M = 0.64f
        private const val EDGE_MARGIN_M = 0.14f
        private const val RECALL_DISTANCE_M = 2.2f
        private const val MESH_REFINE_RADIUS_M = 0.16f
        private const val MESH_REFINE_MAX_DELTA_M = 0.06f

        private val ACTIVE_EVENTS = setOf(
            AnchorUpdate.Event.ADDED,
            AnchorUpdate.Event.UPDATED,
            AnchorUpdate.Event.LOADED,
        )

        /**
         * Scores a candidate horizontal-upward table plane in HMD-relative coordinates.
         * Returns null when rejected. Works identically regardless of Stage origin or room yaw.
         */
        fun scoreTablePlane(
            planePos: Vector3,
            extents: Vector2,
            isTable: Boolean,
            hmdPos: Vector3,
            hmdForwardXZ: Vector3,
        ): Float? {
            if (!planePos.isFinite() || !extents.isFinite() || !hmdPos.isFinite()) return null
            if (extents.x <= 0f || extents.y <= 0f) return null
            val area = extents.x * extents.y
            if (area < 0.10f) return null

            val dy = planePos.y - hmdPos.y
            if (dy < -0.90f || dy > -0.15f) return null

            val dx = planePos.x - hmdPos.x
            val dz = planePos.z - hmdPos.z
            val horizDist = sqrt(dx * dx + dz * dz)
            if (horizDist < 0.25f || horizDist > 1.50f) return null

            val fwd = normalizeXZ(hmdForwardXZ)
            val dot = (dx / horizDist) * fwd.x + (dz / horizDist) * fwd.z
            if (dot < 0.35f) return null

            val semanticBonus = if (isTable) 2.0f else 0.0f
            val distScore = 1.0f - (abs(horizDist - IDEAL_DISTANCE_M) / 1.0f).coerceAtMost(1.0f)
            val heightScore = 1.0f - (abs(dy - (-0.36f)) / 0.55f).coerceAtMost(1.0f)
            val areaBonus = (area / 1.2f).coerceAtMost(0.5f)
            return semanticBonus + dot * 1.4f + distScore * 1.2f + heightScore * 0.6f + areaBonus
        }

        /**
         * Scores a candidate floor plane in HMD-relative coordinates.
         */
        fun scoreFloorPlane(
            planePos: Vector3,
            extents: Vector2,
            isFloor: Boolean,
            hmdPos: Vector3,
        ): Float? {
            if (!planePos.isFinite() || !extents.isFinite() || !hmdPos.isFinite()) return null
            if (extents.x <= 0f || extents.y <= 0f) return null
            val area = extents.x * extents.y
            if (area < 0.35f) return null

            val dy = planePos.y - hmdPos.y
            if (dy < -1.95f || dy > -0.88f) return null

            val semanticBonus = if (isFloor) 2.0f else 0.0f
            val heightScore = 1.0f - (abs(dy - (-1.25f)) / 0.70f).coerceAtMost(1.0f)
            val areaBonus = (area / 6.0f).coerceAtMost(1.0f)
            return semanticBonus + heightScore + areaBonus
        }

        /**
         * Computes an ergonomic tabletop point clamped 0.14m inward from the plane edges and
         * within [0.44m, 0.64m] ahead of the user when plane extents permit.
         */
        fun computeTablePlacementPoint(
            planePos: Vector3,
            extents: Vector2,
            planeYawDeg: Float,
            hmdPos: Vector3,
            hmdForwardXZ: Vector3,
        ): Vector3 {
            val fwd = normalizeXZ(hmdForwardXZ)
            val idealX = hmdPos.x + fwd.x * IDEAL_DISTANCE_M
            val idealZ = hmdPos.z + fwd.z * IDEAL_DISTANCE_M

            // Rotate offset from world XZ into plane-local XZ frame (right-handed Y-up inverse yaw)
            val rad = planeYawDeg * (PI / 180.0)
            val c = cos(rad).toFloat()
            val s = sin(rad).toFloat()
            val relX = idealX - planePos.x
            val relZ = idealZ - planePos.z
            var lx = relX * c - relZ * s
            var lz = relX * s + relZ * c

            val maxLocalX = (extents.x * 0.5f - EDGE_MARGIN_M).coerceAtLeast(0f)
            val maxLocalZ = (extents.y * 0.5f - EDGE_MARGIN_M).coerceAtLeast(0f)
            lx = lx.coerceIn(-maxLocalX, maxLocalX)
            lz = lz.coerceIn(-maxLocalZ, maxLocalZ)

            // Rotate back from plane-local XZ to world XZ (right-handed Y-up yaw)
            var wx = planePos.x + (lx * c + lz * s)
            var wz = planePos.z + (-lx * s + lz * c)

            // Gently clamp horizontal distance to [0.44, 0.64] inside plane bounds if possible
            val vx = wx - hmdPos.x
            val vz = wz - hmdPos.z
            val dist = sqrt(vx * vx + vz * vz)
            if (dist > 1e-4f && (dist < MIN_PLACEMENT_DIST_M || dist > MAX_PLACEMENT_DIST_M)) {
                val targetDist = dist.coerceIn(MIN_PLACEMENT_DIST_M, MAX_PLACEMENT_DIST_M)
                val cx = hmdPos.x + (vx / dist) * targetDist
                val cz = hmdPos.z + (vz / dist) * targetDist
                val crx = cx - planePos.x
                val crz = cz - planePos.z
                val clx = crx * c - crz * s
                val clz = crx * s + crz * c
                if (abs(clx) <= maxLocalX + 1e-4f && abs(clz) <= maxLocalZ + 1e-4f) {
                    wx = cx
                    wz = cz
                }
            }
            return Vector3(wx, planePos.y, wz)
        }

        /**
         * Comfort fallback placement working for both seated and standing poses.
         */
        fun computeErgonomicFallback(
            hmdPos: Vector3,
            hmdForwardXZ: Vector3,
        ): PlacementCandidate {
            val fwd = normalizeXZ(hmdForwardXZ)
            val pos = Vector3(
                hmdPos.x + fwd.x * IDEAL_DISTANCE_M,
                hmdPos.y - 0.32f,
                hmdPos.z + fwd.z * IDEAL_DISTANCE_M,
            )
            return PlacementCandidate(
                uuid = null,
                position = pos,
                yawDeg = facingYawDeg(pos, hmdPos),
                extents = Vector2(0.80f, 0.50f),
                isTableSemantic = false,
                score = 0f,
            )
        }

        fun computeFallbackFloorY(hmdPos: Vector3): Float =
            if (hmdPos.y > 0.90f) 0f else hmdPos.y - 1.18f

        /**
         * Returns true when the viewer has walked more than 2.2m horizontally away from the anchor.
         */
        fun needsRecallPrompt(anchorPos: Vector3, hmdPos: Vector3): Boolean {
            val dx = anchorPos.x - hmdPos.x
            val dz = anchorPos.z - hmdPos.z
            return sqrt(dx * dx + dz * dz) > RECALL_DISTANCE_M
        }

        fun facingYawDeg(objectPos: Vector3, viewerPos: Vector3): Float {
            val dx = viewerPos.x - objectPos.x
            val dz = viewerPos.z - objectPos.z
            if (dx * dx + dz * dz < 1e-6f) return 0f
            return (atan2(dx.toDouble(), dz.toDouble()) * 180.0 / PI).toFloat()
        }

        private fun normalizeXZ(v: Vector3): Vector3 {
            val len = sqrt(v.x * v.x + v.z * v.z)
            return if (len.isFinite() && len > 1e-4f) {
                Vector3(v.x / len, 0f, v.z / len)
            } else {
                Vector3(0f, 0f, -1f)
            }
        }

        private fun refineSurfaceYFromVertices(
            anchorOrigin: Vector3,
            vertices: List<Vector3>,
            targetPos: Vector3,
        ): Float? {
            var sum = 0f
            var count = 0
            for (v in vertices) {
                val wx = anchorOrigin.x + v.x
                val wy = anchorOrigin.y + v.y
                val wz = anchorOrigin.z + v.z
                val dx = wx - targetPos.x
                val dz = wz - targetPos.z
                if (dx * dx + dz * dz <= MESH_REFINE_RADIUS_M * MESH_REFINE_RADIUS_M &&
                    abs(wy - targetPos.y) <= MESH_REFINE_MAX_DELTA_M
                ) {
                    sum += wy
                    count++
                }
            }
            return if (count >= 3) sum / count else null
        }
    }
}

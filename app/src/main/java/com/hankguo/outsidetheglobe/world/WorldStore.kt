package com.hankguo.outsidetheglobe.world

import android.content.Context
import com.pico.spatial.core.math.Vector3

/**
 * SharedPreferences persistence for OutsideTheGlobe V7 (schema v2).
 * Safely recovers from corrupted or partial preference payloads without throwing.
 */
class WorldStore(
    context: Context,
    name: String = DEFAULT_PREFS_NAME,
) {
    private val prefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

    fun load(): WorldSnapshot? {
        if (prefs.getInt(KEY_SCHEMA, 0) != SCHEMA) return null
        return runCatching {
            val mood = WinterMood.fromId(prefs.getString(KEY_MOOD, WinterMood.AMBER_HEARTH.id))
                ?: WinterMood.AMBER_HEARTH
            val spread = SpreadDirection.fromId(
                prefs.getString(KEY_SPREAD, SpreadDirection.WRAP_ROOM.id),
            ) ?: SpreadDirection.WRAP_ROOM
            val viewMode = WorldViewMode.valueOf(
                prefs.getString(KEY_VIEW_MODE, WorldViewMode.TABLETOP.name)!!,
            )
            val yaw = prefs.getFloat(KEY_GLOBE_YAW, 0f).takeIf { it.isFinite() } ?: 0f
            val lx = prefs.getFloat(KEY_LANTERN_X, SnowGlobeWorld.LANTERN_HOME.x)
            val ly = prefs.getFloat(KEY_LANTERN_Y, SnowGlobeWorld.LANTERN_HOME.y)
            val lz = prefs.getFloat(KEY_LANTERN_Z, SnowGlobeWorld.LANTERN_HOME.z)
            val lantern = if (lx.isFinite() && ly.isFinite() && lz.isFinite()) {
                Vector3(lx, ly, lz)
            } else {
                SnowGlobeWorld.LANTERN_HOME
            }
            WorldSnapshot(
                awakened = prefs.getBoolean(KEY_AWAKENED, false),
                discoveredIds = prefs.getStringSet(KEY_DISCOVERED, emptySet()).orEmpty().toSet(),
                mood = mood,
                spreadDirection = spread,
                viewMode = viewMode,
                visitCount = prefs.getInt(KEY_VISIT_COUNT, 1).coerceAtLeast(1),
                globeYawDeg = SnowGlobeWorld.normalizeYawDeg(yaw),
                lanternOffset = lantern,
                completedReversals = prefs.getInt(KEY_REVERSALS, 0).coerceAtLeast(0),
            )
        }.getOrNull()
    }

    fun loadCollectionIds(): Set<String> = runCatching {
        prefs.getStringSet(KEY_COLLECTION, emptySet()).orEmpty().toSet()
    }.getOrDefault(emptySet())

    fun save(world: SnowGlobeWorld) {
        val snap = world.snapshot()
        val lifetime = world.collectionIds + snap.discoveredIds
        prefs.edit()
            .putInt(KEY_SCHEMA, SCHEMA)
            .putBoolean(KEY_AWAKENED, snap.awakened)
            .putStringSet(KEY_DISCOVERED, snap.discoveredIds.toSet())
            .putStringSet(KEY_COLLECTION, lifetime.toSet())
            .putString(KEY_MOOD, snap.mood.id)
            .putString(KEY_SPREAD, snap.spreadDirection.id)
            .putString(KEY_VIEW_MODE, snap.viewMode.name)
            .putInt(KEY_VISIT_COUNT, snap.visitCount)
            .putFloat(KEY_GLOBE_YAW, snap.globeYawDeg)
            .putFloat(KEY_LANTERN_X, snap.lanternOffset.x)
            .putFloat(KEY_LANTERN_Y, snap.lanternOffset.y)
            .putFloat(KEY_LANTERN_Z, snap.lanternOffset.z)
            .putInt(KEY_REVERSALS, snap.completedReversals)
            .apply()
    }

    fun loadAnchorUuid(): String? = prefs.getString(KEY_ANCHOR_UUID, null)

    fun anchorHasPlane(): Boolean = prefs.getBoolean(KEY_ANCHOR_HAS_PLANE, false)

    fun saveAnchorUuid(uuid: String, hasTablePlane: Boolean) {
        prefs.edit()
            .putString(KEY_ANCHOR_UUID, uuid)
            .putBoolean(KEY_ANCHOR_HAS_PLANE, hasTablePlane)
            .apply()
    }

    fun clearAnchorUuid() {
        prefs.edit()
            .remove(KEY_ANCHOR_UUID)
            .remove(KEY_ANCHOR_HAS_PLANE)
            .apply()
    }

    fun hasRequestedSpatialPermission(): Boolean = prefs.getBoolean(KEY_SPATIAL_ASKED, false)

    fun markSpatialPermissionRequested() {
        prefs.edit().putBoolean(KEY_SPATIAL_ASKED, true).apply()
    }

    fun hasRequestedEyePermission(): Boolean = prefs.getBoolean(KEY_EYE_ASKED, false)

    fun markEyePermissionRequested() {
        prefs.edit().putBoolean(KEY_EYE_ASKED, true).apply()
    }

    companion object {
        const val DEFAULT_PREFS_NAME = "outside_the_globe_v7_save"
        const val SCHEMA = 2

        private const val KEY_SCHEMA = "schema"
        private const val KEY_AWAKENED = "awakened"
        private const val KEY_DISCOVERED = "discovered_ids"
        private const val KEY_COLLECTION = "collection_ids"
        private const val KEY_MOOD = "mood"
        private const val KEY_SPREAD = "spread_direction"
        private const val KEY_VIEW_MODE = "view_mode"
        private const val KEY_VISIT_COUNT = "visit_count"
        private const val KEY_GLOBE_YAW = "globe_yaw_deg"
        private const val KEY_LANTERN_X = "lantern_x"
        private const val KEY_LANTERN_Y = "lantern_y"
        private const val KEY_LANTERN_Z = "lantern_z"
        private const val KEY_REVERSALS = "completed_reversals"
        private const val KEY_ANCHOR_UUID = "world_anchor_uuid"
        private const val KEY_ANCHOR_HAS_PLANE = "world_anchor_has_plane"
        private const val KEY_SPATIAL_ASKED = "spatial_permission_requested"
        private const val KEY_EYE_ASKED = "eye_permission_requested"
    }
}

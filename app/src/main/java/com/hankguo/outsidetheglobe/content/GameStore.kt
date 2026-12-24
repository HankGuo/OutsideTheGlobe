package com.hankguo.outsidetheglobe.content

import android.content.Context

internal class GameStore(
    context: Context,
    name: String = "outside_the_globe_save_v1",
) {
    private val prefs = context.applicationContext.getSharedPreferences(name, Context.MODE_PRIVATE)

    fun load(): GameSnapshot? {
        if (prefs.getInt(KEY_SCHEMA, 0) != SCHEMA) return null
        return runCatching {
            GameSnapshot(
                mode = GameMode.valueOf(prefs.getString(KEY_MODE, GameMode.STORY.name)!!),
                phase = GamePhase.valueOf(prefs.getString(KEY_PHASE, GamePhase.DORMANT.name)!!),
                chapterIndex = prefs.getInt(KEY_CHAPTER, 0),
                completedIds = prefs.getStringSet(KEY_COMPLETED, emptySet())!!.toSet(),
                stability = prefs.getInt(KEY_STABILITY, SnowGlobeGame.MAX_STABILITY),
                warmth = prefs.getFloat(KEY_WARMTH, 70f),
                seed = prefs.getInt(KEY_SEED, 1),
                ending = prefs.getString(KEY_ENDING, null)?.let(Ending::valueOf),
                completedRuns = prefs.getInt(KEY_RUNS, 0),
                bestChallengeMs = if (prefs.contains(KEY_BEST)) {
                    prefs.getLong(KEY_BEST, 0L).takeIf { it > 0L }
                } else {
                    null
                },
                remainingChallengeMs = prefs.getLong(
                    KEY_REMAINING,
                    SnowGlobeGame.CHALLENGE_LIMIT_MS,
                ),
                mistakes = prefs.getInt(KEY_MISTAKES, 0),
                reviewingEnding = prefs.getBoolean(KEY_REVIEWING, false),
            )
        }.getOrNull()
    }

    fun save(game: SnowGlobeGame, nowMs: Long) {
        val state = game.snapshot(nowMs)
        prefs.edit()
            .putInt(KEY_SCHEMA, SCHEMA)
            .putString(KEY_MODE, state.mode.name)
            .putString(KEY_PHASE, state.phase.name)
            .putInt(KEY_CHAPTER, state.chapterIndex)
            .putStringSet(KEY_COMPLETED, state.completedIds)
            .putInt(KEY_STABILITY, state.stability)
            .putFloat(KEY_WARMTH, state.warmth)
            .putInt(KEY_SEED, state.seed)
            .putString(KEY_ENDING, state.ending?.name)
            .putInt(KEY_RUNS, state.completedRuns)
            .putLong(KEY_REMAINING, state.remainingChallengeMs)
            .putInt(KEY_MISTAKES, state.mistakes)
            .putBoolean(KEY_REVIEWING, state.reviewingEnding)
            .apply {
                if (state.bestChallengeMs == null) remove(KEY_BEST)
                else putLong(KEY_BEST, state.bestChallengeMs)
            }
            .apply()
    }

    fun loadAnchorUuid(): String? = prefs.getString(KEY_ANCHOR, null)

    fun anchorHasPlane(): Boolean = prefs.getBoolean(KEY_ANCHOR_PLANE, false)

    fun saveAnchorUuid(uuid: String, hasTablePlane: Boolean = false) {
        prefs.edit()
            .putString(KEY_ANCHOR, uuid)
            .putBoolean(KEY_ANCHOR_PLANE, hasTablePlane)
            .apply()
    }

    fun clearAnchorUuid() {
        prefs.edit().remove(KEY_ANCHOR).remove(KEY_ANCHOR_PLANE).apply()
    }

    fun hasRequestedSpatialPermission(): Boolean = prefs.getBoolean(KEY_SPATIAL_ASKED, false)

    fun markSpatialPermissionRequested() {
        prefs.edit().putBoolean(KEY_SPATIAL_ASKED, true).apply()
    }

    private companion object {
        const val SCHEMA = 1
        const val KEY_SCHEMA = "schema"
        const val KEY_MODE = "mode"
        const val KEY_PHASE = "phase"
        const val KEY_CHAPTER = "chapter"
        const val KEY_COMPLETED = "completed"
        const val KEY_STABILITY = "stability"
        const val KEY_WARMTH = "warmth"
        const val KEY_SEED = "seed"
        const val KEY_ENDING = "ending"
        const val KEY_RUNS = "runs"
        const val KEY_BEST = "best_challenge"
        const val KEY_REMAINING = "remaining"
        const val KEY_REVIEWING = "reviewing_ending"
        const val KEY_MISTAKES = "mistakes"
        const val KEY_ANCHOR = "world_anchor"
        const val KEY_ANCHOR_PLANE = "world_anchor_has_table_plane"
        const val KEY_SPATIAL_ASKED = "spatial_permission_requested"
    }
}

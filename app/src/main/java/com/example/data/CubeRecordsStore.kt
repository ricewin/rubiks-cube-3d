package com.example.data

import android.content.Context
import android.content.SharedPreferences

/** Lightweight local persistence for personal best times, move counts, and preferences. */
class CubeRecordsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getBestTimeMs(size: Int): Long? {
        val value = prefs.getLong(keyBestTime(size), -1L)
        return if (value >= 0L) value else null
    }

    fun getBestMoves(size: Int): Int? {
        val value = prefs.getInt(keyBestMoves(size), -1)
        return if (value >= 0) value else null
    }

    /** Returns true if the newly recorded solve time beat the previous best. */
    fun recordSolve(size: Int, timeMs: Long, moves: Int): Boolean {
        val prevTime = getBestTimeMs(size)
        val isNewBest = prevTime == null || timeMs < prevTime
        val editor = prefs.edit()
        if (isNewBest) {
            editor.putLong(keyBestTime(size), timeMs)
        }
        val prevMoves = getBestMoves(size)
        if (prevMoves == null || moves < prevMoves) {
            editor.putInt(keyBestMoves(size), moves)
        }
        editor.apply()
        return isNewBest
    }

    fun isHapticsEnabled(): Boolean = prefs.getBoolean(KEY_HAPTICS, true)

    fun setHapticsEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_HAPTICS, enabled).apply()
    }

    private fun keyBestTime(size: Int) = "best_time_ms_$size"
    private fun keyBestMoves(size: Int) = "best_moves_$size"

    companion object {
        private const val PREFS_NAME = "rubik_cube_3d_prefs"
        private const val KEY_HAPTICS = "haptics_enabled"
    }
}

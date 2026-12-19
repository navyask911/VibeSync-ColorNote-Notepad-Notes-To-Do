package com.vibesync.android.navigation
import android.content.SharedPreferences

object AndroidNoteTextSizePreferences {
    const val KEY = "note_text_size_sp"
    const val DEFAULT_SP = 14f
    const val MIN_SP = 12f
    const val MAX_SP = 28f
    fun normalize(value: Float): Float = if (value.isFinite()) value.coerceIn(MIN_SP, MAX_SP) else DEFAULT_SP
    fun read(preferences: SharedPreferences): Float = normalize(preferences.getFloat(KEY, DEFAULT_SP))
    fun write(preferences: SharedPreferences, value: Float): Float {
        val normalized = normalize(value)
        preferences.edit().putFloat(KEY, normalized).apply()
        return normalized
    }
}

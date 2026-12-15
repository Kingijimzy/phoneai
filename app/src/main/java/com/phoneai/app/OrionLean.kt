package com.phoneai.app

import android.content.Context

/**
 * Lean mode: the switch that keeps the standing prompt small. The doctrine it selects is now [OrionCharter], and the
 * safety it used to restate as prose lives in [OrionSovereignGuard] and the approval matrix, checked at the operation
 * instead of recited each turn.
 */
internal object OrionLean {

    private const val KEY = "lean_prompt"
    fun enabled(c: Context): Boolean = c.getSharedPreferences("orion_mind", Context.MODE_PRIVATE).getBoolean(KEY, true)
    fun set(c: Context, on: Boolean) { c.getSharedPreferences("orion_mind", Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply() }

    /** The character text only when the owner wrote their own; the long built-in one is replaced by the charter. */
    fun character(c: Context, custom: String): String = if (custom == OrionPersona.CHARACTER) "" else custom
}

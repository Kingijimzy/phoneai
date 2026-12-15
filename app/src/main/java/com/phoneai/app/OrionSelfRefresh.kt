package com.phoneai.app

import android.content.Context

/**
 * Scheduled self-update. Runs inside the existing 15-minute OrionProactiveWorker, but does real work at most
 * every [EVERY_MS]: checks for a newer release, tidies the Soul Engine state (stale goal, repeated proposals),
 * and records what it found so Orion can tell Kingi from fresh facts instead of remembered ones.
 * It only observes and records; installing a build still goes through the normal approval path.
 */
internal object OrionSelfRefresh {
    const val EVERY_MS = 6 * 3_600_000L
    private const val PREFS = "orion_self_refresh"

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Pure: due when never run or the interval has passed (clock going backwards counts as due). */
    internal fun due(last: Long, now: Long, every: Long = EVERY_MS): Boolean = last <= 0L || now < last || now - last >= every

    /** Pure: one-line summary of a refresh. */
    internal fun summary(update: String, removedDupes: Int, goalCleared: Boolean): String {
        val parts = ArrayList<String>()
        parts += update.trim().take(140).ifBlank { "update check skipped" }
        if (removedDupes > 0) parts += "merged $removedDupes repeated proposal${if (removedDupes == 1) "" else "s"}"
        if (goalCleared) parts += "cleared an old goal"
        return parts.joinToString("; ")
    }

    fun run(c: Context, now: Long = System.currentTimeMillis(), force: Boolean = false): String? {
        val p = prefs(c)
        if (!force && !due(p.getLong("at", 0L), now)) return null
        p.edit().putLong("at", now).apply()
        val update = runCatching { OrionAppUpdater.check(c) }.getOrElse { "update check failed: ${it.javaClass.simpleName}" }
        val dupes = runCatching { SoulEngineState.dedupePending(c) }.getOrDefault(0)
        val cleared = runCatching { SoulEngineState.clearStaleGoal(c, now) }.getOrDefault(false)
        val line = summary(update, dupes, cleared)
        p.edit().putString("line", line).putBoolean("update", update.startsWith("UPDATE AVAILABLE")).apply()
        runCatching { OrionOwnLog.record(c, "self_refresh", line, now) }
        return line
    }

    /** Short prompt block, only when a newer build is waiting. */
    fun block(c: Context): String {
        val p = prefs(c)
        if (!p.getBoolean("update", false)) return ""
        return "\n\nSelf-refresh found: " + p.getString("line", "").orEmpty().take(200)
    }
}

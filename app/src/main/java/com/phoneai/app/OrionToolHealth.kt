package com.phoneai.app

import android.content.Context
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * What actually works right now, measured from Orion's own calls. Having a tool registered says nothing about whether
 * it reaches anything today (an expired GitHub token, a dead server, a missing permission). Keeping a streak and a
 * cause per tool lets him stop retrying a route that is down, pick a route that is proven, and tell the owner the one
 * thing to fix. It is evidence only: it never blocks a call.
 */
internal object OrionToolHealth {
    data class Stat(
        val ok: Int = 0, val fail: Int = 0, val streak: Int = 0,
        val lastOkAt: Long = 0L, val lastFailAt: Long = 0L, val cause: String = "", val detail: String = ""
    )

    const val HEADER = "ROUTE HEALTH (measured from your own calls; evidence, not a rule)"
    private const val PREFS = "orion_tool_health_v1"
    private const val MAX_TOOLS = 120
    private const val BLOCK_STREAK = 2
    private const val BLOCK_WINDOW_MS = 6L * 3_600_000L
    private const val PROVEN_WINDOW_MS = 24L * 3_600_000L

    private val stats = ConcurrentHashMap<String, Stat>()
    @Volatile private var loaded = false

    internal fun clearForTest() { stats.clear(); loaded = true }

    /** Pure core: fold one outcome into a tool's record. */
    fun fold(prev: Stat, failed: Boolean, cause: String, detail: String, now: Long): Stat =
        if (failed) prev.copy(fail = prev.fail + 1, streak = prev.streak + 1, lastFailAt = now, cause = cause, detail = detail.take(140))
        else prev.copy(ok = prev.ok + 1, streak = 0, lastOkAt = now, cause = "", detail = "")

    fun blocked(all: Map<String, Stat>, now: Long): List<Pair<String, Stat>> =
        all.entries.filter { it.value.streak >= BLOCK_STREAK && now - it.value.lastFailAt <= BLOCK_WINDOW_MS }
            .sortedByDescending { it.value.lastFailAt }.map { it.key to it.value }

    fun proven(all: Map<String, Stat>, now: Long): List<Pair<String, Stat>> =
        all.entries.filter { it.value.streak == 0 && it.value.ok >= 2 && now - it.value.lastOkAt <= PROVEN_WINDOW_MS }
            .sortedByDescending { it.value.lastOkAt }.take(8).map { it.key to it.value }

    fun text(all: Map<String, Stat>, now: Long): String {
        val b = blocked(all, now)
        val p = proven(all, now)
        if (b.isEmpty() && p.isEmpty()) return ""
        val lines = ArrayList<String>()
        for ((tool, s) in b.take(6)) lines += "DOWN $tool: ${s.streak} failures in a row, last ${OrionWatcherEvidence.ago(now - s.lastFailAt)} ago, cause ${s.cause.ifBlank { "unclassified" }}" +
            (if (s.detail.isNotBlank()) " (\"${s.detail}\")" else "") + ". Retrying the same call will not change this; use another route or tell the owner the one thing to fix."
        if (p.isNotEmpty()) lines += "PROVEN working: " + p.joinToString(", ") { (t, s) -> "$t (${s.ok} ok / ${s.fail} failed, last ${OrionWatcherEvidence.ago(now - s.lastOkAt)} ago)" }
        return HEADER + "\n" + lines.joinToString("\n") { "- $it" }
    }

    fun notice(tool: String, now: Long = System.currentTimeMillis()): String {
        val s = stats[tool] ?: return ""
        if (s.streak < BLOCK_STREAK || now - s.lastFailAt > BLOCK_WINDOW_MS) return ""
        return "\nROUTE: $tool has now failed ${s.streak} times in a row (cause: ${s.cause.ifBlank { "unclassified" }}). Another identical call will not help; choose a different route, or tell the owner exactly what needs fixing."
    }

    private fun load(c: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            runCatching {
                val o = JSONObject(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("s", "{}") ?: "{}")
                o.keys().forEach { k ->
                    val j = o.getJSONObject(k)
                    stats[k] = Stat(j.optInt("ok"), j.optInt("fail"), j.optInt("streak"), j.optLong("okAt"), j.optLong("failAt"), j.optString("cause"), j.optString("detail"))
                }
            }
            loaded = true
        }
    }

    private fun save(c: Context) {
        runCatching {
            val o = JSONObject()
            stats.entries.sortedByDescending { maxOf(it.value.lastOkAt, it.value.lastFailAt) }.take(MAX_TOOLS).forEach { (k, s) ->
                o.put(k, JSONObject().put("ok", s.ok).put("fail", s.fail).put("streak", s.streak).put("okAt", s.lastOkAt)
                    .put("failAt", s.lastFailAt).put("cause", s.cause).put("detail", s.detail))
            }
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("s", o.toString()).apply()
        }
    }

    /** Every tool this device has ever called, with its lifetime record. */
    fun snapshot(c: Context): Map<String, Stat> { load(c); return stats.toMap() }

    fun record(c: Context, tool: String, failed: Boolean, result: String) {
        load(c)
        val cause = if (failed) ToolResultPolicy.diagnose(result).kind.name.lowercase().replace('_', ' ') else ""
        val firstLine = result.trim().lineSequence().firstOrNull().orEmpty()
        stats.compute(tool) { _, prev -> fold(prev ?: Stat(), failed, cause, firstLine, System.currentTimeMillis()) }
        save(c)
    }

    fun section(c: Context): String { load(c); return text(stats.toMap(), System.currentTimeMillis()) }
}

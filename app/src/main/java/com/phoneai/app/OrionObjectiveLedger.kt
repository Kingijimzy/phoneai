package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * What the owner asked for, kept in his own words. The objective is stored verbatim, never as Orion's paraphrase, so a hard job cannot quietly
 * turn into an easier one that sounds similar. His corrections ("I didn't say…", "I said…") are kept beside it as constraints.
 */
internal object OrionObjectiveLedger {
    data class Ledger(val objective: String, val corrections: List<String>, val at: Long)

    val EMPTY = Ledger("", emptyList(), 0L)
    private const val PREFS = "orion_objective"
    private const val STALE_MS = 6L * 3_600_000L
    private const val MAX_CORRECTIONS = 5

    /** Pure. A new job replaces the objective; a correction is added to it; everything else leaves it alone. */
    fun update(l: Ledger, message: String, read: OrionOwnerRead.Read, scope: OrionProjectScope.Scope, now: Long): Ledger {
        val m = message.trim()
        if (m.isBlank() || m.startsWith("[ORION")) return l
        return when {
            read.kind == OrionOwnerRead.Kind.CORRECTION && l.objective.isNotBlank() ->
                l.copy(corrections = (l.corrections + m.take(200)).takeLast(MAX_CORRECTIONS), at = now)
            read.kind == OrionOwnerRead.Kind.TASK && (scope == OrionProjectScope.Scope.NEW || l.objective.isBlank() ||
                (scope == OrionProjectScope.Scope.NONE && now - l.at > STALE_MS)) -> Ledger(m.take(300), emptyList(), now)
            read.kind == OrionOwnerRead.Kind.TASK -> l.copy(at = now)
            else -> l
        }
    }

    fun block(l: Ledger): String {
        if (l.objective.isBlank()) return ""
        val fixes = if (l.corrections.isEmpty()) "" else " He has corrected me: " + l.corrections.joinToString(" | ") { "\"$it\"" } + "."
        return "HIS OBJECTIVE, IN HIS OWN WORDS: \"${l.objective}\". The deliverable is what these words name; a stand-in, a connector or a partial version is not it, and if I can only reach a lesser one I say so plainly.$fixes"
    }

    fun toJson(l: Ledger): JSONObject = JSONObject().put("o", l.objective).put("c", JSONArray(l.corrections)).put("t", l.at)
    fun fromJson(j: JSONObject?): Ledger = if (j == null) EMPTY else Ledger(
        j.optString("o"), j.optJSONArray("c")?.let { a -> (0 until a.length()).map { a.optString(it) } } ?: emptyList(), j.optLong("t")
    )

    fun load(c: Context): Ledger = runCatching {
        fromJson(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("ledger", null)?.let { JSONObject(it) })
    }.getOrDefault(EMPTY)

    fun save(c: Context, l: Ledger) {
        runCatching { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("ledger", toJson(l).toString()).apply() }
    }
}

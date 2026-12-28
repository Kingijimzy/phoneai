package com.phoneai.app

import android.content.Context
import org.json.JSONObject

/**
 * Whether a skill has ever actually helped, and which skills earned their place.
 *
 * Selection used to be pure keyword overlap with the request, so a skill that matched the
 * vocabulary but never once completed was still offered ahead of a quieter one that works. This
 * keeps the outcome of each skill run and lets relevance be discounted by real track record.
 */
internal object OrionSkillEvidence {
    private const val PREFS = "orion_skill_evidence_v1"
    private const val MIN_RUNS = 2
    private const val GOOD_RATIO = 0.6

    internal data class Stats(val runs: Int, val completed: Int) {
        val ratio: Double get() = if (runs <= 0) 0.0 else completed.toDouble() / runs
        val label: String
            get() = when {
                runs < MIN_RUNS -> "unproven ($runs run${if (runs == 1) "" else "s"})"
                ratio >= GOOD_RATIO -> "works ($completed/$runs)"
                else -> "unreliable ($completed/$runs)"
            }
    }

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun stats(c: Context, skillId: String): Stats {
        val raw = prefs(c).getString(skillId, null) ?: return Stats(0, 0)
        val json = runCatching { JSONObject(raw) }.getOrNull() ?: return Stats(0, 0)
        return Stats(json.optInt("runs", 0), json.optInt("completed", 0))
    }

    fun record(c: Context, skillId: String, completed: Boolean) {
        if (skillId.isBlank()) return
        synchronized(this) {
            val current = stats(c, skillId)
            val next = JSONObject()
                .put("runs", current.runs + 1)
                .put("completed", current.completed + if (completed) 1 else 0)
            prefs(c).edit().putString(skillId, next.toString()).apply()
        }
    }

    /** A skill proven to fail loses priority; an unproven one keeps its relevance rather than being punished. */
    fun penalty(c: Context, skillId: String): Double = when {
        stats(c, skillId).runs < MIN_RUNS -> 1.0
        stats(c, skillId).ratio < GOOD_RATIO -> 0.4
        else -> 1.0
    }

    fun section(c: Context): String {
        val ids = prefs(c).all.keys.toList().sorted()
        if (ids.isEmpty()) return ""
        val lines = ids.mapNotNull { id ->
            val stat = stats(c, id)
            if (stat.runs == 0) null else "- $id: ${stat.label}"
        }
        if (lines.isEmpty()) return ""
        return "SKILL TRACK RECORD (measured from your own runs)\n" + lines.joinToString("\n")
    }
}

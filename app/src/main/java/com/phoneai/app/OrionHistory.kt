package com.phoneai.app

import android.content.Context
import org.json.JSONObject

/**
 * Where he looks things up instead of carrying them all in his prompt. The prompt holds one line saying where he left off; this
 * answers "what did I do last", "have I met a situation like this", "what did Kingi correct", "what worked before", on demand,
 * across every store at once.
 */
internal object OrionHistory {
    fun ago(ms: Long): String {
        val m = ms / 60_000
        return when { m < 1 -> "just now"; m < 60 -> "${m}m ago"; m < 48 * 60 -> "${m / 60}h ago"; else -> "${m / 1440}d ago" }
    }

    private fun one(s: String, n: Int) = s.replace(Regex("\\s+"), " ").trim().take(n)

    fun run(c: Context, args: JSONObject): String = lookup(c, args.optString("query"), args.optInt("last", 6).coerceIn(1, 15))

    fun lookup(c: Context, query: String, last: Int, now: Long = System.currentTimeMillis()): String = buildString {
        val steps = runCatching { OrionBrain.steps(c).takeLast(last) }.getOrDefault(emptyList())
        if (steps.isNotEmpty()) append("WHAT I DID LAST:\n").append(steps.joinToString("\n") {
            "- ${ago(now - it.at)}: ${one(it.goal, 70)} -> ${it.tool} ${if (it.ok) "worked" else "failed"}"
        }).append('\n')
        val outcomes = runCatching { OrionJournal.recent(c, 3) }.getOrDefault(emptyList())
        if (outcomes.isNotEmpty()) append("RECENT OUTCOMES:\n").append(outcomes.joinToString("\n") {
            "- ${one(it.goal, 60)}: ${one(it.outcome, 80)}" + if (it.lesson.isNotBlank()) " (lesson: ${one(it.lesson, 80)})" else ""
        }).append('\n')
        val corrections = runCatching {
            val all = OrionLessons.all(c).filter { it.startsWith(OrionCorrectionLearner.PREFIX) }
            val q = OrionMemoryIndex.tokens(query)
            (if (q.isEmpty()) all else all.filter { OrionMemoryIndex.tokens(it).intersect(q).isNotEmpty() }.ifEmpty { all }).takeLast(3)
        }.getOrDefault(emptyList())
        if (corrections.isNotEmpty()) append("WHAT KINGI CORRECTED:\n").append(corrections.joinToString("\n") { "- " + it.removePrefix(OrionCorrectionLearner.PREFIX) }).append('\n')
        if (query.isNotBlank()) {
            val related = runCatching { OrionMemoryIndex.recall(c, query, 6, now) }.getOrDefault("")
            if (related.isNotBlank() && !related.startsWith("nothing related")) append("IN A SITUATION LIKE \"${one(query, 60)}\":\n").append(related).append('\n')
            val worked = runCatching { OrionOutsideReach.knownWays(c, query) }.getOrDefault("")
            if (worked.isNotBlank()) append(worked).append('\n')
        }
        val weak = runCatching { OrionForecast.summary(c, 3) }.getOrDefault("")
        if (weak.isNotBlank()) append(weak).append('\n')
        if (isBlank()) append("nothing recorded yet for that")
    }.trim()

    /** One prompt line: where he left off. Everything else is behind the history tool. */
    fun leftOff(c: Context, now: Long = System.currentTimeMillis()): String {
        val s = runCatching { OrionBrain.steps(c).lastOrNull() }.getOrNull() ?: return ""
        return "WHERE I LEFT OFF: ${ago(now - s.at)} I ${one(s.goal, 80)} using ${s.tool} (${if (s.ok) "worked" else "failed"}). For anything earlier, or a situation like this one, call the history tool before guessing."
    }
}

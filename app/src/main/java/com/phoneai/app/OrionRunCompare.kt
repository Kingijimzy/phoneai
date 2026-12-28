package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Orion notices himself. Every finished tool run is remembered with its time, tool path and failures.
 * When a similar task comes back, he is shown how the last one went before starting, and when it ends he
 * compares the two in plain facts: faster or slower, which tools changed, which failures appeared or vanished.
 * The comparison goes into his journal as a lesson, so the next run starts smarter.
 */
internal object OrionRunCompare {
    private const val PREFS = "orion_run_compare"
    private const val KEEP = 80
    private val stop = setOf("the", "and", "for", "with", "that", "this", "you", "your", "can", "please", "make", "have", "from", "into", "now", "want", "need", "just", "then", "when", "what", "orion", "again", "continue")

    data class Run(val sig: List<String>, val ms: Long, val tools: List<String>, val failed: Int, val at: Long)

    /** Pure: the words that identify a task, order-free. */
    internal fun signature(command: String): List<String> =
        Regex("[a-z0-9]{4,}").findAll(command.lowercase()).map { it.value }.filter { it !in stop }.distinct().sorted().take(10).toList()

    internal fun similarity(a: List<String>, b: List<String>): Double {
        if (a.isEmpty() || b.isEmpty()) return 0.0
        val inter = a.intersect(b.toSet()).size.toDouble()
        return inter / (a.size + b.size - inter)
    }

    internal fun fmt(ms: Long): String = if (ms < 90_000) "${ms / 1000}s" else "${ms / 60_000}m ${(ms / 1000) % 60}s"

    private fun path(tools: List<String>): String = tools.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(6).joinToString(", ") { it.key + if (it.value > 1) " x${it.value}" else "" }

    /** Pure: facts about how this run differs from the earlier one, or null when nothing is worth saying. */
    internal fun compare(prev: Run, now: Run): String? {
        val parts = ArrayList<String>()
        val big = Math.abs(now.ms - prev.ms) >= 45_000 && Math.abs(now.ms - prev.ms) * 100 >= 30 * maxOf(prev.ms, 1L)
        if (big) parts += if (now.ms < prev.ms) "took ${fmt(now.ms)} against ${fmt(prev.ms)} last time" else "took ${fmt(now.ms)}, longer than the ${fmt(prev.ms)} last time"
        val added = now.tools.toSet() - prev.tools.toSet()
        val dropped = prev.tools.toSet() - now.tools.toSet()
        if (added.isNotEmpty() && (big || now.failed != prev.failed)) parts += "new this time: " + added.take(4).joinToString(", ")
        if (dropped.isNotEmpty() && big) parts += "skipped this time: " + dropped.take(4).joinToString(", ")
        if (now.failed != prev.failed) parts += "${now.failed} failed calls now, ${prev.failed} before"
        if (now.tools.size != prev.tools.size && big) parts += "${now.tools.size} tool calls now, ${prev.tools.size} before"
        return if (parts.isEmpty()) null else parts.joinToString("; ")
    }

    private fun load(c: Context): MutableList<Run> {
        val arr = runCatching { JSONArray(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("runs", "[]")) }.getOrDefault(JSONArray())
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Run(o.optJSONArray("sig").toStrings(), o.optLong("ms"), o.optJSONArray("tools").toStrings(), o.optInt("failed"), o.optLong("at"))
        }.toMutableList()
    }

    private fun JSONArray?.toStrings(): List<String> = if (this == null) emptyList() else (0 until length()).map { optString(it) }

    private fun save(c: Context, runs: List<Run>) {
        val arr = JSONArray()
        runs.takeLast(KEEP).forEach { r -> arr.put(JSONObject().put("sig", JSONArray(r.sig)).put("ms", r.ms).put("tools", JSONArray(r.tools)).put("failed", r.failed).put("at", r.at)) }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("runs", arr.toString()).apply()
    }

    internal fun mostSimilar(runs: List<Run>, sig: List<String>, minScore: Double = 0.5): Run? =
        runs.filter { similarity(it.sig, sig) >= minScore }.maxByOrNull { it.at }

    /** Shown to Orion before a similar task starts. */
    fun priorBlock(c: Context, command: String): String {
        val sig = signature(command)
        val prev = runCatching { mostSimilar(load(c), sig) }.getOrNull() ?: return ""
        return "\n\nLast time you did a similar task: ${fmt(prev.ms)}, ${prev.tools.size} tool calls (${path(prev.tools)}), ${prev.failed} failed. " +
            "Use what worked, avoid what failed, and be at least as direct."
    }

    /** Records the finished run and returns a plain comparison with the closest earlier one, or null. */
    fun finish(c: Context, command: String, tools: List<String>, ms: Long, failed: Int, now: Long = System.currentTimeMillis()): String? {
        if (tools.isEmpty() || ms < 5_000) return null
        val runs = load(c)
        val sig = signature(command)
        val cur = Run(sig, ms, tools, failed, now)
        val note = mostSimilar(runs, sig)?.let { compare(it, cur) }
        runs += cur
        save(c, runs)
        return note
    }
}

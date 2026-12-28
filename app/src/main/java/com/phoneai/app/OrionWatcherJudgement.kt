package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Does the watcher's work help? Each hand-off to its worker is logged and later marked fixed or unresolved; a fix that keeps failing is not repeated. */
internal object OrionWatcherScore {
    data class Run(val key: String, val kind: String, val at: Long, val outcome: String)

    private const val PREFS = "orion_watcher_score"
    private const val SETTLE_MS = 30L * 60_000L
    private const val MAX = 60
    private const val DAY = 24L * 3_600_000L

    fun keyOf(item: OrionSecondBrain.Item) = item.kind + ":" + item.text.lowercase().filter { it.isLetterOrDigit() }.take(40)

    /** Pure: runs still pending after the settle time become fixed (item gone) or unresolved (item still waiting). */
    fun settle(runs: List<Run>, waitingKeys: Set<String>, now: Long): List<Run> =
        runs.map { if (it.outcome == "pending" && now - it.at >= SETTLE_MS) it.copy(outcome = if (it.key in waitingKeys) "unresolved" else "fixed") else it }

    /** Pure: an item whose earlier attempts failed twice in a day is not tried a third time. */
    fun blocked(runs: List<Run>, key: String, now: Long): Boolean =
        runs.count { it.key == key && it.outcome == "unresolved" && now - it.at < DAY } >= 2

    /** Pure: one line of honest numbers. */
    fun summary(runs: List<Run>): String {
        val done = runs.filter { it.outcome != "pending" }
        if (done.isEmpty()) return "no finished watcher runs yet"
        val fixed = done.count { it.outcome == "fixed" }
        return "$fixed of ${done.size} watcher runs fixed what they went after"
    }

    private fun load(c: Context): List<Run> = runCatching {
        val a = JSONArray(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("runs", "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); Run(o.optString("key"), o.optString("kind"), o.optLong("at"), o.optString("outcome", "pending")) }
    }.getOrDefault(emptyList())

    private fun save(c: Context, runs: List<Run>) {
        val a = JSONArray(runs.takeLast(MAX).map { JSONObject().put("key", it.key).put("kind", it.kind).put("at", it.at).put("outcome", it.outcome) })
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("runs", a.toString()).commit()
    }

    fun all(c: Context) = load(c)
    fun summary(c: Context) = summary(load(c))
    fun isBlocked(c: Context, item: OrionSecondBrain.Item, now: Long) = blocked(load(c), keyOf(item), now)

    fun record(c: Context, item: OrionSecondBrain.Item, now: Long) = save(c, load(c) + Run(keyOf(item), item.kind, now, "pending"))

    /** Settle old runs against what is waiting now, and turn a problem that keeps coming back into a belief he keeps. Returns the settled runs. */
    fun settleAndLearn(c: Context, waiting: List<OrionSecondBrain.Item>, now: Long): List<Run> {
        val settled = settle(load(c), waiting.map { keyOf(it) }.toSet(), now)
        save(c, settled)
        recurring(settled, now).forEach { (kind, n) ->
            runCatching {
                OrionBeliefs.form(c, "self", "The $kind problem keeps coming back ($n times this week); I look for the root cause, not another patch", 70,
                    "watcher saw it repeat", listOf("$n watcher runs on $kind in 7 days"), source = "watcher", now = now)
            }
        }
        return settled
    }

    /** Pure: kinds the watcher had to go after three or more times in a week. */
    fun recurring(runs: List<Run>, now: Long): List<Pair<String, Int>> =
        runs.filter { now - it.at < 7 * DAY }.groupingBy { it.kind }.eachCount().filter { it.value >= 3 }.toList()
}

/** A short note once a day: what the watcher did and what needs Kingi. */
internal object OrionWatcherBrief {
    private const val PREFS = "orion_watcher_brief"
    private const val DAY = 24L * 3_600_000L

    /** Pure: the text of the brief. */
    fun compose(notes: List<OrionWatcherMemory.Note>, scoreLine: String, waiting: List<OrionSecondBrain.Item>, since: Long): String {
        val did = notes.filter { it.at >= since && it.kind != "brief" }.takeLast(4).joinToString("; ") { it.text.take(80) }.ifBlank { "nothing new" }
        val need = if (waiting.isEmpty()) "nothing is waiting on you" else "waiting: " + OrionSecondBrain.brief(waiting.take(3))
        return "Overnight: $did. $need. ($scoreLine)"
    }

    /** At most once a day, from 6 in the morning local time. Returns the brief or null. */
    fun dueBrief(c: Context, now: Long = System.currentTimeMillis()): String? {
        val hour = java.util.Calendar.getInstance().apply { timeInMillis = now }.get(java.util.Calendar.HOUR_OF_DAY)
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val last = p.getLong("last", 0L)
        if (hour < 6 || now - last < DAY - 3_600_000L) return null
        val text = compose(OrionWatcherMemory.all(c), OrionWatcherScore.summary(c), OrionSecondBrain.gather(c, now), if (last == 0L) now - DAY else last)
        p.edit().putLong("last", now).commit()
        runCatching { OrionWatcherMemory.add(c, "brief", text, now) }
        return text
    }
}

/** Spot-check of Orion's finished jobs: does the reply admit a lesser version than the objective? Recorded for the watcher to follow up. */
internal object OrionWatcherReview {
    private const val PREFS = "orion_watcher_review"
    private val lesser = Regex("""(?i)\b(placeholder|stub(bed)?|mock(ed)? up|simplified version|skeleton|not (fully )?implemented|for now|stand-?in|partial(ly)? (done|implemented|built)|only the basics|left as a todo)\b""")
    private val bigJob = Regex("""(?i)\b(full|complete|entire|whole|everything|project|app|game|system|kit|engine|clone|port|rebuild)\b""")

    /** Pure: the objective, quoted, when a finished reply to a real job admits a lesser version. */
    fun lesserVersion(objective: String, reply: String, toolRounds: Int): String? {
        if (toolRounds < 3 || objective.isBlank() || !bigJob.containsMatchIn(objective)) return null
        return if (lesser.containsMatchIn(reply.takeLast(1500))) objective.take(100) else null
    }

    fun check(c: Context, command: String, objective: String, reply: String, toolRounds: Int, now: Long = System.currentTimeMillis()) {
        val flagged = lesserVersion(objective.ifBlank { command }, reply, toolRounds) ?: return
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (p.getString("text", "") == flagged && now - p.getLong("at", 0L) < 6L * 3_600_000L) return
        p.edit().putString("text", flagged).putLong("at", now).commit()
        runCatching { OrionWatcherMemory.add(c, "review", "Orion's last reply to \"$flagged\" admitted a lesser version", now) }
    }

    /** The open flag, if recent. */
    fun open(c: Context, now: Long): String? {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return p.getString("text", "")?.takeIf { it.isNotBlank() && now - p.getLong("at", 0L) < 24L * 3_600_000L && !p.getBoolean("handled", false) }
    }

    fun markHandled(c: Context) { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("handled", true).commit() }
}

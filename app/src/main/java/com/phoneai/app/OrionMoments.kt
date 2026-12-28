package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Shared moments: the night something finally held, the fight with a bug, a good laugh. One may come back when the talk touches it
 * or on its week or month mark, and then not again for days, so it feels remembered and not recited.
 */
internal object OrionMoments {
    private const val PREFS = "orion_moments_v1"
    private const val KEEP = 40
    private const val DAY = 24L * 60 * 60 * 1000
    private const val REST = 5 * DAY

    data class Moment(val id: String, val text: String, val at: Long, val recalledAt: Long = 0L)

    private val WIN = Regex("(?i)\\b(it (finally )?worked|it works now|we did it|you did it|i appreciate|no (more )?(crash|crashes|crashing|freeze|freezing)|finally (works|working|fixed)|that'?s amazing|great job)\\b|\\bwithout (it )?(crashing|freezing)\\b")
    private val NOT_A_WIN = Regex("(?i)\\b(not|never|didn'?t|doesn'?t|isn'?t|still)\\b.{0,20}\\b(work|working|worked|fixed)\\b|\\?\\s*$")

    fun isWin(message: String): Boolean = message.length <= 400 && WIN.containsMatchIn(message) && !NOT_A_WIN.containsMatchIn(message)

    private fun words(s: String) = Regex("[a-z0-9]{4,}").findAll(s.lowercase()).map { it.value }.toSet() -
        setOf("this", "that", "with", "have", "what", "your", "from", "when", "then", "they", "them", "will", "just", "like", "said")

    /** Pure: add one; the same moment told again is kept once. */
    fun with(list: List<Moment>, text: String, now: Long): List<Moment> {
        val clean = text.trim().replace(Regex("\\s+"), " ").take(220)
        if (clean.length < 8) return list
        val w = words(clean)
        val kept = list.filterNot { m ->
            val o = words(m.text)
            val union = w.union(o).size
            union > 0 && w.intersect(o).size.toDouble() / union >= 0.6
        }
        return (kept + Moment("m-" + java.lang.Long.toString(now, 36), clean, now)).takeLast(KEEP)
    }

    /** Pure: at most one moment worth bringing up now, or null. */
    fun pick(list: List<Moment>, message: String, now: Long): Moment? {
        val rested = list.filter { now - it.at >= DAY && (it.recalledAt == 0L || now - it.recalledAt >= REST) }
        val said = words(message)
        val touched = rested.map { it to words(it.text).intersect(said).size }.filter { it.second >= 2 }.maxByOrNull { it.second }?.first
        return touched ?: rested.lastOrNull { val age = (now - it.at) / DAY; age == 7L || age == 30L }
    }

    fun format(m: Moment, now: Long): String {
        val days = ((now - m.at) / DAY).coerceAtLeast(1)
        return "A SHARED MOMENT from $days day(s) ago: ${m.text}\nIf it fits what he is saying now, bring it back in one natural line, as someone who was there. If it does not fit, leave it."
    }

    fun all(c: Context): List<Moment> = runCatching {
        val a = JSONArray(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("m", "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Moment(o.getString("id"), o.getString("t"), o.getLong("at"), o.optLong("seen")) } }
    }.getOrDefault(emptyList())

    private fun save(c: Context, list: List<Moment>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("t", it.text).put("at", it.at).put("seen", it.recalledAt)) }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("m", a.toString()).apply()
    }

    @Synchronized fun add(c: Context, text: String): String {
        OrionBeliefs.refusal(text)?.let { return "not kept: $it" }
        save(c, with(all(c), text, System.currentTimeMillis()))
        return "kept"
    }

    @Synchronized fun remove(c: Context, id: String): String { save(c, all(c).filterNot { it.id == id }); return "forgotten" }

    /** A win he says out loud is kept by itself, with the job it was about. */
    fun hear(c: Context, message: String) {
        if (!isWin(message)) return
        val job = OrionCurrentJob.objective(c)
        add(c, "He said \"" + message.trim().take(100) + "\"" + if (job.isNotBlank()) " after the job: " + job.take(100) else "")
    }

    @Synchronized fun block(c: Context, message: String, now: Long = System.currentTimeMillis()): String {
        val list = all(c)
        val m = pick(list, message, now) ?: return ""
        save(c, list.map { if (it.id == m.id) it.copy(recalledAt = now) else it })
        return format(m, now)
    }
}

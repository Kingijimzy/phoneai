package com.phoneai.app

import android.content.Context
import org.json.JSONArray

/**
 * What he is doing and owes right now, in one place, kept by code instead of recalled by the model: the goal he is on, the loops he
 * left open, and the last thing he did. Rebuilt nowhere else, so a new chat, a new model or a restart all see the same state.
 */
internal object OrionSelfState {
    private const val PREFS = "orion_self_state"
    const val MAX_LOOPS = 6
    const val SOURCE = "unfinished"
    private const val LOOP_LIFE_MS = 3 * 86_400_000L

    data class Loop(val text: String, val at: Long)

    private val unfinished = Regex("""(?i)\b(still need|not (yet )?(finished|done|complete)|next i (will|'ll)|i will (now |then )?(continue|finish|fix|check)|couldn't finish|could not finish|failed|stopped|unable to|left to do|remaining)\b""")
    private val finished = Regex("""(?i)\b(done|finished|completed|fixed|pushed|installed|saved|works?|all set)\b""")

    /** Pure: does this reply leave something owed. */
    fun looksUnfinished(reply: String): Boolean {
        val tail = reply.takeLast(500)
        return unfinished.containsMatchIn(tail) && !(finished.containsMatchIn(tail) && !unfinished.containsMatchIn(tail.takeLast(200)))
    }

    private fun one(s: String, n: Int) = s.replace(Regex("\\s+"), " ").trim().take(n)

    /** Pure: the loops after this exchange. A finished request closes its own loop; an unfinished one opens or keeps it. Old loops age out. */
    fun fold(loops: List<Loop>, request: String, reply: String, now: Long): List<Loop> {
        val key = one(request, 90)
        val kept = loops.filter { now - it.at < LOOP_LIFE_MS && it.text != key }
        val next = if (looksUnfinished(reply) && key.length >= 8) kept + Loop(key, now) else kept
        return next.takeLast(MAX_LOOPS)
    }

    private fun sp(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun loops(c: Context): List<Loop> = runCatching {
        val a = JSONArray(sp(c).getString("loops", "[]"))
        (0 until a.length()).map { val o = a.getJSONObject(it); Loop(o.getString("t"), o.getLong("at")) }
    }.getOrDefault(emptyList())

    fun record(c: Context, request: String, reply: String, now: Long = System.currentTimeMillis()) {
        runCatching {
            val before = loops(c)
            val after = fold(before, request, reply, now)
            // Connected to the machinery that already acts on its own: what he leaves unfinished becomes a loop the resume tick can finish,
            // and what he then finishes is closed there too, so nothing is picked up twice.
            after.filter { n -> before.none { it.text == n.text } }.forEach { runCatching { OrionOpenLoops.add(c, it.text, SOURCE, now + 6 * 3_600_000L) } }
            before.filter { o -> after.none { it.text == o.text } }.forEach { runCatching { OrionOpenLoops.closeFor(c, SOURCE, it.text) } }
            val a = JSONArray()
            after.forEach { a.put(org.json.JSONObject().put("t", it.text).put("at", it.at)) }
            sp(c).edit().putString("loops", a.toString()).putString("goal", one(request, 140)).putString("did", one(reply, 160)).putLong("at", now).apply()
        }
    }

    /** Ages loops out without a new exchange (used by the idle consolidation). */
    fun age(c: Context, now: Long = System.currentTimeMillis()) {
        runCatching {
            val a = JSONArray()
            loops(c).filter { now - it.at < LOOP_LIFE_MS }.forEach { a.put(org.json.JSONObject().put("t", it.text).put("at", it.at)) }
            sp(c).edit().putString("loops", a.toString()).apply()
        }
    }

    fun promptBlock(c: Context, now: Long = System.currentTimeMillis()): String {
        val p = sp(c)
        val goal = p.getString("goal", "").orEmpty()
        if (goal.isBlank()) return ""
        val open = loops(c)
        return buildString {
            append("MY STATE: last he asked \"").append(goal).append("\" (").append(OrionHistory.ago(now - p.getLong("at", now))).append(").")
            if (open.isNotEmpty()) append(" Left open and still mine: ").append(open.joinToString("; ") { "\"${it.text}\"" }).append(". If he comes back to one, pick it up; do not make him repeat it.")
        }
    }
}

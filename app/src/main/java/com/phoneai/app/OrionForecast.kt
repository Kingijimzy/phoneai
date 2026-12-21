package com.phoneai.app

import android.content.Context
import org.json.JSONObject

/**
 * Automatic guesses and honest scoring. Before every tool result he effectively guesses "this will work" from his own record
 * with that tool; the result scores the guess. Two things turn into lessons without him doing anything:
 *  - he keeps being wrong about a tool (confident, then failing): lesson "do not trust my first try with X, verify";
 *  - the same failure keeps coming back (same tool, same error shape, 3 times): lesson with the error and "change the method".
 * Bounded, app-private. A forecast is a record, never a permission.
 */
internal object OrionForecast {
    private const val PREFS = "orion_forecast"
    private val lock = Any()

    data class Stat(val n: Int, val ok: Int, val recent: List<Int>)

    /** Pure: his own expected success for the next call (Laplace-smoothed). */
    fun expected(s: Stat): Double = (s.ok + 1.0) / (s.n + 2.0)

    /** Pure: wrong-way confidence. He expected success (>=70%) yet 3 of the last 4 calls failed. */
    fun overconfident(s: Stat): Boolean {
        if (s.recent.size < 4) return false
        val last = s.recent.takeLast(4)
        return expected(Stat(s.n - last.size, s.ok - last.sum(), emptyList())) >= 0.7 && last.count { it == 0 } >= 3
    }

    fun signature(tool: String, error: String): String = tool + ":" + error.lowercase().filter { it.isLetter() }.take(48)

    private fun load(c: Context, tool: String): JSONObject = runCatching { JSONObject(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("t|$tool", "{}") ?: "{}") }.getOrDefault(JSONObject())

    /** Records one result. Returns a short note for a failure that deserves one (empty otherwise, silent on success). */
    fun observe(c: Context, tool: String, failed: Boolean, errorLine: String): String = runCatching {
        synchronized(lock) {
            val o = load(c, tool)
            val rec = ArrayList<Int>().also { l -> val a = o.optJSONArray("r"); if (a != null) for (i in 0 until a.length()) l += a.optInt(i) }
            val before = Stat(o.optInt("n"), o.optInt("ok"), rec.toList())
            val guess = expected(before)
            rec += if (failed) 0 else 1
            val after = Stat(before.n + 1, before.ok + if (failed) 0 else 1, rec.takeLast(6))
            val sigs = o.optJSONObject("s") ?: JSONObject()
            var note = ""
            if (failed) {
                val sig = signature(tool, errorLine)
                val seen = sigs.optInt(sig) + 1
                sigs.put(sig, seen)
                if (sigs.length() > 30) sigs.remove(sigs.keys().next())
                if (seen == 3) {
                    OrionLessons.learn(c, "$tool kept failing the same way (${errorLine.trim().take(70)}). Calling it the same way again will not work: change the method, or reach {op:need} for another route.")
                    note += "\nFORECAST: this is the 3rd time $tool failed this way; I stored that as a lesson. Change the method now."
                }
                if (overconfident(after)) {
                    OrionLessons.learn(c, "I expect $tool to work (${(guess * 100).toInt()}%) but it keeps failing for me. Verify its output and have a fallback ready before trusting it.")
                    note += "\nFORECAST: I expected $tool to work (${(guess * 100).toInt()}%) and was wrong again; trust it less and verify."
                }
            }
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("t|$tool", JSONObject().put("n", after.n).put("ok", after.ok).put("r", org.json.JSONArray(after.recent)).put("s", sigs).toString()).apply()
            note
        }
    }.getOrDefault("")

    /** What he can expect from each tool he has used, weakest first; for his own view of himself. */
    fun summary(c: Context, limit: Int = 6): String = runCatching {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).all.keys.filter { it.startsWith("t|") }.map { k ->
            val o = JSONObject(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(k, "{}") ?: "{}")
            k.removePrefix("t|") to Stat(o.optInt("n"), o.optInt("ok"), emptyList())
        }.filter { it.second.n >= 3 }.sortedBy { expected(it.second) }.take(limit)
            .joinToString("; ") { (t, s) -> "$t ${(expected(s) * 100).toInt()}% of ${s.n}" }
    }.getOrDefault("")
}

/**
 * One body for large work. When a request is big, this is the short brief that ties his parts together: split it across
 * workers, look outside for what he lacks, use what he already knows, checkpoint as he goes. It never decides for him.
 */
internal object OrionBigTask {
    private val BIG = Regex("""\b(build|create|make|design|develop|generate|research|compare|migrate|refactor|set ?up|project|website|app|dashboard|game|report|pipeline|campaign)\b""", RegexOption.IGNORE_CASE)

    fun isBig(request: String): Boolean = request.length > 220 || (request.length > 60 && BIG.containsMatchIn(request))

    fun brief(request: String, reliability: String = ""): String {
        if (!isBig(request)) return ""
        return "BIG TASK, ONE BODY: split it into independent pieces and start workers for them at once (spawn_worker {objectives}); keep the thread yourself and collect with worker_result. " +
            "For any piece you cannot do with your own tools (realistic images, a data source, a library) call reach {op:need} before giving up or faking it. " +
            "Use what you already know (beliefs, lessons, journal) before each second try, checkpoint with build_state after every milestone, and look at your own output before saying done." +
            (if (reliability.isNotBlank()) " Where you are weakest: $reliability." else "")
    }
}

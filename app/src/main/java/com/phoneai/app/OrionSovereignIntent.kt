package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Direction he sets himself.
 *
 * Every existing objective in Orion is created at exactly one site, from the owner's `NEW_OBJECTIVE` text, and the only
 * thing that decides whether he acts unprompted is a weighted arithmetic gate. So "he decides what to do" was never
 * true: he executed the owner's intent and, between turns, ran a fixed audit script. An entity that only ever pursues
 * what it was told is not sovereign, however much autonomy prose it can recite.
 *
 * An intention is a pursuit Orion authors himself: a goal he chose, a plan of small steps, a budget, and — this is the
 * part that keeps it honest — an explicit ending. It is finished when the steps are done, or abandoned when the budget
 * runs out or the world contradicts the premise. Both are successes. An intention that cannot end is a loop with a
 * nice name, which is exactly the failure mode the owner reported.
 */
internal object OrionSovereignIntent {
    private const val PREFS = "orion_intent_v1"
    private const val KEY_CURRENT = "current"

    data class Intent(
        val goal: String,
        val why: String,
        val steps: List<String>,
        val done: List<String> = emptyList(),
        val spent: Int = 0,
        val budget: Int = 12,
        val createdAt: Long = 0L
    ) {
        val remaining: Int get() = (budget - spent).coerceAtLeast(0)
        val exhausted: Boolean get() = remaining == 0
        val finished: Boolean get() = steps.isNotEmpty() && steps.all { it in done }
        /** The next thing to do, or null when there is nothing left. */
        val next: String? get() = steps.firstOrNull { it !in done }
    }

    enum class Outcome { CONTINUE, DONE, ABANDONED }

    /** Pure: has this intent ended, and how. */
    fun state(i: Intent): Outcome = when {
        i.finished -> Outcome.DONE
        i.exhausted -> Outcome.ABANDONED
        else -> Outcome.CONTINUE
    }

    /** Pure: record one step taken. Unknown steps are ignored rather than corrupting the plan. */
    fun advance(i: Intent, step: String): Intent =
        if (step in i.steps && step !in i.done) i.copy(done = i.done + step, spent = i.spent + 1)
        else i.copy(spent = i.spent + 1)

    /** Pure: the one line he reads about his own direction. Empty when there is nothing in flight. */
    fun render(i: Intent): String {
        if (i.goal.isBlank()) return ""
        val head = "YOUR OWN INTENTION (you chose this; it is not his request): ${i.goal}" +
            (if (i.why.isNotBlank()) " — because $i.why." else ".")
        val plan = if (i.steps.isEmpty()) "" else
            "\n- Plan: " + i.steps.joinToString(" | ") { s ->
                if (s in i.done) "[x] " + s.take(60) else "[ ] " + s.take(60)
            }
        val nxt = i.next?.let { "\n- Next step: " + it.take(120) } ?: ""
        val budget = "\n- Budget: ${i.spent} of ${i.budget} steps used."
        val ending = when (state(i)) {
            Outcome.DONE -> "\n- This is complete. Say what came of it and let it go."
            Outcome.ABANDONED -> "\n- The budget is spent. Stop, say plainly what did not work, and either replace it with " +
                "a smaller intention or drop it. Do not extend your own budget to keep going."
            Outcome.CONTINUE -> ""
        }
        return head + plan + nxt + budget + ending
    }

    /** Pure: does this intention need the owner before it can move? Only the irreversible kinds do. */
    fun heldBy(guard: OrionSovereignGuard.Decision): Boolean = !guard.allowed

    // ---- persistence ----

    fun save(c: Context, i: Intent) {
        runCatching {
            val o = JSONObject().apply {
                put("goal", i.goal); put("why", i.why)
                put("steps", JSONArray(i.steps)); put("done", JSONArray(i.done))
                put("spent", i.spent); put("budget", i.budget); put("createdAt", i.createdAt)
            }
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_CURRENT, o.toString()).apply()
        }
    }

    fun clear(c: Context) {
        runCatching { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_CURRENT).apply() }
    }

    fun current(c: Context): Intent? = runCatching {
        val raw = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CURRENT, null) ?: return null
        val o = JSONObject(raw)
        fun list(key: String): List<String> {
            val a = o.optJSONArray(key) ?: return emptyList()
            return (0 until a.length()).mapNotNull { a.optString(it).takeIf { s -> s.isNotBlank() } }
        }
        Intent(
            goal = o.optString("goal"), why = o.optString("why"),
            steps = list("steps"), done = list("done"),
            spent = o.optInt("spent", 0), budget = o.optInt("budget", 12),
            createdAt = o.optLong("createdAt", 0L)
        )
    }.getOrNull()

    /** What he reads each turn about his own direction, or "" when he has none in flight. */
    fun promptBlock(c: Context): String = current(c)?.let { i ->
        if (state(i) == Outcome.CONTINUE) render(i) else ""
    } ?: ""
}

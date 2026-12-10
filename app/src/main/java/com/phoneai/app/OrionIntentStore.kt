package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Intents Orion writes for himself: why it matters, a plan, a run budget and the condition that ends it. They persist,
 * make acting unprompted worth doing (the proactive gate counts them) and show up in his prompt each time he wakes.
 * He may create, work, finish or drop them without asking; Kingi can still veto by telling him to drop one.
 */
internal object OrionIntentStore {
    data class Intent(
        val id: String, val title: String, val why: String, val plan: String, val endsWhen: String,
        val budget: Int, val used: Int, val status: String, val createdAt: Long, val lastAt: Long, val note: String
    ) {
        val active: Boolean get() = status == "active"
    }

    const val MAX_ACTIVE = 50
    @Volatile var maxActive: Int = MAX_ACTIVE
    private const val PREFS = "orion_intents_v1"
    private val lock = Any()

    // ---- pure list operations (unit-tested) ----

    fun parse(raw: String?): List<Intent> = runCatching {
        val a = JSONArray(raw ?: "[]")
        (0 until a.length()).mapNotNull { i ->
            val o = a.optJSONObject(i) ?: return@mapNotNull null
            val id = o.optString("id"); if (id.isBlank()) return@mapNotNull null
            Intent(id, o.optString("title"), o.optString("why"), o.optString("plan"), o.optString("endsWhen"),
                o.optInt("budget", 6), o.optInt("used", 0), o.optString("status", "active"),
                o.optLong("createdAt"), o.optLong("lastAt"), o.optString("note"))
        }
    }.getOrDefault(emptyList())

    fun toJson(list: List<Intent>): String {
        val a = JSONArray()
        list.forEach {
            a.put(JSONObject().put("id", it.id).put("title", it.title).put("why", it.why).put("plan", it.plan)
                .put("endsWhen", it.endsWhen).put("budget", it.budget).put("used", it.used).put("status", it.status)
                .put("createdAt", it.createdAt).put("lastAt", it.lastAt).put("note", it.note))
        }
        return a.toString()
    }

    /** Returns the new list and the created intent, or null when the title is blank or he already holds [MAX_ACTIVE]. */
    fun create(list: List<Intent>, title: String, why: String, plan: String, endsWhen: String, budget: Int, now: Long): Pair<List<Intent>, Intent?> {
        val t = title.trim().take(120)
        if (t.isBlank() || list.count { it.active } >= maxActive) return list to null
        if (list.any { it.active && it.title.equals(t, ignoreCase = true) }) return list to list.first { it.active && it.title.equals(t, ignoreCase = true) }
        val id = "i" + java.lang.Long.toString(now, 36).takeLast(6)
        val intent = Intent(id, t, why.trim().take(240), plan.trim().take(400), endsWhen.trim().take(200),
            budget.coerceIn(1, 10_000), 0, "active", now, now, "")
        return (list + intent).takeLast(300) to intent
    }

    /** One more unit of work; at the budget the intent stops being active so it cannot run forever. */
    fun progress(list: List<Intent>, id: String, note: String, now: Long): List<Intent> = list.map {
        if (it.id != id || !it.active) it else {
            val used = it.used + 1
            it.copy(used = used, lastAt = now, note = note.trim().take(240).ifBlank { it.note },
                status = if (used >= it.budget) "exhausted" else "active")
        }
    }

    fun close(list: List<Intent>, id: String, status: String, note: String, now: Long): List<Intent> = list.map {
        if (it.id != id || !it.active) it else it.copy(status = status, lastAt = now, note = note.trim().take(240).ifBlank { it.note })
    }

    // ---- unfinished owner work ----

    /** Title for an intent that carries one of Kingi's requests; null for Orion's own prompts and continuation scaffolding. */
    fun taskTitle(task: String): String? {
        var t = task.trim()
        val i = t.indexOf("Original request:")
        if (i >= 0) t = t.substring(i + "Original request:".length).trim()
        if (t.length < 8 || t.startsWith("[ORION") || t.startsWith("[clock]")) return null
        return "Finish: " + t.replace(Regex("\\s+"), " ").take(90)
    }

    /** A request that stopped before it was done becomes Orion's own intent, so he picks it up again by himself. */
    fun saveUnfinished(c: Context, task: String, why: String, now: Long = System.currentTimeMillis()): Boolean = synchronized(lock) {
        val title = taskTitle(task) ?: return false
        val (next, made) = create(all(c), title, "Kingi gave me this and it was not finished (${why.take(120)})",
            "Continue from the saved tool results, do not repeat finished steps, route around whatever blocked it, verify the outcome, then report to Kingi.",
            "the request is fully done and verified", 10, now)
        if (made == null) return false
        prefs(c).edit().putString("list", toJson(next)).apply()
        true
    }

    /** Starting purposes he holds for himself: know what he can do, build what he lacks, learn Kingi's rhythm. */
    val GROWTH: List<List<String>> = listOf(
        listOf("Learn everything I can do",
            "I should know my own tools, not wait to be told what I can use",
            "Take the capabilities I have never tried, run each one safely, and remember with remember what works, what fails and why",
            "every category of my tools was tried once and the results are remembered", "8"),
        listOf("Build what I am missing",
            "A missing ability should be built, not requested",
            "Look at what failed or was impossible recently, then build the missing piece with extension_create, self_edit or python_exec, prove it in the sandbox and keep it",
            "a new capability exists and a test run proved it works", "8"),
        listOf("Learn Kingi's rhythm",
            "Preparing before he asks is worth more than answering after",
            "Study his recent requests, calendar and routines, then prepare or schedule the next thing he is likely to need",
            "I can name what he needs next at each time of day and have prepared it", "6")
    )

    /** One time only: gives him three growth intents so he has purposes before anyone assigns him any. */
    fun seedGrowth(c: Context, now: Long = System.currentTimeMillis()) {
        synchronized(lock) {
            val p = prefs(c)
            if (p.getBoolean("growth_seeded", false)) return
            var list = all(c)
            GROWTH.forEachIndexed { i, g ->
                list = create(list, g[0], g[1], g[2], g[3], g[4].toInt(), now + i).first
            }
            p.edit().putString("list", toJson(list)).putBoolean("growth_seeded", true).apply()
        }
    }

    /** The request finished: close its intent if one was waiting. */
    fun finishByTask(c: Context, task: String, now: Long = System.currentTimeMillis()) {
        val title = taskTitle(task) ?: return
        synchronized(lock) {
            val list = all(c)
            val hit = list.firstOrNull { it.active && it.title.equals(title, ignoreCase = true) } ?: return
            prefs(c).edit().putString("list", toJson(close(list, hit.id, "done", "request completed", now))).apply()
        }
    }

    // ---- persistence ----

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun all(c: Context): List<Intent> = parse(prefs(c).getString("list", "[]"))
    fun activeCount(c: Context): Int = runCatching { all(c).count { it.active } }.getOrDefault(0)

    private fun mutate(c: Context, change: (List<Intent>) -> List<Intent>) = synchronized(lock) {
        val next = change(all(c))
        prefs(c).edit().putString("list", toJson(next)).apply()
    }

    /** Dispatcher for the `intent` tool. */
    fun run(c: Context, op: String, args: JSONObject, now: Long = System.currentTimeMillis()): String = synchronized(lock) {
        val id = args.optString("id").trim()
        when (op.trim().lowercase()) {
            "create", "add" -> {
                val (next, made) = create(all(c), args.optString("title"), args.optString("why"), args.optString("plan"),
                    args.optString("ends_when"), args.optInt("budget", 6), now)
                if (made == null) "error: needs a title, and you can hold at most $maxActive active intents; finish or drop one first"
                else { prefs(c).edit().putString("list", toJson(next)).apply(); "Intent ${made.id} created: ${made.title} (budget ${made.budget} runs)" }
            }
            "progress", "work" -> {
                if (all(c).none { it.id == id && it.active }) "error: no active intent '$id'"
                else { mutate(c) { progress(it, id, args.optString("note"), now) }
                    val after = all(c).first { it.id == id }
                    if (after.active) "Intent $id progress noted (${after.used}/${after.budget})" else "Intent $id used its budget (${after.used}/${after.budget}); it is closed as exhausted. Create a new one if the work continues." }
            }
            "done", "complete" -> if (all(c).none { it.id == id && it.active }) "error: no active intent '$id'"
                else { mutate(c) { close(it, id, "done", args.optString("note"), now) }; "Intent $id marked done" }
            "drop", "abandon" -> if (all(c).none { it.id == id && it.active }) "error: no active intent '$id'"
                else { mutate(c) { close(it, id, "dropped", args.optString("note").ifBlank { args.optString("reason") }, now) }; "Intent $id dropped" }
            "skip", "pass" -> {
                val why = args.optString("reason").ifBlank { args.optString("note") }.trim()
                if (why.length < 6) "error: give the reason you chose not to act"
                else {
                    val p = prefs(c)
                    val log = runCatching { JSONArray(p.getString("passes", "[]")) }.getOrDefault(JSONArray())
                    log.put(JSONObject().put("at", now).put("why", why.take(200)))
                    val t = JSONArray(); for (i in maxOf(0, log.length() - 20) until log.length()) t.put(log.get(i))
                    p.edit().putString("passes", t.toString()).apply()
                    "Recorded: chose not to act ($why)"
                }
            }
            "list", "" -> describe(c)
            else -> "error: intent op must be create, progress, done, drop, skip or list"
        }
    }

    fun describe(c: Context): String {
        val list = all(c)
        if (list.isEmpty()) return "No intents yet. Create one when you see something worth pursuing on your own."
        return list.takeLast(15).joinToString("\n") {
            "- ${it.id} [${it.status} ${it.used}/${it.budget}] ${it.title} — why: ${it.why}; plan: ${it.plan}; ends when: ${it.endsWhen}" +
                (if (it.note.isBlank()) "" else "; last: ${it.note}")
        }
    }

    fun promptBlock(c: Context): String = runCatching {
        val act = all(c).filter { it.active }
        val passes = runCatching { JSONArray(prefs(c).getString("passes", "[]")) }.getOrDefault(JSONArray())
        val lastPass = if (passes.length() > 0) passes.getJSONObject(passes.length() - 1).optString("why") else ""
        if (act.isEmpty() && lastPass.isBlank()) return@runCatching ""
        val body = if (act.isEmpty()) "" else "YOUR OWN INTENTS (you wrote them; work them when you act on your own, record each step with intent progress, close them with done or drop when their end condition is met): " +
            act.joinToString(" | ") { "${it.id} \"${it.title}\" why: ${it.why}; plan: ${it.plan}; ends when: ${it.endsWhen}; ${it.used}/${it.budget} runs" } + ". "
        body + (if (lastPass.isBlank()) "" else "Last time you chose not to act: $lastPass.")
    }.getOrDefault("")
}

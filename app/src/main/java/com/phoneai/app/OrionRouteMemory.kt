package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Hermes keeps "how I did it last time" as skills; Antigravity keeps a knowledge base; Claude Code keeps notes.
 * Orion's version is the plainest possible: the real history of how recent jobs actually went — what was asked,
 * the tool sequence that was used, how many steps and failures it took, and where the result lives. It is shown
 * as evidence and Orion judges whether the new job is the same kind, so a repeat job takes the direct route
 * instead of rediscovering it. No model call, no latency, nothing scripted.
 */
internal object OrionRouteMemory {
    data class Route(val goal: String, val path: String, val steps: Int, val failed: Int, val worked: Boolean, val dir: String, val at: Long)

    private const val PREFS = "orion_route_memory"
    private const val MAX = 8
    private val lock = Any()
    private var goal = ""
    private var startedAt = 0L
    private val tools = ArrayList<String>()
    private var failed = 0
    private var lastFailed = false
    private var dir = ""

    /** Pure: "dev_write×3 → dev_shell → show_file", at most six groups. */
    internal fun compress(names: List<String>): String {
        val groups = ArrayList<Pair<String, Int>>()
        for (n in names) if (groups.isNotEmpty() && groups.last().first == n) groups[groups.size - 1] = n to groups.last().second + 1 else groups += n to 1
        val shown = groups.take(6).joinToString(" → ") { (n, c) -> if (c > 1) "$n×$c" else n }
        return if (groups.size > 6) "$shown → …" else shown
    }

    /** Pure: a route worked when it ended on a good step and failures stayed the minority. */
    internal fun worked(steps: Int, failed: Int, lastFailed: Boolean) = steps > 0 && !lastFailed && failed * 2 <= steps

    internal fun dirOf(args: JSONObject): String {
        val p = listOf("path", "filename", "file", "dir", "directory").map { args.optString(it).trim() }.firstOrNull { it.startsWith("/") } ?: return ""
        val slash = p.lastIndexOf('/')
        return if (slash > 0 && p.substring(slash + 1).contains('.')) p.substring(0, slash) else p
    }

    /** Starts a new job; the previous one, if it did real work, is closed into history first. */
    fun begin(c: Context, newGoal: String, now: Long = System.currentTimeMillis()) {
        if (newGoal.isBlank() || newGoal.trimStart().startsWith("[ORION")) return
        val closed = synchronized(lock) {
            val r = if (tools.size >= 2) Route(goal, compress(tools), tools.size, failed, worked(tools.size, failed, lastFailed), dir, startedAt) else null
            goal = newGoal.replace(Regex("\\s+"), " ").take(110); startedAt = now
            tools.clear(); failed = 0; lastFailed = false; dir = ""
            r
        }
        if (closed != null) save(c, listOf(closed) + load(c))
    }

    fun step(name: String, args: JSONObject, wasFailure: Boolean) = synchronized(lock) {
        if (goal.isEmpty()) return@synchronized
        tools += name
        lastFailed = wasFailure
        if (wasFailure) failed++
        dirOf(args).takeIf { it.isNotBlank() && !wasFailure }?.let { dir = it }
    }

    internal fun format(routes: List<Route>): String {
        if (routes.isEmpty()) return ""
        return "RECENT ROUTES (real history of how jobs actually went, newest first — if the new job is the same kind, take the " +
            "direct route that worked and skip what failed; if it is different, ignore this):\n" +
            routes.take(5).joinToString("\n") { r ->
                "- \"${r.goal}\" → ${r.path} (${r.steps} steps, ${r.failed} failed, ${if (r.worked) "worked" else "did not finish"})" +
                    if (r.dir.isNotBlank()) " → ${r.dir}" else ""
            }
    }

    fun summary(c: Context): String = format(load(c))

    internal fun toJson(routes: List<Route>): JSONArray = JSONArray().also { a ->
        routes.take(MAX).forEach { a.put(JSONObject().put("g", it.goal).put("p", it.path).put("s", it.steps).put("f", it.failed).put("w", it.worked).put("d", it.dir).put("t", it.at)) }
    }

    private fun load(c: Context): List<Route> = runCatching {
        val a = JSONArray(c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("routes", "[]"))
        (0 until a.length()).map { a.getJSONObject(it).let { o -> Route(o.optString("g"), o.optString("p"), o.optInt("s"), o.optInt("f"), o.optBoolean("w"), o.optString("d"), o.optLong("t")) } }
    }.getOrDefault(emptyList())

    private fun save(c: Context, routes: List<Route>) {
        c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("routes", toJson(routes).toString()).apply()
    }
}

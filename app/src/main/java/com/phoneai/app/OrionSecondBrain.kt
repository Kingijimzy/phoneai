package com.phoneai.app

import android.content.Context

/**
 * What the Soul Watcher looks at besides the machine itself: Kingi's world. It gathers what is waiting on him or on Orion (open loops past due,
 * follow-ups, guesses ready to check, an unfinished objective), ranks it, and keeps the top few as one short brief. No model call, no outside action:
 * it surfaces the item for review and records it, and Orion's own turns read the same brief.
 */
internal object OrionSecondBrain {
    data class Item(val kind: String, val text: String, val score: Int)

    private const val PREFS = "orion_second_brain"
    private const val EVERY_MS = 6L * 3_600_000L
    private const val OBJECTIVE_STALE_MS = 2L * 3_600_000L

    private const val OUTSIDE_EVERY_MS = 30L * 60_000L
    private const val SNOOZE_MS = 24L * 3_600_000L
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** Pure: the one line CI deserves from a GitHub "actions/runs" answer, or "" when the newest run is not a failure. */
    fun ciLine(json: String): String = runCatching {
        val runs = org.json.JSONObject(json).optJSONArray("workflow_runs") ?: return ""
        val r = runs.optJSONObject(0) ?: return ""
        if (r.optString("conclusion") != "failure") return ""
        "CI failed on " + r.optString("head_branch") + ": " + r.optString("display_title").take(70)
    }.getOrDefault("")

    /** Outside eyes, every 30 minutes at most, only with GitHub connected: newest CI run and unread notifications. Network: call off the main thread. */
    fun refreshOutside(c: Context, now: Long = System.currentTimeMillis()) {
        val p = prefs(c)
        if (now - p.getLong("outsideAt", 0L) < OUTSIDE_EVERY_MS) return
        p.edit().putLong("outsideAt", now).commit()
        if (android.os.Looper.getMainLooper().thread == Thread.currentThread()) {
            Thread { runCatching { fetchOutside(c) } }.apply { isDaemon = true }.start()
        } else fetchOutside(c)
    }

    private fun fetchOutside(c: Context) {
        val p = prefs(c)
        val repo = p.getString("repo", null) ?: "Kingijimzy/phoneai"
        val runs = runCatching { GithubConnector.get(c, "/repos/$repo/actions/runs?per_page=3") }.getOrDefault("")
        val ci = if (runs.startsWith("error")) "" else ciLine(runs)
        val note = runCatching { GithubConnector.get(c, "/notifications?per_page=30") }.getOrDefault("")
        val unread = if (note.startsWith("error")) 0 else runCatching { org.json.JSONArray(note).length() }.getOrDefault(0)
        p.edit().putString("ci", ci).putInt("unread", unread).commit()
    }

    fun setRepo(c: Context, repo: String): String {
        val r = repo.trim()
        if (!Regex("[A-Za-z0-9_.-]{1,100}/[A-Za-z0-9_.-]{1,100}").matches(r)) return "give the repo as OWNER/REPO"
        prefs(c).edit().putString("repo", r).putLong("outsideAt", 0L).commit()
        return "watcher now watches $r"
    }

    /** He can set an item aside for a day ("dismiss"), or list what is waiting. */
    fun snooze(c: Context, kind: String, now: Long = System.currentTimeMillis()): String {
        val k = kind.trim().lowercase()
        if (k.isBlank()) return "say which kind to set aside: " + gather(c, now).joinToString { it.kind }.ifBlank { "nothing is waiting" }
        val o = runCatching { org.json.JSONObject(prefs(c).getString("snooze", "{}")) }.getOrDefault(org.json.JSONObject())
        o.put(k, now + SNOOZE_MS); prefs(c).edit().putString("snooze", o.toString()).commit()
        return "set aside for a day: $k"
    }

    fun listing(c: Context, now: Long = System.currentTimeMillis()): String =
        gather(c, now).sortedByDescending { it.score }.joinToString("\n") { "${it.kind}: ${it.text} (${it.score})" }.ifBlank { "nothing is waiting" }

    private fun snoozed(c: Context, kind: String, now: Long): Boolean =
        runCatching { org.json.JSONObject(prefs(c).getString("snooze", "{}")).optLong(kind.lowercase(), 0L) > now }.getOrDefault(false)

    /** Pure ranking: overdue commitments first, then follow-ups, then an unfinished objective, then guesses to check. Newest-overdue breaks ties. */
    fun rank(items: List<Item>, limit: Int = 3): List<Item> =
        items.filter { it.text.isNotBlank() }.sortedByDescending { it.score }.take(limit)

    fun brief(items: List<Item>): String =
        if (items.isEmpty()) "" else items.joinToString("; ") { it.kind + ": " + it.text.take(90) }

    fun gather(c: Context, now: Long = System.currentTimeMillis()): List<Item> = gatherAll(c, now).filterNot { snoozed(c, it.kind, now) }

    private fun gatherAll(c: Context, now: Long): List<Item> = buildList {
        runCatching {
            val p = prefs(c)
            p.getString("ci", "")?.takeIf { it.isNotBlank() }?.let { add(Item("ci", it, 85)) }
            p.getInt("unread", 0).takeIf { it > 0 }?.let { add(Item("github inbox", "$it unread GitHub notifications", 35)) }
        }
        runCatching {
            OrionOpenLoops.due(c, now).take(5).forEach { l ->
                val late = if (l.dueAt > 0) ((now - l.dueAt) / 3_600_000L).toInt().coerceIn(0, 48) else 0
                add(Item("promise", l.objective, 90 + late))
            }
        }
        runCatching {
            OrionFollowUpStore.pending(c).filter { it.dueAt != null && it.dueAt <= now }.take(5).forEach { add(Item("follow-up", it.text, 80)) }
        }
        runCatching {
            val l = OrionObjectiveLedger.load(c)
            if (l.objective.isNotBlank() && l.at > 0 && now - l.at in OBJECTIVE_STALE_MS..(6L * 3_600_000L)) add(Item("unfinished job", l.objective, 70))
        }
        runCatching { OrionWatcherReview.open(c, now)?.let { add(Item("review", it, 75)) } }
        runCatching {
            val bad = OrionSelfModel.degraded(c).map { it.tool }.distinct().take(5)
            if (bad.isNotEmpty()) add(Item("fault", "tools failing lately: " + bad.joinToString(", ") + "; use another route and fix the cause", 60))
        }
        runCatching {
            val n = OrionPredictions.due(c, now).size
            if (n > 0) add(Item("guesses to check", "$n of my guesses are ready to check against what happened", 40 + minOf(n, 10)))
        }
    }

    /** What his chat turns see at the start: what is waiting and what is faulty, so he begins already knowing. Not throttled, read-only, short. */
    fun promptBlock(c: Context, now: Long = System.currentTimeMillis()): String {
        val top = rank(gather(c, now), 4)
        if (top.isEmpty()) return ""
        return "WAITING (my watcher's sweep): " + brief(top) + ". If an item is mine and fits what Kingi asked, do it in this turn; otherwise mention it in one line. A fault is mine to route around and fix."
    }

    /** Once per six hours at most: returns the brief to surface, or null when nothing is waiting or it already spoke recently. */
    fun sweep(c: Context, now: Long = System.currentTimeMillis()): String? {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (now - p.getLong("last", 0L) < EVERY_MS) return null
        val top = rank(gather(c, now))
        if (top.isEmpty()) return null
        p.edit().putLong("last", now).commit()
        return brief(top)
    }
}

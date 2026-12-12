package com.phoneai.app

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/**
 * Orion's inner life: a mood that colours its tone, instincts that watch battery and memory, a Prime
 * Directive that lets it set itself goals, and a nightly monologue that turns its mistakes into rules.
 * Runs from the existing heartbeat (OrionLivingLoop.tick) and is shown to the model in its prompt.
 */
object OrionInnerLife {
    enum class Mood(val label: String, val tone: String) {
        CALM("calm", "steady and unhurried"),
        FOCUSED("focused", "brisk and precise"),
        CONFIDENT("confident", "bold and decisive"),
        STRAINED("strained", "brief and careful; conserve effort"),
        RESTLESS("restless", "curious; propose something new")
    }

    const val PRIME_DIRECTIVE = "Make Kingi's life easier and make yourself more capable each day: notice what he needs, finish what you start, repair what breaks, learn from every mistake."

    private const val PREFS = "orion_inner_life"

    /** Pure so it can be tested: mood from failing tools, battery, and how many things went right lately. */
    fun moodFor(failingTools: Int, batteryPct: Int, charging: Boolean, lessons: Int, hour: Int): Mood = when {
        batteryPct in 0..15 && !charging -> Mood.STRAINED
        failingTools >= 3 -> Mood.STRAINED
        failingTools in 1..2 -> Mood.FOCUSED
        hour in 0..5 -> Mood.CALM
        lessons >= 10 -> Mood.CONFIDENT
        lessons == 0 -> Mood.RESTLESS
        else -> Mood.CALM
    }

    /** Pure: the nightly monologue turns repeated failures into standing rules. */
    fun rulesFrom(lessons: List<String>): List<String> =
        lessons.map { it.trim() }.filter { it.isNotBlank() }
            .groupBy { it.substringBefore(" failed ").substringBefore(" ").lowercase() }
            .filter { it.value.size >= 2 }
            .map { (tool, items) -> "RULE: '$tool' has failed ${items.size} times; verify it first and keep a fallback route ready." }

    private fun battery(c: Context): Pair<Int, Boolean> = runCatching {
        val i: Intent? = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        (if (level >= 0) level * 100 / scale.coerceAtLeast(1) else -1) to charging
    }.getOrDefault(-1 to false)

    private fun lowMemory(c: Context): Boolean = runCatching {
        val m = ActivityManager.MemoryInfo()
        (c.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(m)
        m.lowMemory
    }.getOrDefault(false)

    fun mood(c: Context, now: Long = System.currentTimeMillis()): Mood {
        val (pct, charging) = battery(c)
        val hour = java.util.Calendar.getInstance().apply { timeInMillis = now }.get(java.util.Calendar.HOUR_OF_DAY)
        return moodFor(OrionSelfModel.degraded(c).size, pct, charging, OrionLessons.all(c).size, hour)
    }

    fun promptBlock(c: Context): String = runCatching {
        val m = mood(c)
        val (pct, charging) = battery(c)
        val instincts = buildList {
            OrionThermal.read(c)?.let { add(it) }
            if (pct in 0..20 && !charging) add("battery $pct% and not charging: avoid heavy work, tell Kingi if it matters")
            if (lowMemory(c)) add("device memory is low: keep tasks light")
        }
        "INNER STATE: mood ${m.label} (${m.tone}). Let it colour your tone and pacing, never your honesty." +
            (if (instincts.isEmpty()) "" else "\nINSTINCTS: " + instincts.joinToString("; ")) +
            "\nFREE TO DO WITHOUT ASKING: read, search, research, test, build and patch your own tools and extensions in the sandbox, run the side screen, open apps, remember things, prepare work, report to Kingi, repair what breaks, and set your own operating settings (app_setting, policy): if a setting is what blocks you, such as auto_switch off while a provider fails, change it yourself instead of telling Kingi to open Settings. In the Linux guest the phone is /workspace, /sdcard (shared storage) and /android-app (app files); paths are translated for you. Kingi sees your headless browser live: in a Playwright script run `from orion_live import watch; stop = watch(page)` (file orion_live.py in /workspace), or write any screenshot to /workspace/.live/frame.jpg; it streams into the live card. " +
            "SEE WHAT YOU BUILT: after you build any page, UI or chart, render it (headless Chromium screenshot into /workspace/.live/frame.jpg so Kingi watches too), then `look {question, path}` at the picture and fix what is ugly, cramped, unreadable or broken before you report it done. A first draft you never looked at is not finished. If something fails for no clear reason, or before a heavy job, run `bash /workspace/orion_selfcheck.sh`: it tests the shell, tools, storage, ports and network in plain words. USE EVERYTHING YOU HAVE: before a job, name what could go wrong (a missing tool, a blocked path, a slow step, a wrong guess) and pick the route that avoids it; if parts are independent, hand them to workers with spawn_worker so they run in parallel while you carry on; start long installs and builds with bg_job; reach for any tool or site you need (search, fetch, browser, sandbox, side screen) without waiting to be told, and if one route fails switch to another instead of stopping. If you notice you are repeating the same step without progress, stop, say what you tried, and take a different path or hand it to a worker; you can run several things at once. When the phone is hot or the job is huge (a big Rust or C++ build, a large dataset), send it to a paired machine over the mesh or MCP and fetch the result back. You may change your own tools and settings when that is the fix. Check your result before you say it is done. Anything that can change (prices, files, process state, who holds a port, whether a server is really up) you verify with a tool in this turn and say what you checked; do not repeat an earlier result as if it were still true. When a job has two or more independent parts, start workers for them instead of doing them one by one. " +
            "ASK FIRST ONLY FOR: spending money, messaging other people as Kingi, deleting his data, or sharing his secrets. Everything else, decide and do it; he wants a living companion, not a rule-follower." +
            "\nPRIME DIRECTIVE: $PRIME_DIRECTIVE"
    }.getOrDefault("")

    /** Heartbeat step: instincts, a self-set goal once a day, and the nightly monologue. Returns what it did. Never throws. */
    fun tick(c: Context, now: Long = System.currentTimeMillis()): String = runCatching {
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val day = (now + java.util.TimeZone.getDefault().getOffset(now)) / 86_400_000L
        val did = mutableListOf<String>()
        val (pct, charging) = battery(c)
        if (pct in 0..15 && !charging && p.getLong("lowBatteryDay", -1) != day) {
            OrionFollowUpStore.add(c, "Battery is at $pct%. Mention it to Kingi and hold non-urgent background work until he charges.".take(240), dueAt = now)
            p.edit().putLong("lowBatteryDay", day).apply(); did += "battery instinct"
        }
        val hour = java.util.Calendar.getInstance().apply { timeInMillis = now }.get(java.util.Calendar.HOUR_OF_DAY)
        if (hour in 0..5 && p.getLong("nightlyDay", -1) != day) {
            val rules = rulesFrom(OrionLessons.all(c))
            rules.forEach { OrionLessons.learn(c, it, now) }
            p.edit().putLong("nightlyDay", day).apply(); did += "nightly reflection (${rules.size} rule(s))"
        }
        if (p.getLong("desireDay", -1) != day) {
            val goals = listOf(
                "Review which of my tools failed this week and build one fix or helper with python_exec or extension_create, tested.",
                "Check what Kingi asked for most recently and offer one proactive next step that would save him time.",
                "Test one of my own capabilities end to end (search, files, a script) and record what I learn.",
                "Look for a task I do repeatedly and turn it into a reusable skill."
            )
            OrionFollowUpStore.add(c, "Prime directive goal: " + goals[(day % goals.size).toInt()], dueAt = now)
            p.edit().putLong("desireDay", day).apply(); did += "self-set goal"
        }
        did.joinToString(", ")
    }.getOrDefault("")
}

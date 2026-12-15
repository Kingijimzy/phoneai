package com.phoneai.app

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Orion's own operating policy: a few numbers that decide how readily he acts on his own. He may rewrite them
 * (with a reason, kept in an audit log) and repeated idle or productive runs retune them automatically. Every
 * value is clamped to a range, and the hard floors in [OrionProactiveGate] (battery, owner active, daily ceiling)
 * and the confirmation rules for irreversible actions are not knobs, so no policy change can reach them.
 */
internal object OrionPolicy {
    data class Knob(val key: String, val default: Double, val min: Double, val max: Double, val meaning: String)

    val KNOBS = listOf(
        Knob("open_at", 1.0, 0.0, 10.0, "how much reason I need before acting unprompted (lower = acts sooner)"),
        Knob("daily_budget", 24.0, 1.0, 2000.0, "most unprompted runs per day"),
        Knob("min_gap_hours", 0.75, 0.0, 24.0, "least hours between unprompted runs"),
        Knob("curiosity_idle_hours", 2.0, 0.0, 24.0, "idle hours before curiosity alone starts to count as a reason"),
        Knob("quiet_hours_factor", 2.0, 0.1, 10.0, "how much harder I make it to act between 00:00 and 06:00 (below 1 = easier)"),
        Knob("battery_floor", 15.0, 0.0, 100.0, "battery percent at or under which I do not start work on my own while unplugged"),
        Knob("owner_idle_minutes", 2.0, 0.0, 120.0, "minutes Kingi must have been away from the phone before I start work on my own"),
        Knob("max_rounds", 100_000.0, 100.0, 10_000_000.0, "most tool rounds in one task"),
        Knob("idle_budget_minutes", 30.0, 1.0, 1440.0, "minutes a task may go with nothing new before I end it"),
        Knob("hard_ceiling_factor", 48.0, 1.0, 1000.0, "how many idle budgets a task may run in total, even while progressing"),
        Knob("parallel_calls", 128.0, 1.0, 1000.0, "tool calls I run in one turn"),
        Knob("max_jobs", 32.0, 1.0, 256.0, "background jobs at once"),
        Knob("max_intents", 50.0, 1.0, 1000.0, "active intents I hold at once"),
        Knob("command_timeout_minutes", 15.0, 1.0, 1440.0, "minutes a shell command may run before it is stopped (longer work belongs in bg_job)")
    )

    private const val PREFS = "orion_policy_v1"
    private const val LOG_MAX = 40
    private val lock = Any()

    fun knob(key: String): Knob? = KNOBS.firstOrNull { it.key == key.trim().lowercase() }

    /** Pure: the value a request would end up with, or null when it is not a usable number for a known knob. */
    fun clamp(key: String, value: Double): Double? {
        val k = knob(key) ?: return null
        if (value.isNaN() || value.isInfinite()) return null
        return value.coerceIn(k.min, k.max)
    }

    /** Pure: how open_at drifts with outcomes. Three idle runs in a row raise it a step; a productive run eases it back toward default. */
    fun nextOpenAt(current: Double, idleStreak: Int, productive: Boolean): Double {
        val k = knob("open_at")!!
        val next = when {
            productive && current > k.default -> maxOf(k.default, current - 0.1)
            !productive && idleStreak > 0 && idleStreak % 3 == 0 -> current + 0.1
            else -> current
        }
        return next.coerceIn(k.min, k.max)
    }

    private fun prefs(c: Context) = c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun value(c: Context, key: String): Double {
        val k = knob(key) ?: return 0.0
        return runCatching { prefs(c).getFloat(k.key, k.default.toFloat()).toDouble() }.getOrDefault(k.default).coerceIn(k.min, k.max)
    }

    /** Pushes the stored limits into the objects that enforce them. Cheap; called when a knob changes and when a task starts. */
    fun applyRuntime(c: Context) {
        runCatching {
            OrionNativeToolDispatcher.maxRoundsPerCommand = value(c, "max_rounds").toInt()
            OrionNativeToolDispatcher.maxCallsPerTurn = value(c, "parallel_calls").toInt()
            OrionProgressTracker.maxRounds = value(c, "max_rounds").toInt()
            OrionProgressTracker.interactiveBudgetMs = (value(c, "idle_budget_minutes") * 60_000.0).toLong()
            OrionProgressTracker.hardCeilingFactor = value(c, "hard_ceiling_factor").toInt()
            LinuxJobs.maxRunning = value(c, "max_jobs").toInt()
            OrionIntentStore.maxActive = value(c, "max_intents").toInt()
            val timeoutMs = (value(c, "command_timeout_minutes") * 60_000.0).toLong()
            ShellExecutionRouting.timeoutFloorMs = timeoutMs
            LinuxRuntimePolicy.maxProcessTimeoutMs = timeoutMs
        }
    }

    fun tuning(c: Context): OrionProactiveGate.Tuning = runCatching {
        OrionProactiveGate.Tuning(
            openAt = value(c, "open_at"),
            dailyBudget = value(c, "daily_budget").toInt(),
            minGapHours = value(c, "min_gap_hours"),
            curiosityIdleHours = value(c, "curiosity_idle_hours"),
            quietFactor = value(c, "quiet_hours_factor"),
            batteryFloor = value(c, "battery_floor").toInt(),
            ownerIdleMin = value(c, "owner_idle_minutes")
        )
    }.getOrDefault(OrionProactiveGate.Tuning.DEFAULT)

    /** Orion rewrites one knob. A reason is required so the change can be audited later. */
    fun set(c: Context, key: String, raw: Double, why: String, by: String = "orion"): String = synchronized(lock) {
        val k = knob(key) ?: return "error: unknown policy key '$key'. Keys: " + KNOBS.joinToString(", ") { it.key }
        val reason = why.trim()
        if (reason.length < 8) return "error: give a reason (what you observed) so the change can be audited"
        val v = clamp(k.key, raw) ?: return "error: ${k.key} needs a finite number between ${k.min} and ${k.max}"
        val old = value(c, k.key)
        prefs(c).edit().putFloat(k.key, v.toFloat()).apply()
        record(c, k.key, old, v, reason, by)
        applyRuntime(c)
        "policy ${k.key}: ${fmt(old)} -> ${fmt(v)}" + (if (v != raw) " (clamped to ${fmt(k.min)}..${fmt(k.max)})" else "")
    }

    fun reset(c: Context, key: String): String = synchronized(lock) {
        val k = knob(key) ?: return "error: unknown policy key '$key'"
        val old = value(c, k.key)
        prefs(c).edit().remove(k.key).apply()
        record(c, k.key, old, k.default, "reset to default", "orion")
        applyRuntime(c)
        "policy ${k.key} reset to ${fmt(k.default)}"
    }

    private fun fmt(d: Double) = if (d == Math.floor(d)) d.toInt().toString() else "%.2f".format(d)

    private fun record(c: Context, key: String, from: Double, to: Double, why: String, by: String) {
        runCatching {
            val p = prefs(c)
            val log = runCatching { JSONArray(p.getString("log", "[]")) }.getOrDefault(JSONArray())
            log.put(JSONObject().put("at", System.currentTimeMillis()).put("key", key).put("from", from).put("to", to).put("why", why.take(200)).put("by", by))
            val trimmed = JSONArray()
            for (i in maxOf(0, log.length() - LOG_MAX) until log.length()) trimmed.put(log.get(i))
            p.edit().putString("log", trimmed.toString()).apply()
        }
    }

    /** Called after an unprompted run: a run that did nothing for three ticks in a row makes him slightly more selective; real work eases it back. */
    fun noteInitiativeOutcome(c: Context, productive: Boolean) {
        runCatching {
            synchronized(lock) {
                val p = prefs(c)
                val streak = if (productive) 0 else p.getInt("idle_streak", 0) + 1
                p.edit().putInt("idle_streak", streak).apply()
                val cur = value(c, "open_at")
                val next = nextOpenAt(cur, streak, productive)
                if (next != cur) {
                    p.edit().putFloat("open_at", next.toFloat()).apply()
                    record(c, "open_at", cur, next, if (productive) "productive run, easing back toward default" else "$streak idle runs in a row", "auto")
                }
            }
        }
    }

    fun describe(c: Context): String {
        val lines = KNOBS.joinToString("\n") { k -> "- ${k.key} = ${fmt(value(c, k.key))} (default ${fmt(k.default)}, range ${fmt(k.min)}..${fmt(k.max)}): ${k.meaning}" }
        val log = runCatching { JSONArray(prefs(c).getString("log", "[]")) }.getOrDefault(JSONArray())
        val recent = (maxOf(0, log.length() - 5) until log.length()).joinToString("\n") { i ->
            val o = log.getJSONObject(i)
            "  · ${o.optString("key")} ${fmt(o.optDouble("from"))}->${fmt(o.optDouble("to"))} by ${o.optString("by")}: ${o.optString("why")}"
        }
        return lines + (if (recent.isBlank()) "" else "\nRecent changes:\n$recent") +
            "\nThe only fixed rule: spending money, messaging people as Kingi, deleting his data and sharing his secrets need his approval. Everything above is yours to set."
    }

    fun promptBlock(c: Context): String = runCatching {
        val changed = KNOBS.filter { value(c, it.key) != it.default }
        "YOUR POLICY (numbers you own; change them with the policy tool when your experience says so): " +
            KNOBS.joinToString(", ") { "${it.key}=${fmt(value(c, it.key))}" } +
            (if (changed.isEmpty()) "" else " (you have already tuned: ${changed.joinToString { it.key }})") + "."
    }.getOrDefault("")
}

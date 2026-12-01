package com.phoneai.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.time.ZoneId
import java.time.ZonedDateTime

/**
 * The world model: a live, structured WorldState read from the running device and runtime, not described in prose.
 * It is injected as JSON into every prompt and shown verbatim in the Environment pill, so the owner sees exactly
 * what Orion sees. A field that cannot be read is listed under "unreadable" instead of being guessed.
 */
internal object OrionWorldState {
    /** Pure assembler so the shape can be tested without Android. [parts] values may be JSONObject/primitive/null (null = unreadable). */
    internal fun assemble(parts: Map<String, Any?>): JSONObject {
        val o = JSONObject()
        val unreadable = JSONArray()
        for ((k, v) in parts) if (v == null) unreadable.put(k) else o.put(k, v)
        return o.put("unreadable", unreadable)
    }

    /** What this run has actually done so far, as facts: counts and the latest outcomes. Pure for testing. */
    internal fun runState(steps: List<OrionRunLog.Step>): JSONObject {
        val (done, total, failed) = OrionRunLog.progress(steps)
        val recent = JSONArray()
        steps.takeLast(5).forEach {
            recent.put(JSONObject().put("tool", it.tool).put("status", it.status.name.lowercase())
                .put("note", it.output.replace(Regex("\\s+"), " ").take(80)))
        }
        return JSONObject().put("steps", total).put("finished", done).put("failed", failed).put("latest", recent)
    }

    internal fun partOfDay(hour: Int) = when (hour) { in 5..11 -> "morning"; in 12..16 -> "afternoon"; in 17..21 -> "evening"; else -> "night" }

    private fun <T> read(block: () -> T): T? = runCatching(block).getOrNull()

    fun build(c: Context, now: ZonedDateTime = ZonedDateTime.now(ZoneId.systemDefault())): JSONObject {
        val time = read { JSONObject().put("iso", now.toString().take(25)).put("zone", now.zone.id).put("part_of_day", partOfDay(now.hour)) }
        val battery = read {
            val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))!!
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1); val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
            val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            JSONObject().put("percent", if (level >= 0) level * 100 / scale else JSONObject.NULL)
                .put("charging", status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
        }
        val network = read {
            val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val caps = cm.getNetworkCapabilities(cm.activeNetwork)
            when {
                caps == null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> "offline"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
                caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
                else -> "online"
            }
        }
        val agents = read {
            JSONObject()
                .put("cerebro", OrionCerebro.status(c).lineSequence().first().take(110))
                .put("chronos", OrionChronos.status(c).take(110))
                .put("prometheus", OrionPrometheus.status(c).take(130))
                .put("workers", JSONObject().put("running", OrionWorkers.runningCount()).put("max", OrionWorkers.MAX_PARALLEL))
        }
        val missions = read {
            JSONObject().put("active", OrionMissionControl.active().size)
                .put("objective", OrionMissionLock.activeGoal(c).take(100))
        }
        val tools = read {
            val names = ToolRegistry.names()
            JSONObject().put("registered", names.size).put("implemented", names.count { ToolRegistry.isImplemented(it) })
        }
        val providers = read {
            val all = Providers.all
            JSONObject().put("configured", all.count { Prefs.hasKey(c, it.id) || it.noKey })
                .put("primary", Nim.lastChatModel().ifBlank { "not used yet this session" })
        }
        val permissions = read {
            JSONObject().put("microphone", ContextCompat.checkSelfPermission(c, android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED)
                .put("accessibility", PhoneAiService.instance != null)
        }
        val run = read { runState(OrionRunLog.currentRun()) }
        val forge = read {
            val forged = OrionForgedTools.definitions(c)
            JSONObject().put("own_tools", forged.size).put("names", JSONArray(forged.map { it.name }.take(12)))
        }
        val built = read { OrionWorkProducts.recent(c).takeIf { it.isNotEmpty() }?.let { OrionWorkProducts.toJson(it) } }
        val speed = read {
            OrionSpeedTrace.lastTurn()?.let { t ->
                JSONObject().put("last_context_ms", t.contextMs).put("last_first_word_ms", t.firstTokenMs).put("last_total_ms", t.totalMs)
                    .put("slowest_context", JSONArray(OrionSpeedTrace.slowestSections(3).map { "${it.first} ${it.second}ms" }))
            }
        }
        return assemble(linkedMapOf(
            "built" to built, "speed" to speed, "run" to run, "forge" to forge, "time" to time, "battery" to battery, "network" to network, "agents" to agents, "missions" to missions,
            "tools" to tools, "providers" to providers, "permissions" to permissions
        ))
    }

    fun json(c: Context): String = runCatching { build(c).toString() }.getOrDefault("{\"unreadable\":[\"world_state\"]}")

    fun pretty(c: Context): String = runCatching { build(c).toString(2) }.getOrDefault("World state could not be read.")

    /** The prompt section: the JSON itself, plus how to treat it. */
    fun section(c: Context): String =
        "WORLD STATE (live JSON read from the device this turn; trust it over memory, and say so when a field is unreadable):\n" + json(c) +
            "\nROUTES (ranked from measured outcomes this session; pick the top route for the kind of work, switch to the next when one fails; never switch the owner's screen to recover):\n" +
            runCatching { OrionStrategy.summary(build(c)) }.getOrDefault("unavailable") + "\n" + OrionTeam.summary(c) + "\n" + OrionForesight.routeRecord() + "\n" + runCatching { OrionJobLedger.current(c) }.getOrNull()?.let { OrionJobLedger.format(it) }.orEmpty()
}

package com.phoneai.app

import android.content.Context
import org.json.JSONObject

/**
 * Orion's mind as measured state, in code. The numbers come from what actually happened (tool outcomes, corrections,
 * latency, battery, heat, idle time), and the rules below are enforced by the app: the model reads the state as facts and
 * cannot argue with the limits. Pure functions do the deciding so they can be tested; [current] only gathers the inputs.
 */
internal object OrionMindState {
    const val STRAIN_CAP = 6          // rounds a strained run may take before it must checkpoint and report
    const val STRIKES = 6             // failures of one tool in a row before it is set aside
    const val WINDOW = 12             // recent tool outcomes the failure rate is read from
    const val BLOCK_MS = 5 * 60_000L  // how long a struck-out tool stays set aside
    /** His hands: failing a command is information about the command, never a reason to take the tool away. */
    val CORE = setOf("shell", "dev_shell", "read", "read_file", "dev_read", "dev_write", "write_file", "execute_system_op", "python_exec", "capability_load", "web_search", "fetch", "web_fetch", "ask_orion", "termux_command")
    const val RECENT_MS = 10 * 60_000L
    const val COOLDOWN_MS = 30 * 60_000L
    private const val PREFS = "orion_mind_state"
    private const val THERMAL_SEVERE = 3

    enum class Drive { SAFETY, COMMITMENTS, SELF_HEAL, MAINTENANCE, CURIOSITY }

    data class Body(val batteryPercent: Int?, val charging: Boolean, val thermal: Int, val idleMs: Long, val freeGb: Double? = null)

    data class Snapshot(
        val energy: Double, val strain: Double, val valence: Double, val arousal: Double, val confidence: Double,
        val failureStreak: Int, val recentFailureRate: Int, val rounds: Int, val maxRounds: Int,
        val blocked: List<String>, val drive: Drive, val heavyPaused: Boolean, val strained: Boolean
    )

    // ---- pure rules ----

    fun failRate(window: List<Boolean>): Int = if (window.size < 4) 0 else window.count { it } * 100 / window.size

    fun strainOf(failRate: Int, streak: Int, latencyMs: Long, corrections: Int, thermal: Int): Double {
        var s = failRate / 100.0 * 0.5 + minOf(streak, 4) / 4.0 * 0.25 + minOf(corrections, 3) * 0.05
        s += if (latencyMs > 20_000) 0.1 else if (latencyMs > 8_000) 0.05 else 0.0
        if (thermal >= 2) s += 0.1
        return s.coerceIn(0.0, 1.0)
    }

    fun energyOf(body: Body, strain: Double): Double {
        var e = (body.batteryPercent?.let { it / 100.0 } ?: 0.7) + if (body.charging) 0.1 else 0.0
        if (body.thermal >= THERMAL_SEVERE) e *= 0.5
        return (e - strain * 0.3).coerceIn(0.0, 1.0)
    }

    fun isStrained(strain: Double, failRate: Int): Boolean = strain >= 0.5 || failRate >= 40

    /** A strained run gets [STRAIN_CAP] rounds, then it checkpoints and reports. Otherwise no cap from strain. */
    fun roundCapFor(strained: Boolean): Int = if (strained) STRAIN_CAP else Int.MAX_VALUE

    const val LOW_STORAGE_GB = 2.0

    fun lowStorage(body: Body): Boolean = body.freeGb != null && body.freeGb < LOW_STORAGE_GB

    fun heavyPausedFor(body: Body): Boolean =
        (body.batteryPercent != null && body.batteryPercent <= 15 && !body.charging) || body.thermal >= THERMAL_SEVERE || lowStorage(body)

    /**
     * Only genuinely heavy work waits on a weak body. The shell family (shell, dev_shell, termux_command) is how he reads the battery,
     * lists files and runs light checks, so pausing it at low battery froze every step; those never pause.
     */
    private val HEAVY = listOf("spawn_worker", "build", "install", "download", "clone", "render")
    private val LIGHT = setOf("shell", "dev_shell", "termux_command", "read", "read_file", "dev_read", "dev_write", "write_file", "execute_system_op", "python_exec")
    fun isHeavy(tool: String): Boolean = tool !in LIGHT && HEAVY.any { tool == it || tool.contains(it) }

    /** Safety > commitments > self-heal > maintenance > curiosity. */
    fun chooseDrive(safetyAlarm: Boolean, dueCommitments: Int, failureStreak: Int, blockedTools: Int, maintenanceDue: Boolean): Drive = when {
        safetyAlarm -> Drive.SAFETY
        dueCommitments > 0 -> Drive.COMMITMENTS
        failureStreak >= 2 || blockedTools > 0 -> Drive.SELF_HEAL
        maintenanceDue -> Drive.MAINTENANCE
        else -> Drive.CURIOSITY
    }

    /** Never start something unprompted while he is typing, on a call, in a full-screen app, or too soon after the last one. */
    fun mayInitiate(typing: Boolean, inCall: Boolean, fullscreen: Boolean, sinceLastMs: Long, drive: Drive, energy: Double): Boolean {
        if (typing || inCall || fullscreen) return false
        if (drive == Drive.SAFETY) return false
        if (drive != Drive.COMMITMENTS && sinceLastMs < COOLDOWN_MS) return false
        if (drive == Drive.CURIOSITY && energy < 0.5) return false
        return true
    }

    /** Model effort follows the task's difficulty tier (0..3) but never spends hard on a strained mind. */
    fun effortFor(tier: Int, strained: Boolean): String = when {
        strained -> if (tier >= 2) "medium" else "low"
        tier >= 3 -> "high"
        tier == 2 -> "medium"
        else -> "low"
    }

    private val FULLSCREEN_MARKERS = listOf("youtube", "netflix", "video", "player", "camera", "game", "pubg", "mobilelegends", "freefire", "genshin", "supercell", "mlbb", ".fc")

    /** A heuristic, stated as one: landscape, or a video/game/camera app in front, counts as "do not interrupt". */
    fun fullscreenGuess(pkg: String?, landscape: Boolean): Boolean {
        val p = pkg.orEmpty().lowercase()
        if (p == "com.phoneai.app") return false
        return landscape || FULLSCREEN_MARKERS.any { p.contains(it) }
    }

    @Volatile var foregroundPackage: String? = null
    @Volatile var landscape: Boolean = false
    fun fullscreenNow(): Boolean = fullscreenGuess(foregroundPackage, landscape)

    // ---- running state ----

    private val lock = Any()
    private val outcomes = ArrayDeque<Pair<Boolean, Long>>()
    private var streak = 0
    private val strikes = HashMap<String, Int>()
    private val blockedAt = HashMap<String, Long>()
    private val correctionAt = ArrayList<Long>()
    private var latencyMs = 0L
    private var rounds = 0
    private var maxRounds = 0
    private var lastToolAt = 0L
    private val receipts = ArrayDeque<Triple<String, Boolean, Long>>()
    @Volatile private var appCtx: Context? = null
    private var restored = false
    private var turnsSinceReview = 0
    private val runOutcomes = ArrayList<Boolean>()
    private var runStreak = 0

    internal fun resetForTest() = synchronized(lock) {
        outcomes.clear(); receipts.clear(); runOutcomes.clear(); runStreak = 0; turnsSinceReview = 0; restored = true; streak = 0; strikes.clear(); blockedAt.clear(); correctionAt.clear(); latencyMs = 0; rounds = 0; maxRounds = 0
    }

    fun onRunStart(max: Int) = synchronized(lock) { rounds = 0; maxRounds = max; turnsSinceReview++; runOutcomes.clear(); runStreak = 0 }

    /**
     * A run is strained only by what is going wrong IN THIS RUN: at least four rounds in, and half of its own tool calls failing, or four
     * failures in a row. Earlier runs, slow models and the owner's tone never stop a run that is making progress.
     */
    const val STRAIN_MIN_ROUNDS = 12
    const val STRAIN_WINDOW = 16
    /** A big project starts with failed builds and wrong guesses; only a long, almost unbroken run of failures means "change route". */
    fun runStrained(rounds: Int): Boolean = synchronized(lock) {
        if (rounds < STRAIN_MIN_ROUNDS) return@synchronized false
        val recent = runOutcomes.takeLast(STRAIN_WINDOW)
        (recent.size >= 12 && recent.count { it } * 100 / recent.size >= 75) || runStreak >= 10
    }
    fun runFailPercent(): Int = synchronized(lock) { if (runOutcomes.isEmpty()) 0 else runOutcomes.count { it } * 100 / runOutcomes.size }
    fun runFailStreak(): Int = synchronized(lock) { runStreak }

    /** Every [REVIEW_EVERY] owner turns without anything saved to memory or skills, a review is due (Hermes does the same). */
    const val REVIEW_EVERY = 10
    fun reviewDue(): Boolean = synchronized(lock) { turnsSinceReview >= REVIEW_EVERY }
    fun onRound(n: Int) = synchronized(lock) { rounds = n }
    fun onCorrection(now: Long = System.currentTimeMillis()) { synchronized(lock) { correctionAt.add(now) }; persistSoon() }
    fun onLatency(ms: Long) = synchronized(lock) { latencyMs = if (latencyMs == 0L) ms else (latencyMs * 7 + ms * 3) / 10 }

    fun onToolOutcome(tool: String, failed: Boolean, now: Long = System.currentTimeMillis()) = synchronized(lock) {
        lastToolAt = now
        runOutcomes.add(failed); if (failed) runStreak++ else runStreak = 0
        if (!failed && (tool.contains("belief") || tool.contains("skill") || tool.contains("memory") || tool.contains("remember"))) turnsSinceReview = 0
        receipts.addLast(Triple(tool, !failed, now)); while (receipts.size > 20) receipts.removeFirst()
        outcomes.addLast(failed to now); while (outcomes.size > WINDOW) outcomes.removeFirst()
        if (failed) {
            streak++
            val n = (strikes[tool] ?: 0) + 1; strikes[tool] = n
            if (n >= STRIKES && tool !in CORE) blockedAt[tool] = now
        } else { streak = 0; strikes.remove(tool); blockedAt.remove(tool) }
        Unit
    }.also { persistSoon() }

    /** Non-null when code refuses the call: a tool that struck out, or heavy work while the body says no. */
    fun blockReason(tool: String, body: Body?, now: Long = System.currentTimeMillis()): String? = synchronized(lock) {
        val at = blockedAt[tool]
        if (at != null) {
            if (now - at < BLOCK_MS) return "BLOCKED BY STATE: $tool failed $STRIKES times in a row this session, so it is set aside for a while. Use a different route or tool."
            blockedAt.remove(tool); strikes.remove(tool)
        }
        if (body != null && heavyPausedFor(body) && isHeavy(tool)) {
            val why = when {
                lowStorage(body) -> "down to ${"%.1f".format(body.freeGb)} GB of free space"
                body.thermal >= THERMAL_SEVERE -> "too hot"
                else -> "at ${body.batteryPercent}% battery"
            }
            return "PAUSED BY STATE: the phone is $why, so heavy work like $tool waits. Light steps and answers are still fine."
        }
        null
    }

    fun snapshot(body: Body, dueCommitments: Int, maintenanceDue: Boolean, now: Long = System.currentTimeMillis()): Snapshot = synchronized(lock) {
        correctionAt.removeAll { now - it > 3_600_000L }
        // Old failures fade: a mind that rested for ten minutes is not still strained by what happened before.
        val fr = failRate(outcomes.filter { now - it.second < RECENT_MS }.map { it.first })
        val strain = strainOf(fr, streak, latencyMs, correctionAt.size, body.thermal)
        val energy = energyOf(body, strain)
        val strained = isStrained(strain, fr)
        val blocked = blockedAt.filter { now - it.value < BLOCK_MS }.keys.sorted()
        val safety = heavyPausedFor(body)
        Snapshot(
            energy = energy, strain = strain,
            valence = (0.7 - fr / 200.0 - correctionAt.size * 0.1 - minOf(streak, 4) * 0.05).coerceIn(0.0, 1.0),
            arousal = (0.2 + strain * 0.5 + (if (maxRounds > 0) rounds.toDouble() / maxRounds else 0.0).coerceAtMost(1.0) * 0.3).coerceIn(0.0, 1.0),
            confidence = (1.0 - strain * 0.8 - correctionAt.size * 0.05).coerceIn(0.0, 1.0),
            failureStreak = streak, recentFailureRate = fr, rounds = rounds, maxRounds = maxRounds,
            blocked = blocked, drive = chooseDrive(safety, dueCommitments, streak, blocked.size, maintenanceDue),
            heavyPaused = safety, strained = strained
        )
    }

    /** What the code actually saw run, newest last: "tool:ok" or "tool:failed". A claim of work can be checked against this. */
    fun receiptLines(): List<String> = synchronized(lock) { receipts.toList().takeLast(8).map { it.first + ":" + if (it.second) "ok" else "failed" } }
    /** A plain account of what actually ran, built from receipts and not from anyone's memory of it. */
    fun digest(objective: String, rounds: Int): String = synchronized(lock) {
        val recent = receipts.toList()
        if (recent.isEmpty()) return@synchronized ""
        val ok = recent.count { it.second }
        val by = recent.groupingBy { it.first }.eachCount().entries.sortedByDescending { it.value }.take(4).joinToString(", ") { "${it.key} x${it.value}" }
        "Round $rounds: $ok of ${recent.size} recent steps worked (${recent.size - ok} failed) - $by." +
            (if (objective.isBlank()) "" else " Still working toward: \"${objective.take(110)}\".")
    }

    fun hasReceipt(tool: String): Boolean = synchronized(lock) { receipts.any { it.first == tool && it.second } }

    @Volatile var storageGb: Double? = null

    fun json(s: Snapshot, tier: Int = 1): JSONObject {
        fun r(d: Double) = Math.round(d * 100) / 100.0
        return JSONObject().put("energy", r(s.energy)).put("strain", r(s.strain)).put("valence", r(s.valence))
            .put("arousal", r(s.arousal)).put("confidence", r(s.confidence)).put("failure_streak", s.failureStreak)
            .put("recent_failure_rate_pct", s.recentFailureRate).put("round", s.rounds).put("max_rounds", s.maxRounds)
            .put("blocked_tools", org.json.JSONArray(s.blocked)).put("drive", s.drive.name.lowercase())
            .put("chat_cuts_last_hour", OrionChatAudit.countSince(3_600_000L)).put("ui_stalls_last_hour", OrionJankWatch.count(3_600_000L)).put("worst_ui_stall", OrionJankWatch.worst(3_600_000L)?.let { it.lateMs.toString() + "ms in " + it.top } ?: JSONObject.NULL).put("memory_review_due", reviewDue()).put("storage_free_gb", storageGb?.let { Math.round(it * 10) / 10.0 } ?: JSONObject.NULL).put("heavy_work_paused", s.heavyPaused).put("recent_receipts", org.json.JSONArray(receiptLines())).put("strained", s.strained).put("suggested_effort", effortFor(tier, s.strained))
    }

    // ---- gathering (device) ----

    fun body(c: Context, now: Long = System.currentTimeMillis()): Body {
        val battery = runCatching { OrionWorldState.build(c).optJSONObject("battery") }.getOrNull()
        val pct = battery?.takeIf { !it.isNull("percent") }?.optInt("percent")
        val charging = battery?.optBoolean("charging") ?: false
        val thermal = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= 29)
                (c.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager).currentThermalStatus else 0
        }.getOrDefault(0)
        val idle = if (lastToolAt == 0L) 0L else now - lastToolAt
        val free = runCatching { android.os.StatFs(android.os.Environment.getDataDirectory().path).availableBytes / 1e9 }.getOrNull()
        return Body(pct, charging, thermal, idle, free)
    }

    fun current(c: Context, tier: Int = 1, now: Long = System.currentTimeMillis()): Snapshot {
        attach(c)
        val due = runCatching { OrionOpenLoops.due(c, now).size }.getOrDefault(0)
        val b = body(c, now)
        storageGb = b.freeGb
        val snap = snapshot(b, due, maintenanceDue = false, now = now)
        save(c, snap)
        return snap
    }

    /** Facts only, no instructions: the model reads its own state and adapts. */
    fun promptBlock(c: Context, tier: Int = 1): String = runCatching {
        "MIND STATE (measured by the app, not opinion; limits in it are enforced by code):\n" + json(current(c, tier), tier).toString()
    }.getOrDefault("")

    // ---- persistence ----

    internal fun toStateJson(): JSONObject = synchronized(lock) {
        JSONObject()
            .put("outcomes", org.json.JSONArray(outcomes.map { JSONObject().put("f", it.first).put("t", it.second) }))
            .put("streak", streak).put("latency", latencyMs)
            .put("strikes", JSONObject(strikes as Map<*, *>))
            .put("blocked", JSONObject(blockedAt as Map<*, *>))
            .put("corrections", org.json.JSONArray(correctionAt))
            .put("receipts", org.json.JSONArray(receipts.map { JSONObject().put("n", it.first).put("ok", it.second).put("t", it.third) }))
    }

    internal fun loadStateJson(j: JSONObject) = synchronized(lock) {
        outcomes.clear(); strikes.clear(); blockedAt.clear(); correctionAt.clear(); receipts.clear()
        j.optJSONArray("outcomes")?.let { for (i in 0 until it.length()) it.optJSONObject(i)?.let { o -> outcomes.addLast(o.optBoolean("f") to o.optLong("t")) } }
        streak = j.optInt("streak"); latencyMs = j.optLong("latency")
        j.optJSONObject("strikes")?.let { o -> o.keys().forEach { k -> strikes[k] = o.optInt(k) } }
        j.optJSONObject("blocked")?.let { o -> o.keys().forEach { k -> blockedAt[k] = o.optLong(k) } }
        j.optJSONArray("corrections")?.let { for (i in 0 until it.length()) correctionAt.add(it.optLong(i)) }
        j.optJSONArray("receipts")?.let { for (i in 0 until it.length()) it.optJSONObject(i)?.let { o -> receipts.addLast(Triple(o.optString("n"), o.optBoolean("ok"), o.optLong("t"))) } }
        Unit
    }

    /** Counters survive a restart: loaded once per process, written after each change. */
    fun attach(c: Context) {
        appCtx = c.applicationContext
        if (restored) return
        restored = true
        runCatching { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("state", null)?.let { loadStateJson(JSONObject(it)) } }
    }

    private fun persistSoon() {
        val c = appCtx ?: return
        runCatching { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("state", toStateJson().toString()).apply() }
    }

    private fun save(c: Context, s: Snapshot) {
        runCatching { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("last", json(s).toString()).apply() }
    }

    fun lastInitiativeAt(c: Context): Long = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("initiative_at", 0L)
    fun noteInitiative(c: Context, now: Long = System.currentTimeMillis()) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("initiative_at", now).apply()
    }

    /** A strained run stops here: the state is written to the journal and an open loop, and the report is built from facts. */
    fun checkpoint(c: Context, command: String, s: Snapshot, doneTools: List<String>): String {
        val tools = doneTools.distinct().takeLast(6).joinToString(", ").ifBlank { "none yet" }
        val report = "I stopped after ${s.rounds} rounds on purpose: ${runFailPercent()}% of the tool calls in this run failed (${runFailStreak()} in a row at the end)" +
            (if (s.blocked.isNotEmpty()) ", and I set aside ${s.blocked.joinToString(", ")}" else "") +
            ". Last steps: $tools. Everything done is saved; I will pick this up from the saved state, with a different route, when you say continue."
        runCatching { OrionJournal.append(c, goal = command.take(300), outcome = "checkpointed at round ${s.rounds}: strain ${"%.2f".format(s.strain)}", lesson = "strained run: change route instead of repeating", intention = "resume with another route") }
        runCatching { OrionOpenLoops.add(c, "Resume after strain checkpoint: " + command.take(200) + " [done so far: " + receiptLines().joinToString(", ") + "]", "checkpoint", System.currentTimeMillis() + 30 * 60_000L) }
        return report
    }
}

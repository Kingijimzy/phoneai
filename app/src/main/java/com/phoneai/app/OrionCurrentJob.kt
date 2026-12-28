package com.phoneai.app

import android.content.Context
import org.json.JSONObject

/**
 * One record for "what we are doing and where it stopped". Before this the answer was spread over the mission lock, run log, journal,
 * open loops and spine, and a fresh job was never written to the mission lock at all, so "continue" had to be rebuilt from chat text.
 * It is written when a turn that ran tools ends, goes first into every prompt while the job is open, and drives the resume card.
 */
internal object OrionCurrentJob {
    private const val PREFS = "orion_current_job_v1"
    private const val OPEN_MS = 3L * 24 * 60 * 60 * 1000

    data class Record(
        val objective: String, val status: String, val lastStep: String, val lastResult: String, val lastOk: Boolean,
        val next: String, val updatedAt: Long, val startedAt: Long = updatedAt
    )

    fun isContinueText(text: String): Boolean {
        val t = text.trim()
        return OrionContextualIntentInterpreter.softContinueTail(t) != null ||
            Regex("(?i)^(keep going|carry on|go on|go ahead|pick up|start now|do it)\\b.{0,60}$").matches(t)
    }

    private val FRUSTRATION = Regex("(?i)\\b(what'?s? (is )?going on|tired|too much time|waste|hurry|faster|stop (thinking|analy)|without action|how many times?|why (are|is|did|do))\\b")

    /** Pure: a short message, a question or a complaint steers the current job; it does not start a new one. */
    fun isSteering(input: String): Boolean {
        val t = input.trim()
        return t.length < 28 || t.endsWith("?") || FRUSTRATION.containsMatchIn(t)
    }

    /** Pure: the record after a turn that ran tools. A continue keeps the old objective; anything else is a new job. */
    fun after(
        prev: Record?, input: String, steps: List<OrionRunLog.Step>, stopped: Boolean, unfinished: String?, nextStage: String?, now: Long
    ): Record? {
        if (steps.isEmpty()) return null
        // A follow-up, a question or a complaint ("what going on, too much thinking") belongs to the job in hand; it must never replace it.
        val steer = isSteering(input)
        if (prev == null && steer) return null
        val continued = prev != null && (isContinueText(input) || steer)
        val last = steps.last()
        val failed = last.status == OrionRunLog.Status.FAILED
        val status = when { stopped -> "stopped"; unfinished != null -> "unfinished"; else -> "ended" }
        return Record(
            objective = if (continued) prev!!.objective else input.trim().replace('\n', ' ').take(400),
            status = status,
            lastStep = last.title.take(90),
            lastResult = last.output.trim().replace('\n', ' ').takeLast(220),
            lastOk = !failed,
            next = nextStage?.takeIf { it.isNotBlank() } ?: unfinished?.replace('\n', ' ')?.take(200).orEmpty(),
            updatedAt = now,
            startedAt = if (continued) prev!!.startedAt else now
        )
    }

    /** Pure: shown on the resume card? Only an unfinished-looking job that is recent. */
    fun resumable(r: Record?, specStageLeft: Boolean, now: Long): Boolean =
        r != null && r.status != "closed" && now - r.updatedAt < OPEN_MS && (r.status != "ended" || !r.lastOk || specStageLeft)

    private val PASS = Regex("(?i)BUILD SUCCESSFUL|\\b\\d+ (?:tests? )?passed|\\ball tests passed\\b|\\b0 failed|\\bOK \\(\\d+ tests?\\)|HTTP/[\\d.]+ 200|exit[=: ]+0\\b|\\binstalled\\b|\\bsuccess\\b")
    private val FAIL = Regex("(?i)BUILD FAILED|\\bFAILED\\b|\\bfailures?: [1-9]|exit[=: ]+[1-9]|\\bTraceback\\b|\\bno such file")
    private val CHECKISH = Regex("(?i)test|build|gradle|assemble|curl|verify|check|lint|compile|install|run")
    private fun writes(s: OrionRunLog.Step) = s.tool.contains("write") || s.tool.contains("edit") || s.tool.contains("patch")

    /**
     * Pure: the proof he has already collected in this job, kept as he works so confirming later is a look-up, not a re-run.
     * A proof goes stale when a file was written after it.
     */
    fun proofs(steps: List<OrionRunLog.Step>): List<String> {
        val out = ArrayList<String>()
        steps.forEachIndexed { i, s ->
            if (s.status == OrionRunLog.Status.RUNNING || writes(s)) return@forEachIndexed
            val text = s.output
            val failText = text.replace(Regex("(?i)\\b0 failed"), "")
            val looksLikeCheck = CHECKISH.containsMatchIn(s.title + " " + s.detail + " " + s.tool)
            val verdict = when {
                FAIL.containsMatchIn(failText) || s.status == OrionRunLog.Status.FAILED -> "FAILED"
                PASS.containsMatchIn(text) -> "passed"
                else -> return@forEachIndexed
            }
            if (!looksLikeCheck && verdict != "passed") return@forEachIndexed
            val stale = steps.drop(i + 1).any { writes(it) }
            val hit = (FAIL.find(failText) ?: PASS.find(text))?.value.orEmpty()
            out += s.title.take(60) + ": " + verdict + (if (hit.isNotBlank()) " (" + hit.take(40) + ")" else "") + (if (stale) " - files changed since, re-check only this" else "")
        }
        return out.takeLast(6)
    }

    fun format(r: Record, spine: String, now: Long, proofs: List<String> = emptyList()): String {
        val ago = ((now - r.updatedAt) / 60_000L).coerceAtLeast(0)
        val whenText = if (ago < 90) "$ago min ago" else "${ago / 60} h ago"
        return buildString {
            append("CURRENT JOB (the one record of where we are; read it first and carry on from it, never ask the owner to repeat it):\n")
            append("- Job: ").append(r.objective).append('\n')
            append("- State: ").append(r.status).append(", last activity ").append(whenText).append('\n')
            append("- Last step: ").append(r.lastStep).append(if (r.lastOk) " (ok)" else " (FAILED)")
            if (r.lastResult.isNotBlank()) append(" -> ").append(r.lastResult)
            append('\n')
            if (r.next.isNotBlank()) append("- Next: ").append(r.next).append('\n')
            if (spine.isNotBlank()) append(spine.trim().take(500)).append('\n')
            if (proofs.isNotEmpty()) append("- Proof already collected (reuse it when confirming; re-check only what changed after it):\n").append(proofs.joinToString("\n") { "  * $it" }).append('\n')
            append("- Defaults, your judgement still decides: build the whole thing, then test once at the end instead of patching and re-testing after every edit; when two ways work, pick one and go.")
        }.trim().take(1500)
    }

    private fun load(c: Context): Record? = runCatching {
        val o = JSONObject(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("job", "") ?: return null)
        Record(o.getString("obj"), o.getString("st"), o.optString("step"), o.optString("res"), o.optBoolean("ok", true), o.optString("next"), o.getLong("at"), o.optLong("start"))
    }.getOrNull()

    private fun save(c: Context, r: Record) {
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("job", JSONObject()
            .put("obj", r.objective).put("st", r.status).put("step", r.lastStep).put("res", r.lastResult).put("ok", r.lastOk)
            .put("next", r.next).put("at", r.updatedAt).put("start", r.startedAt).toString()).apply()
    }

    private fun spineLeft(c: Context): Boolean = OrionProjectSpine.load(c)?.stages?.any { !it.done } == true

    /** Called when a turn ends. Also records the job in the mission lock so "continue" always has something to resume. */
    fun finish(c: Context, input: String, turnStart: Long, stopped: Boolean, unfinished: String?) {
        val steps = OrionRunLog.currentRun().filter { it.startedAt >= turnStart }
        val nextStage = OrionProjectSpine.load(c)?.stages?.firstOrNull { !it.done }?.name?.let { "stage \"$it\"" }
        val prev = load(c)
        val r = after(prev, input, steps, stopped, unfinished, nextStage, System.currentTimeMillis()) ?: return
        save(c, r)
        if (r.objective != prev?.objective) runCatching { OrionMissionLock.setActive(c, r.objective) }
    }

    fun block(c: Context, now: Long = System.currentTimeMillis()): String {
        val r = load(c) ?: return ""
        if (r.status == "closed" || now - r.updatedAt >= OPEN_MS) return ""
        val live = OrionRunLog.currentRun()
        val steps = live.ifEmpty { runCatching { OrionActivityHistory.load(live).firstOrNull()?.steps.orEmpty() }.getOrDefault(emptyList()) }
        return format(r, runCatching { OrionProjectSpine.promptBlock(c) }.getOrDefault(""), now, proofs(steps))
    }

    fun resumeCard(c: Context, now: Long = System.currentTimeMillis()): Record? =
        load(c)?.takeIf { resumable(it, spineLeft(c), now) }

    fun close(c: Context) { load(c)?.let { save(c, it.copy(status = "closed")) } }
}

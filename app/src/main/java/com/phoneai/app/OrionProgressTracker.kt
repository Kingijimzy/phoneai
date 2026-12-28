package com.phoneai.app

import org.json.JSONObject

/**
 * The picture of how a task is going.
 *
 * Everything else in Orion records what happened after the fact; this is the one piece that is read
 * *before* the next decision. Code owns it — the model never writes its own progress, it only reads
 * the projection. That is the difference between a pile of context and knowing where you are.
 *
 * Signals it tracks, all observable rather than narrated:
 *  - rounds, elapsed, budget remaining;
 *  - whether the last round changed anything (tool results hashed, live data included);
 *  - which tool+argument approaches have already been tried, and how they went;
 *  - the current blocker.
 *
 * Nothing here calls a model. It is pure arithmetic over observations, so "stuck" is a fact code can
 * state instead of a judgement the model is asked to make about itself.
 */
internal class OrionProgressTracker {

    companion object {
        /**
         * Idle allowance: how long a run may go without anything new before it is ended. Real progress restarts it, so a
         * slow model (minutes per step) that keeps producing is never cut off; only a stalled run is.
         */
        const val INTERACTIVE_BUDGET_MS = 60L * 60 * 1000
        const val BACKGROUND_BUDGET_MS = 60L * 60 * 1000
        /** Absolute ceiling as a multiple of the idle allowance, so a run that "progresses" forever still ends. */
        const val HARD_CEILING_FACTOR = 48
        /** Only a runaway guard. Stalls are caught by idle time and no-progress; a big task that keeps producing may take many rounds. */
        const val MAX_ROUNDS = 100_000
        /** Live values, set from Orion's own policy; the constants above are the defaults. */
        @Volatile var interactiveBudgetMs: Long = INTERACTIVE_BUDGET_MS
        @Volatile var hardCeilingFactor: Int = HARD_CEILING_FACTOR
        @Volatile var maxRounds: Int = MAX_ROUNDS
        const val NO_PROGRESS_WARN = 4
        const val NO_PROGRESS_STOP = 14
        const val MAX_REPEAT_FAILURES = 2
    }

    enum class Verdict { CONTINUE, CHANGE_ROUTE, CHECKPOINT, STOP }

    data class Approach(val signature: String, val tool: String, var attempts: Int, var failures: Int, var lastOutcome: String)

    private var objective: String = ""
    private var started: Boolean = false
    private var startedAt: Long = 0
    private var lastProgressAt: Long = 0
    private var budgetMs: Long = INTERACTIVE_BUDGET_MS
    private var rounds: Int = 0
    private var lastRoundHash: String = ""
    private var noProgressStreak: Int = 0
    private var blocker: String = ""
    private var checkpoints: Int = 0
    private val approaches = LinkedHashMap<String, Approach>()

    fun isActive(): Boolean = objective.isNotBlank()

    fun objective(): String = objective

    /** A new command replaces the picture; the same command keeps accumulating. */
    fun beginIfNew(command: String, budgetMs: Long = INTERACTIVE_BUDGET_MS, now: Long = System.currentTimeMillis()) {
        val text = command.trim().take(400)
        if (text.isBlank()) return
        if (text == objective) return
        objective = text
        started = true
        startedAt = now
        lastProgressAt = now
        this.budgetMs = budgetMs
        rounds = 0
        lastRoundHash = ""
        noProgressStreak = 0
        blocker = ""
        checkpoints = 0
        approaches.clear()
    }

    fun reset() {
        objective = ""
        started = false
        startedAt = 0
        lastProgressAt = 0
        rounds = 0
        lastRoundHash = ""
        noProgressStreak = 0
        blocker = ""
        approaches.clear()
    }

    fun rounds(): Int = rounds

    fun round(now: Long = System.currentTimeMillis()): Int {
        rounds++
        if (!started) { started = true; startedAt = now; lastProgressAt = now }
        return rounds
    }

    /** Hash of a round's outcome, so "nothing changed" is measured, not guessed. */
    internal fun hash(text: String): String =
        Integer.toHexString((text.take(1200) + "#" + text.length).hashCode())

    /**
     * Fold one tool result into the picture. A round whose combined result hash repeats the previous
     * round's hash is a no-progress round — which is exactly the state the model cannot see.
     */
    fun record(
        tool: String,
        args: JSONObject,
        result: String,
        failed: Boolean,
        now: Long = System.currentTimeMillis()
    ) {
        if (objective.isBlank()) return
        val argsHash = hash(args.toString())
        val signature = tool + ":" + argsHash
        val approach = approaches.getOrPut(signature) { Approach(signature, tool, 0, 0, "") }
        approach.attempts++
        if (failed) approach.failures++
        approach.lastOutcome = result.trim().take(160).ifBlank { if (failed) "failed" else "returned" }

        val roundHash = hash(tool + ":" + argsHash + "|" + hash(result) + "|" + failed)
        if (roundHash == lastRoundHash) {
            noProgressStreak++
        } else {
            noProgressStreak = 0
            lastRoundHash = roundHash
        }
        if (failed) {
            val cause = OrionReflexion.looksFailed(result)
            blocker = if (cause) result.trim().take(160) else blocker
        } else if (noProgressStreak == 0) {
            blocker = ""
        }
        if (!failed && noProgressStreak == 0) lastProgressAt = now
    }

    fun elapsedMs(now: Long = System.currentTimeMillis()): Long = if (!started) 0L else (now - startedAt).coerceAtLeast(0L)

    /** Time since anything new happened. A slow model between steps counts, but progress resets it. */
    fun idleMs(now: Long = System.currentTimeMillis()): Long = if (!started) 0L else (now - lastProgressAt).coerceAtLeast(0L)

    fun remainingMs(now: Long = System.currentTimeMillis()): Long =
        minOf(budgetMs - idleMs(now), budgetMs * hardCeilingFactor - elapsedMs(now)).coerceAtLeast(0L)

    /** The most-repeated failing approach, if any repeated past the allowance. */
    fun stuckApproach(): Approach? =
        approaches.values.filter { it.failures >= MAX_REPEAT_FAILURES }.maxByOrNull { it.failures }

    /** True when a stall limit (not the runaway ceiling) has been reached and Orion has not yet been asked to judge it. */
    private fun stalled(now: Long): Boolean = idleMs(now) >= budgetMs || noProgressStreak >= NO_PROGRESS_STOP

    private fun runaway(now: Long): Boolean =
        rounds >= maxRounds || elapsedMs(now) >= budgetMs * hardCeilingFactor

    /**
     * A stall is first put to Orion as a checkpoint: it sees the evidence and decides whether a genuinely different
     * approach exists. Only a second stall, or the runaway ceiling, ends the run from outside.
     */
    fun verdict(now: Long = System.currentTimeMillis()): Verdict = when {
        objective.isBlank() -> Verdict.CONTINUE
        runaway(now) -> Verdict.STOP
        stalled(now) && checkpoints >= 1 -> Verdict.STOP
        stalled(now) -> Verdict.CHECKPOINT
        noProgressStreak >= NO_PROGRESS_WARN -> Verdict.CHANGE_ROUTE
        stuckApproach() != null -> Verdict.CHANGE_ROUTE
        else -> Verdict.CONTINUE
    }

    /** Records that Orion was asked to judge the stall, and gives the new approach one fresh allowance. */
    fun takeCheckpoint(now: Long = System.currentTimeMillis()) {
        checkpoints++
        lastProgressAt = now
        noProgressStreak = 0
        approaches.values.forEach { it.failures = 0 }
    }

    /** The question handed to Orion: the facts, and the decision that is its own to make. */
    fun checkpointPrompt(now: Long = System.currentTimeMillis()): String {
        val tried = approaches.values.sortedByDescending { it.failures }.take(4)
            .joinToString("; ") { "${it.tool} x${it.attempts} (${it.failures} failed)" }.ifBlank { "nothing recorded" }
        return "CHECKPOINT: ${stopReason(now)}. Tried: $tried." +
            (if (blocker.isNotBlank()) " Last blocker: ${blocker.take(160)}." else "") +
            " This is your call, not a rule: look at what actually changed. If you can name a genuinely different approach (a different tool, a smaller step, a check you have not run), say it in one line and do it. " +
            "If you are repeating yourself, or waiting on something only Kingi can provide, stop now and tell him exactly what you did, what is unproven, and what you need. You get one extension; a second stall ends the run."
    }

    /** The small, fixed block rebuilt every round. Replaces a pile with a picture. */
    fun statusBlock(now: Long = System.currentTimeMillis()): String {
        if (objective.isBlank()) return ""
        val verdict = verdict(now)
        val changed = when {
            noProgressStreak == 0 -> "the last step produced something new"
            else -> "nothing has changed for $noProgressStreak step${if (noProgressStreak == 1) "" else "s"}"
        }
        val tried = approaches.values.sortedByDescending { it.failures }.take(3).joinToString("; ") {
            "${it.tool} x${it.attempts} (${it.failures} failed)"
        }
        return buildString {
            append("\n\nWHERE I AM: round ").append(rounds)
            append(" of ").append(maxRounds)
            append(", ").append(elapsedMs(now) / 1000).append("s in.")
            // Not a countdown: a number that only shrinks makes him rush and skip checks. The clock ends a run that stops moving, not one that is working.
            if (remainingMs(now) < budgetMs / 4) append(" Little room is left before a stall would end this run: make the next step count, or hand the rest over as a follow-up.")
            else append(" Pace yourself by the work, not the clock: plan the remaining steps, do them properly, verify, and if more is left than fits, finish what is solid and queue the rest as a follow-up instead of rushing.")
            append("\nWHAT CHANGED: ").append(changed).append('.')
            if (tried.isNotBlank()) append("\nALREADY TRIED: ").append(tried).append('.')
            if (blocker.isNotBlank()) append("\nBLOCKER: ").append(blocker.take(160))
            append("\nVERDICT: ").append(
                when (verdict) {
                    Verdict.CONTINUE -> "continue — one action, then check whether it changed anything"
                    Verdict.CHANGE_ROUTE -> "change route now: the current approach is not converging, so a repeat is forbidden"
                    Verdict.CHECKPOINT -> "checkpoint — judge honestly whether a different approach exists, or stop and say why"
                    Verdict.STOP -> "stop — finish this turn with what exists and state the blocker plainly"
                }
            ).append('.')
        }
    }

    /** Plain statement of which limit ended the run, so the owner is never told only "budget ran out". */
    fun stopReason(now: Long = System.currentTimeMillis()): String = when {
        rounds >= maxRounds -> "it took $rounds steps, the runaway limit"
        noProgressStreak >= NO_PROGRESS_STOP -> "the last $noProgressStreak steps changed nothing"
        idleMs(now) >= budgetMs -> "nothing new happened for ${idleMs(now) / 60_000} minutes"
        elapsedMs(now) >= budgetMs * hardCeilingFactor -> "it ran for ${elapsedMs(now) / 60_000} minutes in total"
        else -> "a limit was reached"
    }

    /** The instruction handed to the model when code has already decided the run is over. */
    fun stopInstruction(now: Long = System.currentTimeMillis()): String =
        "STOP: the runtime ended this task because ${stopReason(now)}. Do not call another tool. " +
            "Report in plain words: what was actually done and verified, what was found, the exact reason it stopped (use that reason, not a vague 'budget'), " +
            "and tell Kingi that saying 'continue' resumes from the saved results."
}

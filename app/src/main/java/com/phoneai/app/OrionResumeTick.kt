package com.phoneai.app

import android.content.Context

/**
 * The background tick that turns "I will finish that" into work done without a prompt.
 *
 * It runs from the existing scheduled proactive worker — the only place Android lets a background
 * job look at Orion's state without starting a foreground service. It picks one due open loop,
 * claims it, hands it to the same worker runtime every other background job uses, and leaves a
 * notification. If the app process is not attached, it says so instead of pretending to work.
 *
 * Bounded on purpose: one loop per tick, never a loop that a completed job keeps re-triggering.
 */
internal object OrionResumeTick {
    private const val COOLDOWN_PREF = "orion_resume_last_tick"
    private const val MIN_GAP_MS = 55L * 60 * 1000

    data class Decision(val loop: OrionOpenLoops.Loop?, val reason: String) {
        val actionable: Boolean get() = loop != null
    }

    /** Pure selection, so the policy can be tested without a device. */
    fun choose(loops: List<OrionOpenLoops.Loop>, now: Long): Decision {
        val due = loops
            .filter { it.status == "open" && (it.dueAt == 0L || it.dueAt <= now) }
            .filter { it.objective.trim().length >= 8 }
            .sortedBy { if (it.dueAt == 0L) Long.MAX_VALUE else it.dueAt }
            .firstOrNull()
            ?: return Decision(null, if (loops.isEmpty()) "nothing pending" else "nothing due")
        return Decision(due, "due")
    }

    fun run(context: Context, now: Long = System.currentTimeMillis()): String {
        if (!OrionMasterControl.isEnabled(context)) return "master off"
        val prefs = context.getSharedPreferences("phoneai", Context.MODE_PRIVATE)
        val last = prefs.getLong(COOLDOWN_PREF, 0L)
        if (now - last < MIN_GAP_MS) return "cooling down"
        // A job Orion does not need to override: if the owner is mid-task, a background loop waits.
        if (OrionWorkers.runningCount() > 0) return "worker busy"

        val pending = OrionOpenLoops.pending(context)
        val decision = choose(pending, now)
        val loop = decision.loop ?: return decision.reason

        val service = PhoneAiService.instance
        if (service == null) {
            // Honest: the queue is real, but nothing can execute without the process.
            OrionRuntimeNotifier.postResumeWaiting(context, loop.objective)
            return "waiting for service"
        }
        if (!OrionOpenLoops.claim(context, loop.id)) return "claim lost"
        prefs.edit().putLong(COOLDOWN_PREF, now).apply()
        OrionJournal.append(
            context,
            goal = loop.objective,
            outcome = "resumed automatically from open loop (${loop.source})",
            intention = "report the result when it lands",
            verified = false
        )
        runCatching { OrionAppraisal.record(context, "task_resumed") }
        OrionDecisions.say("resuming", "picking up where I stopped: " + loop.objective)
        OrionRuntimeNotifier.postResumeStarted(context, loop.objective)
        val spawn = runCatching { OrionWorkers.spawn(service, loop.objective, "resume") }
            .getOrDefault("error: worker runtime unavailable")
        return if (spawn.startsWith("error")) {
            OrionOpenLoops.complete(context, loop.id, failed = true)
            "spawn failed: " + spawn.take(120)
        } else "resumed: " + loop.objective.take(120)
    }
}
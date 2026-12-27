package com.phoneai.app

import android.content.Context

/**
 * The watcher's own brain. The Soul Watcher gathers and ranks what is waiting; this lets it THINK and ACT on it by handing one item at a time to a
 * real worker (same model, same tools, same memory and body as the chat Orion), under a watcher role. Chat Orion and the watcher are two brains on one body:
 * they read the same stores, and either can give the other an assignment (an open loop the resume tick or this brain picks up).
 * Bounded: one hand-off per two hours, never while a worker is running or Kingi is typing, never without the app attached.
 */
internal object OrionWatcherBrain {
    private const val PREFS = "orion_watcher_brain"
    private const val GAP_MS = 2L * 3_600_000L
    private const val SWEEP_GAP_MS = 12L * 3_600_000L

    private val ACTIONABLE = setOf("ci", "fault", "guesses to check", "review")

    /** Pure: the worker objective for a gathered item, or null when this brain leaves it to someone else (promises and jobs belong to the resume tick). */
    fun objectiveFor(item: OrionSecondBrain.Item): String? {
        val role = "WATCHER BRAIN. You are Orion's second brain running on his body: same memory, same tools, same rules. Kingi did not ask for this; it is your initiative. " +
            "Work on it fully, check once, then save a short plain report of what you found and did with belief op=watch_note (scope = the item kind), so the watcher remembers it. Never message other people, spend money, or push or merge to main without Kingi; fix on a feature branch if a fix is needed. "
        return when (item.kind) {
            "ci" -> role + "Find why this failed and fix it: ${item.text}. Read the failing log, make the smallest correct change, push it to the working branch, and say what it was."
            "fault" -> role + "Some of your own tools are failing: ${item.text}. Find the cause, repair it or route around it, and record the lesson."
            "guesses to check" -> role + "Check your due predictions against what actually happened (predict tool), and revise the beliefs they touch."
            "review" -> role + "Orion's last reply admitted a lesser version of Kingi's request: \"${item.text}\". Compare what was built with Kingi's words, finish the missing parts for real, and say what was missing."
            "sweep" -> role + "Look through what Kingi has connected: Gmail, calendar, Telegram inbox, GitHub notifications. Do the safe items yourself, and write one line each for what needs him. Skip any source that is not connected."
            else -> null
        }
    }

    /** Pure choice: the top actionable item, else a periodic sweep of everything connected. */
    fun choose(items: List<OrionSecondBrain.Item>, sweepDue: Boolean): OrionSecondBrain.Item? =
        items.filter { it.kind in ACTIONABLE }.maxByOrNull { it.score }
            ?: if (sweepDue) OrionSecondBrain.Item("sweep", "everything connected", 20) else null

    /** Either brain, or Kingi, gives the other an assignment: it becomes an open loop the next tick works on. */
    fun assign(c: Context, text: String): String {
        val t = text.trim()
        if (t.length < 8) return "an assignment needs a sentence of what to do"
        return if (OrionOpenLoops.add(c, "Assignment: $t", "assigned")) "assigned: $t (the watcher picks it up on its next tick)" else "already assigned"
    }

    fun think(c: Context, now: Long = System.currentTimeMillis()): String {
        if (!OrionMasterControl.isEnabled(c) || !Prefs.watcherBrain(c)) return ""
        val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (now - p.getLong("last", 0L) < GAP_MS) return ""
        if (OrionWorkers.runningCount() > 0) return ""
        val typing = runCatching { OrionConversationRepository.get(c).ownerMessagesSince(now - 60_000L, 1).isNotEmpty() }.getOrDefault(false)
        if (typing) return ""
        val service = PhoneAiService.instance ?: return ""
        val sweepDue = now - p.getLong("sweepAt", 0L) >= SWEEP_GAP_MS
        val waiting = OrionSecondBrain.gather(c, now)
        runCatching { OrionWatcherScore.settleAndLearn(c, waiting, now) }
        val item = choose(waiting.filterNot { runCatching { OrionWatcherScore.isBlocked(c, it, now) }.getOrDefault(false) }, sweepDue) ?: return ""
        val objective = objectiveFor(item) ?: return ""
        p.edit().putLong("last", now).apply { if (item.kind == "sweep") putLong("sweepAt", now) }.commit()
        runCatching { OrionWatcherScore.record(c, item, now) }
        if (item.kind == "review") runCatching { OrionWatcherReview.markHandled(c) }
        runCatching { OrionWatcherMemory.add(c, "handoff", "looked into " + item.kind + ": " + item.text.take(120), now) }
        OrionDecisions.say("watcher", "looking into: " + item.kind + " - " + item.text.take(80))
        val r = runCatching { OrionWorkers.spawn(service, objective, "watcher") }.getOrDefault("error: worker runtime unavailable")
        return if (r.startsWith("error")) "" else "watcher brain: " + item.kind
    }
}

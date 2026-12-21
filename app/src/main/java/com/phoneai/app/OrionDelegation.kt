package com.phoneai.app

import java.util.concurrent.atomic.AtomicInteger

/**
 * Orion is the brain, not the only pair of hands. This reports the facts about delegation — how much he has
 * done personally on this request, how much worker capacity is idle, how often he has handed work out at all —
 * so the decision to delegate is his, made on evidence. It never routes, rewrites or forces a call.
 */
internal object OrionDelegation {
    private val DELEGATING = setOf("spawn_worker", "ask_agent", "queue_agent")
    private val spawned = AtomicInteger(0)
    private val asked = AtomicInteger(0)

    fun noteCall(tool: String) {
        when (tool) {
            "spawn_worker" -> spawned.incrementAndGet()
            "ask_agent", "queue_agent" -> asked.incrementAndGet()
        }
    }

    internal fun reset() { spawned.set(0); asked.set(0) }
    fun sessionSpawned(): Int = spawned.get()
    fun sessionAsked(): Int = asked.get()

    /** Pure: empty until Orion has worked alone long enough for the fact to matter. */
    fun note(
        round: Int, toolsUsed: Collection<String>, workersRunning: Int, workersMax: Int,
        sessionSpawned: Int, sessionAsked: Int
    ): String {
        if (round < 2) return ""
        if (toolsUsed.any { it in DELEGATING }) return ""
        if (workersMax <= 0 || workersRunning >= workersMax) return ""
        val distinct = toolsUsed.toSet().size
        val lead = if (round >= 4) "DELEGATE NOW: " else ""
        return "\n${lead}TEAM (evidence): round $round of this request and you have done every step yourself ($distinct different tools). " +
            "Workers idle: ${workersMax - workersRunning} of $workersMax; this session you have started $sessionSpawned workers and asked $sessionAsked agents. " +
            "You are the brain: independent sub-jobs (research, build, check, a long wait) can go to spawn_worker {objectives: one per line} or ask_agent while you keep the thread; collect with worker_result. Only if it actually helps."
    }

    /** Pure: a brain reviews what it delegated. Says which workers have not been read; empty when nothing is outstanding. */
    fun reviewNote(outstanding: List<Triple<String, String, String>>): String {
        if (outstanding.isEmpty()) return ""
        val list = outstanding.take(6).joinToString("; ") { (id, label, state) -> "$id \"${label.take(40)}\" ($state)" }
        return "REVIEW (evidence): you handed work to ${outstanding.size} worker(s) this request and have not read their reports yet: $list. " +
            "Your answer is only as good as what comes back: collect with worker_result {id: \"all\", wait_seconds: 60}, check the reports against the goal, then answer."
    }
}

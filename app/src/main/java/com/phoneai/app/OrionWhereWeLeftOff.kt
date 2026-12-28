package com.phoneai.app

import android.content.Context

/**
 * When the owner says "continue", Orion should not spend a slow model turn rebuilding the state from scratch.
 * This hands him the state in one block: the job, what the last steps did and found, his last words, the project plan and recent lessons.
 */
internal object OrionWhereWeLeftOff {
    const val MAX_CHARS = 2200

    fun format(
        objective: String,
        steps: List<OrionRunLog.Step>,
        lastReply: String,
        spine: String,
        journal: List<Pair<String, String>>
    ): String {
        val out = StringBuilder("WHERE WE LEFT OFF (read this first; do not spend a turn rebuilding it):\n")
        if (objective.isNotBlank()) out.append("- Job: ").append(objective.replace('\n', ' ').take(300)).append('\n')
        val recent = steps.takeLast(8)
        if (recent.isNotEmpty()) {
            out.append("- Last steps, oldest first:\n")
            recent.forEach { s ->
                val result = s.output.trim().replace('\n', ' ').takeLast(140)
                out.append("  * ").append(s.title.take(70)).append(" [").append(s.status.name.lowercase()).append(']')
                if (result.isNotBlank()) out.append(": ").append(result)
                out.append('\n')
            }
        }
        if (lastReply.isNotBlank()) out.append("- Your last words to the owner: ").append(lastReply.trim().replace('\n', ' ').take(420)).append('\n')
        if (spine.isNotBlank()) out.append(spine.trim().take(700)).append('\n')
        journal.take(2).forEach { (goal, outcome) -> out.append("- Earlier: ").append(goal.take(80)).append(" -> ").append(outcome.take(80)).append('\n') }
        out.append("- Pick up at the next unfinished step now. Tools first, explanation after.")
        return out.toString().take(MAX_CHARS)
    }

    fun build(c: Context, recentTurns: List<Pair<String, String>>, objective: String): String {
        val live = OrionRunLog.currentRun()
        val steps = live.ifEmpty { OrionActivityHistory.load(live).firstOrNull()?.steps.orEmpty() }
        val lastReply = recentTurns.lastOrNull { it.first.equals("assistant", true) || it.first.equals("ai", true) }?.second.orEmpty()
        val spine = runCatching { OrionProjectSpine.promptBlock(c) }.getOrDefault("")
        val journal = runCatching { OrionJournal.recent(c, 2).map { it.goal to it.outcome } }.getOrDefault(emptyList())
        val job = runCatching { OrionCurrentJob.resumeCard(c)?.objective }.getOrNull().orEmpty()
        return format(objective.ifBlank { job }, steps, lastReply, spine, journal)
    }
}

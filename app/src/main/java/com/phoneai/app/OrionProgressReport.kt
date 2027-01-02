package com.phoneai.app

/**
 * When Orion owes Kingi a report in the middle of a job, and what it must say. He asked to see where a long job
 * stands, not a count of commands.
 */
internal object OrionProgressReport {
    const val EVERY_MS = 5 * 60_000L
    private const val STALL_MS = 10 * 60_000L

    private val asking = Regex("(?i)^\\s*(\\?+|status\\??|progress\\??|report\\??|update\\??|where are you( now)?\\??|how far( are you| now)?\\??)\\s*$")

    /** A message that is nothing but a request to be told where things stand. */
    fun asks(message: String): Boolean = asking.matches(message)

    /** Due on a clock, and as soon as another stage is proven. */
    fun due(now: Long, lastAt: Long, proven: Int, reportedProven: Int): Boolean = now - lastAt >= EVERY_MS || proven > reportedProven

    fun request(minutes: Long, spine: OrionProjectSpine.Spine?, now: Long): String {
        val stage = if (spine == null) "" else ", stage ${(spine.stages.count { it.done } + 1).coerceAtMost(spine.stages.size)} of ${spine.stages.size}"
        val stalled = spine != null && spine.stages.any { !it.done } && now - spine.at >= STALL_MS
        return "[progress report due] Kingi cannot see where this stands. In the SAME reply as your next tool call, and without stopping, " +
            "write him a short report in plain words, each on its own line: **Goal**; **Where** (what part of the job$stage); " +
            "**Proven** (only what a check showed); **Now**; **Next**; **Problem** (or none). $minutes min so far." +
            (if (stalled) " No stage has been proven for ${(now - spine!!.at) / 60_000} min: say so plainly and say what you will try differently." else "")
    }
}

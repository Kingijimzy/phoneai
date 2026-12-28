package com.phoneai.app

/**
 * Reads how a request relates to what he was doing, in code, so he behaves like someone who follows the conversation: a fresh job
 * starts fresh, a "continue" picks up, and "what did you do?" is answered from memory instead of by running commands to find out.
 */
internal object OrionIntentShift {
    enum class Shift { FRESH, NEW_JOB, RESUME, ASKS_DONE, NONE }

    private val askDone = Regex("""(?i)\b(what (?:did|have) you (?:just )?(?:do|done|build|built|make|made|change|changed)|what are you (?:doing|up to)|what(?:'s| is) (?:the )?(?:status|progress)|where are you (?:now|at)|did you (?:finish|build|do|fix) (?:it|that|the)|what you did)\b""")
    private val fresh = Regex("""(?i)\b(from scratch|start (?:over|fresh|new|again)|brand new|new project|our own|create our own|instead of (?:that|the old|the former)|not (?:the|that) (?:old|former|previous))\b""")
    private val resume = Regex("""(?i)\b(continue|keep going|carry on|go on|resume|same (?:one|project)|that one|upgrade (?:it|that|the)|finish (?:it|that|the))\b""")
    private val newJob = Regex("""(?i)\b(build|create|make|write|design|develop|set ?up)\s+(?:me\s+|us\s+)?(?:a|an|the|our|new|my)\b""")

    fun classify(request: String): Shift = when {
        askDone.containsMatchIn(request) -> Shift.ASKS_DONE
        fresh.containsMatchIn(request) -> Shift.FRESH
        resume.containsMatchIn(request) -> Shift.RESUME
        newJob.containsMatchIn(request) -> Shift.NEW_JOB
        else -> Shift.NONE
    }

    fun hint(request: String): String = when (classify(request)) {
        Shift.FRESH -> "READ OF THIS: he wants something NEW, from scratch. Do not reuse, copy or upgrade earlier project files, and ignore the loops left open. Say in one line that you are starting fresh, then plan it."
        Shift.NEW_JOB -> "READ OF THIS: a new job, not a continuation. Start it as its own project. Reuse earlier work only if he says continue or upgrade, or say in one line which earlier piece you reuse and why."
        Shift.RESUME -> "READ OF THIS: he wants the earlier work continued. Pick up from MY STATE and what I did last; do not start over."
        Shift.ASKS_DONE -> "READ OF THIS: he asked what you did. Answer now, in plain words, from WHAT I DID LAST below. Do not run commands to find out what you already know."
        Shift.NONE -> ""
    }
}

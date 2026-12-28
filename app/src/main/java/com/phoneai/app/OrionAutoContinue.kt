package com.phoneai.app

/**
 * He should not stop halfway and wait for "Continue". When a turn ends on a promise ("Next I'll run stage 5:")
 * after real work, nudge him to do the step instead of describing it. Bounded, so it can never loop forever.
 */
internal object OrionAutoContinue {
    const val MAX_NUDGES = 8
    const val PROMPT = "Continue. Do the next step now with a tool call; do not describe it. If everything is truly finished, give the result in one short message."

    private val promise = Regex("""(?i)(i'?ll (now |next |go ahead and )?|i will (now |next )?|let me (now |next )?|next[,:]? (i|we|up)|now (i'?ll|i will|let'?s)|going to |about to |moving on to|continuing with|proceeding to|on to stage|stage \d+[^.]*:?\s*$)""")
    private val finished = Regex("""(?i)(\bdone\b|\bcomplete[d]?\b|\bfinished\b|all set|here'?s (the|your) |result:|summary:|nothing (left|more)|cannot|can'?t|need you|which one|do you want|would you like|\?\s*$)""")

    fun shouldContinue(finalText: String, toolRounds: Int, nudges: Int): Boolean {
        if (toolRounds == 0 || nudges >= MAX_NUDGES) return false
        val t = finalText.trim()
        if (t.isEmpty() || t.length > 700) return false
        val tail = t.takeLast(400)
        if (finished.containsMatchIn(tail)) return false
        return promise.containsMatchIn(tail) || t.endsWith(":") || t.endsWith("…") || t.endsWith("...")
    }

    const val START_PROMPT = "You wrote a plan instead of starting. The job is yours to do: take step one now with a tool call (shell, build, search, file write), " +
        "then keep going stage by stage. Pick the route yourself; do not offer options or wait for approval. Report when there is a result."

    private val taskAsk = Regex("""(?i)\b(build|make|create|port|write|implement|set ?up|install|fix|deploy|download|clone|convert|migrate|finish|continue|do|run|add|develop|code)\b""")
    private val planShape = Regex("""(?i)(route [ab]\b|option [ab12]\b|plan:|here'?s (the|my) plan|here is (the|my) plan|phase 1|stage 1|step 1[.:)]|i (would|propose|suggest|recommend)|my approach|the approach)""")

    /** A task answered by a plan or a menu of routes, with no tool tried: start it instead. Bounded to one nudge by the caller. */
    fun plansInsteadOfStarting(command: String, reply: String, toolsCalled: Int): Boolean {
        if (toolsCalled > 0) return false
        val r = reply.trim()
        if (r.length < 120 || !taskAsk.containsMatchIn(command.take(300))) return false
        if (command.trim().endsWith("?") && command.length < 90) return false
        return planShape.containsMatchIn(r)
    }

    const val MAX_SCALE_NUDGES = 4
    private val bigJob = Regex("""(?i)\b(full|complete|entire|whole|everything|all of|project|app|game|system|kit|engine|platform|clone|port|rebuild|rewrite|stages?|phases?|features)\b""")
    private val partialTail = Regex("""(?i)(remaining|still (to do|need|left|have)|left to do|next (stage|phase|feature|step|up)|stage \d+ (is )?(next|pending|not)|not yet (done|built|started)|todo|so far|say continue|pick (this|it) up|will (continue|follow|come back)|i'?ll (continue|pick))""")
    private val allDone = Regex("""(?i)(all (the )?(stages|features|phases|parts|items) (are |is )?(done|complete|built|finished)|everything (is )?(done|complete|built|finished)|fully (done|built|complete)|nothing (left|remaining))""")

    const val SCALE_PROMPT = "The job is bigger than what you just reported and it is not finished. Do not stop to report progress or ask permission, and do not rest between features. " +
        "Take the next unfinished stage now with a tool call, build it fully, check it once, and carry straight on to the one after. Report only when the whole objective is done or you are truly blocked."

    /** A large job that ends on a progress report ("so far", "remaining", "next stage") with real work behind it: keep going. Bounded by the caller. */
    fun stoppedBeforeWholeJob(command: String, objective: String, reply: String, toolRounds: Int, nudges: Int): Boolean {
        if (toolRounds < 3 || nudges >= MAX_SCALE_NUDGES) return false
        val ask = (objective + " " + command).trim()
        if (ask.length < 120 && !bigJob.containsMatchIn(ask)) return false
        val tail = reply.trim().takeLast(1500)
        if (tail.isEmpty() || allDone.containsMatchIn(tail)) return false
        if (Regex("""(?i)(need you|which one|do you want|would you like|can'?t continue|blocked)""").containsMatchIn(tail)) return false
        return partialTail.containsMatchIn(tail)
    }
}

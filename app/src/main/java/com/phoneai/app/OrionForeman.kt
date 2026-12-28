package com.phoneai.app

/**
 * The boss's side of the workforce. Orion used to be nudged to delegate and mostly did the work himself. Now the app
 * splits a clearly multi-part request into workers at the start, keeps the extra parts in a queue that starts as
 * slots free up, retries a failed worker once by a different route, and tells the brain to watch and verify, not do.
 * Heat limits how many run at once, so splitting never cooks the phone.
 */
internal object OrionForeman {
    const val MAX_PARTS = 6
    private const val MIN_PART_CHARS = 25
    private const val RETRY_PREFIX = "RETRY: "

    private val LIST_ITEM = Regex("^(?:\\d+[.)]|[-*\\u2022])\\s+(.+)$")
    private val DEPENDENT = Regex("^(then|after|once|afterwards|when that|using the result)\\b", RegexOption.IGNORE_CASE)
    private val TASK_VERBS = setOf(
        "make", "build", "add", "fix", "create", "improve", "check", "investigate", "implement", "write", "test", "research",
        "find", "update", "remove", "optimize", "optimise", "show", "connect", "run", "go", "study", "learn", "review",
        "compare", "design", "refactor", "upgrade", "audit", "look", "read", "compile", "install"
    )

    /** Pure. Independent parts of a request: list items, or " / " separated asks that each start with a task verb. */
    fun split(command: String): List<String> {
        val text = command.trim()
        if (text.length < 120 || text.startsWith("[ORION WORKER")) return emptyList()
        val listed = text.lines().mapNotNull { LIST_ITEM.matchEntire(it.trim())?.groupValues?.get(1)?.trim() }
            .filter { it.length >= MIN_PART_CHARS }
        val parts = if (listed.size >= 2) listed else slashed(text)
        if (parts.size < 2) return emptyList()
        if (parts.drop(1).any { DEPENDENT.containsMatchIn(it) }) return emptyList()
        return parts.take(MAX_PARTS)
    }

    private fun slashed(text: String): List<String> =
        text.split(" / ").map { it.trim() }.filter { it.length >= MIN_PART_CHARS && startsWithTaskVerb(it) }

    internal fun startsWithTaskVerb(part: String): Boolean {
        val first = part.trimStart().takeWhile { it.isLetter() }.lowercase()
        return first in TASK_VERBS
    }

    /** Pure: a hot phone runs one worker at a time. */
    internal fun capacityFor(hot: Boolean): Int = if (hot) 1 else OrionWorkers.MAX_PARALLEL

    /** Pure: the worker id out of spawn's reply, or null when the spawn was refused. */
    internal fun idFrom(spawnReply: String): String? = Regex("^Worker (\\w+) ").find(spawnReply)?.groupValues?.get(1)

    /** Pure: a retry goal that tells the worker what failed so it takes another road. */
    internal fun retryObjective(original: String, failure: String): String =
        RETRY_PREFIX + "an earlier worker failed this goal with: " + failure.replace(Regex("\\s+"), " ").trim().take(240) +
            ". Take a different route (another tool, source or approach); do not repeat what failed. Goal: " + original.removePrefix(RETRY_PREFIX).take(600)

    /** Pure: a retry is wanted only for a failure of a foreman worker that was not itself a retry. */
    internal fun shouldRetry(state: OrionWorkers.State, objective: String, alreadyRetried: Boolean): Boolean =
        state == OrionWorkers.State.FAILED && !objective.startsWith(RETRY_PREFIX) && !alreadyRetried

    internal fun note(started: List<String>, queued: Int, total: Int): String {
        if (started.isEmpty() && queued == 0) return ""
        return "FOREMAN (the app did this already; you are the boss, not the worker): Kingi's message has $total independent parts. " +
            (if (started.isEmpty()) "None started yet. " else "Started: " + started.joinToString("; ") + ". ") +
            (if (queued > 0) "$queued more start by themselves as slots free (the phone's heat limits how many run at once). " else "") +
            "Do not do those parts yourself. Watch with worker_result {id:\"all\", waitSeconds:60}, check each report against its goal, " +
            "and answer Kingi from the verified reports. Anything in his message that is not one of those parts is yours. " +
            "A failed worker is retried once by the app on a different route."
    }

    private val lock = Any()
    private val queue = ArrayDeque<Pair<String, String>>()   // label to objective, waiting for a free slot
    private val own = HashSet<String>()                      // worker ids the foreman started
    private val retried = HashSet<String>()                  // objectives already retried

    fun queued(): Int = synchronized(lock) { queue.size }

    /** The owner pressed Stop: nothing queued may start afterwards. */
    fun clear() { synchronized(lock) { queue.clear() } }

    /** Split [command] and start what fits. Returns the note for the brain, or "" when the request is not multi-part. */
    fun begin(svc: PhoneAiService, command: String): String {
        val parts = split(command)
        if (parts.isEmpty()) return ""
        synchronized(lock) { queue.clear(); retried.clear() }
        val started = ArrayList<String>()
        parts.forEachIndexed { i, p ->
            val label = "part ${i + 1}: " + p.take(28)
            val room = OrionWorkers.capacity(svc) - OrionWorkers.runningCount()
            if (room > 0 && spawnTracked(svc, label, p)) started += label
            else synchronized(lock) { queue.addLast(label to p) }
        }
        return note(started, queued(), parts.size)
    }

    private fun spawnTracked(svc: PhoneAiService, label: String, objective: String): Boolean {
        val id = idFrom(OrionWorkers.spawn(svc, objective, label))
        if (id == null) return false
        synchronized(lock) { own += id }
        OrionDecisions.say("delegating", "$label → worker $id")
        return true
    }

    /** Called when any worker ends: retry a foreman worker's failure once, then start whatever is waiting. */
    fun onFinished(svc: PhoneAiService, job: OrionWorkers.Job) {
        val mine = synchronized(lock) { job.id in own }
        if (!mine) return
        val retry = synchronized(lock) { shouldRetry(job.state, job.objective, !retried.add(job.objective.take(200))) }
        if (retry) {
            OrionDecisions.say("delegating", "${job.label.take(40)} failed; trying another route")
            synchronized(lock) { queue.addFirst("retry: " + job.label.take(34) to retryObjective(job.objective, job.result)) }
        }
        pump(svc)
    }

    private fun pump(svc: PhoneAiService) {
        while (OrionWorkers.runningCount() < OrionWorkers.capacity(svc)) {
            val next = synchronized(lock) { queue.removeFirstOrNull() } ?: return
            if (!spawnTracked(svc, next.first, next.second)) { synchronized(lock) { queue.addFirst(next) }; return }
        }
    }
}

package com.phoneai.app

/**
 * Orion watching himself. The loop detector only counts identical calls; a real loop often changes the command
 * every time and gets the same dead answer (restart the server, read the banner, restart it again). This notices
 * "different attempts, same result" and tells him to stop that line instead of trying a fourth variant.
 */
internal object OrionSelfWatch {
    data class Entry(val tool: String, val argsKey: Int, val resultKey: Int)

    /** Waiting on something is not a loop. */
    private val POLLING = setOf("worker_result", "worker_list", "bg_job", "capability_search", "capability_load", "intent")
    private const val WINDOW = 12
    private val recent = ArrayDeque<Entry>()

    @Synchronized fun reset() = recent.clear()

    /** Pure: outcome of a result with the numbers and spacing removed, so timestamps and counters do not hide a repeat. */
    fun resultKey(result: String): Int {
        val letters = result.lowercase().filter { it.isLetter() }
        // Mostly numbers or tiny output carries no pattern to compare, so never call two of those "the same".
        return if (letters.length < 12) result.hashCode() else letters.take(160).hashCode()
    }

    /** Pure: a note when the last results are the same despite different attempts; empty otherwise. */
    fun judge(history: List<Entry>): String {
        for (run in listOf(6, 4)) {
            val tail = history.takeLast(run)
            if (tail.size < run) continue
            val sameResult = tail.map { it.resultKey }.distinct().size == 1
            val attempts = tail.map { it.argsKey }.distinct().size
            if (sameResult && attempts >= 3) {
                return if (run == 6)
                    "[SELF-WATCH] $run different attempts in a row gave the same result. This line is not working and more variants will not fix it. Stop it. Say plainly what you tried, then take a different route or hand it to a worker (spawn_worker)."
                else
                    "[SELF-WATCH] $run attempts in a row, different commands, same result. Do not try a fifth variant. Check what is actually true now (process, port, file) with a tool, then change approach."
            }
        }
        return ""
    }

    @Synchronized fun note(tool: String, args: String, result: String): String {
        if (tool in POLLING) return ""
        recent.addLast(Entry(tool, args.hashCode(), resultKey(result)))
        while (recent.size > WINDOW) recent.removeFirst()
        return judge(recent.toList())
    }
}

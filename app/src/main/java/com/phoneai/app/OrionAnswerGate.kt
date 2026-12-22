package com.phoneai.app

/**
 * He asked to be TOLD something ("tell me", "explain", "which version", "compare") and, after some looking, the model has just
 * written a finished answer in the same turn it asks for more tools. That answer is the deliverable: running more tools after it
 * only buries it under narration and a rewritten second answer. This recognises that moment so the loop can stop on it.
 * It is deliberately narrow: a request that also asks for something to be built or run is never cut short.
 */
internal object OrionAnswerGate {
    private val doing = Regex("""(?i)\b(build|create|make|install|generate|fix|run|push|send|delete|download|write|set ?up|deploy|implement|port|compile|train|draw|open|start)\b""")
    private val narration = Regex("""(?i)^\s*(let me|actually|wait|now|hmm|okay|ok,|i'll|i will|first,|next,|so,? let)""")

    fun delivered(request: String, text: String): Boolean {
        if (!OrionRoundPacer.asksToBeTold(request) || doing.containsMatchIn(request)) return false
        val t = text.trim()
        if (t.length < 300 || narration.containsMatchIn(t) || t.contains("USING:") || t.contains("Let me ", ignoreCase = true)) return false
        return t.count { it == '.' || it == '!' || it == '?' || it == '\n' } >= 3
    }
}

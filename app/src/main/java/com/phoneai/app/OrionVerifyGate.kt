package com.phoneai.app

/**
 * Orion used to report what he expected had happened, or answer about the live world from what he already knew.
 * This looks at the moment he is about to answer and asks one question: did he look? If he changed something and
 * never inspected the result, or answered a question about right now with no tool at all, he gets a nudge to check
 * the real thing first. It never blocks an action and never refuses a reply; it only sends him to look.
 */
internal object OrionVerifyGate {
    const val MAX_NUDGES = 2

    private val inspectName = Regex("""(?i)(read|show|look|see|screen|capture|search|fetch|browse|list|status|check|test|verify|inspect|get_|view|diff|log|query|find|snapshot|shell|exec|run|python|preview)""")
    private val mutateName = Regex("""(?i)(write|edit|save|create|delete|remove|install|enable|disable|set_|send|push|patch|apply|move|rename|forge|extension_create|configure|update)""")
    private val success = Regex("""(?i)\b(done|fixed|installed|enabled|saved|created|deployed|pushed|updated|configured|completed|it works|is working|now works|successfully|all set)\b""")
    private val liveState = Regex("""(?i)\b(right now|currently|at the moment|as of now|today'?s|latest|current(?:ly)? (?:version|price|status|time)|is (?:open|installed|running|enabled|connected))\b""")

    private fun isMutation(tool: String) = mutateName.containsMatchIn(tool) && !inspectName.containsMatchIn(tool.replace("update", "").replace("set_", ""))
    private fun isInspection(tool: String) = inspectName.containsMatchIn(tool)

    /** Why he should look first, or null when he already did. */
    fun reason(userRequest: String, finalText: String, toolsCalled: List<String>): String? {
        val text = finalText.trim()
        if (text.length < 25 || text.endsWith("?")) return null
        val lastMutation = toolsCalled.indexOfLast(::isMutation)
        if (lastMutation >= 0) {
            val inspectedAfter = toolsCalled.drop(lastMutation + 1).any(::isInspection)
            if (!inspectedAfter && success.containsMatchIn(text))
                return "You changed something and are reporting it as done, but you have not looked at the result. Check the real outcome now (read the file back, run it, open the page, list the state) and report what you actually saw."
        }
        if (toolsCalled.isEmpty() && userRequest.contains('?') && liveState.containsMatchIn(text))
            return "You answered about the present from what you already knew. Look it up live now (search, read the source, or run a command) and answer from what you find."
        return null
    }
}

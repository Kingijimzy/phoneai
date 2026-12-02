package com.phoneai.app

/**
 * The previous exchange, handed over as plain evidence on every turn. A short message such as "yes", "that one",
 * "why?" or "do it" only makes sense against what Orion just said, so the model always sees it instead of a word
 * list guessing which messages count as follow-ups.
 */
internal object OrionLastExchange {
    const val HEADER = "LAST EXCHANGE (what was just said before this message)"

    /** [turns] are chronological (role, text) pairs; the current request may be the final user entry and is skipped. */
    fun block(turns: List<Pair<String, String>>, request: String): String {
        val cleaned = turns.filter { it.second.isNotBlank() }.toMutableList()
        if (cleaned.lastOrNull()?.let { it.first == "user" && it.second.trim() == request.trim() } == true) cleaned.removeAt(cleaned.lastIndex)
        val lastAssistant = cleaned.indexOfLast { it.first == "assistant" }
        if (lastAssistant < 0) return ""
        val before = cleaned.take(lastAssistant).lastOrNull { it.first == "user" }
        val replyText = cleaned[lastAssistant].second.trim()
        val reply = if (replyText.length > 700) replyText.take(350) + " … " + replyText.takeLast(300) else replyText
        return buildString {
            appendLine(HEADER)
            if (before != null) appendLine("- owner: " + before.second.trim().take(400))
            append("- you: ").append(reply)
        }
    }
}

package com.phoneai.app

import org.json.JSONObject

/**
 * One long session without losing the thread or flooding the prompt: the latest turns stay word for word, everything older folds into a
 * short running summary built from the turns themselves (no model call, so no wait). The full text is never deleted: it stays in the
 * conversation database and Orion can read it back with chat_read / discussion_search.
 */
internal object OrionRollingWindow {
    const val KEEP_MESSAGES = 40
    private const val SUMMARY_MAX = 1800

    /** Index where the verbatim part starts. Always a user message, so a tool call is never cut away from its result. */
    fun cutIndex(roles: List<String>, keep: Int = KEEP_MESSAGES): Int {
        if (roles.size <= keep) return 0
        var i = roles.size - keep
        while (i < roles.size && roles[i] != "user") i++
        return if (i >= roles.size) 0 else i
    }

    private fun one(s: String, n: Int) = s.replace(Regex("\\s+"), " ").trim().take(n)

    /** Pure: older (role, text) rows become "asked -> answered" lines, newest kept when the cap bites. */
    fun summary(older: List<Pair<String, String>>): String {
        val lines = ArrayList<String>()
        var asked = ""
        for ((role, text) in older) {
            when (role) {
                "user" -> { if (asked.isNotBlank()) lines += "- asked: $asked"; asked = one(text, 110) }
                "assistant" -> if (asked.isNotBlank() && text.isNotBlank()) { lines += "- asked: $asked -> I: ${one(text, 130)}"; asked = "" }
            }
        }
        if (asked.isNotBlank()) lines += "- asked: $asked"
        if (lines.isEmpty()) return ""
        var body = lines.joinToString("\n")
        if (body.length > SUMMARY_MAX) body = "...\n" + body.takeLast(SUMMARY_MAX).substringAfter('\n')
        return "EARLIER IN THIS SAME CHAT (folded to keep the thread light; the full text is saved, read it with chat_read or discussion_search when a detail matters):\n$body"
    }

    fun summaryOf(rows: List<JSONObject>): String =
        summary(rows.map { it.optString("role") to it.optString("content") }.filter { it.first == "user" || it.first == "assistant" })
}

package com.phoneai.app

/**
 * Pure transcript edit/retry policy. The latest matching user turn is the anchor;
 * that turn and every later assistant/tool-context turn are removed before resubmission.
 */
internal object TranscriptEditPolicy {
    fun rewind(transcript: List<Pair<String, String>>, prompt: String): List<Pair<String, String>>? {
        // Exact text first; then the same text ignoring spacing, because the chat trims and re-flows what it shows.
        val flat = { t: String -> t.trim().replace(Regex("\\s+"), " ") }
        val wanted = flat(prompt)
        var index = transcript.indexOfLast { it.first == "me" && it.second == prompt }
        if (index < 0) index = transcript.indexOfLast { it.first == "me" && flat(it.second) == wanted }
        if (index < 0) return null
        return transcript.take(index)
            .filter { (role, text) -> (role == "me" || role == "ai") && text.isNotBlank() }
            .map { it.first to it.second }
    }
}

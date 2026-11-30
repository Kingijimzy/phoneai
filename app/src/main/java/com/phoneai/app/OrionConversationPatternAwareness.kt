package com.phoneai.app

/**
 * Orion has no built-in sense that it just said the same thing it said a minute ago. A real session
 * showed the gap plainly: Kingi sent "Hey" / "Nothing" in a loop, and Orion answered with the exact
 * same two lines — "Kingi, I'm here. What's the move?" / "Then we coast, Kingi. Quiet morning; I'll
 * stay out of your way." — verbatim, over and over, because nothing in its context ever told it the
 * exchange was repeating. That reads as the static, canned behaviour of a chatbot, not as something
 * that notices its own situation.
 *
 * This does not script a different reply or special-case small talk — it only exposes the fact of
 * the repetition as evidence, the same provenance pattern used elsewhere (OrionLivingLoop,
 * OrionMemoryLayers, ContextRelevance): Orion judges whether and how to act on it, including deciding
 * the repetition doesn't matter this time.
 */
internal object OrionConversationPatternAwareness {
    private const val LOOKBACK = 10
    private const val MIN_REPEATS = 3

    fun summary(turns: List<Pair<String, String>>): String {
        val assistantTurns = turns.takeLast(LOOKBACK)
            .filter { it.first.equals("assistant", ignoreCase = true) }
            .map { it.second.trim() }
            .filter { it.isNotBlank() }
        if (assistantTurns.size < MIN_REPEATS) return ""
        val repeated = assistantTurns.groupingBy { it }.eachCount().entries
            .firstOrNull { it.value >= MIN_REPEATS } ?: return ""
        val sample = repeated.key.take(140) + if (repeated.key.length > 140) "..." else ""
        return "CONVERSATION PATTERN (evidence, not an instruction to keep doing this): you have given this " +
            "exact reply ${repeated.value} times in the last few turns: \"$sample\". That repetition is itself " +
            "information — this may be a stuck back-and-forth with nothing new happening, or Kingi testing " +
            "whether you notice. Decide what it actually means and respond to that, rather than giving the " +
            "same canned line again."
    }
}

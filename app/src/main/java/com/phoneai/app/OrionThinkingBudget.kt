package com.phoneai.app

/**
 * A reasoning model can spend a whole turn thinking and never answer or call a tool. The app then saw an empty reply and
 * asked the same model again, which thought again, so the owner watched "Thinking" with no result. Now a stream that only
 * reasons past a budget is cut, and the one retry carries an instruction to act now instead of deliberating again.
 */
internal object OrionThinkingBudget {
    const val MAX_REASONING_CHARS = 16_000
    const val MAX_REASONING_MS = 150_000L
    /** A slow provider (a few tokens a second) is slow, not looping, but two and a half minutes of pure thinking with no tool call or answer is wasted time whatever the speed. */
    const val MIN_CHARS_FOR_TIME_CUT = 1_200

    const val NUDGE = "Your last attempt spent its whole turn thinking and produced no answer. Do not deliberate again. " +
        "Reply now: call the tool you need, or give the answer in plain text. Keep any reasoning to a few sentences."

    /** Pure: the model has only reasoned (no text, no tool call) for too long. */
    fun overrun(reasoningChars: Int, elapsedMs: Long): Boolean =
        reasoningChars >= MAX_REASONING_CHARS || (elapsedMs >= MAX_REASONING_MS && reasoningChars >= MIN_CHARS_FOR_TIME_CUT)

    @Volatile private var reasoningOnly = false

    /** Set by the stream reader when a response ended with reasoning and nothing else. */
    fun mark(value: Boolean) { reasoningOnly = value }

    /** Read once per response, so a stale mark never leaks into the next one. */
    fun consumeReasoningOnly(): Boolean { val v = reasoningOnly; reasoningOnly = false; return v }
}

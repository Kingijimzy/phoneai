package com.phoneai.app

/**
 * A busy or slow provider is not a broken one. Other agents succeed on the same provider because they wait; Orion
 * used to give up after one pass. When every provider failed only because it was busy, slow or rate limited (and the
 * phone is online), wait a growing while and go round again, with no first-token deadline so a slow answer can land.
 * Auth, credit and offline failures are never waited on: waiting cannot fix them.
 */
internal object OrionProviderPatience {
    private val pauses = longArrayOf(5_000, 10_000, 20_000, 30_000, 45_000)
    const val MAX_TOTAL_MS = 110_000L

    private val busyWords = listOf(
        "busy", "overloaded", "slow", "timed out", "no response before timeout", "gave no answer", "temporarily",
        "unavailable", "rate limit", "no first token"
    )
    private val busyCodes = Regex("\\b(429|502|503|504|529)\\b")
    private val hopeless = listOf("key rejected", "out of credit", "no working internet", "could not be resolved", "stopped before sending")

    fun isBusyFailure(message: String): Boolean {
        val m = message.lowercase()
        if (hopeless.any { m.contains(it) }) return false
        return busyWords.any { m.contains(it) } || busyCodes.containsMatchIn(m)
    }

    /** Milliseconds to wait before round [round] (0-based count of waits so far), or 0 to give up. */
    fun delayMs(round: Int, waitedMs: Long): Long {
        if (round !in pauses.indices) return 0L
        val d = pauses[round]
        return if (waitedMs + d > MAX_TOTAL_MS) 0L else d
    }
}

package com.phoneai.app

/**
 * Decides how long to wait for the FIRST byte of a streamed reply before abandoning a stalled
 * provider so the fallback path can answer instead. Derived from measured latency, never a script.
 */
object OrionFirstTokenDeadline {
    const val FLOOR_MS = 12_000L
    const val CEILING_MS = 25_000L

    /** Returns the deadline in ms, or 0 when no deadline should apply (nothing to fall back to, or keyless/local). */
    fun deadlineMs(measuredMeanMs: Double?, hasFallback: Boolean, noKey: Boolean, readMs: Int): Long {
        if (!hasFallback || noKey) return 0L
        val scaled = if (measuredMeanMs != null && measuredMeanMs > 0) (measuredMeanMs * 4).toLong() else FLOOR_MS * 2
        val d = scaled.coerceIn(FLOOR_MS, CEILING_MS)
        return if (d >= readMs) 0L else d
    }
}

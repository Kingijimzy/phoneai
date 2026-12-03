package com.phoneai.app

/**
 * Decides how long to wait for the FIRST byte of a streamed reply before abandoning a stalled
 * provider so the fallback path can answer instead. Derived from measured latency, never a script.
 */
internal object OrionFirstTokenDeadline {
    const val FLOOR_MS = 20_000L
    const val CEILING_MS = 60_000L

    /**
     * Returns the deadline in ms, or 0 when no deadline should apply (nothing to fall back to, or keyless/local).
     *
     * [effort] widens the window: a model asked for High or Max reasoning can legitimately spend far
     * longer before its first token than a routine turn, and cutting it off at the routine ceiling
     * would throw away exactly the work the owner asked for.
     */
    fun deadlineMs(
        measuredMeanMs: Double?,
        hasFallback: Boolean,
        noKey: Boolean,
        readMs: Int,
        effort: OrionReasoningEffort.Level? = null
    ): Long {
        if (!hasFallback || noKey) return 0L
        val scale = OrionReasoningEffort.firstTokenScale(effort)
        val scaled = if (measuredMeanMs != null && measuredMeanMs > 0) (measuredMeanMs * 4 * scale).toLong() else (30_000L * scale).toLong()
        val floor = (FLOOR_MS * scale).toLong()
        val ceilingByEffort = (CEILING_MS * scale).toLong()
        val ceilingByRead = if (readMs > 0) readMs.toLong() * 9L / 10L else Long.MAX_VALUE
        val ceiling = maxOf(floor, minOf(ceilingByEffort, maxOf(ceilingByRead, floor)))
        val d = scaled.coerceIn(floor, ceiling)
        return if (readMs > 0 && d >= readMs) 0L else d
    }
}

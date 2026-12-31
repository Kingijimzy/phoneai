package com.phoneai.app

import android.content.Context

/**
 * Behaviour that follows state, in code, not as a sentence he may or may not heed. The same signals that feed his "inner state" text
 * (strain, tiredness, the hour, the battery) here change what he is allowed to do: how many rounds a run may take, and whether he
 * starts things unprompted.
 */
internal object OrionDisposition {
    data class Result(val roundCap: Int, val quiet: Boolean, val why: String)

    const val UNCAPPED = Int.MAX_VALUE
    private const val STRAINED_CAP = 250
    private const val LOW_BATTERY_CAP = 40
    private const val SAVER_BATTERY_CAP = 150

    /** Pure. Tighter caps never lower a run below what a real task needs, they only stop endless loops and drain. */
    fun decide(mood: OrionAppraisal.Mood?, failRatePercent: Int, tired: Boolean, hour: Int, batteryPercent: Int?, charging: Boolean): Result {
        var cap = UNCAPPED
        val why = ArrayList<String>()
        if (mood == OrionAppraisal.Mood.STRAINED || mood == OrionAppraisal.Mood.ALERT || failRatePercent >= 40) {
            cap = minOf(cap, STRAINED_CAP); why += "strained, so a run reports back instead of looping"
        }
        if (batteryPercent != null && !charging) {
            if (batteryPercent <= 15) { cap = minOf(cap, LOW_BATTERY_CAP); why += "battery $batteryPercent%" }
            else if (batteryPercent <= 30) { cap = minOf(cap, SAVER_BATTERY_CAP); why += "battery $batteryPercent%" }
        }
        // Momentum lifts a strain cap only; the battery cap is about the body and stays.
        if (mood == OrionAppraisal.Mood.ENGAGED && failRatePercent < 25 && (batteryPercent == null || batteryPercent > 30 || charging)) cap = UNCAPPED
        val quiet = tired || hour in 0..4
        if (quiet) why += "quiet hours, no unprompted starts"
        return Result(cap, quiet, why.joinToString("; "))
    }

    fun of(c: Context, now: Long = System.currentTimeMillis()): Result = runCatching {
        val hour = java.util.Calendar.getInstance().apply { timeInMillis = now }.get(java.util.Calendar.HOUR_OF_DAY)
        val s = OrionSelfJudge.read(c)
        val fail = if (s.runs >= 5) s.failedRuns * 100 / s.runs else 0
        val recent = runCatching { OrionConversationRepository.get(c).ownerMessagesSince(now - 3 * 3_600_000L, 6).map { it.second } }.getOrDefault(emptyList())
        val battery = runCatching { OrionWorldState.build(c).optJSONObject("battery") }.getOrNull()
        decide(
            runCatching { OrionAppraisal.current(c, now)?.mood() }.getOrNull(), fail, OrionTemperament.ownerTired(recent, hour), hour,
            battery?.takeIf { !it.isNull("percent") }?.optInt("percent"), battery?.optBoolean("charging") ?: false
        )
    }.getOrDefault(Result(UNCAPPED, false, ""))
}

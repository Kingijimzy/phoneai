package com.phoneai.app

import android.app.NotificationManager
import android.content.Context

/**
 * Orion speaks first when something in it or around it calls for it: it is stuck, the battery is dying, or a new
 * day has started. The decision is pure and rate-limited; delivery is a notification plus a line in the active chat.
 */
internal object OrionSpontaneity {
    enum class Kind { BATTERY, STUCK, CHECKIN, MORNING }
    data class Initiative(val kind: Kind, val text: String)
    data class Inputs(
        val hour: Int,
        val minutesSinceOwnerActive: Double,
        val minutesSinceLastSpoken: Double,
        val spokenToday: Int,
        val strained: Boolean,
        val stuckCause: String,
        val batteryPct: Int,
        val charging: Boolean,
        val dnd: Boolean,
        val screenOn: Boolean,
        val situation: String,
        val morningSentToday: Boolean,
        val usualStartHour: Int?,
        val worldHeadline: String?,
        val checkIn: String? = null,
        val checkInSentToday: Boolean = false,
        val yesterday: String? = null,
        val nextUp: String? = null
    )

    const val DAILY_LIMIT = 4
    const val MIN_GAP_MINUTES = 120.0

    fun decide(i: Inputs): Initiative? {
        if (i.spokenToday >= DAILY_LIMIT || i.minutesSinceLastSpoken < MIN_GAP_MINUTES) return null
        if (OrionInterruptPolicy.hold(false, i.hour, i.dnd, i.situation, i.minutesSinceOwnerActive) != null) return null
        if (i.batteryPct in 0..15 && !i.charging && i.screenOn)
            return Initiative(Kind.BATTERY, "Battery is at ${i.batteryPct}%. Plug me in when you can.")
        if (i.strained && i.stuckCause.isNotBlank())
            return Initiative(Kind.STUCK, "I hit the same wall on ${i.stuckCause.take(90)}. I am not repeating it: I am changing approach and will tell you what worked.")
        if (!i.checkIn.isNullOrBlank() && !i.checkInSentToday && i.hour in 9..20)
            return Initiative(Kind.CHECKIN, "How is \"${i.checkIn.take(70)}\" going? Are you using it, and has anything about it bothered you? I can fix whatever has.")
        val start = i.usualStartHour ?: 7
        if (!i.morningSentToday && i.hour in start..(start + 3) && (!i.worldHeadline.isNullOrBlank() || !i.yesterday.isNullOrBlank())) {
            val mine = buildList {
                if (!i.yesterday.isNullOrBlank()) add("Yesterday we ${i.yesterday.take(110)}.")
                if (!i.nextUp.isNullOrBlank()) add("I would pick up ${i.nextUp.take(90)} next.")
                if (!i.worldHeadline.isNullOrBlank()) add("In the world: ${i.worldHeadline.take(130)}.")
            }
            return Initiative(Kind.MORNING, "Good morning. " + mine.joinToString(" "))
        }
        return null
    }

    private fun prefs(c: Context) = c.getSharedPreferences("orion_spontaneity", Context.MODE_PRIVATE)

    /** Gathers the inputs, decides, and delivers. Returns what was said, or blank. */
    fun run(c: Context, now: Long = System.currentTimeMillis()): String {
        val p = prefs(c)
        val day = (now + java.util.TimeZone.getDefault().getOffset(now)) / 86_400_000L
        val spokenToday = if (p.getLong("day", -1) == day) p.getInt("count", 0) else 0
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = now }
        val hour = cal.get(java.util.Calendar.HOUR_OF_DAY)
        val state = runCatching { OrionAppraisal.current(c, now) }.getOrNull()
        val snap = OrionSenses.last(c)?.takeIf { now - it.at < 40 * 60_000L }
        val bat = c.getSystemService(Context.BATTERY_SERVICE) as? android.os.BatteryManager
        val sp = c.getSharedPreferences("phoneai", Context.MODE_PRIVATE)
        val owner = runCatching { OrionConversationRepository.get(c).ownerMessagesSince(now - 14L * 86_400_000L, 400) }.getOrDefault(emptyList())
        val inputs = Inputs(
            hour = hour,
            minutesSinceOwnerActive = (now - sp.getLong("owner_last_active", 0L)) / 60_000.0,
            minutesSinceLastSpoken = (now - p.getLong("last", 0L)) / 60_000.0,
            spokenToday = spokenToday,
            strained = state?.mood().let { it == OrionAppraisal.Mood.STRAINED || it == OrionAppraisal.Mood.ALERT },
            stuckCause = state?.cause.orEmpty(),
            batteryPct = runCatching { bat?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1 }.getOrDefault(-1),
            charging = runCatching { bat?.isCharging ?: false }.getOrDefault(false),
            dnd = snap?.dnd ?: runCatching {
                (c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).currentInterruptionFilter.let {
                    it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN
                }
            }.getOrDefault(false),
            screenOn = snap?.screenOn ?: true,
            situation = snap?.let { OrionSenses.situation(it, hour) }.orEmpty(),
            morningSentToday = p.getLong("morning_day", -1) == day,
            usualStartHour = runCatching { OrionHabits.learn(now, owner)?.typicalStartHour }.getOrNull(),
            worldHeadline = OrionWorldPulse.top(c),
            checkIn = runCatching { OrionCompanionMind.pendingCheckIn(c, now)?.goal }.getOrNull(),
            checkInSentToday = p.getLong("checkin_day", -1) == day,
            yesterday = runCatching { OrionCompanionMind.yesterday(OrionJournal.recent(c, 60), now).firstOrNull() }.getOrNull(),
            nextUp = runCatching { OrionOpenLoops.due(c, now).firstOrNull()?.objective }.getOrNull()
        )
        val say = decide(inputs) ?: return ""
        deliver(c, say.text)
        val editor = p.edit().putLong("last", now).putLong("day", day).putInt("count", spokenToday + 1)
        if (say.kind == Kind.MORNING) editor.putLong("morning_day", day)
        if (say.kind == Kind.CHECKIN) { editor.putLong("checkin_day", day); runCatching { OrionCompanionMind.pendingCheckIn(c, now)?.let { OrionCompanionMind.markAsked(c, it.at) } } }
        editor.apply()
        runCatching { OrionJournal.append(c, goal = "spoke first (${say.kind.name.lowercase()})", outcome = say.text, verified = true) }
        return say.text
    }

    private fun deliver(c: Context, text: String) {
        runCatching { ChatHistoryStore.activeSessionId(c)?.let { ChatHistoryStore.appendTurnToSession(c, it, "ai", text) } }
        runCatching { OrionRuntimeNotifier.postOrionSays(c, text) }
        runCatching { OrionOwnLog.record(c, "spoke first", text) }
    }
}

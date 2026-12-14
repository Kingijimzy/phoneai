package com.phoneai.app

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** The one place Orion's "now" comes from, with the zone spelled out so a date is never guessed. */
internal object OrionClock {
    fun line(now: Date = Date(), zone: TimeZone = TimeZone.getDefault()): String {
        val f = SimpleDateFormat("EEEE d MMMM yyyy, HH:mm", Locale.ENGLISH).apply { timeZone = zone }
        val offsetMin = zone.getOffset(now.time) / 60_000
        val sign = if (offsetMin < 0) "-" else "+"
        val off = "%s%02d:%02d".format(sign, Math.abs(offsetMin) / 60, Math.abs(offsetMin) % 60)
        return f.format(now) + " (" + zone.id + ", UTC" + off + ")"
    }
}

package com.phoneai.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager

/**
 * Measures what Orion costs instead of guessing. Every background cycle stores (time, battery %, charging); the
 * battery tool then reports the real drain per hour over unplugged stretches, so lag and heat complaints have numbers.
 */
internal object OrionDrainLog {
    data class Sample(val at: Long, val pct: Int, val charging: Boolean)

    private const val PREFS = "orion_drain"
    private const val KEEP = 96

    /** Pure: percent lost per hour across consecutive unplugged samples; null when there is not enough data. */
    fun drainPerHour(samples: List<Sample>): Double? {
        var lostPct = 0.0
        var ms = 0L
        for (i in 1 until samples.size) {
            val a = samples[i - 1]; val b = samples[i]
            if (a.charging || b.charging || b.at <= a.at) continue
            val gap = b.at - a.at
            if (gap > 3L * 60 * 60 * 1000) continue
            lostPct += (a.pct - b.pct).coerceAtLeast(0)
            ms += gap
        }
        if (ms < 30L * 60 * 1000) return null
        return lostPct / (ms / 3_600_000.0)
    }

    fun record(c: Context, now: Long = System.currentTimeMillis()) {
        val i = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED)) ?: return
        val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return
        val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL
        val list = (load(c) + Sample(now, level * 100 / scale, charging)).takeLast(KEEP)
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString("s", list.joinToString(";") { "${it.at},${it.pct},${if (it.charging) 1 else 0}" }).apply()
    }

    fun load(c: Context): List<Sample> =
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("s", "").orEmpty().split(";").mapNotNull {
            val p = it.split(",")
            if (p.size != 3) null else runCatching { Sample(p[0].toLong(), p[1].toInt(), p[2] == "1") }.getOrNull()
        }

    /** Empty when unknown, else ", drain about 3.2%/h unplugged (measured)". */
    fun summary(c: Context): String =
        drainPerHour(load(c))?.let { ", drain about ${"%.1f".format(it)}%/h unplugged (measured)" } ?: ""
}

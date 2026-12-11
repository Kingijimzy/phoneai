package com.phoneai.app

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager

/** How hot the phone is, and what Orion should do about it: move heavy work to another machine instead of cooking the phone. */
internal object OrionThermal {
    const val HOT_C = 40.0
    const val VERY_HOT_C = 43.0

    /** Pure so it is testable. [thermalStatus] is PowerManager's 0..6 scale (-1 unknown); null result means no action needed. */
    fun advice(tempC: Double, thermalStatus: Int): String? {
        val hot = tempC >= HOT_C || thermalStatus >= 2
        if (!hot) return null
        val level = if (tempC >= VERY_HOT_C || thermalStatus >= 3) "very hot" else "warm"
        val t = if (tempC > 0) " (%.1f°C)".format(tempC) else ""
        return "the phone is $level$t: do not start long compiles, builds or heavy loops here. Offload them: `mesh send` a task.submit to a paired PC, or mcp_call / a2a to another machine, or a free cloud runner; then fetch the result back. Keep only light work on the phone until it cools."
    }

    fun read(c: Context): String? = runCatching {
        val i: Intent? = c.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val tenths = i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1
        val status = if (Build.VERSION.SDK_INT >= 29)
            (c.getSystemService(Context.POWER_SERVICE) as PowerManager).currentThermalStatus else -1
        advice(if (tenths > 0) tenths / 10.0 else 0.0, status)
    }.getOrNull()
}

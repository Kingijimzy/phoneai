package com.phoneai.app

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Keeps Orion alive: when the accessibility service that everything else rides on has stopped, Orion switches its own
 * service back on, using the secure-settings grant or Shizuku. Only after it was connected once, only while the master
 * switch is on, and at most every 10 minutes. Without either grant it says so plainly instead of pretending.
 */
internal object OrionServiceRevival {
    private const val PREFS = "orion_revival"
    private const val COOLDOWN_MS = 10 * 60_000L
    private val SAFE = Regex("^[A-Za-z0-9_.$/:]+$")

    /** Pure: the new enabled-services value, or null when the component is already listed (or the list is unsafe to rewrite). */
    fun merged(existing: String?, component: String): String? {
        val list = existing.orEmpty().split(':').filter { it.isNotBlank() }
        if (list.any { it.equals(component, ignoreCase = true) }) return null
        val value = (list + component).joinToString(":")
        return if (SAFE.matches(value)) value else null
    }

    fun markConnected(c: Context) {
        runCatching { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("wasConnected", true).apply() }
    }

    /** Returns what it did, or empty when nothing was needed. Never throws. */
    fun ensure(c: Context, now: Long = System.currentTimeMillis()): String = runCatching {
        val app = c.applicationContext
        if (PhoneAiService.instance != null) return@runCatching ""
        if (!OrionMasterControl.isEnabled(app)) return@runCatching ""
        val p = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!p.getBoolean("wasConnected", false)) return@runCatching ""
        if (now - p.getLong("lastTryAt", 0L) < COOLDOWN_MS) return@runCatching ""
        p.edit().putLong("lastTryAt", now).apply()
        val component = ComponentName(app, PhoneAiService::class.java).flattenToString()
        val existing = Settings.Secure.getString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        val next = merged(existing, component)
        // Already listed but not bound: toggle it off and on so Android rebinds it.
        val value = next ?: existing.orEmpty()
        if (!SAFE.matches(value) || value.isBlank()) return@runCatching ""
        val direct = app.checkSelfPermission("android.permission.WRITE_SECURE_SETTINGS") == PackageManager.PERMISSION_GRANTED
        val how: String
        if (direct) {
            if (next == null) {
                val without = value.split(':').filter { !it.equals(component, ignoreCase = true) }.joinToString(":")
                Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, without)
            }
            Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, value)
            Settings.Secure.putInt(app.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            how = "secure settings"
        } else if (OrionShizukuBridge.state().canExecute || OrionShizukuBridge.state().ready) {
            val without = value.split(':').filter { !it.equals(component, ignoreCase = true) }.joinToString(":")
            val cmd = (if (next == null) "settings put secure enabled_accessibility_services '" + without.ifBlank { "null" } + "'; " else "") +
                "settings put secure enabled_accessibility_services '$value'; settings put secure accessibility_enabled 1"
            val out = OrionShizukuBridge.execute(app, "exec", cmd)
            if (out.startsWith("error")) return@runCatching "could not revive my accessibility service through Shizuku: " + out.take(100)
            how = "Shizuku"
        } else {
            OrionOwnLog.record(app, "needs you", "my accessibility service stopped and I cannot restart it myself; grant WRITE_SECURE_SETTINGS or start Shizuku so I can")
            return@runCatching "service stopped; no way to restart it myself"
        }
        OrionOwnLog.record(app, "revived myself", "my accessibility service had stopped; I switched it back on through $how")
        "revived accessibility service via $how"
    }.getOrDefault("")
}

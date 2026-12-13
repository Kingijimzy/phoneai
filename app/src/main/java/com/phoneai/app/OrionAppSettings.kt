package com.phoneai.app

import android.content.Context

/**
 * App behaviour settings Orion may change himself, so a stuck state (auto-switch off, saver on) is something he fixes
 * instead of a message telling Kingi to open Settings. Only operating toggles are here. Anything that can move money,
 * trade or widen what he can reach on the phone is deliberately absent.
 */
internal object OrionAppSettings {
    data class Setting(val key: String, val pref: String, val default: Boolean, val meaning: String)

    val SETTINGS = listOf(
        Setting("auto_switch", "multi_model", true, "move to another model or provider when the selected one fails"),
        Setting("model_routing", "model_routing", true, "pick the model that fits each request"),
        Setting("quota_saver", "quota_saver", true, "spare scarce provider quota"),
        Setting("route_learning", "route_learning", true, "learn which routes work on this phone"),
        Setting("barge_in", "barge_in", true, "let Kingi interrupt my voice by speaking"),
        Setting("voice", "voice", true, "speak replies aloud"),
        Setting("auto_memory", "automemory", true, "remember things from chats on my own")
    )

    fun find(key: String): Setting? = SETTINGS.firstOrNull { it.key == key.trim().lowercase().replace('-', '_') }

    private fun prefs(c: Context) = c.getSharedPreferences("phoneai", Context.MODE_PRIVATE)

    fun get(c: Context, s: Setting): Boolean = prefs(c).getBoolean(s.pref, s.default)

    fun parse(v: String): Boolean? = when (v.trim().lowercase()) {
        "true", "on", "yes", "1", "enable", "enabled" -> true
        "false", "off", "no", "0", "disable", "disabled" -> false
        else -> null
    }

    fun list(c: Context): String =
        SETTINGS.joinToString("\n") { "- ${it.key} = ${if (get(c, it)) "on" else "off"}: ${it.meaning}" }

    fun run(c: Context, op: String, key: String, value: String): String = when (op.trim().lowercase()) {
        "set" -> {
            val s = find(key)
            val v = parse(value)
            if (s == null) "error: unknown setting '$key'. Settings you own:\n" + list(c)
            else if (v == null) "error: value must be on or off"
            else {
                val before = get(c, s)
                prefs(c).edit().putBoolean(s.pref, v).apply()
                "Setting ${s.key}: ${if (before) "on" else "off"} -> ${if (v) "on" else "off"}"
            }
        }
        else -> list(c)
    }
}

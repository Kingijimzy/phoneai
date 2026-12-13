package com.phoneai.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/**
 * Tells a dead phone connection apart from an unreachable provider, so Orion waits for the first and reroutes around
 * the second instead of burning retries and blaming the wrong thing.
 */
internal object OrionNetworkWait {
    const val MAX_WAIT_MS = 30L * 60_000L
    const val POLL_MS = 3_000L

    fun isOnline(c: Context): Boolean = runCatching {
        val cm = c.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }.getOrDefault(true) // unknown is treated as online so a probe failure never stalls work

    /** Pure: how long to wait for the connection before retrying; 0 when the phone says it is online. */
    fun remainingWaitMs(online: Boolean, waitedMs: Long): Long = if (online) 0L else (MAX_WAIT_MS - waitedMs).coerceAtLeast(0L)

    /** Pure: an honest one-line cause for the owner. */
    fun explain(online: Boolean, error: String?): String {
        if (online && error?.contains("empty response", ignoreCase = true) == true) {
            return "The AI answered with nothing, twice: the connection is fine, the model itself returned an empty reply. " +
                if (error.contains("Auto-switch is off", ignoreCase = true)) "Auto-switch is off so I kept your chosen model; turn it on and I will move to another model or provider myself." else "Trying another model usually fixes it."
        }
        if (online && error != null && listOf("busy or overloaded", "slow or busy").any { error.contains(it, ignoreCase = true) }) {
            return "The connection is fine, but that AI provider is busy or slow right now. " +
                if (error.contains("Tried 1 provider", ignoreCase = true)) "Only one provider is set up, so there was nothing to move to: adding another lets me reroute by myself."
                else "I tried the others too; give it a moment or switch to a faster provider."
        }
        val onlyOne = error?.contains("Tried 1 provider", ignoreCase = true) == true
        return when {
            !online -> "Your phone reports no working internet right now, so this is the connection, not Orion. I keep your progress and will carry on when it returns."
            else -> "Your phone's internet is up, but that AI provider's server could not be reached from this network (a VPN, DNS, data saver or a firewall can cause this)." +
                if (onlyOne) " Only one provider is set up, so there was nothing to fall back to: adding a second provider in settings would let me reroute by myself." else ""
        }
    }
}

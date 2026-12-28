package com.phoneai.app

import android.content.Context

/**
 * The honest answer to "are you watching right now?".
 *
 * Android kills services, defers WorkManager and revokes grants. Orion may not say "I'm watching"
 * when nothing is attached — that is the same lie as claiming a tool ran. These tiers are derived
 * from live facts each turn and stated flatly.
 *
 * ATTACHED  — the process and the assistant service are alive; it can answer and act now.
 * SCHEDULED — no service, but background work is enabled and will run when Android allows it.
 * ASLEEP    — neither; nothing happens until Kingi opens the app.
 */
internal object OrionPresence {

    enum class Tier { ATTACHED, SCHEDULED, ASLEEP }

    data class State(val tier: Tier, val masterEnabled: Boolean, val proactiveEnabled: Boolean)

    fun state(
        masterEnabled: Boolean,
        serviceAttached: Boolean,
        proactiveEnabled: Boolean
    ): State {
        val tier = when {
            !masterEnabled -> Tier.ASLEEP
            serviceAttached -> Tier.ATTACHED
            proactiveEnabled -> Tier.SCHEDULED
            else -> Tier.ASLEEP
        }
        return State(tier, masterEnabled, proactiveEnabled)
    }

    fun promptBlock(context: Context, serviceAttached: Boolean = PhoneAiService.instance != null): String {
        val master = runCatching { OrionMasterControl.isEnabled(context) }.getOrDefault(false)
        val proactive = runCatching {
            AgentPolicy.backgroundEnabled(context, "orion_core") && AgentPolicy.backgroundEnabled(context, "proactive")
        }.getOrDefault(false)
        val state = state(master, serviceAttached, proactive)
        return when (state.tier) {
            Tier.ATTACHED ->
                "PRESENCE: attached. The service is running, so you can answer and act now. You may say you are here."
            Tier.SCHEDULED ->
                "PRESENCE: scheduled, not continuous. The service is not attached; a background job will run when Android allows it. " +
                    "Say that plainly. Never claim you are watching, monitoring or listening right now."
            Tier.ASLEEP ->
                "PRESENCE: asleep. Nothing is running and no background work is enabled. You only exist while Kingi has this open. " +
                    "Never claim awareness, monitoring or a background watch."
        }
    }
}
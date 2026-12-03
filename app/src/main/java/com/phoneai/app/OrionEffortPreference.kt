package com.phoneai.app

import android.content.Context

/**
 * The owner's manual override, per provider and model.
 *
 * Orion chooses effort from the task by default (AUTO). When the owner wants a specific level — "always
 * Max on this model" — this is where that lives, and it is respected only if the provider is known to
 * accept the level. The UI reads [describe] so the screen shows what was actually accepted, never what
 * was merely requested.
 */
internal object OrionEffortPreference {
    private const val PREFS = "orion_effort_pref"
    private const val AUTO = "auto"

    fun key(providerId: String, model: String) = providerId.lowercase() + "|" + model.lowercase()

    /** Null means AUTO: let [OrionReasoningEffort.choose] decide from the task. */
    fun forced(context: Context, providerId: String, model: String): OrionReasoningEffort.Level? {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(key(providerId, model), AUTO)
        if (raw == null || raw == AUTO) return null
        return OrionReasoningEffort.Level.values().firstOrNull { it.wire == raw }
    }

    /** Store AUTO with a null level. Forcing a level the provider does not accept is refused. */
    fun set(context: Context, providerId: String, model: String, level: OrionReasoningEffort.Level?): Boolean {
        if (level != null) {
            val supported = OrionReasoningEffort.capabilityFor(providerId, model, context) ?: return false
            if (level !in supported) return false
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(key(providerId, model), level?.wire ?: AUTO).apply()
        return true
    }

    /** The level that will actually be sent right now, and why. */
    data class Decision(val level: OrionReasoningEffort.Level?, val reason: String)

    fun decide(
        context: Context,
        providerId: String,
        model: String,
        tier: ModelRouter.Tier?,
        consequential: Boolean
    ): Decision {
        val supported = OrionReasoningEffort.capabilityFor(providerId, model, context)
            ?: return Decision(null, "this provider/model does not expose an effort setting")
        forced(context, providerId, model)?.let { forced ->
            if (forced in supported) return Decision(forced, "set by you")
            return Decision(null, "your saved level is not supported by this model")
        }
        val chosen = OrionReasoningEffort.choose(tier, consequential, supported)
            ?: return Decision(null, "no level available")
        return Decision(chosen, if (consequential) "chosen for a consequential task" else "chosen from the request")
    }

    /** One line for Model Settings: capability, your choice, and the last accepted level. */
    fun describe(context: Context, providerId: String, model: String): String {
        val supported = OrionReasoningEffort.capabilityFor(providerId, model, context)
            ?: return "Effort: not exposed by this model"
        val levels = supported.joinToString("/") { it.wire }
        val forced = forced(context, providerId, model)
        val choice = forced?.wire ?: "auto"
        val receipt = OrionReasoningReceipt.accepted(context)
        val accepted = if (receipt != null && receipt.provider.equals(providerId, true) && receipt.model == model)
            "last accepted: ${receipt.level.wire}" else "no accepted level yet"
        return "Effort: $levels · yours: $choice · $accepted"
    }

    fun options(context: Context, providerId: String, model: String): List<OrionReasoningEffort.Level?> {
        val supported = OrionReasoningEffort.capabilityFor(providerId, model, context) ?: return listOf(null)
        return listOf(null) + supported
    }
}
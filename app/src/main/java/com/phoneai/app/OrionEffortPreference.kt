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

    /**
     * Store AUTO with a null level.
     *
     * A level the owner picks is not dropped just because our table is unsure — the provider is the
     * authority and a rejection steps down and is remembered. Only a level this exact model has
     * already refused, or one outside a confirmed set, is rejected here.
     */
    fun set(context: Context, providerId: String, model: String, level: OrionReasoningEffort.Level?): Boolean {
        if (model.isBlank()) return false
        if (level != null) {
            if (OrionReasoningEffort.wireFor(providerId, level) in
                OrionReasoningReceipt.rejectedFor(context, providerId, model)) return false
            val support = OrionReasoningEffort.supportFor(providerId, model, context)
            if (support.confirmed && level !in support.levels) return false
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
        val support = OrionReasoningEffort.supportFor(providerId, model, context)
        val supported = support.levels
        if (supported.isEmpty()) return Decision(null, support.source)
        forced(context, providerId, model)?.let { forced ->
            val rejected = OrionReasoningEffort.wireFor(providerId, forced) in
                OrionReasoningReceipt.rejectedFor(context, providerId, model)
            if (!rejected) return Decision(forced, "set by you")
            return Decision(null, "your saved level was refused by this model")
        }
        val chosen = OrionReasoningEffort.choose(tier, consequential, supported)
            ?: return Decision(null, "no level available")
        return Decision(chosen, if (consequential) "chosen for a consequential task" else "chosen from the request")
    }

    /** One line for Model Settings: capability, your choice, and the last accepted level. */
    fun describe(context: Context, providerId: String, model: String): String {
        val support = OrionReasoningEffort.supportFor(providerId, model, context)
        if (support.levels.isEmpty()) return "Effort: not available — ${support.source}"
        // A level this exact model refused is reported as such, so a choice that did not stick is
        // never left looking like it did.
        val refused = OrionReasoningReceipt.rejectedFor(context, providerId, model)
        val note = if (refused.isEmpty()) "" else " · refused here: ${refused.joinToString("/")}"
        val supported = support.levels
        if (!support.confirmed) {
            // Be explicit that this is a probe, not a promise. The first real request settles it.
            return "Effort: ${supported.joinToString("/") { it.wire }} (unconfirmed) · yours: " +
                (forced(context, providerId, model)?.wire ?: "auto") +
                " · sent as a trial; a provider error steps it down and remembers" + note
        }
        val levels = supported.joinToString("/") { it.wire }
        val forced = forced(context, providerId, model)
        val choice = forced?.wire ?: "auto"
        val receipt = OrionReasoningReceipt.accepted(context)
        val accepted = if (receipt != null && receipt.provider.equals(providerId, true) && receipt.model == model)
            "last accepted: ${receipt.level.wire}" else "no accepted level yet"
        return "Effort: $levels · yours: $choice · $accepted" + note
    }

    fun options(context: Context, providerId: String, model: String): List<OrionReasoningEffort.Level?> {
        val support = OrionReasoningEffort.supportFor(providerId, model, context)
        val base = support.levels.ifEmpty { OrionReasoningEffort.Level.values().toList() }
        // When nothing is confirmed, offer every level so the owner can ask for Max and let the
        // provider decide, instead of the screen pretending Max does not exist.
        return listOf(null) + base
    }
}
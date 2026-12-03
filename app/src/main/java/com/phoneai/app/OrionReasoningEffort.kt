package com.phoneai.app

import android.content.Context
import org.json.JSONObject

/**
 * How hard Orion asks the model to think.
 *
 * Many providers expose an explicit reasoning effort ("low/medium/high/max"). Orion should choose it
 * from the task, not make Kingi pick it: routine chat stays cheap, a deep or consequential task gets
 * the highest level the provider actually accepts.
 *
 * The honesty rule is the important half. A level is only ever *claimed* when the provider returned a
 * successful response for a request that carried it; [OrionReasoningReceipt] stores that fact per
 * provider and model, and the prompt may quote it and nothing else. If a provider rejects the
 * parameter, it is blacklisted and the request is retried without it.
 */
internal object OrionReasoningEffort {

    enum class Level(val wire: String) { LOW("low"), MEDIUM("medium"), HIGH("high"), MAX("max") }

    /** Levels this provider/model pair is known to accept. Null means "do not send anything". */
    fun capabilityFor(providerId: String, model: String, context: Context? = null): List<Level>? {
        val id = providerId.lowercase()
        val m = model.lowercase()
        if (m.isBlank()) return null
        if (context != null && isBlacklisted(context, providerId, model)) return null
        return when {
            id == "openai" && (m.startsWith("o1") || m.startsWith("o3") || m.startsWith("o4") || m.startsWith("gpt-5")) ->
                listOf(Level.LOW, Level.MEDIUM, Level.HIGH)
            id == "deepseek" && (m.contains("reasoner") || m.contains("v4")) ->
                listOf(Level.HIGH, Level.MAX)
            id == "openrouter" && (m.contains("deepseek") || m.contains("o3") || m.contains("gpt-5")) ->
                listOf(Level.HIGH, Level.MAX)
            id == "nvidia" && m.contains("deepseek-v4") ->
                listOf(Level.HIGH, Level.MAX)
            else -> null
        }
    }

    /**
     * Pure policy. Irreversible, externally visible work always gets the maximum available effort;
     * otherwise the router tier decides, and plain chat stays cheap.
     */
    fun choose(tier: ModelRouter.Tier?, consequential: Boolean, supported: List<Level>): Level? {
        if (supported.isEmpty()) return null
        val wanted = when {
            consequential -> Level.MAX
            tier == ModelRouter.Tier.DEEP -> Level.HIGH
            tier == ModelRouter.Tier.FAST -> Level.LOW
            else -> Level.MEDIUM
        }
        if (wanted in supported) return wanted
        // Take the strongest level the provider actually supports, never above what was asked for.
        val order = listOf(Level.LOW, Level.MEDIUM, Level.HIGH, Level.MAX)
        val cap = order.indexOf(wanted)
        return supported.filter { order.indexOf(it) <= cap }.maxByOrNull { order.indexOf(it) }
            ?: supported.minByOrNull { order.indexOf(it) }
    }

    /**
     * Add the parameter to an OpenAI-compatible request body and record a *pending* receipt.
     * Returns the payload unchanged when the provider/model is not known to accept it.
     */
    fun applyToPayload(
        context: Context,
        providerId: String,
        model: String,
        tier: ModelRouter.Tier?,
        payload: String,
        hasTools: Boolean
    ): String {
        val supported = capabilityFor(providerId, model, context) ?: return payload
        // The owner's explicit choice wins over the automatic policy, but only within what the
        // provider actually accepts.
        val level = OrionEffortPreference.forced(context, providerId, model)?.takeIf { it in supported }
            ?: choose(tier, consequential = hasTools, supported = supported)
            ?: return payload
        return runCatching {
            val body = JSONObject(payload)
            body.put("reasoning_effort", level.wire)
            OrionReasoningReceipt.pending(context, providerId, model, level)
            body.toString()
        }.getOrDefault(payload)
    }

    /**
     * How much longer the first token may take at each level, relative to a routine turn.
     * Used by the first-token deadline so a High/Max request is not cut off before it can answer.
     */
    fun firstTokenScale(level: Level?): Double = when (level) {
        Level.LOW -> 0.75
        Level.MEDIUM -> 1.0
        Level.HIGH -> 1.75
        Level.MAX -> 2.5
        null -> 1.0
    }

    /** The level of the request currently in flight, if one was applied. */
    fun inFlightLevel(context: Context): Level? = OrionReasoningReceipt.pendingLevel(context)

    /** A 400 that names the effort parameter means the provider does not accept it. */
    fun isParamRejection(code: Int, body: String): Boolean {
        if (code !in 400..422) return false
        val lower = body.lowercase()
        return lower.contains("reasoning_effort") || lower.contains("reasoning effort")
    }

    fun blacklist(context: Context, providerId: String, model: String) {
        OrionReasoningReceipt.blacklist(context, providerId, model)
    }

    fun isBlacklisted(context: Context, providerId: String, model: String): Boolean =
        OrionReasoningReceipt.isBlacklisted(context, providerId, model)

    fun promptBlock(context: Context): String {
        val accepted = OrionReasoningReceipt.accepted(context)
        return if (accepted != null) {
            "REASONING EFFORT: ${accepted.level.wire.uppercase()} was accepted by ${accepted.provider} for ${accepted.model} on the last request. " +
                "You may state that level plainly. Never claim a different or higher level, and never claim Max when the provider did not accept it."
        } else {
            "REASONING EFFORT: no provider has accepted an explicit effort level yet. Do not claim that you are running at High or Max, " +
                "or that a thinking setting is active. If asked, say the effort is whatever the current provider applies by default."
        }
    }
}

/** Durable proof of what a provider accepted. Pending entries are never shown as fact. */
internal object OrionReasoningReceipt {
    private const val PREFS = "orion_reasoning"
    private const val PENDING = "pending"
    private const val ACCEPTED = "accepted"
    private const val BLACKLIST = "blacklist"

    data class Receipt(val provider: String, val model: String, val level: OrionReasoningEffort.Level)

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun pending(c: Context, provider: String, model: String, level: OrionReasoningEffort.Level) {
        prefs(c).edit().putString(PENDING, encode(Receipt(provider, model, level))).apply()
    }

    /** Called only after a 2xx response, so an accepted level is something that really happened. */
    fun acceptPending(c: Context) {
        val pending = prefs(c).getString(PENDING, null) ?: return
        prefs(c).edit().putString(ACCEPTED, pending).apply()
    }

    fun accepted(c: Context): Receipt? = decode(prefs(c).getString(ACCEPTED, null))

    /** The level attached to the request being sent, before any response confirms it. */
    fun pendingLevel(c: Context): OrionReasoningEffort.Level? = decode(prefs(c).getString(PENDING, null))?.level

    fun blacklist(c: Context, provider: String, model: String) {
        val current = prefs(c).getStringSet(BLACKLIST, emptySet()) ?: emptySet()
        prefs(c).edit().putStringSet(BLACKLIST, current + key(provider, model)).apply()
    }

    fun isBlacklisted(c: Context, provider: String, model: String): Boolean =
        (prefs(c).getStringSet(BLACKLIST, emptySet()) ?: emptySet()).contains(key(provider, model))

    private fun key(provider: String, model: String) = provider.lowercase() + "|" + model.lowercase()

    private fun encode(receipt: Receipt) = receipt.provider + "|" + receipt.model + "|" + receipt.level.wire

    private fun decode(raw: String?): Receipt? {
        val parts = raw?.split("|") ?: return null
        if (parts.size != 3) return null
        val level = OrionReasoningEffort.Level.values().firstOrNull { it.wire == parts[2] } ?: return null
        return Receipt(parts[0], parts[1], level)
    }
}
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

    /**
     * What we believe this provider/model accepts, and whether that belief is proven.
     *
     * The old version only recognised four hardcoded pairs and returned null for everything else, so
     * a model that really does offer Max reported "not exposed" and no parameter was ever sent. The
     * default is now to try: an unproven model gets the strongest level offered, the provider's own
     * 400 is what proves it does not want it, and an accepted level is remembered as fact.
     */
    data class Support(val levels: List<Level>, val confirmed: Boolean, val source: String)

    fun supportFor(providerId: String, model: String, context: Context? = null): Support {
        val id = providerId.lowercase()
        val m = model.lowercase()
        if (m.isBlank()) return Support(emptyList(), false, "no model chosen")
        if (context != null && isBlacklisted(context, providerId, model)) {
            return Support(emptyList(), true, "this model returned an error for the effort parameter")
        }
        // Proof beats table: once the provider has accepted a level, that is the strongest evidence.
        if (context != null) {
            OrionReasoningReceipt.acceptedFor(context, providerId, model)?.let { accepted ->
                // An accepted level proves THAT level works; it never proves the stronger ones do not. Capping the menu at
                // the last accepted level locked the owner out of Max for good, so every level stays selectable: a refusal
                // steps down and is remembered, an acceptance is simply recorded.
                val all = known(id, m)?.let { k -> (k + accepted).distinct().sortedBy { order.indexOf(it) } }
                    ?: probe(m).let { p -> (p + accepted).distinct().sortedBy { order.indexOf(it) } }
                val withMax = (all + Level.values().toList()).distinct().sortedBy { order.indexOf(it) }
                return Support(withMax, true, "accepted up to ${accepted.wire}; stronger levels are tried and stepped down if refused")
            }
        }
        known(id, m)?.let { return Support(it, true, "known to ${prettyProvider(providerId)}") }
        // Do not spray the parameter at raw local runtimes: quotation marks differ, and a local
        // llama endpoint has no idea what reasoning_effort means. Probe only where it can exist.
        if (!canProbe(providerId, m)) {
            return Support(emptyList(), true, "${prettyProvider(providerId)} does not publish an effort setting")
        }
        return Support(probe(m), false, "unconfirmed — the strongest level is tried on the next request")
    }

    private val order = listOf(Level.LOW, Level.MEDIUM, Level.HIGH, Level.MAX)

    private fun prettyProvider(providerId: String): String =
        Providers.all.firstOrNull { it.id.equals(providerId, true) }?.label ?: providerId

    /**
     * Models we can name with confidence. Everything absent from this table is still tried rather
     * than declared impossible: routers like OpenRouter pass the parameter straight through, and a
     * provider adding support should not need an app release to be noticed.
     */
    private fun known(id: String, m: String): List<Level>? = when {
        id == "openai" && (m.startsWith("o1") || m.startsWith("o3") || m.startsWith("o4") ||
            m.startsWith("gpt-5") || m.startsWith("gpt-6") || m.startsWith("gpt-7")) ->
            listOf(Level.LOW, Level.MEDIUM, Level.HIGH)
        id == "deepseek" && (m.contains("reasoner") || m.contains("r1") || m.contains("v4") || m.contains("think")) ->
            listOf(Level.HIGH, Level.MAX)
        id == "nvidia" && (m.contains("deepseek") || m.contains("nemotron-3-ultra")) ->
            listOf(Level.HIGH, Level.MAX)
        id == "groq" && (m.contains("gpt-oss") || m.contains("qwen3") || m.contains("reasoning")) ->
            listOf(Level.LOW, Level.MEDIUM, Level.HIGH)
        id == "gemini" && (m.contains("flash") || m.contains("pro")) -> listOf(Level.MEDIUM, Level.HIGH)
        // Routers are per-model, not per-provider: a specific family we recognise is known, an
        // arbitrary one falls through to the probe rather than being vouched for blanket-wise.
        id == "openrouter" && (m.contains("deepseek") || m.contains("o3") || m.contains("gpt-5")) ->
            listOf(Level.HIGH, Level.MAX)
        id == "opencode-zen" && (m.contains("gpt-6") || m.contains("thinking")) ->
            listOf(Level.MEDIUM, Level.HIGH, Level.MAX)
        else -> null
    }

    /**
     * Whether trying the parameter on this pair is worth a request. Local runtimes and providers we
     * know ignore it are excluded; anything hosted and OpenAI-compatible may still accept it.
     */
    private fun canProbe(providerId: String, model: String): Boolean {
        val id = providerId.lowercase()
        if (id == "local" || id == "ollama" || id == "lmstudio") return false
        val base = Providers.all.firstOrNull { it.id.equals(id, true) }?.base.orEmpty().lowercase()
        if (base.contains("127.0.0.1") || base.contains("localhost") || base.contains("10.0.2.2")) return false
        // Plain chat models are explicitly named as such; "deepseek-chat" must not be probed just
        // because the provider is called DeepSeek.
        if (listOf("chat", "instruct", "flash-lite", "coder", "embed").any { model.contains(it) }) return false
        // A hosted model that never advertises reasoning is not worth an invented parameter.
        return listOf("reason", "think", "r1", "o1", "o3", "o4", "deepseek", "qwq", "qwen3", "v4",
            "gpt-5", "gpt-6", "gpt-7", "nemotron-3-ultra", "magistral").any { model.contains(it) }
    }

    /**
     * Best guess for an unclassified model. Names that advertise thinking get Max; everything else
     * gets High, because a rejected High is cheap to detect and a never-sent High teaches nothing.
     */
    private fun probe(m: String): List<Level> {
        // canProbe() has already established this model advertises reasoning, so asking for the
        // strongest level is fair; a refusal steps down and is remembered for that model.
        return listOf(Level.HIGH, Level.MAX)
    }

    /** Levels this provider/model pair is known to accept. Null only when nothing can be sent. */
    fun capabilityFor(providerId: String, model: String, context: Context? = null): List<Level>? =
        supportFor(providerId, model, context).levels.takeIf { it.isNotEmpty() }

    /**
     * The wire value for a level. OpenAI rejects "max" and calls its top level "high", so the
     * strongest level has to be translated per provider rather than sent verbatim.
     */
    fun wireFor(providerId: String, level: Level): String {
        val id = providerId.lowercase()
        return when {
            level == Level.MAX && (id == "openai" || id == "groq" || id == "gemini") -> "high"
            level == Level.MAX && id == "deepseek" -> "max"
            else -> level.wire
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
        val support = supportFor(providerId, model, context)
        val supported = support.levels
        if (supported.isEmpty()) return payload
        // Skip levels this model already pushed back on, so a known-bad request is not retried forever.
        val rejected = OrionReasoningReceipt.rejectedFor(context, providerId, model)
        val usable = supported.filter { wireFor(providerId, it) !in rejected }
        if (usable.isEmpty()) return payload
        // The owner's explicit choice wins over the automatic policy, but only within what the
        // provider actually accepts.
        val level = OrionEffortPreference.forced(context, providerId, model)?.takeIf { it in usable }
            ?: choose(tier, consequential = hasTools, supported = usable)
            ?: return payload
        return runCatching {
            val body = JSONObject(payload)
            body.put("reasoning_effort", wireFor(providerId, level))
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
            "REASONING EFFORT: no provider has accepted an explicit effort level yet on this device. Do not claim that you are running at " +
                "High or Max, or that a thinking setting is active. If asked, say the effort level is being trialled and the provider's " +
                "reply decides it; never assert a level you have no receipt for."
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

    /**
     * Drop the pending receipt after a rejection. Without this the rejected level would still be
     * "in flight" on the retry and a later success would record it as accepted.
     */
    fun clearPending(c: Context) {
        prefs(c).edit().remove(PENDING).apply()
    }

    /** Called only after a 2xx response, so an accepted level is something that really happened. */
    fun acceptPending(c: Context) {
        val pending = prefs(c).getString(PENDING, null) ?: return
        prefs(c).edit().putString(ACCEPTED, pending).apply()
    }

    fun accepted(c: Context): Receipt? = decode(prefs(c).getString(ACCEPTED, null))

    /** The level this exact model really accepted here, if any. */
    fun acceptedFor(c: Context, provider: String, model: String): OrionReasoningEffort.Level? =
        prefs(c).getString("acc|" + key(provider, model), null)
            ?.let { wire -> OrionReasoningEffort.Level.values().firstOrNull { it.wire == wire } }

    /** Remember a proven acceptance per model, so the ceiling survives a restart. */
    fun rememberAccepted(c: Context, provider: String, model: String, level: OrionReasoningEffort.Level) {
        prefs(c).edit().putString("acc|" + key(provider, model), level.wire).apply()
    }

    /**
     * A level the provider pushed back on. Stored as the wire value that was actually sent, so the
     * filter that skips it later compares like with like (OpenAI's max is sent as "high").
     */
    fun rememberRejected(c: Context, provider: String, model: String, level: OrionReasoningEffort.Level) {
        val k = "rej|" + key(provider, model)
        val current = prefs(c).getStringSet(k, emptySet()) ?: emptySet()
        prefs(c).edit().putStringSet(k, current + OrionReasoningEffort.wireFor(provider, level)).putLong("rejat|" + key(provider, model), System.currentTimeMillis()).apply()
    }

    /** A refusal is evidence about today's provider, not a permanent fact: providers add levels, so it is forgotten after three days. */
    private const val FORGET_MS = 3L * 24 * 3600 * 1000

    fun rejectedFor(c: Context, provider: String, model: String): Set<String> {
        val at = prefs(c).getLong("rejat|" + key(provider, model), 0L)
        if (at > 0L && System.currentTimeMillis() - at > FORGET_MS) {
            prefs(c).edit().remove("rej|" + key(provider, model)).remove("rejat|" + key(provider, model)).apply()
            return emptySet()
        }
        return prefs(c).getStringSet("rej|" + key(provider, model), emptySet()) ?: emptySet()
    }

    /** The level attached to the request being sent, before any response confirms it. */
    fun pendingLevel(c: Context): OrionReasoningEffort.Level? = decode(prefs(c).getString(PENDING, null))?.level

    fun blacklist(c: Context, provider: String, model: String) {
        val current = prefs(c).getStringSet(BLACKLIST, emptySet()) ?: emptySet()
        prefs(c).edit().putStringSet(BLACKLIST, current + key(provider, model)).putLong("blat|" + key(provider, model), System.currentTimeMillis()).apply()
    }

    fun isBlacklisted(c: Context, provider: String, model: String): Boolean {
        val listed = (prefs(c).getStringSet(BLACKLIST, emptySet()) ?: emptySet()).contains(key(provider, model))
        if (!listed) return false
        val at = prefs(c).getLong("blat|" + key(provider, model), 0L)
        if (at > 0L && System.currentTimeMillis() - at > FORGET_MS) {
            val cur = prefs(c).getStringSet(BLACKLIST, emptySet()) ?: emptySet()
            prefs(c).edit().putStringSet(BLACKLIST, cur - key(provider, model)).remove("blat|" + key(provider, model)).apply()
            return false
        }
        return true
    }

    private fun key(provider: String, model: String) = provider.lowercase() + "|" + model.lowercase()

    private fun encode(receipt: Receipt) = receipt.provider + "|" + receipt.model + "|" + receipt.level.wire

    private fun decode(raw: String?): Receipt? {
        val parts = raw?.split("|") ?: return null
        if (parts.size != 3) return null
        val level = OrionReasoningEffort.Level.values().firstOrNull { it.wire == parts[2] } ?: return null
        return Receipt(parts[0], parts[1], level)
    }
}
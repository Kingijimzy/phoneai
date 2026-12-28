package com.phoneai.app

import android.content.Context
import org.json.JSONArray

/** One AI service. Almost all of them speak the same "OpenAI-style" chat protocol. */
class Provider(
    val id: String,
    val label: String,
    val base: String,
    val textModel: String,
    val visionModel: String?,
    val keyHint: String,
    val info: String,
    val listUrl: String? = null,
    val anthropicStyle: Boolean = false,
    val noKey: Boolean = false,
    /** Provider/account/model may incur usage charges; disabled unless the user opts in. */
    val requiresPaidOptIn: Boolean = false
) {
    val hasVision: Boolean get() = visionModel != null
}

object Providers {
    /** User-added endpoints (any OpenAI- or Anthropic-compatible URL). Loaded at app start by [Prefs.loadCustomProviders]. */
    @Volatile var custom: List<Provider> = emptyList()

    val all: List<Provider> get() = builtin + custom

    val builtin = listOf(
        Provider(
            "groq", "Groq", "https://api.groq.com/openai/v1",
            "openai/gpt-oss-120b", "qwen/qwen3.8-27b", "gsk_...",
            "FREE. Very fast chat. console.groq.com"
        ),
        Provider(
            "cerebras", "Cerebras", "https://api.cerebras.ai/v1",
            "llama-3.3-70b", null, "csk-...",
            "FREE. Extremely fast, text only. cloud.cerebras.ai"
        ),
        Provider(
            "gemini", "Google Gemini", "https://generativelanguage.googleapis.com/v1beta/openai",
            "gemini-flash-lite-latest", "gemini-flash-latest", "AIza...",
            "FREE. Best for reading the screen. aistudio.google.com"
        ),
        Provider(
            "openrouter", "OpenRouter", "https://openrouter.ai/api/v1",
            "nvidia/nemotron-3.5-lightning:free", "nvidia/nemotron-3.5-super-vl:free", "sk-or-...",
            "Free model endpoints; request limits and privacy terms vary. Avoid sending secrets. openrouter.ai"
        ),
        Provider(
            "nvidia", "NVIDIA API Catalog", "https://integrate.api.nvidia.com/v1",
            "nvidia/nemotron-3.5-super-vl-120b-a12b", "nvidia/nemotron-3.5-super-vl-120b-a12b", "nvapi-...",
            "NVIDIA Nemotron 3.5 Super VL: text chat and image/video understanding. Confirm endpoint access in your NVIDIA account. build.nvidia.com",
            requiresPaidOptIn = true
        ),
        Provider(
            "mistral", "Mistral", "https://api.mistral.ai/v1",
            "mistral-small-latest", "mistral-small-latest", "your Mistral key",
            "FREE tier. console.mistral.ai",
            requiresPaidOptIn = true
        ),
        // GitHub Models was retired on 2026-07-30; do not expose a dead endpoint as a free provider.
        Provider(
            "sambanova", "SambaNova", "https://api.sambanova.ai/v1",
            "Meta-Llama-3.3-70B-Instruct", "Llama-3.2-11B-Vision-Instruct", "your SambaNova key",
            "FREE tier. cloud.sambanova.ai",
            requiresPaidOptIn = true
        ),
        Provider(
            "together", "Together AI", "https://api.together.xyz/v1",
            "meta-llama/Llama-3.3-70B-Instruct-Turbo", "meta-llama/Llama-3.2-11B-Vision-Instruct-Turbo", "your Together key",
            "Free credits. together.ai",
            requiresPaidOptIn = true
        ),
        Provider(
            "fireworks", "Fireworks", "https://api.fireworks.ai/inference/v1",
            "accounts/fireworks/models/llama-v3p3-70b-instruct", "accounts/fireworks/models/llama-v3p2-11b-vision-instruct", "fw_...",
            "Free credits. fireworks.ai",
            requiresPaidOptIn = true
        ),
        Provider(
            "huggingface", "Hugging Face", "https://router.huggingface.co/v1",
            "meta-llama/Llama-3.3-70B-Instruct", "Qwen/Qwen2.5-VL-72B-Instruct", "hf_...",
            "Very small free inference credit (currently $0.10/month; subject to change). huggingface.co/settings/tokens",
            requiresPaidOptIn = true
        ),
        Provider(
            "deepseek", "DeepSeek", "https://api.deepseek.com",
            "deepseek-chat", null, "sk-...",
            "Very cheap (paid), text only. platform.deepseek.com",
            requiresPaidOptIn = true
        ),
        Provider(
            "openai", "OpenAI", "https://api.openai.com/v1",
            "gpt-4.1-mini", "gpt-4.1-mini", "sk-...",
            "Paid. platform.openai.com",
            requiresPaidOptIn = true
        ),
        Provider(
            "anthropic", "Anthropic Claude", "https://api.anthropic.com/v1",
            "claude-haiku-5-5", "claude-sonnet-5-5", "sk-ant-...",
            "Paid. console.anthropic.com",
            null, true, requiresPaidOptIn = true
        ),
        Provider(
            "opencode-zen", "OpenCode Zen", "https://opencode.ai/zen/v1",
            "gpt-6-astra", null, "OpenCode Zen API key",
            "OpenCode Zen account API access. Sign in at opencode.ai/auth and create an API key; usage may be metered.",
            "https://opencode.ai/zen/v1/models", false, false, requiresPaidOptIn = true
        ),
        Provider(
            "codex", "OpenAI Codex · ChatGPT", "codex://app-server",
            "gpt-5-codex", null, "Connect with ChatGPT",
            "Use the Codex models included with your ChatGPT account. No separate API key.",
            noKey = false
        ),
        Provider(
            "antigravity", "Google Antigravity", "agy://cli",
            "gemini-3.8-flash-medium", null, "Connect with Google",
            "Use models and plan entitlements available to your Google Antigravity account. No separate API key.",
            noKey = false
        ),
        Provider(
            "opencode-account", "OpenCode Zen (free models)", "opencode://cli",
            "big-pickle", null, "Sign in with OpenCode",
            "Free OpenCode Zen models through your own OpenCode account, signed in once with the official CLI. Only free models are listed and used.",
            noKey = false
        ),
        Provider(
            "local", "Local AI (Ollama endpoint)", "http://127.0.0.1:11434/v1",
            "llama3.2:3b", null, "",
            "Local OpenAI-compatible endpoint at 127.0.0.1:11434; requires a separately running Ollama service. Availability and speed depend on the device.",
            null, false, true
        )
    )

    fun find(id: String?): Provider? = all.firstOrNull { it.id == id }

    fun get(id: String?): Provider = find(id) ?: builtin[0]
}

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("phoneai", Context.MODE_PRIVATE)

    /** Reads the user's own provider endpoints into [Providers.custom]. Safe to call repeatedly. */
    fun loadCustomProviders(c: Context) {
        val raw = sp(c).getString("custom_providers", null)
        Providers.custom = try {
            val a = JSONArray(raw ?: "[]")
            (0 until a.length()).mapNotNull { i ->
                val o = a.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id"); val base = o.optString("base")
                if (id.isBlank() || base.isBlank()) return@mapNotNull null
                Provider(id, o.optString("label", id), base.trimEnd('/'), o.optString("model"),
                    o.optString("vision").ifBlank { o.optString("model").ifBlank { null } }, "API key", "Your custom endpoint. " + base,
                    base.trimEnd('/') + "/models", o.optBoolean("anthropic", false), o.optBoolean("noKey", false))
            }
        } catch (_: Exception) { emptyList() }
    }

    /** Adds (or replaces, same label) a custom endpoint and optionally stores its key. Returns the provider id. */
    fun addCustomProvider(c: Context, label: String, base: String, model: String, anthropicStyle: Boolean, apiKey: String): String? {
        val name = label.trim().take(40); val url = base.trim().trimEnd('/')
        if (name.isEmpty() || !(url.startsWith("http://") || url.startsWith("https://"))) return null
        val id = "custom_" + name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "api" }
        val keep = try { JSONArray(sp(c).getString("custom_providers", "[]")) } catch (_: Exception) { JSONArray() }
        val out = JSONArray()
        for (i in 0 until keep.length()) keep.optJSONObject(i)?.takeIf { it.optString("id") != id }?.let { out.put(it) }
        out.put(org.json.JSONObject().put("id", id).put("label", name).put("base", url).put("model", model.trim())
            .put("anthropic", anthropicStyle).put("noKey", apiKey.isBlank()))
        sp(c).edit().putString("custom_providers", out.toString()).save()
        loadCustomProviders(c)
        if (apiKey.isNotBlank()) setKey(c, id, apiKey.trim())
        return id
    }

    fun removeCustomProvider(c: Context, id: String) {
        val keep = try { JSONArray(sp(c).getString("custom_providers", "[]")) } catch (_: Exception) { JSONArray() }
        val out = JSONArray()
        for (i in 0 until keep.length()) keep.optJSONObject(i)?.takeIf { it.optString("id") != id }?.let { out.put(it) }
        sp(c).edit().putString("custom_providers", out.toString()).save()
        loadCustomProviders(c)
    }

    fun key(c: Context, pid: String): String =
        ApiKeyVault.read(c, "enc_key_$pid", "key_$pid")

    fun setKey(c: Context, pid: String, v: String): Boolean =
        ApiKeyVault.write(c, "enc_key_$pid", "key_$pid", v)

    /** Providers that sign in through an official client instead of an API key. */
    val ACCOUNT_PROVIDERS: Set<String> = setOf("codex", "antigravity", "opencode-account")

    fun hasKey(c: Context, pid: String): Boolean = when (pid) {
        "codex", "antigravity", "opencode-account" -> accountConnected(c, pid)
        else -> key(c, pid).isNotEmpty()
    }

    fun accountConnected(c: Context, id: String): Boolean =
        id in ACCOUNT_PROVIDERS && sp(c).getBoolean("account_connected_$id", false)

    fun setAccountConnected(c: Context, id: String, connected: Boolean) {
        if (id in ACCOUNT_PROVIDERS) sp(c).edit().putBoolean("account_connected_$id", connected).save()
    }

    fun hasAnyKey(c: Context): Boolean = Providers.all.any { hasKey(c, it.id) }

    /** Persist successful model catalogues so the picker can open instantly after app restarts. */
    fun cachedModels(c: Context, pid: String): List<String> {
        val raw = sp(c).getString("model_catalog_$pid", null) ?: return emptyList()
        return try {
            val a = JSONArray(raw)
            (0 until a.length()).map { a.optString(it) }.filter { it.isNotBlank() }.distinct()
        } catch (_: Exception) { emptyList() }
    }

    fun saveCachedModels(c: Context, pid: String, models: List<String>) {
        try {
            val a = JSONArray()
            models.filter { it.isNotBlank() }.distinct().take(500).forEach { a.put(it) }
            sp(c).edit().putString("model_catalog_$pid", a.toString())
                .putLong("model_catalog_${pid}_at", System.currentTimeMillis()).save()
        } catch (_: Exception) { }
    }

    fun cachedModelsAgeMs(c: Context, pid: String): Long {
        val at = sp(c).getLong("model_catalog_${pid}_at", 0L)
        return if (at <= 0L) Long.MAX_VALUE else (System.currentTimeMillis() - at).coerceAtLeast(0L)
    }

    /** One-time PKCE verifier for the OpenRouter browser authorization callback. */
    fun setOpenRouterOAuthVerifier(c: Context, value: String): Boolean =
        ApiKeyVault.write(c, "enc_openrouter_oauth_verifier", "openrouter_oauth_verifier", value)

    fun openRouterOAuthVerifier(c: Context): String =
        ApiKeyVault.read(c, "enc_openrouter_oauth_verifier", "openrouter_oauth_verifier")

    /** Selected external coding-agent CLI runtime. Selection does not imply installation or authentication. */
    fun cliRuntime(c: Context): String = sp(c).getString("cli_runtime", "opencode")?.takeIf {
        it in setOf("muse-code", "cursor-agent", "opencode")
    } ?: "opencode"
    fun setCliRuntime(c: Context, id: String) {
        val safe = id.takeIf { it in setOf("muse-code", "cursor-agent", "opencode") } ?: "opencode"
        sp(c).edit().putString("cli_runtime", safe).save()
    }

    /** Live Gemini mode is opt-in; the existing local live-call path remains the default. */
    val GEMINI_VOICES = listOf("Aoede", "Puck", "Charon", "Kore", "Fenrir", "Leda", "Orus", "Zephyr")
    fun geminiVoice(c: Context): String = sp(c).getString("gemini_voice", "Aoede")?.takeIf { it in GEMINI_VOICES } ?: "Aoede"
    fun setGeminiVoice(c: Context, v: String) = sp(c).edit().putString("gemini_voice", if (v in GEMINI_VOICES) v else "Aoede").save()
    /** low | medium | high: how readily Gemini Live decides that you started or finished speaking. */
    fun geminiMicSensitivity(c: Context): String = sp(c).getString("gemini_mic_sensitivity", "medium")?.takeIf { it in setOf("low", "medium", "high") } ?: "medium"
    fun setGeminiMicSensitivity(c: Context, v: String) = sp(c).edit().putString("gemini_mic_sensitivity", if (v in setOf("low", "medium", "high")) v else "medium").save()

    fun geminiLiveEnabled(c: Context): Boolean = sp(c).getBoolean("gemini_live_enabled", key(c, "gemini").isNotBlank())
    fun setGeminiLiveEnabled(c: Context, enabled: Boolean) {
        sp(c).edit().putBoolean("gemini_live_enabled", enabled).save()
    }

    // ---- trading (Orion Trading)
    // ---- trading
    /** Analysis-first trading is enabled by default; order placement needs an explicit opt-in. */
    fun tradingReadOnly(c: Context): Boolean = sp(c).getBoolean("trading_read_only", true)
    fun setTradingReadOnly(c: Context, enabled: Boolean) = sp(c).edit().putBoolean("trading_read_only", enabled).save()

    /** Active task preset changes planning emphasis, never the underlying safety gates. */
    fun taskPreset(c: Context): String = sp(c).getString("task_preset", "GENERAL")?.uppercase()?.takeIf { it in setOf("GENERAL", "TRADING", "GAMING", "RESEARCH") } ?: "GENERAL"
    fun setTaskPreset(c: Context, preset: String) = sp(c).edit().putString("task_preset", preset.uppercase().takeIf { it in setOf("GENERAL", "TRADING", "GAMING", "RESEARCH") } ?: "GENERAL").save()

    /** PLAN blocks write tools; ACT uses normal scoped controls; FULL still keeps safety and confirmation gates. */
    fun executionMode(c: Context): String = sp(c).getString("execution_mode", "ACT")?.uppercase()?.takeIf { it in setOf("PLAN", "ACT", "FULL") } ?: "ACT"
    fun setExecutionMode(c: Context, mode: String) = sp(c).edit().putString("execution_mode", mode.uppercase().takeIf { it in setOf("PLAN", "ACT", "FULL") } ?: "ACT").save()
    fun bybitKey(c: Context): String =
        ApiKeyVault.read(c, "enc_bybit_key", "bybit_key")
    fun bybitSecret(c: Context): String =
        ApiKeyVault.read(c, "enc_bybit_secret", "bybit_secret")
    fun setBybit(c: Context, k: String, s: String): Boolean {
        val keySaved = ApiKeyVault.write(c, "enc_bybit_key", "bybit_key", k)
        val secretSaved = ApiKeyVault.write(c, "enc_bybit_secret", "bybit_secret", s)
        return keySaved && secretSaved
    }

    /** Practice money by default. Real money must be switched on on purpose. */
    fun derivToken(c: Context): String = ApiKeyVault.read(c, "enc_deriv_token", "deriv_token")
    fun setDerivToken(c: Context, token: String): Boolean = ApiKeyVault.write(c, "enc_deriv_token", "deriv_token", token)
    fun derivAppId(c: Context): String = sp(c).getString("deriv_app_id", DerivProtocol.DEFAULT_APP_ID) ?: DerivProtocol.DEFAULT_APP_ID
    fun setDerivAppId(c: Context, v: String) = sp(c).edit().putString("deriv_app_id", v.filter { it.isDigit() }.ifBlank { DerivProtocol.DEFAULT_APP_ID }).save()
    fun derivRealAllowed(c: Context): Boolean = sp(c).getBoolean("deriv_real_ok", false)
    fun setDerivRealAllowed(c: Context, v: Boolean) = sp(c).edit().putBoolean("deriv_real_ok", v).save()
    fun deskAuto(c: Context): Boolean = sp(c).getBoolean("desk_auto", false)
    fun setDeskAuto(c: Context, v: Boolean) = sp(c).edit().putBoolean("desk_auto", v).save()

    fun bybitTestnet(c: Context): Boolean = sp(c).getBoolean("bybit_test", true)
    fun setBybitTestnet(c: Context, v: Boolean) = sp(c).edit().putBoolean("bybit_test", v).save()

    fun maxOrderUsd(c: Context): Float = sp(c).getFloat("max_order", 100f)
    fun setMaxOrderUsd(c: Context, v: Float) = sp(c).edit().putFloat("max_order", v).save()

    fun maxRiskPct(c: Context): Float = sp(c).getFloat("max_risk", 2f)
    fun setMaxRiskPct(c: Context, v: Float) = sp(c).edit().putFloat("max_risk", v).save()

    fun watchlist(c: Context): String = sp(c).getString("watchlist", "BTCUSDT,ETHUSDT,SOLUSDT,XRPUSDT,BNBUSDT") ?: ""
    fun setWatchlist(c: Context, v: String) = sp(c).edit().putString("watchlist", v).save()

    fun watchOn(c: Context): Boolean = sp(c).getBoolean("watch_on", false)
    fun setWatchOn(c: Context, v: Boolean) = sp(c).edit().putBoolean("watch_on", v).save()

    fun watchMinutes(c: Context): Int = sp(c).getInt("watch_min", 10)
    fun setWatchMinutes(c: Context, v: Int) = sp(c).edit().putInt("watch_min", v.coerceIn(5, 120)).save()

    /** JSON list of price alerts: [{"symbol":"BTCUSDT","dir":"above","price":70000}] */
    fun alerts(c: Context): String = sp(c).getString("alerts", "[]") ?: "[]"
    fun setAlerts(c: Context, v: String) = sp(c).edit().putString("alerts", v).save()

    /** Optional command/agent provider override. Empty means inherit the normal chat provider. */
    fun commandProviderId(c: Context): String? = sp(c).getString("command_provider_id", null)
        ?.takeIf { it.isNotBlank() && Providers.find(it) != null }

    fun commandModelId(c: Context): String? = sp(c).getString("command_model_id", null)
        ?.takeIf { it.isNotBlank() }

    /**
     * Command mode inherits the provider the user selected for chat unless they explicitly
     * configure a separate command provider. Never silently switch providers just because
     * another key is present: provider selection is a user preference, not a speed heuristic.
     */
    fun defaultCommandProvider(c: Context): Provider = provider(c, false)

    fun setCommandProvider(c: Context, providerId: String, modelId: String) {
        val provider = Providers.find(providerId) ?: return
        val model = modelId.trim().take(180).ifBlank { provider.textModel }
        sp(c).edit().putString("command_provider_id", provider.id)
            .putString("command_model_id", model).save()
    }

    fun clearCommandProvider(c: Context) {
        sp(c).edit().remove("command_provider_id").remove("command_model_id").save()
    }

    /** Which service answers chat (vision=false) or reads the screen (vision=true). */
    fun provider(c: Context, vision: Boolean): Provider {
        val stored = sp(c).getString(if (vision) "provider_vision" else "provider_text", null)
        val sp0 = Providers.find(stored)
        if (sp0 != null && (!vision || sp0.hasVision)) return sp0
        // No explicit vision choice: stay on the provider Kingi already chose for chat instead of silently
        // switching to another service (and another key) just to look at an image.
        if (vision && stored == null) provider(c, false).takeIf { it.hasVision && hasKey(c, it.id) }?.let { return it }
        return Providers.all.firstOrNull { hasKey(c, it.id) && (!vision || it.hasVision) } ?: Providers.all[0]
    }

    fun setProvider(c: Context, vision: Boolean, pid: String) =
        sp(c).edit().putString(if (vision) "provider_vision" else "provider_text", pid).save()

    /** Forget a saved model the provider has proven wrong, so the provider default is used next. */
    fun resetModel(c: Context, p: Provider, vision: Boolean) = sp(c).edit().remove((if (vision) "vm_" else "tm_") + p.id).save()

    fun model(c: Context, p: Provider, vision: Boolean): String {
        val def = if (vision) (p.visionModel ?: p.textModel) else p.textModel
        val saved = sp(c).getString((if (vision) "vm_" else "tm_") + p.id, null)
        // A judge/classifier/embedding model can never answer chat; a saved one would fail every turn forever.
        if (!vision && saved != null && ProviderModelCapabilityPolicy.mustEvict(saved)) {
            sp(c).edit().remove("tm_" + p.id).save()
            return def
        }
        // Migrate stale NVIDIA preferences. Model pickers can persist embedding,
        // retrieval, or vision-only catalog entries as chat models; those cannot answer chat.
        // Always restore the intended DeepSeek chat default for those incompatible selections.
        // Gemini Live preview models are designed for the real-time Live API, not
        // ordinary OpenAI-compatible chat/completions image requests. Migrate them to
        // the provider's supported standard image-understanding model.
        if (vision && p.id == "gemini" && saved != null && saved.lowercase().contains("live")) {
            sp(c).edit().putString("vm_${p.id}", def).save()
            return def
        }
        // Groq retired its old Llama 4 vision endpoints. Migrate saved models to its
        // current Qwen multimodal endpoint instead of repeatedly receiving HTTP 404.
        if (vision && p.id == "groq" && saved != null &&
            (saved.lowercase().contains("llama-4") || saved.lowercase().contains("llama-3.2") || saved.lowercase().contains("qwen3.6"))) {
            sp(c).edit().putString("vm_${p.id}", def).save()
            return def
        }
        if (p.id == "nvidia" && saved != null) {
            val id = saved.lowercase()
            val retired = saved in setOf(
                "meta/llama-3.3-70b-instruct",
                "nvidia/nemotron-3-nano-30b-a3b",
                "openai/gpt-oss-20b",
                "nvidia/llama-3.1-nemotron-70b-instruct"
            )
            val incompatibleChat = !vision && listOf(
                "embed", "retriever", "rerank", "vlm", "vision", "-vl", "llava", "paligemma"
            ).any { id.contains(it) }
            if (retired || incompatibleChat) {
                sp(c).edit().putString((if (vision) "vm_" else "tm_") + p.id, def).save()
                return def
            }
        }
        return saved ?: def
    }

    fun setModel(c: Context, p: Provider, vision: Boolean, m: String) =
        sp(c).edit().putString((if (vision) "vm_" else "tm_") + p.id, m).save()

    /**
     * Multi-model routing (default on): a failing model falls over to a backup. Turn it off for single-model mode:
     * one model for everything, one tool schema, no switching mid-task. A fresh key so old stored values cannot disable failover silently.
     */
    /**
     * Owner grant, set only from the Settings screen (never exposed to app_setting, so Orion cannot change it himself).
     * On (default): wipes, deletes, payments and outgoing messages run without a confirmation popup.
     */
    fun fullAutonomy(c: Context): Boolean = sp(c).getBoolean("full_autonomy", true)
    fun setFullAutonomy(c: Context, v: Boolean) = sp(c).edit().putBoolean("full_autonomy", v).save()

    fun autoSwitch(c: Context): Boolean = sp(c).getBoolean("multi_model", true)
    fun setAutoSwitch(c: Context, v: Boolean) = sp(c).edit().putBoolean("multi_model", v).save()

    /** Defaults on to avoid burning free-tier quota through repeated provider/model fallbacks. */
    fun quotaSaver(c: Context): Boolean = sp(c).getBoolean("quota_saver", true)
    fun setQuotaSaver(c: Context, v: Boolean) = sp(c).edit().putBoolean("quota_saver", v).save()

    /** Paid or metered provider/model requests are blocked unless the user explicitly opts in. */
    fun allowPaidProviders(c: Context): Boolean = sp(c).getBoolean("allow_paid_providers", true)
    fun setAllowPaidProviders(c: Context, v: Boolean) = sp(c).edit().putBoolean("allow_paid_providers", v).save()

    /** Whether Orion may save new successful tool routes for future planning. */
    fun routeLearning(c: Context): Boolean = sp(c).getBoolean("route_learning", true)
    fun watcherBrain(c: Context): Boolean = sp(c).getBoolean("watcher_brain", true)
    fun setWatcherBrain(c: Context, enabled: Boolean) = sp(c).edit().putBoolean("watcher_brain", enabled).save()
    fun setRouteLearning(c: Context, enabled: Boolean) = sp(c).edit().putBoolean("route_learning", enabled).save()

    val knownLanguageLabels: Map<String, String> = linkedMapOf(
        "en" to "English",
        "yo" to "Yorùbá",
        "ha" to "Hausa",
        "ig" to "Igbo",
        "fr" to "French",
        "es" to "Spanish",
        "pt" to "Portuguese",
        "ar" to "Arabic"
    )

    fun knownLanguages(c: Context): Set<String> =
        (sp(c).getStringSet("known_languages", setOf("en")) ?: setOf("en")).toSet()
            .filter { it in knownLanguageLabels.keys }.toSet().ifEmpty { setOf("en") }

    fun setKnownLanguages(c: Context, languages: Set<String>) {
        val safe = languages.filter { it in knownLanguageLabels.keys }.toSet().ifEmpty { setOf("en") }
        sp(c).edit().putStringSet("known_languages", safe).save()
    }

    fun languagePolicy(c: Context): String {
        val labels = knownLanguages(c).mapNotNull { knownLanguageLabels[it] }
        return "Speak and write only in these user-approved languages: " + labels.joinToString(", ") +
            ". Do not switch to another language unless the user changes this setting."
    }

    /** Only the two user-approved live-call visuals are valid; old orb/wave values migrate to dots. */
    fun liveCallStyle(c: Context): String {
        // The anime character is the default call visual; one-time move off the old default orb.
        val p = sp(c)
        if (!p.getBoolean("live_call_char_default", false)) {
            p.edit().putBoolean("live_call_char_default", true).putString("live_call_style", "character").save()
        }
        return LiveCallStylePolicy.normalize(p.getString("live_call_style", "character"))
    }
    fun setLiveCallStyle(c: Context, v: String) = sp(c).edit()
        .putString("live_call_style", LiveCallStylePolicy.normalize(v)).save()

    fun bargeIn(c: Context): Boolean = sp(c).getBoolean("barge_in", true)
    fun voice(c: Context): Boolean = sp(c).getBoolean("voice", true)
    fun setVoice(c: Context, v: Boolean) = sp(c).edit().putBoolean("voice", v).save()

    fun hands(c: Context): Boolean = sp(c).getBoolean("hands", true)
    fun setHands(c: Context, v: Boolean) = sp(c).edit().putBoolean("hands", v).save()

    fun wake(c: Context): Boolean = sp(c).getBoolean("wake", false)
    fun setWake(c: Context, v: Boolean) = sp(c).edit().putBoolean("wake", v).save()

    /** 0 is strict/less sensitive; 100 is more sensitive. */
    fun wakeSensitivity(c: Context): Int = sp(c).getInt("wake_sensitivity", 55).coerceIn(0, 100)
    fun setWakeSensitivity(c: Context, value: Int) = sp(c).edit().putInt("wake_sensitivity", value.coerceIn(0, 100)).save()
    fun wakeThreshold(c: Context): Float = WakeWordPolicy.thresholdForSensitivity(wakeSensitivity(c))

    fun wakeTestMode(c: Context): Boolean = sp(c).getBoolean("wake_test_mode", false)
    fun setWakeTestMode(c: Context, enabled: Boolean) = sp(c).edit().putBoolean("wake_test_mode", enabled).save()

    /** When enabled, speech input must use Android on-device recognition or fail closed. */
    fun offlineSpeechOnly(c: Context): Boolean = sp(c).getBoolean("offline_speech_only", true)
    fun setOfflineSpeechOnly(c: Context, v: Boolean) = sp(c).edit().putBoolean("offline_speech_only", v).save()

    /** Prevent text-to-speech from using a voice that requires a network service. */
    fun offlineVoiceOnly(c: Context): Boolean = sp(c).getBoolean("offline_voice_only", true)
    /** Opt-in: speak chat replies with Gemini's voice (online). Off by default; local voice remains the fallback. */
    fun geminiChatVoice(c: Context): Boolean = sp(c).getBoolean("gemini_chat_voice", false)
    fun setGeminiChatVoice(c: Context, v: Boolean) = sp(c).edit().putBoolean("gemini_chat_voice", v).save()
    fun setOfflineVoiceOnly(c: Context, v: Boolean) = sp(c).edit().putBoolean("offline_voice_only", v).save()

    /** Enable model-aware routing for assistant requests. */
    fun modelRouting(c: Context): Boolean = sp(c).getBoolean("model_routing", true)
    fun setModelRouting(c: Context, v: Boolean) = sp(c).edit().putBoolean("model_routing", v).save()
    /** The shared living orb is the default identity; other companion skins remain selectable. */
    fun companionChar(c: Context): Int = sp(c).getInt("companion_char", 3)
    fun setCompanionChar(c: Context, v: Int) = sp(c).edit().putInt("companion_char", v).save()
    fun lastChatSeen(c: Context): Long = sp(c).getLong("chat_last_seen", 0L)
    fun setLastChatSeen(c: Context, v: Long) = sp(c).edit().putLong("chat_last_seen", v).save()
    fun companionVoice(c: Context): Boolean = sp(c).getBoolean("companion_voice", false)
    fun setCompanionVoice(c: Context, v: Boolean) = sp(c).edit().putBoolean("companion_voice", v).save()
    /** Kokoro is the canonical spoken identity; Android TTS remains the compatibility fallback. */
    fun neuralVoice(c: Context): Boolean = sp(c).getBoolean("neural_voice", true)
    /** Stay on Kokoro even when it is slower than speech (short pauses between sentences) instead of switching to the system voice. */
    fun keepNeuralVoice(c: Context): Boolean = sp(c).getBoolean("keep_neural_voice", true)
    fun setKeepNeuralVoice(c: Context, enabled: Boolean) = sp(c).edit().putBoolean("keep_neural_voice", enabled).save()
    fun setNeuralVoice(c: Context, v: Boolean) = sp(c).edit().putBoolean("neural_voice", v).save()

    val KOKORO_BRITISH_VOICES = listOf("bf_emma", "bf_isabella")
    fun kokoroVoice(c: Context): String {
        val saved = sp(c).getString("kokoro_voice", "bf_emma") ?: "bf_emma"
        return saved.takeIf { it in KOKORO_BRITISH_VOICES } ?: "bf_emma"
    }
    fun setKokoroVoice(c: Context, value: String) {
        val safe = value.takeIf { it in KOKORO_BRITISH_VOICES } ?: "bf_emma"
        sp(c).edit().putString("kokoro_voice", safe).save()
    }
    /** Speaker IDs from the official sherpa-onnx Kokoro English v0.19 model. */
    fun kokoroSpeakerId(c: Context): Int = when (kokoroVoice(c)) {
        "bf_isabella" -> 8
        else -> 7 // bf_emma
    }

    fun deepVoice(c: Context): Boolean = sp(c).getBoolean("deep", false)
    fun setDeepVoice(c: Context, v: Boolean) = sp(c).edit().putBoolean("deep", v).save()

    fun rate(c: Context): Float = sp(c).getFloat("rate", 0.98f)
    fun setRate(c: Context, v: Float) = sp(c).edit().putFloat("rate", v).save()

    fun userName(c: Context): String = sp(c).getString("username", "Kingi Jim") ?: "Kingi Jim"
    fun setUserName(c: Context, v: String) = sp(c).edit().putString("username", v.trim()).save()

    fun autoMemory(c: Context): Boolean = sp(c).getBoolean("automemory", true)
    fun setAutoMemory(c: Context, v: Boolean) = sp(c).edit().putBoolean("automemory", v).save()

    /** Whether memory text may be sent to an external embedding endpoint (e.g. Ollama). Off by default: memory never leaves the device unless the owner opts in. */
    fun embeddingThirdPartyAllowed(c: Context): Boolean = sp(c).getBoolean("embedding_third_party", false)
    fun setEmbeddingThirdPartyAllowed(c: Context, v: Boolean) = sp(c).edit().putBoolean("embedding_third_party", v).save()

    /** Ollama base URL for the embeddings endpoint; empty means not configured. */
    fun ollamaBaseUrl(c: Context): String = sp(c).getString("ollama_base_url", "http://127.0.0.1:11434") ?: "http://127.0.0.1:11434"
    fun setOllamaBaseUrl(c: Context, v: String) = sp(c).edit().putString("ollama_base_url", v.take(200)).save()

    /** Embedding model name sent to Ollama; empty means default. */
    fun ollamaEmbeddingModel(c: Context): String = sp(c).getString("ollama_embedding_model", "nomic-embed-text") ?: "nomic-embed-text"
    fun setOllamaEmbeddingModel(c: Context, v: String) = sp(c).edit().putString("ollama_embedding_model", v.take(100)).save()

    /** A separate in-app disclosure is shown before the AccessibilityService can be enabled. */
    fun accessibilityDisclosureSeen(c: Context): Boolean = sp(c).getBoolean("accessibility_disclosure_seen", false)
    fun setAccessibilityDisclosureSeen(c: Context, v: Boolean) = sp(c).edit().putBoolean("accessibility_disclosure_seen", v).save()
    fun accessibilityDisclosureAccepted(c: Context): Boolean = sp(c).getBoolean("accessibility_disclosure_accepted", false)
    fun setAccessibilityDisclosureAccepted(c: Context, v: Boolean) {
        sp(c).edit().putBoolean("accessibility_disclosure_accepted", v)
            .putBoolean("accessibility_disclosure_seen", true).save()
    }

    fun voiceName(c: Context): String = sp(c).getString("voicename", "") ?: ""
    fun setVoiceName(c: Context, v: String) = sp(c).edit().putString("voicename", v).save()

    /** 0 = Orion (robot), 1 = Nova (friendly face) */
    fun avatar(c: Context): Int = sp(c).getInt("avatar", 0)
    fun setAvatar(c: Context, v: Int) = sp(c).edit().putInt("avatar", v.coerceIn(0, 5)).save()

    /** Persistent conversational character, independent of the avatar drawing. */
    fun characterProfile(c: Context): String = CharacterProfile.get(sp(c).getString("character_profile", "orion")).id
    fun setCharacterProfile(c: Context, id: String) {
        val safe = CharacterProfile.get(id).id
        sp(c).edit().putString("character_profile", safe).save()
    }

    /** Owner-editable identity fields. These affect presentation and prompt guidance only. */
    fun orionEntityName(c: Context): String =
        sp(c).getString("orion_entity_name", "Orion")?.trim()?.take(40)?.ifBlank { "Orion" } ?: "Orion"
    fun setOrionEntityName(c: Context, value: String) =
        sp(c).edit().putString("orion_entity_name", value.trim().replace(Regex("\\s+"), " ").take(40).ifBlank { "Orion" }).save()

    fun orionEntityDescription(c: Context): String =
        sp(c).getString("orion_entity_description", "")?.take(1200).orEmpty()
    fun setOrionEntityDescription(c: Context, value: String) =
        sp(c).edit().putString("orion_entity_description", value.trim().take(1200)).save()

    fun orionEntityPhilosophy(c: Context): String =
        sp(c).getString("orion_entity_philosophy", "")?.take(2400).orEmpty()
    fun setOrionEntityPhilosophy(c: Context, value: String) =
        sp(c).edit().putString("orion_entity_philosophy", value.trim().take(2400)).save()

    /** Quiet period: Orion will not speak up proactively between startHour and endHour (local 24h). */
    fun quietPeriodStartHour(c: Context): Int = sp(c).getInt("quiet_start_hour", 22).coerceIn(0, 23)
    fun setQuietPeriodStartHour(c: Context, v: Int) = sp(c).edit().putInt("quiet_start_hour", v.coerceIn(0, 23)).save()
    fun quietPeriodEndHour(c: Context): Int = sp(c).getInt("quiet_end_hour", 7).coerceIn(0, 23)
    fun setQuietPeriodEndHour(c: Context, v: Int) = sp(c).edit().putInt("quiet_end_hour", v.coerceIn(0, 23)).save()

    /** Maximum proactive notifications per hour; 0 disables proactive speaking entirely. */
    fun proactiveMaxPerHour(c: Context): Int = sp(c).getInt("proactive_max_per_hour", 3).coerceIn(0, 60)
    fun setProactiveMaxPerHour(c: Context, v: Int) = sp(c).edit().putInt("proactive_max_per_hour", v.coerceIn(0, 60)).save()

    /** Minimum milliseconds between proactive spoken interruptions (default 20 minutes). */
    fun proactiveMinIntervalMs(c: Context): Long = sp(c).getLong("proactive_min_interval_ms", 20L * 60L * 1000L).coerceAtLeast(5 * 60_000L)
    fun setProactiveMinIntervalMs(c: Context, v: Long) = sp(c).edit().putLong("proactive_min_interval_ms", v.coerceAtLeast(5 * 60_000L)).save()

    /** Battery percent below which Orion may suggest charging before a long task (0 disables). */
    fun proactiveBatteryLowThreshold(c: Context): Int = sp(c).getInt("proactive_battery_low", 20).coerceIn(0, 100)
    fun setProactiveBatteryLowThreshold(c: Context, v: Int) = sp(c).edit().putInt("proactive_battery_low", v.coerceIn(0, 100)).save()

    /** Timestamp of the last proactive spoken interruption, for throttling. */
    fun lastProactiveSpokenAt(c: Context): Long = sp(c).getLong("last_proactive_spoken_at", 0L)
    fun setLastProactiveSpokenAt(c: Context, v: Long) = sp(c).edit().putLong("last_proactive_spoken_at", v).save()

    /** Calendar events consent duration is managed through OrionSensorConsent; this is the lookahead window. */
    fun calendarLookaheadHours(c: Context): Int = sp(c).getInt("calendar_lookahead_hours", 24).coerceIn(1, 168)
    fun setCalendarLookaheadHours(c: Context, v: Int) = sp(c).edit().putInt("calendar_lookahead_hours", v.coerceIn(1, 168)).save()

    /** When on, Orion skips cloud providers entirely and prefers the local model (Ollama). */
    fun offlineMode(c: Context): Boolean = sp(c).getBoolean("offline_mode", false)
    fun setOfflineMode(c: Context, v: Boolean) = sp(c).edit().putBoolean("offline_mode", v).save()

    /** When offline and no local provider is configured, fail fast instead of burning budget on timeouts. */
    fun failFastOffline(c: Context): Boolean = sp(c).getBoolean("fail_fast_offline", true)
    fun setFailFastOffline(c: Context, v: Boolean) = sp(c).edit().putBoolean("fail_fast_offline", v).save()
}

/** Settings are tiny and rare; write them to disk before returning so a process kill right after a toggle cannot lose them (apply() is asynchronous). */
private fun android.content.SharedPreferences.Editor.save() { commit() }

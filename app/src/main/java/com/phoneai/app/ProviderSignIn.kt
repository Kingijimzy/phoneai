package com.phoneai.app

/**
 * Where each API-key provider lets its owner sign in and create a key, using the provider's own official page.
 * Orion never handles the provider password or session: the owner signs in there, copies the key, and the key is
 * stored encrypted. (Providers with a real app sign-in, Codex, Antigravity and OpenRouter, have their own flows.)
 */
internal object ProviderSignIn {
    private val pages = mapOf(
        "opencode-zen" to "https://opencode.ai/auth",
        "groq" to "https://console.groq.com/keys",
        "cerebras" to "https://cloud.cerebras.ai/platform",
        "gemini" to "https://aistudio.google.com/apikey",
        "nvidia" to "https://build.nvidia.com/settings/api-keys",
        "mistral" to "https://console.mistral.ai/api-keys",
        "sambanova" to "https://cloud.sambanova.ai/apis",
        "together" to "https://api.together.ai/settings/api-keys",
        "fireworks" to "https://app.fireworks.ai/settings/users/api-keys",
        "huggingface" to "https://huggingface.co/settings/tokens",
        "deepseek" to "https://platform.deepseek.com/api_keys",
        "openai" to "https://platform.openai.com/api-keys",
        "anthropic" to "https://console.anthropic.com/settings/keys"
    )

    fun page(providerId: String): String? = pages[providerId]

    /** True when clipboard text plausibly is an API key (one token, no spaces, long enough). */
    fun looksLikeKey(text: String?): Boolean {
        val t = text?.trim().orEmpty()
        return t.length in 16..400 && t.none { it.isWhitespace() } && !t.startsWith("http")
    }
}

package com.phoneai.app

import android.content.Context

/**
 * When the owner pastes a recognisable API key into chat, the app files it in the encrypted vault and removes it from
 * the message before any model sees it. Orion then uses the saved key normally instead of refusing a "chat token".
 */
internal object OrionTokenIntake {
    data class Found(val providerId: String, val label: String, val token: String)
    data class Result(val cleaned: String, val saved: List<String>)

    private val patterns = listOf(
        Triple("huggingface", "Hugging Face", Regex("\\bhf_[A-Za-z0-9]{30,}\\b")),
        Triple("groq", "Groq", Regex("\\bgsk_[A-Za-z0-9]{30,}\\b")),
        Triple("nvidia", "NVIDIA", Regex("\\bnvapi-[A-Za-z0-9_\\-]{30,}"))
    )

    /** Pure: every recognised key in the text. */
    fun find(text: String): List<Found> = patterns.flatMap { (id, label, re) ->
        re.findAll(text).map { Found(id, label, it.value) }.toList()
    }

    /** Pure: the text with each key replaced by a marker. */
    fun redact(text: String, found: List<Found>): String =
        found.fold(text) { acc, f -> acc.replace(f.token, "[" + f.label + " key saved to vault]") }

    fun intake(c: Context, text: String): Result {
        val found = find(text)
        if (found.isEmpty()) return Result(text, emptyList())
        val saved = found.filter { runCatching { Prefs.setKey(c, it.providerId, it.token) }.getOrDefault(false) }
        // Only strip keys that were really stored; an unsaved key is still removed so it never reaches a model.
        return Result(redact(text, found), saved.map { it.label }.distinct())
    }
}

package com.phoneai.app

import android.content.Context

/** Pinned conversations: saved chat ids kept on this device, newest pins first. */
internal object OrionChatPins {
    private const val PREFS = "orion_chat_pins"
    private const val KEY = "ids"
    const val MAX = 50

    fun pinned(context: Context): Set<String> =
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getStringSet(KEY, emptySet()).orEmpty().toSet() }
            .getOrDefault(emptySet())

    private fun save(context: Context, ids: Set<String>) {
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putStringSet(KEY, ids).apply() }
    }

    fun isPinned(context: Context, sessionId: String): Boolean = sessionId in pinned(context)

    /** Adds or removes one pin; the store never holds more than [MAX] ids. */
    fun toggle(context: Context, sessionId: String): Set<String> {
        if (sessionId.isBlank()) return pinned(context)
        val current = LinkedHashSet(pinned(context))
        if (!current.remove(sessionId)) {
            current.add(sessionId)
            while (current.size > MAX) current.remove(current.first())
        }
        val next = current.toSet()
        save(context, next)
        return next
    }

    /** Drops ids that no longer belong to a saved conversation. */
    fun prune(context: Context, validIds: Set<String>): Set<String> {
        val current = pinned(context)
        val kept = current.filterTo(LinkedHashSet()) { it in validIds }
        if (kept.size != current.size) save(context, kept)
        return kept
    }
}

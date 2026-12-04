package com.phoneai.app

import android.content.Context

/**
 * Orion's answer to "how am I doing", asked of his own records instead of his memory of them.
 *
 * The prompt injection shows him the picture of the current task; this lets him fetch it — and the
 * standing facts about his hands and his models — whenever he wants, including in a later session
 * where the in-memory tracker is gone.
 */
internal object OrionSelfView {

    fun render(c: Context): String {
        val app = c.applicationContext
        val routes = runCatching {
            OrionRouteLedger.promptBlock(OrionToolHealth.snapshot(app), ToolRegistry.all.size)
        }.getOrDefault("")
        // Background perception is the thing Orion is most likely to misreport: when it is off he has no
        // signal at all, and "I was not watching" and "nothing happened" look the same from the inside.
        val background = runCatching {
            listOf("orion_core", "proactive").mapNotNull { id ->
                AgentPolicy.offReason(app, id)?.let { "$id is not running: $it" }
            }.joinToString("\n")
        }.getOrDefault("")
        val models = runCatching { OrionRouteLedger.modelBlock(OrionModelRegistry.allProfiles(app)) }.getOrDefault("")
        val journal = runCatching { OrionJournal.promptBlock(app, 3) }.getOrDefault("")
        val loops = runCatching {
            OrionOpenLoops.pending(app).joinToString("\n") { "- ${it.objective}" }
        }.getOrDefault("")
        return buildString {
            appendLine("capability: ${runCatching { OrionCapabilityMap.summary() }.getOrDefault("unavailable")}")
            if (routes.isNotBlank()) appendLine(routes.trim())
            if (background.isNotBlank()) appendLine("background awareness:\n" + background.trim())
            if (models.isNotBlank()) appendLine(models.trim())
            if (journal.isNotBlank()) appendLine(journal.trim())
            if (loops.isNotBlank()) appendLine("open loops:\n" + loops.trim())
        }.trim().ifBlank { "nothing measured yet — no routes, models or journal entries on this device." }
    }
}

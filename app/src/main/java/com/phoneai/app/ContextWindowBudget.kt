package com.phoneai.app

/** Priority-aware context-window packing. Token estimates are conservative, not provider tokenization. */
internal object ContextWindowBudget {
    data class Packed(
        val text: String,
        val estimatedTokens: Int,
        val includedSections: Int,
        val omittedSections: Int,
        val truncatedSections: Int = 0,
        val omittedSectionLabels: List<String> = emptyList()
    )
    fun estimateTokens(text: String): Int = (text.length + 3) / 4
    fun priority(section: String): Int {
        val s = section.lowercase()
        return when {
            "orion grasp executive cycle" in s -> 108
            "mission and evidence" in s -> 109
            "world state (live json" in s -> 108
            "muscle memory" in s || "execution envelope" in s || "self-facts" in s -> 107
            "orion entity philosophy" in s || "orion prime identity" in s || "orion self-model" in s -> 104
            "orion platform self-knowledge" in s || "orion capability layers" in s -> 106
            "orion identity — ambient awareness" in s || "orion identity - ambient awareness" in s -> 107
            "task resume instructions" in s || "active objective" in s -> 110
            "durable execution checkpoint" in s -> 109
            "durable objective graph" in s || "objective graph" in s -> 108
            "memory layers" in s -> 98
            "capability map (live" in s -> 96
            "recent routes (real history" in s -> 94
            "route health (measured" in s -> 97
            "watcher (live evidence" in s -> 95
            "last exchange (what was just said" in s -> 103
            "orion central brain" in s || "shared executive contract" in s -> 105
            "relevant persistent memory" in s || "long-term memory" in s || "things you have learned about how this user" in s -> 100
            "multimodal evidence index" in s -> 82
            "owner-granted sensor context" in s || "owner-granted safe notification context" in s ||
                "owner-granted device state" in s || "owner-granted location context" in s ||
                "owner-granted app usage context" in s -> 72
            "owner-approved routine suggestions" in s -> 74
            "previous discussions for this objective" in s || "relevant past conversations" in s || "decisions and unresolved questions" in s -> 95
            "orion local self-diagnostic" in s || "self-diagnostic" in s -> 90
            "relevant execution lessons" in s || "lessons from your own past runs" in s -> 85
            "capability gap" in s || "extension" in s -> 75
            "persisted task centre" in s -> 75
            "soul engine" in s || "live inventory" in s -> 65
            else -> 50
        }
    }
    fun pack(sections: List<String>, maxTokens: Int = 4_000): Packed {
        val budget = maxTokens.coerceAtLeast(1)
        val usable = sections.mapIndexedNotNull { index, raw -> raw.trim().takeIf { it.isNotEmpty() }?.let { Triple(index, it, priority(it)) } }
        if (usable.isEmpty()) return Packed("", 0, 0, 0)
        val selected = HashMap<Int, String>()
        val truncated = linkedSetOf<String>()
        val omitted = linkedSetOf<String>()
        fun label(section: String): String = section.lineSequence().firstOrNull().orEmpty()
            .replace(Regex("\\s+"), " ").take(72).ifBlank { "unnamed context section" }
        var remaining = budget
        val perSectionCap = maxOf(160, budget * 55 / 100)
        usable.sortedWith(compareByDescending<Triple<Int, String, Int>> { it.third }.thenBy { it.first }).forEach { (index, section, _) ->
            if (remaining <= 0) { omitted += label(section); return@forEach }
            val allowedChars = minOf(remaining, perSectionCap) * 4
            val clipped = if (section.length > allowedChars) section.take(allowedChars) else section
            if (clipped.length < section.length) truncated += label(section)
            val cost = estimateTokens(clipped) + if (selected.isEmpty()) 0 else 1
            if (cost > 0 && cost <= remaining) { selected[index] = clipped; remaining -= cost }
            else omitted += label(section)
        }
        val text = usable.mapNotNull { selected[it.first] }.joinToString("\n\n")
        return Packed(text, estimateTokens(text), selected.size, usable.size - selected.size,
            truncated.size, omitted.toList())
    }
}

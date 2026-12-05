package com.phoneai.app

/**
 * The one place Orion's system prompt is assembled.
 *
 * Before this existed, every surface concatenated its own identity fragments: Agent.kt emitted
 * CORE + character + owner rules + OPERATING + a profile block which itself re-emitted the prime
 * identity, then the Central Brain emitted the prime identity again, then a LOCK. The model was
 * told who it was six times, in five different voices. Each duplicate made the others weaker.
 *
 * A [Section] carries a stable key. [compose] keeps the first section for each key and drops later
 * ones, so a caller cannot accidentally inject the same layer twice. Blank sections are dropped.
 * Keys are stable strings, not class names, so prompt snapshots stay readable in tests.
 */
internal object OrionPromptComposer {

    data class Section(val key: String, val text: String)

    /** Join sections in order, keeping one section per key and skipping blank text. */
    fun compose(sections: List<Section>): String {
        val used = LinkedHashSet<String>()
        val out = StringBuilder()
        for (section in sections) {
            val text = section.text.trim()
            if (text.isEmpty()) continue
            if (!used.add(section.key)) continue
            if (out.isNotEmpty()) out.append("\n\n")
            out.append(text)
        }
        return out.toString()
    }

    /**
     * Orion's identity layer, in binding order. The prime identity carries the entity doctrine and
     * the generated approval matrix; it is passed as a section so it appears exactly once even when
     * the Central Brain also folds it into the executive context.
     */
    fun identity(
        prime: String,
        core: String,
        character: String,
        ownerRules: String,
        operating: String,
        entity: String
    ): String = compose(
        listOf(
            Section("prime_identity", prime),
            Section("core", core),
            Section("character", character),
            Section("owner_rules", ownerRules),
            Section("operating", operating),
            Section("entity", entity)
        )
    )

    /**
     * Remove a block that another layer already contributed. Used when an upstream builder (the
     * Central Brain) embeds the prime identity: the composer keeps the identity section and the
     * executive context is stripped of its copy instead of the prompt losing it when that builder
     * is unavailable.
     */
    fun withoutBlock(text: String, block: String): String =
        if (block.isBlank()) text else text.replace(block, "").trim()

    /** Keys that would be injected more than once. Empty means the prompt is coherent. */
    fun duplicateKeys(sections: List<Section>): List<String> {
        val seen = HashSet<String>()
        val duplicates = LinkedHashSet<String>()
        for (section in sections) {
            if (section.text.isBlank()) continue
            if (!seen.add(section.key)) duplicates.add(section.key)
        }
        return duplicates.toList()
    }
}
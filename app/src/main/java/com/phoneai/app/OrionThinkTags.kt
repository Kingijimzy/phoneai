package com.phoneai.app

/**
 * Some models write their reasoning into the reply between think tags. Those words belong in the Thinking row, not in the
 * answer. Pure: removes closed blocks anywhere, and an unclosed block through the end (so a half-streamed thought never
 * flashes on screen). Fenced code is left alone.
 */
internal object OrionThinkTags {
    private val BLOCK = Regex("<(think|thinking|thought)>[\\s\\S]*?</\\1>", RegexOption.IGNORE_CASE)
    private val OPEN_TAIL = Regex("<(think|thinking|thought)>[\\s\\S]*$", RegexOption.IGNORE_CASE)
    private val STRAY = Regex("</?(think|thinking|thought)>", RegexOption.IGNORE_CASE)

    fun strip(text: String): String = OrionChatDedup.tidy(stripTags(text))

    private fun stripTags(text: String): String {
        if (!text.contains('<')) return text
        val parts = text.split("```")
        val cleaned = parts.mapIndexed { i, part -> if (i % 2 == 1) part else cleanPlain(part) }
        // A think block that opened in one plain part and carries on past a fence is rare; the per-part pass is enough.
        return cleaned.joinToString("```").replace(Regex("\n{3,}"), "\n\n").trim()
    }

    private fun cleanPlain(s: String): String = s.replace(BLOCK, "").replace(OPEN_TAIL, "").replace(STRAY, "")

    /** The words inside the tags, for the Thinking row; empty when there are none. */
    fun thoughts(text: String): String {
        if (!text.contains('<')) return ""
        val closed = BLOCK.findAll(text).map { it.value.replace(STRAY, "").trim() }.filter { it.isNotEmpty() }.toList()
        val remaining = BLOCK.replace(text, "")
        val open = OPEN_TAIL.find(remaining)?.value?.replace(STRAY, "")?.trim().orEmpty()
        return (closed + listOf(open)).filter { it.isNotEmpty() }.joinToString("\n\n")
    }
}

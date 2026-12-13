package com.phoneai.app

/**
 * A long paste becomes a "Pasted content" chip in the composer instead of flooding the text box, like the Claude app.
 * Pure: finds what a single edit inserted and decides whether it is big enough to become a chip.
 */
internal object OrionPaste {
    const val THRESHOLD = 600

    /** Returns the typed text to keep and the pasted block (null when this edit was ordinary typing). */
    fun split(old: String, new: String, threshold: Int = THRESHOLD): Pair<String, String?> {
        if (new.length - old.length < threshold) return new to null
        var p = 0
        val maxP = minOf(old.length, new.length)
        while (p < maxP && old[p] == new[p]) p++
        var s = 0
        val maxS = minOf(old.length - p, new.length - p)
        while (s < maxS && old[old.length - 1 - s] == new[new.length - 1 - s]) s++
        val inserted = new.substring(p, new.length - s)
        if (inserted.length < threshold) return new to null
        return (new.substring(0, p) + new.substring(new.length - s)) to inserted
    }

    /** What is actually sent: every pasted block, then what was typed. */
    fun compose(blocks: List<String>, typed: String): String =
        (blocks.map { it.trim() } + typed.trim()).filter { it.isNotEmpty() }.joinToString("\n\n")

    fun label(block: String): String = "${block.count { it == '\n' } + 1} lines · ${block.length} chars"
}

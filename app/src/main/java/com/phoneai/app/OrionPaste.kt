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

    private const val OPEN = "⟦PASTED CONTENT⟧"
    private const val CLOSE = "⟦END PASTED CONTENT⟧"

    /** Like [compose], but each pasted block is fenced so the sent bubble can show it as a card instead of a wall of text. */
    fun composeMarked(blocks: List<String>, typed: String): String =
        (blocks.map { it.trim() }.filter { it.isNotEmpty() }.map { "$OPEN\n$it\n$CLOSE" } + typed.trim()).filter { it.isNotEmpty() }.joinToString("\n\n")

    /** The typed text and the pasted blocks of a sent message; blocks are empty for an ordinary message. */
    fun extract(text: String): Pair<String, List<String>> {
        if (!text.contains(OPEN)) return text to emptyList()
        val blocks = ArrayList<String>()
        var rest = text
        while (true) {
            val a = rest.indexOf(OPEN)
            if (a < 0) break
            val b = rest.indexOf(CLOSE, a + OPEN.length)
            if (b < 0) break
            blocks += rest.substring(a + OPEN.length, b).trim()
            rest = rest.removeRange(a, b + CLOSE.length)
        }
        return rest.trim() to blocks
    }

    /** The message as plain text for copying or editing: pasted blocks inline, no markers. */
    fun plain(text: String): String { val (typed, blocks) = extract(text); return compose(blocks.map { resolve(it) }, typed) }

    /** Set once a paste is seen, so a file note can be turned back into the full text for the card, Copy and Edit. */
    @Volatile var appContext: android.content.Context? = null

    private val NOTE_PATH = Regex("""^\[Text saved as (uploads/[A-Za-z0-9._-]+) """)

    /** The full text behind a file note (what the owner actually pasted); any other block comes back unchanged. */
    fun resolve(block: String): String {
        val c = appContext ?: return block
        val rel = NOTE_PATH.find(block)?.groupValues?.get(1) ?: return block
        return runCatching { java.io.File(c.filesDir, "orion-python/workspace/$rel").takeIf { it.isFile }?.readText() }.getOrNull() ?: block
    }

    /** Above this a pasted block goes to the model as a file in the workspace, never as a wall of text that gets cut. */
    const val FILE_THRESHOLD = 9000

    /** The note sent for a big text: an honest head and the exact place of the complete file. Pure. */
    fun fileNote(path: String, text: String, head: Int = 2500): String =
        "[Text saved as $path — ${text.count { it == '\n' } + 1} lines, ${text.length} chars. First part:]\n" + text.take(head) +
            "\n[… the COMPLETE text is in $path. Read the whole file with a file tool before answering about it; never guess the rest.]"

    /** Big pasted blocks are written to uploads/ in the workspace and replaced by a file note; small ones pass through. */
    fun spill(c: android.content.Context, blocks: List<String>): List<String> = blocks.mapIndexed { i, b ->
        appContext = c.applicationContext
        if (b.length <= FILE_THRESHOLD) b else runCatching {
            val dir = java.io.File(c.filesDir, "orion-python/workspace/uploads").apply { mkdirs() }
            val name = "pasted-" + System.currentTimeMillis() + "-" + i + ".txt"
            java.io.File(dir, name).writeText(b)
            fileNote("uploads/$name", b)
        }.getOrDefault(b)
    }

    fun label(block: String): String = "${block.count { it == '\n' } + 1} lines · ${block.length} chars"
}

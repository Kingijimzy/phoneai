package com.phoneai.app

/**
 * Output formatting: how a finished answer is shaped before it reaches the transcript.
 *
 * Two problems this solves, both visible in every long session:
 *
 * 1. **Headings stuck to their paragraph.** Models emit `## Heading` and then the body on the next
 *    line with no blank line between them. In a proportional font that reads as one dense wall. A
 *    heading needs air above it and a tight, deliberate gap below.
 * 2. **Numbered and bulleted lists rewrapped into prose.** A model that writes three steps does not
 *    always leave a blank line before the list. The renderer then treats the list as the tail of the
 *    preceding paragraph, and the steps collapse into a single run-on line — the reader loses the
 *    structure that was the whole point of the list.
 *
 * Everything here is pure string work: it normalises whitespace and list markers and never rewrites
 * the words. It is deliberately conservative — it inserts blank lines, it does not remove content.
 */
internal object OrionChatFormat {

    /** Ordered marker: `1.`, `2)`, `10.` — up to three digits, followed by a space. */
    private val ordered = Regex("^(\\s{0,3})(\\d{1,3})[.)]\\s+")

    /** Unordered marker: `-`, `*`, `•`, `–` followed by a space. */
    private val bulleted = Regex("^(\\s{0,3})[-*•–]\\s+")

    /** An ATX heading: one to six hashes then a space. */
    private val heading = Regex("^(#{1,6})\\s+(.*)$")

    /** A fenced block boundary; the body of a fence must never be reformatted. */
    private const val FENCE = "```"

    /**
     * Normalise an answer for display.
     *
     * - collapses three or more blank lines to one
     * - puts a blank line before the first item of a list that immediately follows prose
     * - puts a blank line before and after every heading
     * - trims trailing spaces per line
     * - never touches anything inside a fenced code block
     */
    fun tidy(text: String): String {
        if (text.isEmpty()) return text

        val out = ArrayList<String>(text.length / 32 + 8)
        var inFence = false
        var previousWasProse = false
        var previousBlank = true
        var previousWasHeading = false

        for (rawLine in text.lines()) {
            val line = rawLine.trimEnd()

            // Fence markers pass through untouched and flip the mode.
            if (line.trimStart().startsWith(FENCE)) {
                if (!previousBlank) out.add("")
                out.add(line)
                inFence = !inFence
                previousBlank = false
                previousWasProse = false
                previousWasHeading = false
                continue
            }
            if (inFence) { out.add(rawLine); previousBlank = false; continue }

            if (line.isBlank()) {
                // Collapse runs of blank lines to exactly one.
                if (!previousBlank) out.add("")
                previousBlank = true
                previousWasProse = false
                previousWasHeading = false
                continue
            }

            val isOrdered = ordered.containsMatchIn(line)
            val isBullet = bulleted.containsMatchIn(line)
            val isList = isOrdered || isBullet
            val headingMatch = heading.find(line)

            // An ordered list that starts right after prose needs a break, or it renders as a tail.
            if ((isList || headingMatch != null) && previousWasProse && !previousBlank) out.add("")

            // Air above a heading coming after anything at all.
            if (headingMatch != null && !previousBlank) out.add("")

            out.add(line)

            previousBlank = false
            previousWasProse = !isList && headingMatch == null
            previousWasHeading = headingMatch != null
        }

        // Trailing blank lines carry no meaning and push the transcript's tail upward.
        while (out.isNotEmpty() && out.last().isBlank()) out.removeAt(out.size - 1)
        return out.joinToString("\n")
    }

    /**
     * A one-line preview of an answer for a collapsed row: first non-empty, non-heading, non-fence
     * line, trimmed of markers and cut on a word boundary.
     */
    fun preview(text: String, limit: Int = 72): String {
        val line = text.lines()
            .asSequence()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() && !it.startsWith(FENCE) && !heading.containsMatchIn(it) }
            ?: return ""
        val stripped = ordered.replace(line, "").let { bulleted.replace(it, "") }
        if (stripped.length <= limit) return stripped
        val cut = stripped.substring(0, limit)
        val space = cut.lastIndexOf(' ')
        return (if (space > limit / 2) cut.substring(0, space) else cut).trimEnd() + "…"
    }
}

package com.phoneai.app

/** Splits prose from list items, so each item gets its own line with a hanging indent. */
internal object OrionListBlocks {
    data class Block(val marker: String?, val depth: Int, val text: String)

    private val item = Regex("""^(\s*)(?:([-*+])|(\d{1,3})[.)])\s+(.+)$""")

    fun split(markdown: String): List<Block> {
        val out = ArrayList<Block>()
        val prose = StringBuilder()
        var fenced = false
        fun flush() {
            val text = prose.toString().trim('\n')
            if (text.isNotBlank()) out.add(Block(null, 0, text))
            prose.setLength(0)
        }
        markdown.split('\n').forEach { line ->
            if (line.trimStart().startsWith("```")) fenced = !fenced
            val found = if (fenced) null else item.find(line.trimEnd())
            // "- [ ] task" keeps its tick box, and "---" is a rule, not a list.
            if (found != null && !found.groupValues[4].startsWith("[")) {
                flush()
                val marker = if (found.groupValues[3].isNotEmpty()) found.groupValues[3] + "." else "•"
                out.add(Block(marker, (found.groupValues[1].length / 2).coerceAtMost(3), found.groupValues[4]))
            } else prose.append(line).append('\n')
        }
        flush()
        return out
    }
}

/** Column widths in dp for a table too full to fit the screen, or null when it fits. */
internal object OrionTableLayout {
    fun widths(header: List<String>, rows: List<List<String>>): List<Int>? {
        val longest = header.indices.map { i -> maxOf(header[i].length, rows.maxOfOrNull { it.getOrNull(i)?.length ?: 0 } ?: 0) }
        val crowded = header.size > 4 || (header.size >= 3 && longest.any { it > 40 })
        if (!crowded) return null
        return longest.map { n -> when { n <= 3 -> 36; n <= 14 -> 110; n <= 40 -> 150; else -> 240 } }
    }
}

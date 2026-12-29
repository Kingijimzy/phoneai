package com.phoneai.app

/**
 * Splits a reply into prose, real tables and pictures so each can be drawn properly instead of being flattened
 * into one string. Pure and fence-aware: nothing inside a code fence is touched.
 */
internal object OrionMarkdownSegments {
    sealed class Seg {
        data class Text(val md: String) : Seg()
        data class Table(val header: List<String>, val rows: List<List<String>>) : Seg()
        data class Image(val url: String, val alt: String) : Seg()
        /** A boxed result: label/value rows, a divider, then a big figure with a caption (the ChatGPT stat card). */
        data class Stat(val rows: List<Pair<String, String>>, val big: String, val caption: String) : Seg()
    }

    private val IMG_LINE = Regex("""^\s*!\[([^\]]*)]\(((?:https?://|file://|content://|/)[^)\s]+)(?:\s+"[^"]*")?\)\s*$""")
    private val BARE_IMG = Regex("""^\s*((?:https?://|file://|/(?=(?:sdcard|storage|data|mnt)/))\S+?\.(?:png|jpe?g|webp|gif)(?:\?\S*)?)\s*$""", RegexOption.IGNORE_CASE)

    private fun cells(line: String): List<String> = line.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
    private fun isSeparator(line: String): Boolean {
        val values = cells(line)
        return values.size >= 2 && values.all { it.matches(Regex(":?-{3,}:?")) }
    }
    private fun looksLikeRow(line: String) = line.count { it == '|' } >= 2

    private const val MAX_BIG = 32

    private fun visibleLength(text: String) = text.replace(Regex("""\{\{\w+:|\}\}|\*\*"""), "").length

    /**
     * Any "label | value" line is a row wherever it sits, so a box written without the divider still comes out organised.
     * The large figure is only ever a short line; anything longer is ordinary caption text, never a giant headline.
     */
    private fun stat(raw: List<String>): Seg.Stat {
        val rows = ArrayList<Pair<String, String>>()
        val other = ArrayList<String>()
        val captions = ArrayList<String>()
        raw.map { it.trim() }.filter { it.isNotEmpty() && !it.matches(Regex("""^[|:\- ]+$""")) }.forEach { line ->
            if (line.contains('|')) {
                val inner = line.removePrefix("|").removeSuffix("|")
                rows += inner.substringBefore('|').trim() to inner.substringAfter('|', "").trim()
            } else if (line.startsWith("caption:", ignoreCase = true)) captions += line.substring(8).trim()
            else other += line
        }
        val big = other.firstOrNull()?.takeIf { visibleLength(it) <= MAX_BIG }.orEmpty()
        return Seg.Stat(rows, big, ((if (big.isEmpty()) other else other.drop(1)) + captions).joinToString(" "))
    }

    fun split(source: String): List<Seg> {
        val lines = source.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val out = ArrayList<Seg>()
        val buffer = ArrayList<String>()
        fun flush() {
            val text = buffer.joinToString("\n").trim('\n')
            if (text.isNotBlank()) out += Seg.Text(text)
            buffer.clear()
        }
        var inCode = false
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            if (line.trimStart().startsWith("```")) { inCode = !inCode; buffer += line; i++; continue }
            if (inCode) { buffer += line; i++; continue }
            if (line.trim().equals(":::stat", ignoreCase = true)) {
                val end = (i + 1 until lines.size).firstOrNull { lines[it].trim() == ":::" }
                if (end != null) {
                    flush()
                    out += stat(lines.subList(i + 1, end))
                    i = end + 1
                    continue
                }
            }
            if (looksLikeRow(line) && i + 1 < lines.size && looksLikeRow(lines[i + 1]) && isSeparator(lines[i + 1])) {
                flush()
                val header = cells(line)
                i += 2
                val rows = ArrayList<List<String>>()
                while (i < lines.size && looksLikeRow(lines[i])) {
                    val row = cells(lines[i])
                    rows += List(header.size) { c -> row.getOrElse(c) { "" } }
                    i++
                }
                out += Seg.Table(header, rows)
                continue
            }
            val img = IMG_LINE.find(line)
            if (img != null) { flush(); out += Seg.Image(img.groupValues[2], img.groupValues[1]); i++; continue }
            val bare = BARE_IMG.find(line)
            if (bare != null) { flush(); out += Seg.Image(bare.groupValues[1], ""); i++; continue }
            buffer += line
            i++
        }
        flush()
        return out
    }
}

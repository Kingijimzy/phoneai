package com.phoneai.app

/**
 * The presentation engine: model output in, typed blocks out.
 *
 * Today the chat formats assistant text into one flat [androidx.compose.ui.text.AnnotatedString], which forces every
 * kind of content through the same shape. Three things go wrong because of it: a code block collapses to the single
 * line "▣ Code · 42 lines", so the most useful content in a developer conversation is invisible until you tap; a tool
 * call reads as prose you have to parse as a sentence; and voice has no way to skip code, so it either reads a program
 * aloud or truncates.
 *
 * Blocks fix all three at once, because each consumer can project the same parse differently:
 *  - the chat screen draws a code *card* with a real preview instead of a summary line;
 *  - [plain] drops code and tables, which is what voice actually needs;
 *  - a second surface can render the same blocks without reimplementing markdown.
 *
 * Pure on purpose: no Android types, so the parse is unit-testable without a device or a renderer.
 */
internal object OrionPresentation {

    /** Lines of a long code block shown before it is collapsed. Four is enough to recognise the code. */
    const val CODE_PREVIEW_LINES = 4

    enum class Outcome { OK, FAILED, UNKNOWN }

    sealed interface Block {
        data class Prose(val text: String) : Block
        data class Heading(val level: Int, val text: String) : Block
        data class Bullets(val items: List<String>, val ordered: Boolean) : Block
        data class Task(val done: Boolean, val text: String) : Block
        data class Quote(val text: String) : Block
        data object Rule : Block

        /** Code keeps its language and its lines. [visible] is a preview, never a replacement for the content. */
        data class Code(
            val lang: String,
            val lines: List<String>,
            val preview: Int = CODE_PREVIEW_LINES
        ) : Block {
            val isLong: Boolean get() = lines.size > preview
            val visible: List<String> get() = lines.take(preview)
            val hidden: Int get() = (lines.size - preview).coerceAtLeast(0)
        }

        data class Table(val header: List<String>, val rows: List<List<String>>) : Block
        data class Tool(val name: String, val detail: String, val outcome: Outcome) : Block
        data class Image(val path: String, val caption: String) : Block
        data class Failure(val message: String) : Block
    }

    private val HEADING = Regex("""^(#{1,6})\s+(.*)$""")
    private val TASK = Regex("""^\s*[-*]\s+\[( |x|X)]\s+(.*)$""")
    private val BULLET = Regex("""^\s*[-*•]\s+(.*)$""")
    private val ORDERED = Regex("""^\s*\d+[.)]\s+(.*)$""")
    private val QUOTE = Regex("""^\s*>\s?(.*)$""")
    private val RULES = setOf("---", "***", "___")

    /**
     * Parse assistant output into blocks. Never throws and never loses text: anything it does not recognise becomes
     * prose, because a wrong-looking block is better than a dropped sentence.
     */
    fun parse(source: String): List<Block> {
        val out = ArrayList<Block>()
        val lines = source.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var i = 0
        val prose = StringBuilder()

        fun flushProse() {
            val t = prose.toString().trim()
            if (t.isNotEmpty()) out += Block.Prose(t)
            prose.setLength(0)
        }

        while (i < lines.size) {
            val raw = lines[i]
            val line = raw.trimEnd()
            val trimmed = line.trim()

            // Fenced code.
            if (trimmed.startsWith("```")) {
                flushProse()
                val lang = trimmed.removePrefix("```").trim().lowercase()
                val body = ArrayList<String>()
                i++
                while (i < lines.size && !lines[i].trim().startsWith("```")) {
                    body += lines[i].trimEnd()
                    i++
                }
                if (i < lines.size) i++ // closing fence
                while (body.isNotEmpty() && body.last().isBlank()) body.removeAt(body.size - 1)
                if (body.isNotEmpty()) out += Block.Code(lang, body)
                continue
            }

            // A captured screenshot: [IMAGE] then the path then an optional caption.
            if (trimmed == "[IMAGE]" && i + 1 < lines.size) {
                flushProse()
                val path = lines[i + 1].trim()
                val caption = if (i + 2 < lines.size) lines[i + 2].trim() else ""
                out += Block.Image(path, caption)
                i += if (caption.isNotBlank()) 3 else 2
                continue
            }

            // An error line from a tool.
            if (trimmed.startsWith("error:", ignoreCase = true)) {
                flushProse()
                out += Block.Failure(trimmed.removePrefix("error:").trim().ifBlank { trimmed })
                i++
                continue
            }

            // A tool row: "$ name detail".
            if (trimmed.startsWith("$ ") || trimmed.startsWith("\$ ")) {
                flushProse()
                val rest = trimmed.removePrefix("$ ").removePrefix("\$ ").trim()
                val name = rest.substringBefore(' ').trim()
                val detail = rest.removePrefix(name).trim()
                out += Block.Tool(name, detail, outcomeOf(detail))
                i++
                continue
            }

            // A table: a header row of pipes, then a separator row of pipes and dashes.
            if (trimmed.startsWith("|") && trimmed.endsWith("|") && i + 1 < lines.size &&
                isTableSeparator(lines[i + 1].trim())
            ) {
                flushProse()
                val header = cells(trimmed)
                val rows = ArrayList<List<String>>()
                i += 2
                while (i < lines.size && lines[i].trim().startsWith("|") && lines[i].trim().endsWith("|")) {
                    rows += cells(lines[i].trim())
                    i++
                }
                out += Block.Table(header, rows)
                continue
            }

            if (trimmed.isEmpty()) {
                flushProse()
                i++
                continue
            }

            val heading = HEADING.find(line)
            if (heading != null) {
                flushProse()
                out += Block.Heading(heading.groupValues[1].length, heading.groupValues[2].trim())
                i++
                continue
            }

            val task = TASK.find(line)
            if (task != null) {
                flushProse()
                out += Block.Task(task.groupValues[1].equals("x", true), task.groupValues[2].trim())
                i++
                continue
            }

            if (trimmed in RULES) {
                flushProse()
                out += Block.Rule
                i++
                continue
            }

            val quote = QUOTE.find(line)
            if (quote != null) {
                flushProse()
                out += Block.Quote(quote.groupValues[1].trim())
                i++
                continue
            }

            if (ORDERED.containsMatchIn(line)) {
                val items = ArrayList<String>()
                while (i < lines.size) {
                    val m = ORDERED.find(lines[i].trimEnd()) ?: break
                    items += m.groupValues[1].trim()
                    i++
                }
                flushProse()
                out += Block.Bullets(items, ordered = true)
                continue
            }

            if (BULLET.containsMatchIn(line)) {
                val items = ArrayList<String>()
                while (i < lines.size) {
                    val m = BULLET.find(lines[i].trimEnd()) ?: break
                    items += m.groupValues[1].trim()
                    i++
                }
                flushProse()
                out += Block.Bullets(items, ordered = false)
                continue
            }

            // Anything else is prose; soft-wrapped lines are joined because they are one sentence.
            if (prose.isNotEmpty()) prose.append(' ')
            prose.append(trimmed)
            i++
        }
        flushProse()
        return out
    }

    private fun isTableSeparator(line: String): Boolean =
        line.startsWith("|") && line.endsWith("|") && line.any { it == '-' } &&
            line.all { it == '|' || it == '-' || it == ':' || it == ' ' }

    private fun cells(row: String): List<String> =
        row.trim().removePrefix("|").removeSuffix("|").split('|').map { it.trim() }

    private fun outcomeOf(detail: String): Outcome {
        val d = detail.lowercase()
        return when {
            "failed" in d || "error" in d || "✗" in d -> Outcome.FAILED
            "ok" in d || "✓" in d -> Outcome.OK
            else -> Outcome.UNKNOWN
        }
    }

    /**
     * One-line description of a code block for a surface that cannot draw one, and for the collapse row.
     * Names the language and the real size, so "how big is this" is answerable without opening it.
     */
    fun codeSummary(code: Block.Code): String {
        val lang = if (code.lang.isBlank()) "code" else code.lang
        val n = code.lines.size
        return "$lang · $n line" + (if (n == 1) "" else "s")
    }

    /**
     * What speech should say. Code and tables are named, never read: reading a program aloud is not useful, and it is
     * what pushed spoken answers into truncation before.
     */
    fun plain(blocks: List<Block>): String {
        val parts = ArrayList<String>()
        for (b in blocks) when (b) {
            is Block.Prose -> parts += b.text
            is Block.Heading -> parts += b.text
            is Block.Bullets -> parts += b.items.mapIndexed { idx, item ->
                if (b.ordered) "${idx + 1}. $item" else item
            }.joinToString("; ")
            is Block.Task -> parts += if (b.done) "done: ${b.text}" else "to do: ${b.text}"
            is Block.Quote -> parts += b.text
            is Block.Rule -> {}
            is Block.Code -> parts += "[" + codeSummary(b) + "]"
            is Block.Table -> parts += "[table, ${b.rows.size} row" + (if (b.rows.size == 1) "" else "s") + "]"
            is Block.Tool -> parts += "[" + b.name + " " + b.outcome.name.lowercase() + "]"
            is Block.Image -> parts += "[image" + (if (b.caption.isBlank()) "" else ": ${b.caption}") + "]"
            is Block.Failure -> parts += b.message
        }
        return parts.filter { it.isNotBlank() }.joinToString(" ")
    }

    /** Does this answer contain anything that only makes sense visually? Used to decide whether voice needs a tail. */
    fun hasVisualContent(blocks: List<Block>): Boolean =
        blocks.any { it is Block.Code || it is Block.Table || it is Block.Image }
}
package com.phoneai.app

import org.json.JSONObject

/**
 * Checks what Orion just wrote, by code, instead of hoping he rereads it. Catches the failures weak models make most:
 * a file cut off mid-way, stub placeholders left in, JSON that cannot parse, a web page that is unreadable on a phone
 * or has no real design decisions in it. The finding rides on the write's result so his next step fixes it.
 */
internal object OrionCodeGate {
    private val WRITE_TOOLS = setOf("workspace_write", "dev_write", "save_file")
    private const val MAX_ISSUES = 4

    /** Text to append to a write's result, or "" when the file looks sound or the call was not a successful write. */
    fun note(tool: String, args: JSONObject, failed: Boolean): String {
        if (tool !in WRITE_TOOLS || failed) return ""
        val path = args.optString("path")
        val content = args.optString("content")
        if (path.isBlank() || content.isBlank()) return ""
        val issues = check(path, content)
        if (issues.isEmpty()) return ""
        return "\n[CODE CHECK by the app] " + path.substringAfterLast('/') + ": " + issues.take(MAX_ISSUES).joinToString("; ") +
            ". Fix these now, before you report it done."
    }

    /** Pure: what is wrong with [content] as the file at [path]. Empty means nothing found. */
    fun check(path: String, content: String): List<String> {
        val ext = path.substringAfterLast('.', "").lowercase()
        val out = ArrayList<String>()
        when (ext) {
            "html", "htm" -> { out += truncation(embeddedCode(content)); out += htmlDesign(content) }
            "json" -> { out += truncation(content); if (Regex(",\\s*[}\\]]").containsMatchIn(content)) out += "trailing comma before a closing bracket (JSON does not allow it)" }
            "py" -> { out += truncation(content, python = true); out += python(content) }
            "js", "mjs", "cjs", "ts", "tsx", "jsx", "kt", "java", "css", "c", "cpp", "h", "go", "rs", "swift" -> out += truncation(content)
            else -> {}
        }
        if (ext in setOf("py", "js", "mjs", "ts", "kt", "java", "go", "rs", "sh")) out += stubs(content)
        return out.distinct()
    }

    /** The text inside <script> and <style> blocks: the only part of a page where a missing bracket means something. */
    private fun embeddedCode(html: String): String =
        Regex("<(script|style)[^>]*>([\\s\\S]*?)</\\1>", RegexOption.IGNORE_CASE).findAll(html).joinToString("\n") { it.groupValues[2] }

    /** The string-aware scan and a raw count must both say a bracket is left open, so a regex or a quote in a string cannot raise a false alarm. */
    internal fun truncation(content: String, python: Boolean = false): List<String> {
        val pairs = listOf('{' to '}', '(' to ')', '[' to ']')
        val raw = pairs.map { (o, c) -> content.count { it == o } - content.count { it == c } }
        val scan = scanDepths(content, python)
        val out = ArrayList<String>()
        pairs.forEachIndexed { i, (o, c) ->
            if (raw[i] > 0 && scan[i] > 0) out += "${minOf(raw[i], scan[i])} unclosed '$o' (the file looks cut off before its closing '$c')"
        }
        val tail = content.trimEnd().takeLast(1)
        if (out.isNotEmpty() && tail in listOf(",", "(", "{", "=", "+", "\\")) out += "it ends mid-statement on '$tail'"
        return out
    }

    private fun scanDepths(s: String, python: Boolean): IntArray {
        val depth = IntArray(3)
        var i = 0
        val n = s.length
        while (i < n) {
            val ch = s[i]
            when {
                python && ch == '#' -> { while (i < n && s[i] != '\n') i++ }
                !python && ch == '/' && i + 1 < n && s[i + 1] == '/' -> { while (i < n && s[i] != '\n') i++ }
                !python && ch == '/' && i + 1 < n && s[i + 1] == '*' -> { val e = s.indexOf("*/", i + 2); i = if (e < 0) n else e + 1 }
                ch == '"' || ch == '\'' || (!python && ch == '`') -> {
                    val triple = python && i + 2 < n && s[i + 1] == ch && s[i + 2] == ch
                    if (triple) { val e = s.indexOf("$ch$ch$ch", i + 3); i = if (e < 0) n else e + 2 }
                    else {
                        i++
                        while (i < n && s[i] != ch && (ch == '`' || s[i] != '\n')) { if (s[i] == '\\') i++; i++ }
                    }
                }
                ch == '{' -> depth[0]++
                ch == '}' -> depth[0]--
                ch == '(' -> depth[1]++
                ch == ')' -> depth[1]--
                ch == '[' -> depth[2]++
                ch == ']' -> depth[2]--
            }
            i++
        }
        return depth
    }

    private fun python(content: String): List<String> {
        val out = ArrayList<String>()
        val lead = content.lines().map { it.takeWhile { c -> c == ' ' || c == '\t' } }
        if (lead.count { it.startsWith("\t") } >= 2 && lead.count { it.startsWith("    ") } >= 2)
            out += "tabs and spaces are mixed in the indentation (Python raises TabError)"
        return out
    }

    private val STUB = Regex("(TODO|FIXME|NotImplementedError|your code here|implement me)", RegexOption.IGNORE_CASE)

    private fun stubs(content: String): List<String> {
        val n = content.lines().count { STUB.containsMatchIn(it) }
        return if (n >= 2) listOf("$n lines are TODO or placeholder markers, so parts are not really written") else emptyList()
    }

    private fun htmlDesign(html: String): List<String> {
        if (html.length < 200) return emptyList()
        val low = html.lowercase()
        val out = ArrayList<String>()
        val noScript = low.replace(Regex("<script[\\s\\S]*?</script>"), "").replace(Regex("<!--[\\s\\S]*?-->"), "")
        val opens = Regex("<div[\\s>]").findAll(noScript).count()
        val closes = Regex("</div>").findAll(noScript).count()
        if (opens != closes) out += "${kotlin.math.abs(opens - closes)} " + (if (opens > closes) "unclosed <div>" else "extra </div>")
        if (Regex("<script").findAll(low).count() != Regex("</script>").findAll(low).count()) out += "a <script> block is not closed (the page was cut off)"
        if (!low.contains("name=\"viewport\"") && !low.contains("name='viewport'")) out += "no viewport meta, so it renders tiny on a phone"
        if (!low.contains("<title")) out += "no <title>"
        if (!low.contains("font-family") && !low.contains("fonts.googleapis")) out += "no font chosen, so it shows the browser default serif"
        if (!Regex("@media|display:\\s*(flex|grid)|flex-wrap|max-width|clamp\\(|min\\(").containsMatchIn(low)) out += "no responsive layout (no flex, grid, max-width or media query)"
        val tiny = Regex("font-size:\\s*(\\d+)px").findAll(low).count { (it.groupValues[1].toIntOrNull() ?: 99) < 12 }
        if (tiny > 0) out += "text under 12px in $tiny place" + (if (tiny > 1) "s" else "") + ", too small to read on a phone"
        if (Regex("lorem ipsum|your text here|insert .* here").containsMatchIn(low)) out += "placeholder text is still in the page"
        val noAlt = Regex("<img(?![^>]*\\balt=)[^>]*>").findAll(low).count()
        if (noAlt > 0) out += "$noAlt image" + (if (noAlt > 1) "s" else "") + " without alt text"
        if ((low.contains("<button") || low.contains("<a ")) && !low.contains(":hover") && !low.contains(":active") && !low.contains(":focus"))
            out += "buttons and links have no hover, active or focus feedback"
        return out
    }
}

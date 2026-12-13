package com.phoneai.app

/**
 * Precise file edits for self_edit. Sending a whole 150KB file from a model is how files got truncated; a hunk names
 * the exact text to change, must match exactly once, and fails loudly otherwise. Pure so it is tested.
 */
internal object OrionPatchHunks {
    data class Edit(val find: String, val replace: String)
    data class Result(val content: String?, val error: String?, val changedLines: Int = 0)

    fun lineOf(content: String, index: Int): Int = content.substring(0, index.coerceIn(0, content.length)).count { it == '\n' } + 1

    fun apply(original: String, edits: List<Edit>): Result {
        if (edits.isEmpty()) return Result(null, "no edits given: send find and replace, or an edits list.")
        var text = original
        var changed = 0
        edits.forEachIndexed { i, e ->
            val n = i + 1
            if (e.find.isEmpty()) return Result(null, "edit $n: find is empty.")
            if (e.find == e.replace) return Result(null, "edit $n: find and replace are identical, nothing to change.")
            val hits = ArrayList<Int>()
            var from = 0
            while (true) {
                val at = text.indexOf(e.find, from)
                if (at < 0) break
                hits += at
                from = at + e.find.length
                if (hits.size > 5) break
            }
            if (hits.isEmpty()) {
                val first = e.find.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
                val near = if (first.isNotEmpty()) text.lines().indexOfFirst { it.contains(first) }.takeIf { it >= 0 }?.plus(1) else null
                return Result(null, "edit $n: find text was not found exactly" +
                    (near?.let { " (its first line does appear near line $it: copy the lines exactly, including spaces)" } ?: " (read the file again and copy the exact lines)") + ". Nothing was written.")
            }
            if (hits.size > 1) return Result(null, "edit $n: find text matches ${hits.size}${if (hits.size > 5) "+" else ""} places (lines ${hits.take(5).joinToString { lineOf(text, it).toString() }}). Add more surrounding lines so it matches once. Nothing was written.")
            text = text.substring(0, hits[0]) + e.replace + text.substring(hits[0] + e.find.length)
            changed += maxOf(e.find.lines().size, e.replace.lines().size)
        }
        return Result(text, null, changed)
    }

    /** A whole-file write that is much smaller than the file it replaces is the truncation signature. */
    fun shrinkProblem(old: String?, new: String): String? {
        if (old.isNullOrEmpty() || old.length < 400) return null
        if (new.length >= old.length * 0.7) return null
        return "the new content is ${new.length * 100 / old.length}% of the current file (${old.length} -> ${new.length} chars), which looks like a truncated rewrite. " +
            "Use action=replace with find/replace for a small change, or pass allow_shrink=true if you really removed that much."
    }

    /** Keeps a file's trailing newline as it was, so a rewrite never shows up as a change to the last line. */
    fun matchTrailingNewline(old: String?, new: String): String {
        if (old == null) return new
        return when {
            old.endsWith("\n") && !new.endsWith("\n") -> new + "\n"
            !old.endsWith("\n") && new.endsWith("\n") -> new.trimEnd('\n')
            else -> new
        }
    }
}

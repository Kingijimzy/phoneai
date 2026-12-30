package com.phoneai.app

/** Words retyped on the design screen are written back into the page's own source, never the page as scripts left it. */
internal object OrionDesignEdits {
    data class Result(val source: String, val applied: Int, val skipped: Int)

    private fun escape(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** Pure: each (old, new) pair is applied only where the old words occur exactly once in the source. */
    fun apply(source: String, edits: List<Pair<String, String>>): Result {
        var out = source
        var applied = 0
        var skipped = 0
        edits.forEach { (was, now) ->
            val old = was.trim()
            val new = now.trim()
            if (old.isEmpty() || old == new) return@forEach
            val form = listOf(old, escape(old)).distinct().firstOrNull { f -> out.indexOf(f).let { it >= 0 && out.indexOf(f, it + 1) < 0 } }
            if (form == null) skipped++ else { out = out.replace(form, escape(new)); applied++ }
        }
        return Result(out, applied, skipped)
    }
}

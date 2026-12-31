package com.phoneai.app

/** The live call shows words, never tool plumbing: strips shell and tool result blocks so they are never read out as captions. */
internal object OrionCaptionText {
    private val MARKER = Regex("^\\s*\\[(SHELL|TOOL|BROWSER|WORKER|ORION WORKER)[^\\]]*\\]", RegexOption.IGNORE_CASE)

    fun clean(raw: String): String {
        if (raw.isBlank()) return raw
        val kept = ArrayList<String>()
        var skipping = false
        for (line in raw.lines()) {
            if (MARKER.containsMatchIn(line)) { skipping = true; continue }
            // A tool block runs until the next blank line.
            if (skipping) { if (line.isBlank()) skipping = false; continue }
            if (line.trimStart().startsWith("$ ")) continue
            kept += line
        }
        val text = OrionThinkTags.strip(kept.joinToString("\n")).replace(Regex("\\[TASK:[A-Z_]+\\]\\s*"), "").trim()
        return text
    }
}

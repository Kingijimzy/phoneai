package com.phoneai.app

import java.io.File

/**
 * Hermes' "hallucination gate" idea, kept deliberately small: when Orion says it built or saved something at a
 * path in shared storage, the path has to exist. If a write tool ran this turn and a path in the reply is not on
 * disk, the reply is annotated so a made-up location never reaches him as fact. Paths in replies where nothing
 * was written are left alone (they may be future or hypothetical).
 */
internal object OrionPathGate {
    private val pathRx = Regex("/(?:sdcard|storage/emulated/0)/[A-Za-z0-9._/-]+")

    private fun wrote(tools: Collection<String>) = tools.any { t ->
        val n = t.lowercase()
        n.contains("write") || n.contains("save_file") || n.contains("create_file") || n == "show_file"
    }

    /** Pure with an injected existence check. */
    internal fun missing(text: String, tools: Collection<String>, exists: (String) -> Boolean): List<String> {
        if (!wrote(tools)) return emptyList()
        return pathRx.findAll(text).map { it.value.trimEnd('.', '/', '-') }
            .filter { it.count { c -> c == '/' } >= 3 && !it.contains("..") }
            .distinct().filterNot(exists).take(3).toList()
    }

    fun annotate(text: String, tools: Collection<String>, exists: (String) -> Boolean = { File(it).exists() }): String {
        val gone = missing(text, tools, exists)
        if (gone.isEmpty()) return text
        return text.trimEnd() + "\n(Check: I named " + gone.joinToString(", ") + ", but that is not on disk, so treat it as not saved.)"
    }
}

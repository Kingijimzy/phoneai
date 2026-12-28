package com.phoneai.app

/** Files the owner attached are written into the sent line as "▤ name"; this pulls them out so the bubble can show file chips, not raw text. */
internal object OrionSentFiles {
    fun split(text: String): Pair<String, List<String>> {
        val lines = text.lines()
        val names = ArrayList<String>()
        val body = ArrayList<String>()
        for (l in lines) {
            val t = l.trim()
            if (t.startsWith("▤ ") && t.length > 2 && t.length < 160 && !t.contains("saved to", true)) names += t.removePrefix("▤ ").trim() else body += l
        }
        return body.joinToString("\n").trim() to names
    }

    fun extension(name: String): String = name.substringAfterLast('.', "").take(5).uppercase().ifBlank { "FILE" }

    fun size(bytes: Long): String = when {
        bytes <= 0 -> ""
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> "${bytes / 1024} KB"
        else -> "%.1f MB".format(bytes / 1048576.0)
    }
}

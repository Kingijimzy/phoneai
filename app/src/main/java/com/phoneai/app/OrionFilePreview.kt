package com.phoneai.app

internal object OrionFilePreviewKind {
    private val PICTURES = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
    private val TEXT = setOf("txt", "md", "json", "kt", "java", "py", "js", "ts", "css", "html", "xml", "csv", "log", "sh", "yml", "yaml", "toml", "c", "cpp", "h", "gradle")

    fun of(name: String): String = name.substringAfterLast('.', "").lowercase().let {
        when (it) { in PICTURES -> "picture"; in TEXT -> "text"; else -> "other" }
    }
}


package com.phoneai.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * Keeps chat clean: code, files and local previews inside a reply become tappable cards that open the right
 * space (Code Studio editor, file, Orion browser) instead of dumping text into the conversation.
 */
internal object OrionArtifactCards {
    enum class Kind { CODE, FILE, PREVIEW, SITE }
    data class Card(val kind: Kind, val title: String, val target: String, val extra: String = "")

    private val fence = Regex("```([A-Za-z0-9+#._-]*)[ \\t]*\\n?([\\s\\S]*?)(```|$)")
    private val filePath = Regex("/workspace/([A-Za-z0-9._-][A-Za-z0-9._/-]{0,100}\\.[A-Za-z0-9]{1,8})")
    private val sitePath = Regex("(/(?:sdcard|storage/emulated/0)/[^\\s`'\")]*?)/?index\\.html")
    private val dirPath = Regex("(/(?:sdcard|storage/emulated/0)/[A-Za-z0-9._-]+(?:/[A-Za-z0-9._-]+)*)")
    private val localUrl = Regex("https?://(?:127\\.0\\.0\\.1|localhost)(?::\\d{2,5})?(?:/[^\\s)\\]\"'>]*)?")

    fun extract(text: String, hasIndex: (String) -> Boolean = { java.io.File(it, "index.html").isFile }): List<Card> {
        if (text.isBlank()) return emptyList()
        val cards = ArrayList<Card>()
        fence.findAll(text).take(3).forEach { m ->
            val body = m.groupValues[2].trimEnd()
            if (body.isNotBlank()) {
                val lang = m.groupValues[1].lowercase().ifBlank { "text" }
                val lines = body.lines().size
                cards += Card(Kind.CODE, "Code · $lang · $lines line${if (lines == 1) "" else "s"}", body.take(60_000), lang)
            }
        }
        val rest = fence.replace(text, " ")
        // A site is named either by its index.html path or just by its folder ("delivered to /sdcard/.../car-site/").
        val siteDirs = (sitePath.findAll(rest).map { it.groupValues[1] } +
            dirPath.findAll(rest).map { it.groupValues[1] }.filter { !it.substringAfterLast('/').contains('.') && hasIndex(it) })
            .filterNot { it.contains("..") }.distinct().take(2).toList()
        siteDirs.forEach { cards += Card(Kind.SITE, "Open site · " + it.substringAfterLast('/'), it) }
        filePath.findAll(rest).map { it.groupValues[1] }.filterNot { it.contains("..") }.distinct().take(4).forEach {
            cards += Card(Kind.FILE, it.substringAfterLast('/'), it)
        }
        localUrl.findAll(rest).map { it.value.trimEnd('.', ',', ';') }.distinct().take(2).forEach {
            cards += Card(Kind.PREVIEW, "Preview · " + it.removePrefix("http://").removePrefix("https://"), it)
        }
        return cards
    }

    /** Pure: something with a page to look at, which opens in the design view. */
    fun isDesign(card: Card): Boolean = card.kind == Kind.SITE || (card.kind == Kind.FILE && (card.target.endsWith(".html", true) || card.target.endsWith(".htm", true)))

    /** Opens the space a card belongs to. */
    fun open(c: android.content.Context, card: Card, popup: Boolean = true) {
        if (popup && isDesign(card)) {
            val file = if (card.kind == Kind.SITE) java.io.File(card.target, "index.html") else java.io.File(ShellRunner.workspace(c), card.target)
            if (file.isFile) {
                runCatching { c.startActivity(android.content.Intent(c, OrionDesignActivity::class.java).putExtra(OrionDesignActivity.EXTRA_FILE, file.path).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                return
            }
        }
        if (popup && OrionPopup.enabled) {
            val shown = when (card.kind) {
                Kind.PREVIEW -> OrionPopup.Content(card.title.removePrefix("Preview · "), url = card.target)
                Kind.SITE -> runCatching { OrionSiteServer.urlFor(java.io.File(card.target)) }.getOrNull()?.let { OrionPopup.Content(card.title.removePrefix("Open site · "), url = it) }
                Kind.CODE -> OrionPopup.Content(card.title, text = card.target)
                Kind.FILE -> OrionPopup.forFile(c, card.target)?.let { it.copy(fullOpen = { open(c, card, popup = false) }) }
            }
            if (shown != null) { OrionPopup.show(shown); return }
        }
        val intent = when (card.kind) {
            Kind.CODE -> android.content.Intent(c, CodeSpaceActivity::class.java).putExtra("snippet", card.target).putExtra("lang", card.extra)
            Kind.FILE -> android.content.Intent(c, CodeSpaceActivity::class.java).putExtra("file", card.target)
            Kind.PREVIEW -> android.content.Intent(c, BrowserActivity::class.java).putExtra(BrowserActivity.EXTRA_URL, card.target)
            Kind.SITE -> {
                val root = java.io.File(card.target)
                val url = runCatching { OrionSiteServer.urlFor(root) }.getOrNull() ?: return
                android.content.Intent(c, BrowserActivity::class.java).putExtra(BrowserActivity.EXTRA_URL, url)
            }
        }
        runCatching { c.startActivity(intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

package com.phoneai.app

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.ClickableText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** A reply drawn as it is meant to be read: prose, real tables, and pictures inline, the way ChatGPT lays them out. */
@Composable
internal fun OrionRichText(
    markdown: String,
    onOpenBrowser: (String?) -> Unit,
    onTap: () -> Unit,
    maxLines: Int = Int.MAX_VALUE
) {
    val segments = remember(markdown) { OrionMarkdownSegments.split(markdown) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        segments.forEach { seg ->
            when (seg) {
                is OrionMarkdownSegments.Seg.Text -> {
                    val blocks = remember(seg.md) { OrionListBlocks.split(seg.md) }
                    blocks.forEach { block ->
                        val formatted = remember(block.text) { formatOrionMarkdown(block.text) }
                        val body: @Composable (Modifier) -> Unit = { m ->
                            ClickableText(
                                text = formatted,
                                modifier = m,
                                maxLines = if (segments.size == 1 && blocks.size == 1) maxLines else Int.MAX_VALUE,
                                style = TextStyle(color = OrionUiPalette.text, fontSize = 15.sp, lineHeight = 25.sp),
                                onClick = { offset ->
                                    val url = formatted.getStringAnnotations("URL", offset, (offset + 1).coerceAtMost(formatted.length)).firstOrNull()?.item
                                    if (url != null && (url.startsWith("https://") || url.startsWith("http://"))) onOpenBrowser(url) else onTap()
                                }
                            )
                        }
                        if (block.marker == null) body(Modifier)
                        else Row(Modifier.padding(start = (6 + block.depth * 18).dp)) {
                            Text(block.marker, color = OrionUiPalette.text, fontSize = 15.sp, lineHeight = 25.sp, modifier = Modifier.width(24.dp))
                            body(Modifier.weight(1f))
                        }
                    }
                }
                is OrionMarkdownSegments.Seg.Table -> OrionTableView(seg)
                is OrionMarkdownSegments.Seg.Stat -> OrionStatBox(seg)
                is OrionMarkdownSegments.Seg.Image -> {
                    var viewing by remember(seg.url) { mutableStateOf(false) }
                    val uri = remember(seg.url) { if (seg.url.startsWith("/")) Uri.fromFile(java.io.File(seg.url)) else Uri.parse(seg.url) }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                            OrionImageCard(uri, maxWidth = maxWidth, maxHeight = 460.dp, onClick = { viewing = true })
                        }
                        if (seg.alt.isNotBlank()) Text(seg.alt, color = OrionUiPalette.muted, fontSize = 12.sp)
                    }
                    if (viewing) OrionImageViewer(uri, onDismiss = { viewing = false })
                }
            }
        }
    }
}

/** Header, hairline dividers, no outer box. Up to four columns share the width and wrap; more scroll sideways. */
@Composable
internal fun OrionTableView(table: OrionMarkdownSegments.Seg.Table) {
    val columns = table.header.size
    // Three or more columns with sentences in them are unreadable squeezed to the screen: give each a real width and scroll.
    val roomy = remember(table) { OrionTableLayout.widths(table.header, table.rows) }
    val wide = roomy != null
    val weights = remember(table) { OrionTableWidths.weights(table.header, table.rows) }
    val rule = OrionUiPalette.border
    if (remember(table) { OrionTableShape.stacked(table.header, table.rows) }) {
        OrionRecordList(table.header, table.rows)
        return
    }
    val numbered = remember(table) { OrionTableShape.indexColumn(table.header, table.rows) }
    @Composable fun cells(values: List<String>, header: Boolean) {
        Row(Modifier.padding(vertical = 13.dp), verticalAlignment = androidx.compose.ui.Alignment.Top) {
            values.forEachIndexed { i, cell ->
                val cellModifier = if (roomy != null) Modifier.width(roomy.getOrElse(i) { 150 }.dp) else if (numbered && i == 0) Modifier.width(34.dp) else Modifier.weight(weights.getOrElse(i) { 10f })
                val tone = if (header || i == 0) null else OrionStatusWords.tone(cell)
                Box(cellModifier.padding(end = 12.dp)) {
                    if (tone == null) Text(
                        remember(cell) { formatOrionMarkdown(cell) },
                        color = OrionUiPalette.text, fontSize = 14.sp, lineHeight = 21.sp,
                        fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal
                    ) else {
                        val color = when (tone) {
                            OrionStatusWords.Tone.GOOD -> OrionUiPalette.success
                            OrionStatusWords.Tone.WARN -> OrionUiPalette.warning
                            OrionStatusWords.Tone.BAD -> OrionUiPalette.danger
                        }
                        Text(cell.replace("*", "").trim(), color = color, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                            modifier = Modifier.background(color.copy(alpha = .13f), androidx.compose.foundation.shape.RoundedCornerShape(50)).padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
            }
        }
    }
    @Composable fun line() = Box((if (roomy != null) Modifier.width(roomy.sum().dp) else Modifier.fillMaxWidth()).height(1.dp).background(rule))
    Box(Modifier.fillMaxWidth().then(if (wide) Modifier.horizontalScroll(rememberScrollState()) else Modifier)) {
        Column(if (wide) Modifier else Modifier.fillMaxWidth()) {
            cells(table.header, true)
            line()
            table.rows.forEachIndexed { index, row ->
                cells(row, false)
                if (index < table.rows.lastIndex) line()
            }
        }
    }
}

/** Decides how a table fits a phone. */
internal object OrionTableShape {
    private const val LONG = 48

    /** A first column that only numbers the rows. */
    fun indexColumn(header: List<String>, rows: List<List<String>>): Boolean =
        header.size > 1 && rows.isNotEmpty() && rows.all { r -> r.firstOrNull().orEmpty().replace("*", "").trim().trimEnd('.').let { it.isNotEmpty() && it.length <= 3 && it.all(Char::isDigit) } }

    /** Sentences squeezed into columns are unreadable, so two or more text columns with long cells stack. */
    fun stacked(header: List<String>, rows: List<List<String>>): Boolean {
        val skip = if (indexColumn(header, rows)) 1 else 0
        return header.size - skip >= 2 && rows.any { r -> r.drop(skip).any { it.length > LONG } }
    }
}

/** Each row as its own short block: what it is, then every other column under its name. */
@Composable
private fun OrionRecordList(header: List<String>, rows: List<List<String>>) {
    val skip = if (OrionTableShape.indexColumn(header, rows)) 1 else 0
    Column(Modifier.fillMaxWidth()) {
        rows.forEachIndexed { index, row ->
            if (index > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(OrionUiPalette.border))
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
                Text(if (skip == 1) row.first().replace("*", "").trim().trimEnd('.') else (index + 1).toString(),
                    color = OrionUiPalette.accent, fontSize = 15.sp, fontWeight = FontWeight.Bold, lineHeight = 23.sp,
                    modifier = Modifier.width(28.dp))
                Column(Modifier.weight(1f)) {
                    Text(remember(row) { formatOrionMarkdown(row.getOrElse(skip) { "" }) },
                        color = OrionUiPalette.text, fontSize = 15.sp, lineHeight = 23.sp)
                    for (i in skip + 1 until header.size) {
                        val value = row.getOrElse(i) { "" }
                        if (value.isBlank()) continue
                        Text(header[i].replace("*", "").trim(), color = OrionUiPalette.muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 9.dp, bottom = 1.dp))
                        Text(remember(value) { formatOrionMarkdown(value) }, color = OrionUiPalette.secondaryText, fontSize = 15.sp, lineHeight = 23.sp)
                    }
                }
            }
        }
    }
}

/** A cell that is only a verdict ("Proven", "Current blocker") reads faster as a coloured pill. */
internal object OrionStatusWords {
    enum class Tone { GOOD, WARN, BAD }

    private val GOOD = setOf("done", "passed", "pass", "working", "works", "proven", "tested", "reached", "complete", "completed", "verified", "fixed", "yes", "ready", "live")
    private val WARN = setOf("partial", "partially working", "current blocker", "blocker", "in progress", "pending", "early", "incomplete", "partly")
    private val BAD = setOf("failed", "fail", "broken", "blocked", "error", "crashed")

    fun tone(cell: String): Tone? = cell.replace("*", "").trim().trimEnd('.').lowercase().let {
        when (it) { in GOOD -> Tone.GOOD; in WARN -> Tone.WARN; in BAD -> Tone.BAD; else -> null }
    }
}

/** The boxed stat: an optional short headline figure, then one tidy line per label and value; long pairs stack. */
@Composable
internal fun OrionStatBox(stat: OrionMarkdownSegments.Seg.Stat) {
    Column(
        Modifier.fillMaxWidth().orionEnter(20f, "stat:" + stat.hashCode()).padding(vertical = 4.dp)
    ) {
        if (stat.big.isNotBlank()) Text(remember(stat.big) { formatOrionMarkdown(stat.big) }, color = OrionUiPalette.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, lineHeight = 32.sp)
        if (stat.caption.isNotBlank()) Text(remember(stat.caption) { formatOrionMarkdown(stat.caption) }, color = OrionUiPalette.muted, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.padding(top = 2.dp))
        stat.rows.forEachIndexed { index, (label, value) ->
            val divided = index > 0 || stat.big.isNotBlank() || stat.caption.isNotBlank()
            if (divided) Box(Modifier.fillMaxWidth().padding(vertical = 8.dp).height(1.dp).background(OrionUiPalette.border))
            val shownLabel = remember(label) { formatOrionMarkdown(label) }
            val shownValue = remember(value) { formatOrionMarkdown(value) }
            if (shownLabel.length + shownValue.length <= 36) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text(shownLabel, color = OrionUiPalette.muted, fontSize = 13.sp, modifier = Modifier.weight(1f).padding(end = 10.dp))
                    Text(shownValue, color = OrionUiPalette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            } else {
                Text(shownLabel, color = OrionUiPalette.muted, fontSize = 12.sp)
                Text(shownValue, color = OrionUiPalette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, lineHeight = 20.sp, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

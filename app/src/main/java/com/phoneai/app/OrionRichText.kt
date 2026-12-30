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
                    val formatted = remember(seg.md) { formatOrionMarkdown(seg.md) }
                    ClickableText(
                        text = formatted,
                        maxLines = if (segments.size == 1) maxLines else Int.MAX_VALUE,
                        style = TextStyle(color = OrionUiPalette.text, fontSize = 15.sp, lineHeight = 25.sp),
                        onClick = { offset ->
                            val url = formatted.getStringAnnotations("URL", offset, (offset + 1).coerceAtMost(formatted.length)).firstOrNull()?.item
                            if (url != null && (url.startsWith("https://") || url.startsWith("http://"))) onOpenBrowser(url) else onTap()
                        }
                    )
                }
                is OrionMarkdownSegments.Seg.Table -> OrionTableView(seg)
                is OrionMarkdownSegments.Seg.Stat -> OrionStatBox(seg)
                is OrionMarkdownSegments.Seg.Image -> {
                    var viewing by remember(seg.url) { mutableStateOf(false) }
                    val uri = remember(seg.url) { if (seg.url.startsWith("/")) Uri.fromFile(java.io.File(seg.url)) else Uri.parse(seg.url) }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        OrionImageCard(uri, maxWidth = 360.dp, maxHeight = 420.dp, onClick = { viewing = true })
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
    val wide = columns > 4
    val cellWidth = 132.dp
    @Composable fun cells(values: List<String>, header: Boolean) {
        Row(Modifier.padding(top = if (header) 0.dp else 9.dp, bottom = if (header) 8.dp else 0.dp)) {
            values.forEachIndexed { i, cell ->
                val cellModifier = if (wide) Modifier.width(cellWidth) else Modifier.weight(if (i == 0 && columns > 2) 0.9f else 1f)
                Text(
                    remember(cell) { formatOrionMarkdown(cell) },
                    color = OrionUiPalette.text, fontSize = 13.sp, lineHeight = 19.sp,
                    fontWeight = if (header) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = cellModifier.padding(end = 12.dp)
                )
            }
        }
    }
    Box(Modifier.fillMaxWidth().orionGlass(RoundedCornerShape(18.dp)).then(if (wide) Modifier.horizontalScroll(rememberScrollState()) else Modifier).padding(horizontal = 14.dp, vertical = 12.dp)) {
        Column(if (wide) Modifier else Modifier.fillMaxWidth()) {
            cells(table.header, true)
            Box((if (wide) Modifier.width(cellWidth * columns) else Modifier.fillMaxWidth()).height(1.dp).background(OrionUiPalette.border))
            table.rows.forEach { cells(it, false) }
        }
    }
}

/** The boxed stat: an optional short headline figure, then one tidy line per label and value; long pairs stack. */
@Composable
internal fun OrionStatBox(stat: OrionMarkdownSegments.Seg.Stat) {
    Column(
        Modifier.fillMaxWidth().orionEnter(20f, "stat:" + stat.hashCode()).orionGlass(RoundedCornerShape(20.dp)).padding(horizontal = 14.dp, vertical = 12.dp)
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

package com.phoneai.app

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * The model's own reasoning, when the provider streams it (reasoning_content), kept for the current run so the owner
 * can watch it think. It lives in memory only and is replaced by the next run.
 */
internal object OrionThoughts {
    private const val MAX_CHARS = 6000
    var text by mutableStateOf("")
        private set
    @Volatile private var runKey = 0

    /** Pure: append a chunk and keep only the most recent MAX_CHARS, cut at a clean boundary. */
    fun fold(current: String, chunk: String, max: Int = MAX_CHARS): String {
        val joined = current + chunk
        if (joined.length <= max) return joined
        val tail = joined.takeLast(max)
        val cut = tail.indexOf('\n').takeIf { it in 0..400 } ?: 0
        return tail.substring(cut).trimStart()
    }

    /** Pure: the last [n] non-blank lines, for the compact live view. */
    fun lastLines(text: String, n: Int): String = text.lines().filter { it.isNotBlank() }.takeLast(n).joinToString("\n")

    fun append(chunk: String, key: Int = System.identityHashCode(OrionEntityLoop.live)) {
        if (chunk.isEmpty()) return
        synchronized(this) {
            if (key != runKey) { runKey = key; text = "" }
            text = fold(text, chunk)
        }
    }
}

@Composable
internal fun OrionThoughtsPanel(busy: Boolean) {
    val thoughts = OrionThoughts.text
    if (thoughts.isBlank()) return
    var open by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(14.dp)).background(OrionUiPalette.raised).clickable { open = !open }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (busy) "Thinking…" else "Thought process", color = OrionUiPalette.secondaryText, fontSize = 13.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = OrionUiPalette.muted, modifier = Modifier.size(16.dp))
        }
        val shown = if (open) thoughts else if (busy) OrionThoughts.lastLines(thoughts, 4) else ""
        if (shown.isNotBlank()) Text(shown, color = OrionUiPalette.muted, fontSize = 13.sp, lineHeight = 19.sp, fontStyle = FontStyle.Italic, modifier = Modifier.padding(horizontal = 4.dp))
    }
}

package com.phoneai.app

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

    private val ARG_HINT = Regex(""""(?:command|query|q|code|path|url|file|name|task|prompt|text|op)"\s*:\s*"((?:[^"\\]|\\.)*)""")

    /** Pure: a tool's JSON arguments become one short human hint ("du -a /sdcard/Download"), never raw braces. */
    fun humanArgs(raw: String): String {
        val rest = raw.trim()
        if (!rest.startsWith("{")) return rest.take(90)
        val hint = ARG_HINT.find(rest)?.groupValues?.get(1) ?: return ""
        return hint.replace("\\/", "/").replace("\\n", " ").replace("\\\"", "\"").replace(Regex("\\s+"), " ").trim().take(80)
    }

    /** Pure: decision lines like "◆ USING: shell {...}" read as "Using shell · du -a /sdcard/Download"; a line glued to a sentence is split off first. */
    fun tidy(text: String): String = text.replace(Regex("(?<=\\S)◆"), "\n◆").lines().joinToString("\n") { line ->
        val m = Regex("^◆ ([A-Z][A-Z _]*): ?(.*)$").find(line)
        if (m != null) {
            val kind = m.groupValues[1].lowercase().replaceFirstChar { it.uppercase() }
            val tool = Regex("^([A-Za-z_][\\w.-]*)\\s*(\\{.*)?$").find(m.groupValues[2])
            if (tool != null && tool.groupValues[2].isNotEmpty()) {
                val hint = humanArgs(tool.groupValues[2])
                kind + " " + tool.groupValues[1] + if (hint.isNotBlank()) " · $hint" else ""
            } else kind + " · " + m.groupValues[2]
        } else {
            // the activity echo "Using · shell {...}" shows the same way
            val e = Regex("^Using · ([A-Za-z_][\\w.-]*)\\s+(\\{.*)$").find(line)
            if (e != null) { val hint = humanArgs(e.groupValues[2]); "Using ${e.groupValues[1]}" + if (hint.isNotBlank()) " · $hint" else "" } else line
        }
    }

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
    if (thoughts.isBlank() && !busy) return
    var open by remember { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 90f else 0f, label = "thoughts-chevron")
    Column(Modifier.fillMaxWidth().animateContentSize().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.clickable { open = !open }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val pulse by rememberInfiniteTransition(label = "thinking-sparkle").animateFloat(0.45f, 1f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "sparkle")
            Icon(Icons.Rounded.AutoAwesome, null, tint = Color(0xFF9B91F2), modifier = Modifier.size(15.dp).alpha(if (busy) pulse else 1f))
            Text(if (busy) "Thinking" else "Thought process", color = OrionUiPalette.secondaryText, fontSize = 14.sp)
            Icon(Icons.Rounded.ChevronRight, null, tint = OrionUiPalette.muted, modifier = Modifier.size(16.dp).rotate(turn))
        }
        // Closed by default, like a chat app: the live reasoning only shows when you open the row.
        if (open && thoughts.isNotBlank()) Text(OrionThoughts.tidy(thoughts), color = OrionUiPalette.muted, fontSize = 13.sp, lineHeight = 19.sp, modifier = Modifier.padding(start = 21.dp))
    }
}

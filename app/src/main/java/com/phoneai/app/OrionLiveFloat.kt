package com.phoneai.app

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.shape.RoundedCornerShape
import kotlin.math.roundToInt

/** What the floating card shows for one running step: a few trailing output lines, never raw dumps. */
internal object OrionLiveFloatPolicy {
    fun tail(output: String, lines: Int = 4, width: Int = 52): List<String> =
        output.lineSequence().map { it.trimEnd() }.filter { it.isNotBlank() }.toList().takeLast(lines).map { it.take(width) }

    private val writeTools = setOf("dev_write", "workspace_write", "save_file", "devspace")

    /** For file-writing steps: the path and the last lines of the code being written, read from the step's arguments. */
    fun codePreview(step: OrionRunLog.Step, lines: Int = 5): Pair<String, List<String>>? {
        if (step.tool !in writeTools) return null
        val path = Regex("\"(?:path|file|name)\"\\s*:\\s*\"([^\"]{1,80})\"").find(step.args)?.groupValues?.get(1) ?: return null
        val raw = Regex("\"(?:content|code|text)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)").find(step.args)?.groupValues?.get(1).orEmpty()
        val code = raw.replace("\\n", "\n").replace("\\t", "  ").replace("\\\"", "\"")
        return path to tail(code, lines)
    }

    /** The page being written so far, when the step writes HTML; rendered live in the dock. */
    fun htmlPreview(step: OrionRunLog.Step): String? {
        if (step.tool !in writeTools) return null
        val path = Regex("\"(?:path|file|name)\"\\s*:\\s*\"([^\"]{1,80})\"").find(step.args)?.groupValues?.get(1) ?: return null
        if (!path.endsWith(".html", true) && !path.endsWith(".htm", true)) return null
        val raw = Regex("\"(?:content|code|text)\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)").find(step.args)?.groupValues?.get(1).orEmpty()
        if (raw.length < 40) return null
        return raw.replace(Regex("\\\\u([0-9a-fA-F]{4})")) { it.groupValues[1].toInt(16).toChar().toString() }
            .replace("\\n", "\n").replace("\\t", "  ").replace("\\\"", "\"").replace("\\/", "/").replace("\\\\", "\\")
    }

    fun headline(step: OrionRunLog.Step): String = step.title.ifBlank { step.tool }.replace(Regex("\\s+"), " ").take(40)
}

/** Floating bar above the composer: a tiny live thumbnail of what is being written or run, the step title, and n/m. Tap for the full run. */
@Composable
internal fun OrionLiveDock(busy: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val run = OrionRunLog.currentRun()
    val step = run.lastOrNull { it.status == OrionRunLog.Status.RUNNING } ?: run.lastOrNull() ?: return
    if (!busy) return
    val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "dock-pulse").animateFloat(
        initialValue = 0.35f, targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(900), androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "dock-pulse-alpha"
    )
    val shape = RoundedCornerShape(16.dp)
    val preview = OrionLiveFloatPolicy.codePreview(step, lines = 4)
    val thumb = preview?.second ?: OrionLiveFloatPolicy.tail(step.output, lines = 4, width = 30)
    val (done, total, _) = OrionRunLog.progress(run)
    val html = OrionLiveFloatPolicy.htmlPreview(step)
    var open by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf("") }
    LaunchedEffect((html?.length ?: 0) / 300, html == null) { if (html != null) shown = html }
    Column(
        modifier.fillMaxWidth().padding(bottom = 8.dp).clip(shape).background(OrionUiPalette.panel)
            .border(1.dp, OrionUiPalette.borderStrong, shape).animateContentSize().clickable { if (html != null) open = !open else onOpen() }.padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
    if (html != null && open) {
        Box(Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(10.dp))) { OrionLivePage(shown, Modifier.fillMaxSize()) }
    }
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        if (html != null) {
            Box(Modifier.width(64.dp).height(42.dp).clip(RoundedCornerShape(8.dp))) { OrionLivePage(shown, Modifier.fillMaxSize()) }
        } else
        Column(
            Modifier.width(64.dp).height(42.dp).clip(RoundedCornerShape(8.dp)).background(OrionUiPalette.background).padding(4.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            val shownLines = if (thumb.isEmpty()) listOf("$ " + step.tool) else thumb
            shownLines.forEach { Text(it, color = OrionUiPalette.text.copy(alpha = .75f), fontSize = 5.sp, lineHeight = 7.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Clip) }
        }
        val running = step.status == OrionRunLog.Status.RUNNING
        Text(if (running) "●" else if (step.status == OrionRunLog.Status.FAILED) "!" else "✓",
            color = OrionUiPalette.accent.copy(alpha = if (running) pulse else 1f), fontSize = 13.sp, fontWeight = FontWeight.Bold)
        Text(preview?.let { "Writing " + it.first.substringAfterLast('/') } ?: OrionLiveFloatPolicy.headline(step), color = OrionUiPalette.text, fontSize = 13.sp,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("${minOf(done + if (running) 1 else 0, total)}/$total", color = OrionUiPalette.muted, fontSize = 11.sp, modifier = Modifier.padding(end = 6.dp))
    }
    }
}

/** A tiny live render of the HTML being written. Touch is ignored; the page scales to fit. */
@Composable
internal fun OrionLivePage(html: String, modifier: Modifier = Modifier) {
    androidx.compose.ui.viewinterop.AndroidView(
        modifier = modifier,
        factory = { c ->
            android.webkit.WebView(c).apply {
                settings.javaScriptEnabled = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.allowFileAccess = false
                setBackgroundColor(0xFF000000.toInt())
                setOnTouchListener { _, _ -> true }
            }
        },
        update = { w ->
            if (html.isNotBlank() && w.tag != html) {
                w.tag = html
                w.loadDataWithBaseURL("https://preview.local/", html, "text/html", "utf-8", null)
            }
        }
    )
}

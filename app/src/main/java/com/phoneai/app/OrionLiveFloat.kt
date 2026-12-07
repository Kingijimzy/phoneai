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
import kotlinx.coroutines.delay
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
    /** How long the live window stays after Orion stops, so a finished render can still be looked at. */
    const val LINGER_MS = 8_000L

    fun tail(output: String, lines: Int = 4, width: Int = 52): List<String> =
        OrionEvidenceText.strip(OrionEvidenceText.unwrap(output)).lineSequence().map { it.trimEnd() }.filter { it.isNotBlank() }.toList().takeLast(lines).map { it.take(width) }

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

    private val shellTools = setOf("dev_shell", "shell", "termux_command", "python_exec", "dev_python", "devspace")

    /** Pure: a dev server Orion just started on this phone ("Serving HTTP on 0.0.0.0 port 8000", "Local: http://localhost:5173/"). */
    fun siteFromOutput(tool: String, output: String): String? {
        if (tool !in shellTools) return null
        Regex("https?://(?:localhost|127\\.0\\.0\\.1):(\\d{2,5})").find(output)?.let { return "http://localhost:" + it.groupValues[1] + "/" }
        Regex("Serving HTTP on \\S+ port (\\d{2,5})").find(output)?.let { return "http://localhost:" + it.groupValues[1] + "/" }
        return null
    }

    fun siteUrl(step: OrionRunLog.Step): String? = siteFromOutput(step.tool, step.output)

    fun headline(step: OrionRunLog.Step): String = step.title.ifBlank { step.tool }.replace(Regex("\\s+"), " ").take(40)
}

/** A floating, draggable window over the chat that renders what Orion is doing live: the page being built, the code, or the command output. */
@Composable
internal fun OrionLiveDock(busy: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val run = OrionRunLog.currentRun()
    val step = run.lastOrNull { it.status == OrionRunLog.Status.RUNNING } ?: run.lastOrNull()
    val runKey = run.firstOrNull()?.id ?: 0L
    var closedRun by remember { mutableLongStateOf(-1L) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var big by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf("") }
    val site = step?.let { OrionLiveFloatPolicy.siteUrl(it) }
    var shownSite by remember { mutableStateOf("") }
    var sitePinnedRun by remember { mutableLongStateOf(-1L) }
    LaunchedEffect(site) { if (site != null) { shownSite = site; sitePinnedRun = runKey } }
    val html = step?.let { OrionLiveFloatPolicy.htmlPreview(it) }
    // The last page being written stays rendered for the whole run: the next tool call must not make it vanish.
    var pinnedRun by remember { mutableLongStateOf(-1L) }
    LaunchedEffect((html?.length ?: 0) / 300, html == null) {
        if (html != null) { shown = html; pinnedRun = runKey }
    }
    // The window also lingers briefly after a run, and across the gaps between rounds when busy flickers off.
    var alive by remember { mutableStateOf(false) }
    LaunchedEffect(busy, runKey) {
        if (busy) alive = true else { delay(OrionLiveFloatPolicy.LINGER_MS); alive = false }
    }
    if (step == null || !(busy || alive) || closedRun == runKey) return
    val page = if (html != null) shown else if (pinnedRun == runKey && shown.isNotBlank()) shown else null
    val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "dock-pulse").animateFloat(
        initialValue = 0.35f, targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(900), androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "dock-pulse-alpha"
    )
    val shape = RoundedCornerShape(18.dp)
    val preview = OrionLiveFloatPolicy.codePreview(step, lines = if (big) 12 else 6)
    val lines = preview?.second ?: OrionLiveFloatPolicy.tail(step.output, lines = if (big) 12 else 6, width = 44)
    val (done, total, _) = OrionRunLog.progress(run)
    val running = step.status == OrionRunLog.Status.RUNNING
    val title = preview?.let { "Writing " + it.first.substringAfterLast('/') } ?: OrionLiveFloatPolicy.headline(step)
    Column(
        modifier.padding(12.dp).offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
            .width(if (big) 340.dp else 250.dp).clip(shape).background(OrionUiPalette.panel)
            .border(1.dp, OrionUiPalette.borderStrong, shape)
            .pointerInput(Unit) { detectDragGestures { change, drag -> change.consume(); offset += drag } }
            .animateContentSize().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(if (running) "●" else if (step.status == OrionRunLog.Status.FAILED) "!" else "✓",
                color = OrionUiPalette.accent.copy(alpha = if (running) pulse else 1f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(title, color = OrionUiPalette.text, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(if (big) "⤡" else "⤢", color = OrionUiPalette.muted, fontSize = 15.sp, modifier = Modifier.clickable { big = !big }.padding(horizontal = 6.dp))
            Text("✕", color = OrionUiPalette.muted, fontSize = 14.sp, modifier = Modifier.clickable { closedRun = runKey }.padding(horizontal = 6.dp))
        }
        val liveSite = if (page == null) (site ?: shownSite.takeIf { it.isNotBlank() && sitePinnedRun == runKey }) else null
        if (page != null) {
            Box(Modifier.fillMaxWidth().height(if (big) 300.dp else 150.dp).clip(RoundedCornerShape(10.dp))) { OrionLivePage(page, Modifier.fillMaxSize()) }
        } else if (liveSite != null) {
            Box(Modifier.fillMaxWidth().height(if (big) 300.dp else 150.dp).clip(RoundedCornerShape(10.dp))) { OrionLivePage("", Modifier.fillMaxSize(), url = liveSite) }
        } else Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.background).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            val rows = if (lines.isEmpty()) listOf("$ " + step.tool) else lines
            rows.forEach { Text(it, color = OrionUiPalette.text.copy(alpha = .8f), fontSize = 10.sp, lineHeight = 14.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Clip) }
        }
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text("${minOf(done + if (running) 1 else 0, total)}/$total", color = OrionUiPalette.muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text("Details", color = OrionUiPalette.secondaryText, fontSize = 11.sp, modifier = Modifier.clickable(onClick = onOpen).padding(4.dp))
        }
    }
}

/** A tiny live render of the HTML being written. Touch is ignored; the page scales to fit. */
@Composable
internal fun OrionLivePage(html: String, modifier: Modifier = Modifier, url: String? = null) {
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
            if (url != null) {
                if (w.tag != url) { w.tag = url; w.webViewClient = android.webkit.WebViewClient(); w.loadUrl(url) }
            } else if (html.isNotBlank() && w.tag != html) {
                w.tag = html
                w.loadDataWithBaseURL("https://preview.local/", html, "text/html", "utf-8", null)
            }
        }
    )
}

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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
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

    /** Keeps a dragged dock fully on screen. It sits bottom-end with [pad] around it, so 0 is home and the minimum is the far corner. */
    fun clampOffset(x: Float, y: Float, screenW: Float, screenH: Float, w: Float, h: Float, pad: Float): Pair<Float, Float> {
        val minX = -(screenW - w - 2 * pad).coerceAtLeast(0f)
        val minY = -(screenH - h - 2 * pad).coerceAtLeast(0f)
        return x.coerceIn(minX, 0f) to y.coerceIn(minY, 0f)
    }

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
    if (step == null || !(busy || alive || OrionWorkers.runningCount() > 0) || closedRun == runKey) return
    val page = if (html != null) shown else if (pinnedRun == runKey && shown.isNotBlank()) shown else null
    val pulse by androidx.compose.animation.core.rememberInfiniteTransition(label = "dock-pulse").animateFloat(
        initialValue = 0.35f, targetValue = 1f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            androidx.compose.animation.core.tween(900), androidx.compose.animation.core.RepeatMode.Reverse
        ),
        label = "dock-pulse-alpha"
    )
    val appCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
    var frame by remember { mutableStateOf<androidx.compose.ui.graphics.ImageBitmap?>(null) }
    var frameLabel by remember { mutableStateOf("") }
    LaunchedEffect(busy, alive) {
        val ws = ShellRunner.workspace(appCtx)
        OrionLiveFrames.ensureHelper(ws)
        var lastStamp = 0L
        while (true) {
            OrionVisibility.awaitForeground()
            val f = withContext(Dispatchers.IO) { OrionLiveFrames.newest(ws) }
            if (f == null) { frame = null; frameLabel = "" }
            else if (f.lastModified() != lastStamp) {
                lastStamp = f.lastModified()
                val bmp = withContext(Dispatchers.IO) { runCatching { android.graphics.BitmapFactory.decodeFile(f.path)?.asImageBitmap() }.getOrNull() }
                if (bmp != null) { frame = bmp; frameLabel = f.name }
            }
            delay(if (f != null) OrionLiveFrames.POLL_MS else OrionLiveFrames.IDLE_POLL_MS)
        }
    }
    // While a side-screen (virtual display) step runs, grab a frame about every 1.5 s so it can be watched live.
    val sideRunning = step.status == OrionRunLog.Status.RUNNING && (step.args.contains("side_screen") || step.tool.contains("side_screen"))
    LaunchedEffect(sideRunning) {
        while (sideRunning) {
            OrionVisibility.awaitForeground()
            withContext(Dispatchers.IO) {
                runCatching {
                    val res = OrionShizukuBridge.execute(appCtx, "side_shot", "")
                    if (res.startsWith("jpg:")) {
                        OrionLiveFrames.publish(ShellRunner.workspace(appCtx), android.util.Base64.decode(res.removePrefix("jpg:"), android.util.Base64.DEFAULT))
                    }
                }
            }
            delay(1500L)
        }
    }
    var stageOpen by remember { mutableStateOf(false) }
    // The pulse colour follows Orion's appraisal: alert red, strained amber, engaged cyan, calm silver.
    val moodName = remember(runKey) { runCatching { OrionAppraisal.current(appCtx)?.mood()?.name }.getOrNull() }
    val moodColor = when (moodName) {
        "ALERT" -> androidx.compose.ui.graphics.Color(0xFFF87171)
        "STRAINED" -> androidx.compose.ui.graphics.Color(0xFFFBBF24)
        "ENGAGED" -> OrionStageStyle.cyan
        else -> OrionUiPalette.accent
    }
    val shape = RoundedCornerShape(18.dp)
    val cfg = androidx.compose.ui.platform.LocalConfiguration.current
    val density = androidx.compose.ui.platform.LocalDensity.current
    val screenWpx = with(density) { cfg.screenWidthDp.dp.toPx() }
    val screenHpx = with(density) { cfg.screenHeightDp.dp.toPx() }
    val padPx = with(density) { 12.dp.toPx() }
    var sizePx by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    // Re-seat the window whenever its size changes (expand, shrink, rotate) so it can never sit past the screen edge.
    LaunchedEffect(sizePx, big, screenWpx, screenHpx) {
        val c = OrionLiveFloatPolicy.clampOffset(offset.x, offset.y, screenWpx, screenHpx, sizePx.width.toFloat(), sizePx.height.toFloat(), padPx)
        if (c.first != offset.x || c.second != offset.y) offset = Offset(c.first, c.second)
    }
    val dockWidthDp = if (big) minOf(340f, cfg.screenWidthDp - 24f) else minOf(210f, cfg.screenWidthDp * 0.62f)
    val previewHeight = if (big) 260.dp else 104.dp
    val previewLines = if (big) 10 else 4
    val preview = OrionLiveFloatPolicy.codePreview(step, lines = previewLines)
    val lines = preview?.second ?: OrionLiveFloatPolicy.tail(step.output, lines = previewLines, width = 40)
    val (done, total, _) = OrionRunLog.progress(run)
    val running = step.status == OrionRunLog.Status.RUNNING
    val title = preview?.let { "Writing " + it.first.substringAfterLast('/') } ?: OrionLiveFloatPolicy.headline(step)
    Column(
        modifier.padding(12.dp).offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
            .width(dockWidthDp.dp).clip(shape).background(androidx.compose.ui.graphics.Color(0xFF121418))
            .softEdge(shape)
            .androidx_onSize { sizePx = it }
            .pointerInput(Unit) {
                detectDragGestures { change, drag ->
                    change.consume()
                    val moved = offset + drag
                    val c = OrionLiveFloatPolicy.clampOffset(moved.x, moved.y, screenWpx, screenHpx, sizePx.width.toFloat(), sizePx.height.toFloat(), padPx)
                    offset = Offset(c.first, c.second)
                }
            }
            .animateContentSize().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Text(if (running) "●" else if (step.status == OrionRunLog.Status.FAILED) "!" else "✓",
                color = moodColor.copy(alpha = if (running) pulse else 1f), fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(title, color = OrionUiPalette.text, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(if (big) "⤡" else "⤢", color = OrionUiPalette.muted, fontSize = 15.sp, modifier = Modifier.clickable { big = !big }.padding(horizontal = 6.dp))
            Text("✕", color = OrionUiPalette.muted, fontSize = 14.sp, modifier = Modifier.clickable { closedRun = runKey }.padding(horizontal = 6.dp))
        }
        val liveSite = if (page == null) (site ?: shownSite.takeIf { it.isNotBlank() && sitePinnedRun == runKey }) else null
        val liveFrame = frame
        if (liveFrame != null) {
            Box(Modifier.fillMaxWidth().height(previewHeight).clip(RoundedCornerShape(10.dp)).background(androidx.compose.ui.graphics.Color.Black)) {
                androidx.compose.foundation.Image(liveFrame, contentDescription = "live view", contentScale = androidx.compose.ui.layout.ContentScale.Fit, modifier = Modifier.fillMaxSize())
                Text("● LIVE", color = androidx.compose.ui.graphics.Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.align(androidx.compose.ui.Alignment.TopStart).padding(6.dp)
                        .background(androidx.compose.ui.graphics.Color(0x99000000), RoundedCornerShape(6.dp)).padding(horizontal = 5.dp, vertical = 2.dp))
            }
        } else if (page != null) {
            Box(Modifier.fillMaxWidth().height(previewHeight).clip(RoundedCornerShape(10.dp))) { OrionLivePage(page, Modifier.fillMaxSize()) }
        } else if (liveSite != null) {
            Box(Modifier.fillMaxWidth().height(previewHeight).clip(RoundedCornerShape(10.dp))) { OrionLivePage("", Modifier.fillMaxSize(), url = liveSite) }
        } else if (preview != null) {
            OrionMiniCode(lines)
        } else if (OrionLiveScene.of(step).kind == OrionLiveScene.Kind.SHELL) {
            OrionMiniTerminal(step.detail.ifBlank { step.title }, lines, running)
        } else if (!big) Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.background).padding(8.dp)) {
            OrionSceneView(OrionLiveScene.of(step), running)
        } else Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.background).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(1.dp)
        ) {
            val rows = if (lines.isEmpty()) listOf("$ " + step.tool) else lines
            rows.forEach { Text(it, color = OrionUiPalette.text.copy(alpha = .8f), fontSize = 10.sp, lineHeight = 14.sp, fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Clip) }
        }
        // The boss's view: who is working on which part right now, and what is waiting for a free slot.
        var crewTick by remember { mutableStateOf(0) }
        LaunchedEffect(Unit) { while (true) { OrionVisibility.awaitForeground(); delay(2000); crewTick++ } }
        val crew = remember(crewTick) { OrionWorkers.running().take(3) }
        val waiting = remember(crewTick) { OrionForeman.queued() }
        if (crew.isNotEmpty() || waiting > 0) Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            crew.forEach { j ->
                Text("● " + j.label.take(32) + " · " + j.steps + " steps", color = OrionUiPalette.muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (waiting > 0) Text("+ $waiting waiting for a free slot", color = OrionUiPalette.muted, fontSize = 10.sp, maxLines = 1)
        }
        // Where the project stands: stages checked out of the plan, kept on disk so it is the same after a model switch or an app restart.
        val spineCtx = androidx.compose.ui.platform.LocalContext.current.applicationContext
        val spine = remember(run.size) { OrionProjectSpine.load(spineCtx) }
        if (spine != null && !spine.stages.all { it.done }) {
            val frac = OrionProjectSpine.progress(spine)
            Text(spine.title.take(40) + " · " + spine.stages.count { it.done } + "/" + spine.stages.size + " stages", color = OrionUiPalette.muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            androidx.compose.material3.LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth().height(3.dp).clip(androidx.compose.foundation.shape.CircleShape), color = moodColor, trackColor = OrionUiPalette.muted.copy(alpha = .25f))
        }
        // Timeline of the run so far: one dot per step (done, failed, running), and in the big view the last steps with how long each took.
        if (run.size > 1) {
            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                run.takeLast(if (big) 28 else 14).forEach { st ->
                    val c = when (st.status) {
                        OrionRunLog.Status.FAILED -> androidx.compose.ui.graphics.Color(0xFFF87171)
                        OrionRunLog.Status.RUNNING -> moodColor.copy(alpha = pulse)
                        else -> moodColor.copy(alpha = .55f)
                    }
                    Box(Modifier.size(if (st.status == OrionRunLog.Status.RUNNING) 7.dp else 5.dp).clip(androidx.compose.foundation.shape.CircleShape).background(c))
                }
            }
            if (big) run.takeLast(4).reversed().forEach { st ->
                val mark = if (st.status == OrionRunLog.Status.FAILED) "!" else if (st.status == OrionRunLog.Status.RUNNING) "●" else "✓"
                Text("$mark " + OrionLiveFloatPolicy.headline(st) + " · " + OrionRunLog.durationLabel(OrionRunLog.durationMs(st, System.currentTimeMillis())),
                    color = OrionUiPalette.muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            val workerCount = OrionWorkers.runningCount()
            Text("${minOf(done + if (running) 1 else 0, total)}/$total" + if (workerCount > 0) " · $workerCount worker" + (if (workerCount > 1) "s" else "") else "", color = OrionUiPalette.muted, fontSize = 11.sp, modifier = Modifier.weight(1f))
            Text("Details", color = OrionUiPalette.secondaryText, fontSize = 11.sp, modifier = Modifier.clickable { stageOpen = true }.padding(4.dp))
            if (stageOpen) OrionWorkstage { stageOpen = false }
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

/** Reports this node's size so the dock can keep itself on screen. */
private fun Modifier.androidx_onSize(onSize: (androidx.compose.ui.unit.IntSize) -> Unit): Modifier =
    this.then(Modifier.onSizeChanged(onSize))

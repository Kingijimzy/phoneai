package com.phoneai.app

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.compose.ui.unit.IntOffset
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.produceState
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.draw.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.animation.fadeOut

/** Top-bar overflow menu: grouped rows in a rounded panel, instead of a long list of default menu items. */
@Composable
private fun OrionChatOverflowMenu(
    commandMode: Boolean,
    onNewChat: () -> Unit,
    onHistory: () -> Unit,
    onSearch: () -> Unit,
    onShare: () -> Unit,
    onRename: () -> Unit,
    onMode: () -> Unit,
    onModel: () -> Unit,
    onUsage: () -> Unit,
    onPalette: () -> Unit,
    onKeyboard: () -> Unit,
    onTheme: () -> Unit,
    onCharacter: () -> Unit,
    onEverything: () -> Unit,
    onClear: () -> Unit
) {
    val shape = RoundedCornerShape(20.dp)
    @Composable fun group(title: String) {
        Text(title, color = ChatMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.1.sp,
            modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 4.dp))
    }
    @Composable fun divider() {
        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp).height(1.dp).background(OrionUiPalette.border))
    }
    @Composable fun row(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, danger: Boolean = false, onClick: () -> Unit) {
        val tint = if (danger) OrionUiPalette.danger else ChatCopy
        Row(
            Modifier.fillMaxWidth().heightIn(min = 42.dp).padding(horizontal = 6.dp)
                .clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = label; role = Role.Button }
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(if (danger) OrionUiPalette.danger.copy(alpha = .12f) else Color(0x0FFFFFFF)),
                contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = if (danger) OrionUiPalette.danger else ChatMuted, modifier = Modifier.size(16.dp))
            }
            Text(label, color = tint, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
    Column(
        Modifier.width(248.dp).heightIn(max = 540.dp).verticalScroll(rememberScrollState())
            .clip(shape).background(OrionUiPalette.panel)
            .border(1.dp, OrionUiPalette.border, shape)
            .padding(vertical = 6.dp)
    ) {
        group("CHAT")
        row("New chat", Icons.Rounded.Add, onClick = onNewChat)
        row("History", Icons.Rounded.History, onClick = onHistory)
        row("Search in chat", Icons.Rounded.Search, onClick = onSearch)
        row("Share transcript", Icons.Rounded.Share, onClick = onShare)
        row("Rename chat", Icons.Rounded.Edit, onClick = onRename)
        divider()
        group("MODE & LOOK")
        row(if (commandMode) "Switch to talk mode" else "Switch to command mode", Icons.Rounded.Bolt, onClick = onMode)
        row("Model", Icons.Rounded.Tune, onClick = onModel)
        row("Theme", Icons.Rounded.Bolt, onClick = onTheme)
        row("Character settings", Icons.Rounded.Waves, onClick = onCharacter)
        divider()
        group("TOOLS")
        row("Everything", Icons.Rounded.Apps, onClick = onEverything)
        row("Command palette", Icons.Rounded.AutoAwesome, onClick = onPalette)
        row("Keyboard", Icons.Rounded.Keyboard, onClick = onKeyboard)
        row("Usage", Icons.Rounded.TaskAlt, onClick = onUsage)
        divider()
        row("Clear chat", Icons.Rounded.Delete, danger = true, onClick = onClear)
    }
}

/** Choose power-of-two sampling so previews stay near 1200px even for very large photos. */
internal fun orionImageSampleSize(width: Int, height: Int, maxDimension: Int = 1200): Int {
    if (width <= 0 || height <= 0 || maxDimension <= 0) return 1
    var sample = 1
    while (maxOf(width / sample, height / sample) > maxDimension && sample <= (1 shl 29)) {
        sample *= 2
    }
    return sample
}

/** Lightweight Markdown presentation for model replies; copy still uses the original source. */
private val ORION_HEADING_PATTERN = Regex("""^\s{0,3}(#{1,3})\s+(.+)$""")
private val ORION_BULLET_PATTERN = Regex("""^(\s*)(?:([-*+])\s+|(\d+[.)])\s+)(.+)$""")
private val ORION_TASK_PATTERN = Regex("""^(\s*)[-*+]\s+\[([ xX])]\s+(.+)$""")
private val ORION_INLINE_TOKEN_PATTERN = Regex("""\[([^\]]+)]\((https?://[^\s)]+)\)|\*\*(.+?)\*\*|~~(.+?)~~|`([^`]+)`|(?<![*\w])\*([^*\n]+)\*(?!\w)|((?:https?://|(?<![\w/.:-])(?:localhost|127\.0\.0\.1):\d+)[^\s)]*)|\{\{(badge-)?(green|red|amber|yellow|blue|purple|cyan|muted):\s*([^}]+)\}\}""")

internal fun normalizeOrionMarkdownTables(source: String): String {
    val input = source.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val output = mutableListOf<String>()
    var i = 0
    var inCode = false
    fun cells(line: String): List<String> = line.trim().removePrefix("|").removeSuffix("|").split("|").map { it.trim() }
    fun isSeparator(line: String): Boolean {
        val values = cells(line)
        return values.size >= 2 && values.all { it.matches(Regex(":?-{3,}:?")) }
    }
    while (i < input.size) {
        val line = input[i]
        if (line.trimStart().startsWith("\u0060\u0060\u0060")) {
            inCode = !inCode
            output += line
            i++
            continue
        }
        if (!inCode && line.count { it == '|' } >= 2 && i + 1 < input.size &&
            input[i + 1].count { it == '|' } >= 2 && isSeparator(input[i + 1])) {
            val headers = cells(line)
            i += 2
            var rows = 0
            while (i < input.size && input[i].count { it == '|' } >= 2) {
                val values = cells(input[i])
                val rendered = headers.indices.mapNotNull { column ->
                    val header = headers.getOrNull(column).orEmpty()
                    val value = values.getOrNull(column).orEmpty()
                    if (header.isBlank() || value.isBlank()) null else "**" + header + ":** " + value
                }
                if (rendered.isNotEmpty()) output += rendered.joinToString(" · ")
                i++
                rows++
            }
            if (rows == 0) output += headers.joinToString(" · ")
            continue
        }
        output += line
        i++
    }
    return output.joinToString("\n")
}

internal fun formatOrionMarkdown(source: String): AnnotatedString {
    val out = AnnotatedString.Builder()
    val lines = normalizeOrionMarkdownTables(source).split('\n')
    var inCode = false
    var codeLang = ""
    var codeLines = 0
    var hasRenderedLine = false

    // Code never renders inline: a fenced block collapses to one muted line, and the full text opens from a card.
    fun appendCodeSummary() {
        if (hasRenderedLine) out.append("\n")
        val start = out.length
        out.append("▣ Code" + (if (codeLang.isNotBlank()) " · $codeLang" else "") + " · $codeLines line${if (codeLines == 1) "" else "s"} — open the card")
        out.addStyle(androidx.compose.ui.text.SpanStyle(color = OrionUiPalette.muted, fontStyle = androidx.compose.ui.text.font.FontStyle.Italic), start, out.length)
        hasRenderedLine = true
    }

    lines.forEach { raw ->
        if (raw.trimStart().startsWith("```")) {
            if (!inCode) {
                inCode = true
                codeLang = raw.trimStart().removePrefix("```").trim().lowercase()
                codeLines = 0
            } else {
                appendCodeSummary()
                inCode = false
            }
            return@forEach
        }
        if (inCode) { codeLines++; return@forEach }

        if (hasRenderedLine) out.append("\n")
        val lineStart = out.length
        val line = raw.trimEnd()
        val heading = ORION_HEADING_PATTERN.find(line)
        val task = ORION_TASK_PATTERN.find(line)
        val bullet = ORION_BULLET_PATTERN.find(line)
        val quote = line.trimStart().startsWith(">")
        val rule = line.trim() in setOf("---", "***", "___")
        val indent = (task?.groupValues?.get(1) ?: bullet?.groupValues?.get(1) ?: "")
            .length.div(2).coerceAtMost(3)
        val indentPrefix = "\u00A0".repeat(indent * 2)
        val content = when {
            heading != null -> heading.groupValues[2]
            task != null -> indentPrefix + (if (task.groupValues[2].equals("x", true)) "☑  " else "☐  ") + task.groupValues[3]
            bullet != null -> indentPrefix + (bullet.groupValues[3].ifBlank { "•" }) + "  " + bullet.groupValues[4]
            quote -> "│  " + line.trimStart().removePrefix(">").trimStart()
            rule -> "────────────────────────"
            else -> line
        }
        val headingSize = heading?.let {
            when (it.groupValues[1].length) { 1 -> 18.sp; 2 -> 16.sp; else -> 15.sp }
        }

        fun appendPlain(value: String) {
            if (value.isEmpty()) return
            val start = out.length
            out.append(value)
            if (headingSize != null) {
                out.addStyle(
                    androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, fontSize = headingSize),
                    start, out.length
                )
            }
        }

        var cursor = 0
        ORION_INLINE_TOKEN_PATTERN.findAll(content).forEach { match ->
            appendPlain(content.substring(cursor, match.range.first))
            val start = out.length
            when {
                match.groups[1] != null && match.groups[2] != null -> {
                    out.append(match.groupValues[1])
                    out.addStringAnnotation("URL", match.groupValues[2], start, out.length)
                    out.addStyle(
                        androidx.compose.ui.text.SpanStyle(
                            color = androidx.compose.ui.graphics.Color(Theme.CYAN),
                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                        ), start, out.length
                    )
                }
                match.groups[3] != null -> {
                    out.append(match.groupValues[3])
                    out.addStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold), start, out.length)
                }
                match.groups[4] != null -> {
                    out.append(match.groupValues[4])
                    out.addStyle(
                        androidx.compose.ui.text.SpanStyle(textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough),
                        start, out.length
                    )
                }
                match.groups[5] != null -> {
                    out.append(match.groupValues[5])
                    out.addStyle(androidx.compose.ui.text.SpanStyle(color = OrionUiPalette.secondaryText, fontWeight = FontWeight.Medium), start, out.length)
                }
                match.groups[6] != null -> {
                    out.append(match.groupValues[6])
                    out.addStyle(
                        androidx.compose.ui.text.SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
                        start, out.length
                    )
                }
                match.groups[10] != null -> {
                    val tone = when (match.groupValues[9]) {
                        "green" -> androidx.compose.ui.graphics.Color(0xFF4CD08A)
                        "red" -> androidx.compose.ui.graphics.Color(0xFFFF6B6B)
                        "amber", "yellow" -> androidx.compose.ui.graphics.Color(0xFFFFB86B)
                        "blue" -> androidx.compose.ui.graphics.Color(0xFF6BA8FF)
                        "purple" -> androidx.compose.ui.graphics.Color(0xFF9B91F2)
                        "cyan" -> androidx.compose.ui.graphics.Color(0xFF62CBE8)
                        else -> OrionUiPalette.muted
                    }
                    out.append(if (match.groupValues[8].isNotEmpty()) " " + match.groupValues[10].trim() + " " else match.groupValues[10].trim())
                    out.addStyle(
                        if (match.groupValues[8].isNotEmpty()) androidx.compose.ui.text.SpanStyle(color = tone, fontWeight = FontWeight.SemiBold, background = tone.copy(alpha = 0.16f))
                        else androidx.compose.ui.text.SpanStyle(color = tone, fontWeight = FontWeight.SemiBold),
                        start, out.length
                    )
                }
                else -> {
                    val shown = match.groupValues[7].trimEnd('.', ',', ';', ':', '!', '?')
                    val url = if (shown.startsWith("http", ignoreCase = true)) shown else "http://$shown"
                    out.append(shown)
                    out.addStringAnnotation("URL", url, start, out.length)
                    out.addStyle(
                        androidx.compose.ui.text.SpanStyle(
                            color = androidx.compose.ui.graphics.Color(Theme.CYAN),
                            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
                        ), start, out.length
                    )
                    // Trailing sentence punctuation stays visible text; it is simply not part of the link.
                    appendPlain(match.groupValues[7].substring(shown.length))
                }
            }
            cursor = match.range.last + 1
        }
        appendPlain(content.substring(cursor))
        if (quote && out.length > lineStart) {
            out.addStyle(
                androidx.compose.ui.text.SpanStyle(
                    color = OrionUiPalette.muted,
                    fontStyle = androidx.compose.ui.text.font.FontStyle.Italic
                ),
                lineStart, out.length
            )
        }
        if (rule && out.length > lineStart) {
            out.addStyle(androidx.compose.ui.text.SpanStyle(color = OrionUiPalette.border), lineStart, out.length)
        }
        if ((bullet != null || task != null) && out.length > lineStart) {
            out.addStyle(
                androidx.compose.ui.text.ParagraphStyle(textIndent = androidx.compose.ui.text.style.TextIndent(firstLine = 0.sp, restLine = 22.sp)),
                lineStart, out.length
            )
        }
        if (task != null && out.length > lineStart) {
            val markerStart = lineStart + indentPrefix.length
            out.addStyle(androidx.compose.ui.text.SpanStyle(color = OrionUiPalette.accent), markerStart, (markerStart + 1).coerceAtMost(out.length))
        }
        hasRenderedLine = true
    }

    if (inCode) appendCodeSummary()
    return out.toAnnotatedString()
}

@Composable
internal fun OrionComposeActivityCard(event: OrionActivityEvent) {
    var expanded by rememberSaveable(event.eventId) { mutableStateOf(false) }
    val active = event.status == OrionActivityStatus.ACTIVE
    // Theme tokens, not a private palette: the card must move with the design system.
    val accent = when (event.status) {
        OrionActivityStatus.ACTIVE -> Color(Theme.SILVER)
        OrionActivityStatus.WAITING -> Color(Theme.WARN)
        OrionActivityStatus.SUCCEEDED -> Color(Theme.OK)
        OrionActivityStatus.FAILED -> Color(Theme.DANGER)
        else -> Color(Theme.MUTED)
    }
    val displayTitle = OrionActivityPresentation.title(event)
    val displaySummary = OrionActivityPresentation.summary(event)
    val safeEvidence = OrionActivityPresentation.evidence(event.evidence)
    val terminalOutput = safeEvidence.lastOrNull { it.contains("Python terminal", true) || it.contains("TASK:OUTPUT", true) }
        ?: displaySummary
    val pulse by rememberPulse(active, 0.35f, 1f, OrionMotion.SHIMMER_PERIOD_MS, "activity-pulse-alpha")
    val statusWord = when (event.status) {
        OrionActivityStatus.ACTIVE -> "Working"
        OrionActivityStatus.WAITING -> if (event.kind == OrionActivityKind.CODING) "Verifying" else "Waiting"
        OrionActivityStatus.SUCCEEDED -> "Done"
        OrionActivityStatus.FAILED -> "Failed"
        OrionActivityStatus.CANCELLED -> "Stopped"
        OrionActivityStatus.INTERRUPTED -> "Paused"
    }
    val glyph = when (event.status) {
        OrionActivityStatus.SUCCEEDED -> "✓"
        OrionActivityStatus.FAILED -> "✕"
        OrionActivityStatus.CANCELLED -> "■"
        OrionActivityStatus.INTERRUPTED -> "Ⅱ"
        else -> "•"
    }
    val shape = RoundedCornerShape(16.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape)
            .background(Color(Theme.PANEL2))
            .border(1.dp, if (active) accent.copy(alpha = 0.35f) else OrionUiPalette.border, shape)
            .semantics {
                contentDescription = buildString {
                    append(event.title)
                    append(", ")
                    append(event.status.name.lowercase())
                    if (event.summary.isNotBlank()) append(". " + event.summary)
                    append(if (expanded) ". Hide task details" else ". Show task details")
                }
                role = Role.Button
            }
            .clickable(role = Role.Button) { expanded = !expanded }
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Text(glyph, color = accent.copy(alpha = if (active) pulse else 1f), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
            Column(Modifier.weight(1f)) {
                Text(displayTitle, color = OrionUiPalette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = displaySummary.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
                if (sub.isNotBlank()) {
                    Text(sub, color = OrionUiPalette.muted, fontSize = 13.sp, lineHeight = 18.sp,
                        maxLines = if (expanded) 4 else 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(statusWord, color = accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                event.elapsedMs?.let {
                    Text(OrionActivityTimeline.elapsedLabel(0L, it), color = OrionUiPalette.muted, fontSize = 12.sp)
                }
            }
        }
        if (active) {
            Box(Modifier.fillMaxWidth().height(3.dp).clip(RoundedCornerShape(2.dp)).background(accent.copy(alpha = 0.10f))) {
                Box(Modifier.fillMaxWidth(0.35f).height(3.dp).clip(RoundedCornerShape(2.dp)).background(accent.copy(alpha = pulse)))
            }
        }
        val steps = OrionActivityTimeline.progressSteps(safeEvidence)
        if (steps.isNotEmpty()) {
            val shown = if (expanded) steps.takeLast(14) else steps.takeLast(4)
            val finished = steps.count { it.state == "DONE" }
            val verifying = steps.count { it.state == "VERIFYING" || it.state == "WAITING" }
            Text(
                "$finished of ${steps.size} steps done" + (if (verifying > 0) "  ·  $verifying to verify" else ""),
                color = OrionUiPalette.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                shown.forEach { step ->
                    val mark = when (step.state) {
                        "DONE" -> "✓"; "FAILED" -> "✕"; "WAITING", "VERIFYING" -> "…"
                        "CANCELLED" -> "■"; "INTERRUPTED" -> "Ⅱ"; else -> "›"
                    }
                    val tint = when (step.state) {
                        "DONE" -> OrionUiPalette.success; "FAILED" -> OrionUiPalette.danger
                        "WAITING", "VERIFYING" -> OrionUiPalette.warning
                        "RUNNING" -> OrionUiPalette.text; else -> OrionUiPalette.muted
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(mark, color = tint.copy(alpha = if (step.state == "RUNNING") pulse else 1f),
                            fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(16.dp))
                        Column(Modifier.weight(1f)) {
                            Text(step.title, color = OrionUiPalette.text, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                maxLines = if (expanded) 3 else 1, overflow = TextOverflow.Ellipsis)
                            if (step.detail.isNotBlank()) {
                                Text(step.detail, color = OrionUiPalette.muted, fontSize = 12.sp, lineHeight = 16.sp,
                                    maxLines = if (expanded) 4 else 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }
        val terminalEvidence = event.typedEvidence.filterIsInstance<OrionActivityEvidence.Terminal>().lastOrNull()
        val mono = androidx.compose.ui.text.font.FontFamily.Monospace
        if (terminalEvidence != null) {
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.background).padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("$ " + terminalEvidence.commandLabel, color = OrionUiPalette.secondaryText, fontSize = 12.sp,
                    fontFamily = mono, maxLines = if (expanded) 4 else 1, overflow = TextOverflow.Ellipsis)
                if (terminalEvidence.outputTail.isNotBlank()) {
                    Text(terminalEvidence.outputTail.takeLast(400), color = OrionUiPalette.success, fontSize = 12.sp,
                        lineHeight = 16.sp, fontFamily = mono,
                        maxLines = if (expanded) 10 else 3, overflow = TextOverflow.Ellipsis)
                }
                terminalEvidence.exitCode?.let { code ->
                    Text("exit $code", color = if (code == 0) OrionUiPalette.success else OrionUiPalette.danger, fontSize = 11.sp)
                }
            }
        } else if (event.kind == OrionActivityKind.TOOL && (event.title.contains("terminal", true) || event.summary.contains("TASK:OUTPUT", true))) {
            Text(
                terminalOutput.lineSequence().lastOrNull().orEmpty().takeLast(180).ifBlank { "Starting process…" },
                color = OrionUiPalette.success, fontSize = 12.sp, lineHeight = 16.sp, fontFamily = mono,
                maxLines = if (expanded) 8 else 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.background).padding(10.dp)
            )
        }
        if (expanded) {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                event.evidence.takeLast(10).forEach { line ->
                    Text(line, color = OrionUiPalette.muted, fontSize = 11.sp, lineHeight = 15.sp)
                }
                Text("Task ${event.taskId}", color = OrionUiPalette.muted, fontSize = 11.sp)
            }
        }
        Text(if (expanded) "Show less" else "Show details", color = OrionUiPalette.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

internal fun isCompactExecutionNote(item: OrionChatLine): Boolean {
    if (item.kind != "note") return false
    val text = item.text
    // Every task lifecycle note is shown by the single progress card and step strip, not as its own card.
    if (text.startsWith("[TASK:") && !text.startsWith("[TASK:WARNING]")) return true
    if (item.kind != "me" && text.length < 600 && text.contains("this command may modify or erase important data")) return true
    // Routine "you asked for this, continuing" warnings are noise in the conversation; real warnings stay visible.
    if (text.startsWith("[CAPABILITIES]")) return true
    if (text.startsWith("[TASK:WARNING]") && listOf("Orion is continuing because you requested execution", "is dispatched").any { it in text }) return true
    return listOf(
        "[TASK:RUNNING]", "[TASK:OUTPUT]", "[TASK:APPROVAL]", "[TASK:RECOVER]",
        "[TASK:FAILED]", "[TASK:COMPLETE]", "[TASK:CANCELLED]", "[TASK:INTERRUPTED]",
        "[TOOL:", "[TOOL_RESULT:", "[APPROVAL:", "[EVENT:", "[SPECIALIST:"
    ).any { text.startsWith(it) }
}

private val ChatInk = OrionUiPalette.background
private val ChatPanel = OrionUiPalette.panel
private val ChatPanelRaised = OrionUiPalette.raised
private val ChatMint = OrionUiPalette.accent
private val ChatCopy = OrionUiPalette.text
private val ChatMuted = OrionUiPalette.muted
private val ChatHairline = OrionUiPalette.border

data class OrionChatLine(
    val id: Long,
    val kind: String,
    val text: String,
    val imageUri: Uri? = null,
    /** Further pictures sent right after [imageUri] with no text, shown together as one grid. */
    val moreImages: List<Uri> = emptyList(),
    /** Typed at the message boundary; legacy rows are adapted once when restored. */
    val content: OrionMessageContent = OrionMessageContent.fromLegacy(kind, text)
)

@Composable
internal fun OrionComposeChatScreen(
    lines: List<OrionChatLine>,
    olderCount: Int = 0,
    onLoadEarlier: () -> Unit = {},
    activityEvents: List<OrionActivityEvent> = emptyList(),
    attachments: List<OrionChatAttachmentStore.Attachment> = emptyList(),
    onOpenAttachment: (OrionChatAttachmentStore.Attachment) -> Unit = {},
    onShareAttachment: (OrionChatAttachmentStore.Attachment) -> Unit = {},
    status: String,
    orbMode: OrbView.Mode = OrbView.Mode.IDLE,
    orbMicLevel: Float = 0f,
    orbSpeechAmplitude: Float = 0f,
    orbWordPulse: Float = 0f,
    companionLook: Int,
    onCompanionLookChanged: (Int) -> Unit,
    chatTitle: String,
    commandMode: Boolean,
    selectedImages: List<Uri>,
    providerLabel: String,
    modelLabel: String,
    providerReady: Boolean,
    onProviderClick: () -> Unit,
    onModelClick: () -> Unit,
    onBack: () -> Unit,
    onHistory: () -> Unit,
    onNewChat: () -> Unit,
    onModeChange: (Boolean) -> Unit,
    onSend: (String) -> Unit,
    onPickImage: () -> Unit,
    onRemoveImage: (Int) -> Unit,
    onVoice: () -> Unit,
    onBrowser: (String?) -> Unit,
    onTasks: () -> Unit,
    onMenuAction: (String) -> Unit,
    onStop: () -> Unit,
    onRetry: (String) -> Unit,
    onEditSend: (String, String) -> Unit
) {
    var draft by rememberSaveable { mutableStateOf("") }
    var pastedBlocks by remember { mutableStateOf(emptyList<String>()) }
    var editingOriginal by rememberSaveable { mutableStateOf<String?>(null) }
    val latestActivityEvent = activityEvents.maxByOrNull { it.timestampMs }
    val activeActivityEvent = activityEvents
        .filter { it.status == OrionActivityStatus.ACTIVE || it.status == OrionActivityStatus.WAITING }
        .maxByOrNull { it.timestampMs }
    val displayStatus = activeActivityEvent?.let(::companionStatusForEvent) ?: status
    val companionActivity = activeActivityEvent?.let(::companionActivityForEvent)
        ?: companionActivityForChatStatus(status)
    var menuExpanded by remember { mutableStateOf(false) }
    var showModelSheet by remember { mutableStateOf(false) }
    var sheetTick by remember { mutableStateOf(0) }
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var showCharacterSettings by remember { mutableStateOf(false) }
    val modelPicker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) Thread {
            val err = OrionAppearance.importModel(ctx, uri)
            android.os.Handler(android.os.Looper.getMainLooper()).post {
                if (err == null) OrionAppearance.setCharacter(ctx, true)
                android.widget.Toast.makeText(ctx, err ?: "Your character model is loaded", android.widget.Toast.LENGTH_LONG).show()
            }
        }.start()
    }
    if (showCharacterSettings) OrionCharacterSettings(onDismiss = { showCharacterSettings = false }, onPickModel = { modelPicker.launch(arrayOf("*/*")) })
    val shownProvider = remember(sheetTick, providerLabel) { if (sheetTick == 0) providerLabel else Prefs.provider(ctx, false).label }
    if (showModelSheet) OrionModelSheet(onDismiss = { showModelSheet = false }, onNeedKey = onProviderClick, onChanged = { sheetTick++ })
    var inlineBrowserUrl by rememberSaveable { mutableStateOf<String?>(null) }
    val composerFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    val queued = remember { androidx.compose.runtime.mutableStateListOf<String>() }
    fun submitDraft() {
        if (listOf("think", "work", "act", "brows", "build", "draw", "run", "delegat").any { displayStatus.contains(it, true) }) {
            // Orion is mid-task: a typed message waits in line and goes out the moment he is free. Only an empty send stops him.
            val waiting = OrionPaste.composeMarked(pastedBlocks, draft)
            if (waiting.isNotBlank() && selectedImages.isEmpty()) {
                queued += waiting
                draft = ""
                pastedBlocks = emptyList()
            } else if (waiting.isBlank()) onStop()
            return
        }
        if (draft.isBlank() && selectedImages.isEmpty() && pastedBlocks.isEmpty()) return
        val value = OrionPaste.composeMarked(pastedBlocks, draft)
        val original = editingOriginal
        if (original != null && selectedImages.isEmpty()) {
            if (value.isNotBlank()) {
                // Files that came with the message stay attached to the edited message.
                val keptFiles = OrionSentFiles.split(OrionPaste.extract(original).first).second
                val next = if (keptFiles.isEmpty()) value else value.trimEnd() + "\n\n" + keptFiles.joinToString("\n") { "▤ " + it }
                onEditSend(original, next)
            }
        } else {
            // Editing cannot carry a new picture, so a draft with pictures goes out as a normal message instead of dropping them.
            onSend(value)
        }
        draft = ""
        pastedBlocks = emptyList()
        editingOriginal = null
    }
    val effectiveOrbMode = orionModeForStatus(displayStatus, orbMode)
    val statusDotColor by animateColorAsState(
        targetValue = when (effectiveOrbMode) {
            OrbView.Mode.IDLE -> OrionUiPalette.muted
            OrbView.Mode.LISTENING -> Color(0xFF62CBE8)
            OrbView.Mode.THINKING -> Color(0xFF9B91F2)
            OrbView.Mode.SPEAKING -> Color(0xFF62D6C5)
            OrbView.Mode.ACTING -> Color(0xFFFFB86B)
            OrbView.Mode.WAITING_APPROVAL -> Color(0xFFFFC857)
            OrbView.Mode.ERROR -> Color(0xFFFF7777)
        },
        animationSpec = OrionMotion.resize(),
        label = "chat-status-dot"
    )
    // A restrained pulse gives Orion visible presence while it is listening, thinking,
    // speaking or acting. Idle stays still so the interface never feels artificially busy.
    val presenceActive = listOf("listen", "think", "speak", "work", "act", "brows", "build", "draw", "run", "delegat")
        .any { displayStatus.contains(it, true) }
    // Only runs while Orion is active, and is read at draw time below, so the chat does not recompose 60 times a second.
    val presenceAlpha by rememberPulse(presenceActive, 0.22f, 0.72f, OrionMotion.SHIMMER_PERIOD_MS, "orion-presence-alpha")
    val modeChipFill by animateColorAsState(
        targetValue = if (commandMode) OrionUiPalette.border else OrionUiPalette.panel,
        animationSpec = OrionMotion.resize(),
        label = "chat-mode-fill"
    )
    val modeChipAccent by animateColorAsState(
        targetValue = if (commandMode) ChatMint else ChatCopy,
        animationSpec = OrionMotion.resize(),
        label = "chat-mode-accent"
    )
    // Scroll only when transcript length changes. Status updates can arrive frequently while
    // a tool/model is running; tying animation to status causes repeated scroll work and fights
    // users who are reading earlier messages.
    // Long conversations are processed in a window: folding and merging thousands of lines on every streamed word is what made the chat lag.
    var lineWindow by remember { mutableStateOf(400) }
    // Keyed on lineWindow too: "Show earlier messages" must rebuild the visible list.
    val allVisibleLines by remember(lines, lineWindow) { androidx.compose.runtime.derivedStateOf { OrionImageGroups.merge(OrionChatFlood.fold(OrionChatFlood.mergeDuplicates(lines.takeLast(lineWindow)).filterNot(::isCompactExecutionNote))) } }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    val searching = showSearch && searchQuery.isNotBlank()
    val searchNeedle = searchQuery.trim()
    val visibleLines = if (searching) allVisibleLines.filter { it.text.contains(searchNeedle, ignoreCase = true) } else allVisibleLines
    var showJumpToBottom by remember { mutableStateOf(false) }
    val chatScrollScope = rememberCoroutineScope()
    LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index ?: 0
            layout.totalItemsCount > 0 && layout.totalItemsCount - 1 - lastVisible > 2
        }.collect { showJumpToBottom = it }
    }
    // Opening a conversation must land on its end, not its start. The transcript can populate before the
    // LazyColumn has measured anything, so totalItemsCount is briefly 0 and a single attempt lands nowhere;
    // wait for a real layout before jumping, once, the first time this screen has lines to show.
    var openedAtBottom by remember { mutableStateOf(false) }
    LaunchedEffect(lines.isNotEmpty()) {
        if (openedAtBottom || lines.isEmpty()) return@LaunchedEffect
        openedAtBottom = true
        androidx.compose.runtime.snapshotFlow { listState.layoutInfo.totalItemsCount }.collect { count ->
            if (count > 0) { listState.scrollToItem(count - 1); runCatching { listState.dispatchRawDelta(2_000_000f) }; throw kotlinx.coroutines.CancellationException("positioned") }
        }
    }
    // A cleared screen is a new conversation: it must open at its own bottom, not stay "positioned".
    LaunchedEffect(lines.isEmpty()) { if (lines.isEmpty()) openedAtBottom = false }
    LaunchedEffect(visibleLines.lastOrNull()?.id, (visibleLines.lastOrNull()?.text?.length ?: 0) / 120, visibleLines.size) {
        // Follow the folded list the LazyColumn actually renders. Keying on raw `lines` drifted the
        // tail index every time checkpoint notes folded away, so a long run scrolled to the wrong row.
        if (visibleLines.isEmpty()) return@LaunchedEffect
        val layout = listState.layoutInfo
        val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index
        val nearBottom = lastVisible == null || layout.totalItemsCount - 1 - lastVisible <= 2
        if (visibleLines.lastOrNull()?.kind == "me" || nearBottom) {
            kotlinx.coroutines.yield()
            val lastItem = layout.totalItemsCount - 1
            if (lastItem >= 0) {
                listState.animateScrollToItem(lastItem)
                // animateScrollToItem puts the START of the last row at the top; a tall row then hides its own end. Settle on the true bottom.
                runCatching { listState.scrollBy(1_000_000f) }
            }
        }
    }
    // The keyboard shrinks the viewport: if the reader was at the end, keep the end in view instead of letting the keyboard cover it.
    val imeDensity = androidx.compose.ui.platform.LocalDensity.current
    val imeInsets = WindowInsets.ime
    LaunchedEffect(Unit) {
        var wasOpen = false
        androidx.compose.runtime.snapshotFlow { imeInsets.getBottom(imeDensity) > 0 }.collect { open ->
            if (open != wasOpen) {
                wasOpen = open
                val layout = listState.layoutInfo
                val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index
                val near = lastVisible == null || layout.totalItemsCount - 1 - lastVisible <= 2
                if (near && layout.totalItemsCount > 0) {
                    kotlinx.coroutines.delay(60)
                    runCatching { listState.scrollToItem(listState.layoutInfo.totalItemsCount - 1); listState.scrollBy(1_000_000f) }
                }
            }
        }
    }
    val busy = listOf("think", "work", "act", "brows", "build", "draw", "run", "delegat")
        .any { displayStatus.contains(it, true) }
    // A waiting message goes out once Orion has been idle for a moment (a status flicker between steps must not fire it).
    LaunchedEffect(busy, queued.size) {
        if (!busy && queued.isNotEmpty()) {
            kotlinx.coroutines.delay(700)
            if (!busy && queued.isNotEmpty()) onSend(queued.removeAt(0))
        }
    }
    var showTranscript by remember { mutableStateOf(false) }
    var viewChosen by remember { mutableStateOf(false) }
    // Saved conversations open on their messages, not on the character stage.
    LaunchedEffect(lines.isNotEmpty()) {
        if (!viewChosen && lines.isNotEmpty()) { showTranscript = true; viewChosen = true }
    }
    // A cleared chat starts clean: no search left over from the old conversation.
    LaunchedEffect(lines.isEmpty()) { if (lines.isEmpty()) { showSearch = false; searchQuery = "" } }
    var showRunSheet by remember { mutableStateOf(false) }
    var showEverything by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { OrionPopup.enabled = true; onDispose { OrionPopup.enabled = false; OrionPopup.close() } }
    var showWorld by remember { mutableStateOf(false) }
    OrionEnvironmentSheet(showWorld, busy) { showWorld = false }
    val socialIds = remember(lines.size) { runCatching { OrionSocialConnector.connectedIds(ctx) }.getOrDefault(emptyList()) }
    val appNodes = remember(lines.size) { OrionWorkspaceApps.connectedNodes(ctx) }
    val linked = remember(socialIds, appNodes) { OrionNodes.linked(socialIds, appNodes) }
    val runSteps = OrionRunLog.steps
    val currentRun = OrionRunLog.currentRun(runSteps)
    val runningTitle = runSteps.lastOrNull { it.status == OrionRunLog.Status.RUNNING }?.title
    val pillText = OrionPanelText.statusLine(effectiveOrbMode, busy, runningTitle)
    val lastUserText = lines.lastOrNull { it.kind == "me" }?.text.orEmpty()
    // Show which model is answering; while a reply runs the pill shows LIVE status instead.
    val modelShort = modelLabel.substringAfterLast('/').take(16).ifBlank { shownProvider }
    val modelPillLabel = if (busy) "LIVE" else modelShort.ifBlank { "LIVE" }
    if (showEverything) OrionEverythingSheet(onDismiss = { showEverything = false }, onAction = { if (it == "history") onHistory() else onMenuAction(it) })
    if (showRunSheet) OrionRunSheet(onDismiss = { showRunSheet = false }, onResume = { onSend(it) }, events = activityEvents)
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize().background(Color(0xFF000000)).imePadding()) {
        // Top bar: back, title + live link count, LIVE (model) pill, Activity toggle, overflow.
        Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(CircleShape)
                    .semantics { contentDescription = "Back"; role = Role.Button }.clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.ArrowBack, null, tint = ChatCopy, modifier = Modifier.size(19.dp)) }
            Spacer(Modifier.width(6.dp))
            Column(Modifier.weight(1f)) {
                Text(chatTitle.ifBlank { "Orion" }, color = ChatCopy, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(OrionNodes.headline(linked), color = ChatMuted, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(OrionUiPalette.raised).then(if (providerReady) Modifier else Modifier.border(1.dp, OrionUiPalette.warning, RoundedCornerShape(50)))
                    .clickable(role = Role.Button) { showModelSheet = true }
                    .semantics { contentDescription = "Choose model; $shownProvider $modelLabel"; role = Role.Button }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(7.dp).drawBehind { drawCircle(statusDotColor.copy(alpha = if (presenceActive) .5f + presenceAlpha * .5f else .9f)) })
                Spacer(Modifier.width(6.dp))
                Text(modelPillLabel, color = OrionUiPalette.secondaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp, maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            Text(if (showTranscript) "Stage" else "Chat", color = OrionUiPalette.secondaryText, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.pressScale(0.94f).clip(RoundedCornerShape(50)).background(Color(0x0FFFFFFF))
                    .clickable(role = Role.Button) { viewChosen = true; showTranscript = !showTranscript }.padding(horizontal = 13.dp, vertical = 8.dp))
            Box {
                Box(
                    Modifier.size(40.dp).clip(CircleShape).semantics { contentDescription = "More options"; role = Role.Button }.clickable { menuExpanded = true },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.MoreVert, "More options", tint = ChatCopy, modifier = Modifier.size(19.dp)) }
                if (menuExpanded) {
                    val menuOffsetY = with(androidx.compose.ui.platform.LocalDensity.current) { 46.dp.roundToPx() }
                    Popup(
                        alignment = Alignment.TopEnd,
                        offset = IntOffset(0, menuOffsetY),
                        onDismissRequest = { menuExpanded = false },
                        properties = PopupProperties(focusable = true)
                    ) {
                        OrionChatOverflowMenu(
                            commandMode = commandMode,
                            onNewChat = { menuExpanded = false; onNewChat() },
                            onHistory = { menuExpanded = false; onHistory() },
                            onSearch = { menuExpanded = false; showSearch = !showSearch; if (!showSearch) searchQuery = "" },
                            onShare = { menuExpanded = false; onMenuAction("share_chat") },
                            onRename = { menuExpanded = false; onMenuAction("rename_chat") },
                            onMode = { menuExpanded = false; onModeChange(!commandMode) },
                            onModel = { menuExpanded = false; onMenuAction("model") },
                            onUsage = { menuExpanded = false; onMenuAction("token_usage") },
                            onPalette = { menuExpanded = false; onMenuAction("palette") },
                            onKeyboard = { menuExpanded = false; onMenuAction("keyboard") },
                            onTheme = { menuExpanded = false; onMenuAction("theme") },
                            onCharacter = { menuExpanded = false; showCharacterSettings = true },
                            onEverything = { menuExpanded = false; showEverything = true },
                            onClear = { menuExpanded = false; onMenuAction("clear_chat") }
                        )
                    }
                }
            }
        }

        if (showTranscript && showSearch) {
            Row(
                Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 8.dp)
                    .clip(RoundedCornerShape(14.dp)).background(OrionUiPalette.panel)
                    .border(1.dp, OrionUiPalette.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Search, null, tint = ChatMuted, modifier = Modifier.size(17.dp))
                Box(Modifier.weight(1f).padding(vertical = 9.dp)) {
                    if (searchQuery.isEmpty()) Text("Search this conversation", color = ChatMuted, fontSize = 13.sp)
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = ChatCopy, fontSize = 13.sp),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search messages in this chat" }
                    )
                }
                if (searchQuery.isNotEmpty()) Text("Clear", color = OrionUiPalette.secondaryText, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                    modifier = Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { searchQuery = "" }.padding(horizontal = 8.dp, vertical = 9.dp))
                Text("Close", color = ChatMuted, fontSize = 11.sp,
                    modifier = Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { showSearch = false; searchQuery = "" }.padding(horizontal = 8.dp, vertical = 9.dp))
            }
        }

        val stageOn = !showTranscript && OrionAppearance.character
        androidx.compose.runtime.SideEffect { OrionAppearance.stage = stageOn }
        androidx.compose.runtime.DisposableEffect(Unit) { onDispose { OrionAppearance.stage = false } }
        if (stageOn) {
            OrionCompanionStage(lines = lines, busy = busy, modifier = Modifier.weight(1f).fillMaxWidth())
        } else if (!showTranscript) {
            OrionNetworkStage(
                linked = linked, busy = busy, orbMode = effectiveOrbMode,
                orbMicLevel = orbMicLevel, orbSpeechAmplitude = orbSpeechAmplitude, orbWordPulse = orbWordPulse,
                onVoice = onVoice, modifier = Modifier.weight(1f).fillMaxWidth()
            )
            OrionTaskStrip(title = lastUserText.replace('\n', ' ').take(60), run = currentRun, onOpen = { showRunSheet = true })
            Spacer(Modifier.height(10.dp))
            OrionReplyPanel(lines, onOpenTranscript = { showTranscript = true })
            Spacer(Modifier.height(10.dp))
            OrionStatusPill(pillText, live = busy || effectiveOrbMode != OrbView.Mode.IDLE, onMic = onVoice, onEnd = { if (busy) onStop() else onVoice() })
            Spacer(Modifier.height(8.dp))
        } else {
            OrionPresenceStrip(line = pillText, busy = busy, onOpenWorld = { showWorld = true }, mode = effectiveOrbMode)
            OrionLiveMetricsBar()
            Box(Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.Bottom),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 14.dp, bottom = 22.dp)
            ) {
                if (lines.isEmpty() && !searching) item(key = "orion-chat-welcome") {
                    OrionChatWelcome(onPrompt = onSend, modifier = Modifier.fillParentMaxHeight(0.82f))
                }
                if (searching) item(key = "orion-search-summary") {
                    Text(
                        if (visibleLines.isEmpty()) "No message matches \"" + searchNeedle.take(40) + "\""
                        else "${visibleLines.size} matching message${if (visibleLines.size == 1) "" else "s"}",
                        color = ChatMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium
                    )
                }
                if (lines.size > lineWindow || olderCount > 0) item(key = "orion-earlier-messages") {
                    Text(
                        "Load earlier messages (${(lines.size - lineWindow).coerceAtLeast(0) + olderCount})", color = ChatMint, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { if (lines.size > lineWindow) lineWindow += 400 else onLoadEarlier() }.padding(vertical = 14.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
                // Pictures come back after you leave and return: the stored copies are shown unless this session already shows them inline.
                val storedPictures = attachments.filter { OrionChatAttachmentPolicy.isImage(it) }.distinctBy { it.sha256.ifBlank { it.id } }
                val unseen = OrionPicturePlacement.notInline(lines.filter { it.imageUri != null }.map { it.id }, storedPictures.map { it.createdAt })
                val pictures = storedPictures.filterIndexed { i, _ -> unseen[i] }
                val pictureAnchors = OrionPicturePlacement.anchors(visibleLines.map { it.id }, visibleLines.map { it.kind == "me" }, pictures.map { it.createdAt })
                val picturesByLine = pictures.indices.groupBy({ pictureAnchors[it] }, { pictures[it] })
                val inlineArtifactIds = lines.flatMap { line ->
                    line.content.blocks.filterIsInstance<OrionMessageBlock.GeneratedFile>().map { it.artifactId }
                }.toSet()
                // A file sits under the message it was sent with, not in a list that follows every new reply.
                val listedFiles = OrionChatAttachmentPolicy.listed(attachments, inlineArtifactIds)
                val fileAnchors = OrionPicturePlacement.anchors(visibleLines.map { it.id }, visibleLines.map { it.kind == "me" }, listedFiles.map { it.createdAt })
                val filesByLine = listedFiles.indices.groupBy({ fileAnchors[it] }, { listedFiles[it] })
                itemsIndexed(visibleLines, key = { _, item -> item.id }) { index, item ->
                    val previousUserMessage = if (item.kind == "ai") {
                        (index - 1 downTo 0).firstOrNull { visibleLines[it].kind == "me" }?.let { visibleLines[it].text }
                    } else null
                    val dayKey = orionDayKey(item.id)
                    val previousDayKey = visibleLines.getOrNull(index - 1)?.let { orionDayKey(it.id) }
                    if (dayKey != null && dayKey != previousDayKey) {
                        Row(Modifier.fillMaxWidth().padding(top = 2.dp), horizontalArrangement = Arrangement.Center) {
                            Text(orionDayLabel(item.id).orEmpty(), color = ChatMuted, fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold, letterSpacing = .4.sp,
                                modifier = Modifier.clip(RoundedCornerShape(50)).background(OrionUiPalette.panel)
                                    .padding(horizontal = 12.dp, vertical = 5.dp))
                        }
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    androidx.compose.foundation.layout.Box(Modifier.orionEnter(key = if (index == visibleLines.lastIndex) item.id else null)) { ChatBubble(
                        item = item,
                        onOpenBrowser = { url -> val target = url ?: "https://duckduckgo.com/"; OrionPopup.show(OrionPopup.Content(target.removePrefix("https://").removePrefix("http://").take(40), url = target)) },
                        attachments = attachments,
                        onOpenAttachment = onOpenAttachment,
                        onShareAttachment = onShareAttachment,
                        onRetry = previousUserMessage?.takeIf { it.isNotBlank() }?.let { prompt ->
                            { onRetry(prompt) }
                        },
                        onEdit = if (item.kind == "me") { original, editable ->
                            // Match the raw stored text when rewinding, but put clean text in the composer.
                            editingOriginal = original
                            val (typedOnly, blocks) = OrionPaste.extract(original)
                            val (body, _) = OrionSentFiles.split(typedOnly)
                            draft = body
                            pastedBlocks = blocks
                            composerFocusRequester.requestFocus()
                            keyboardController?.show()
                        } else null
                    ) }
                    picturesByLine[index]?.let { OrionPictureStrip(it, onOpenAttachment) }
                    filesByLine[index]?.forEach { OrionChatAttachmentCard(it, onOpenAttachment, onShareAttachment) }
                    }
                }
                picturesByLine[-1]?.takeIf { it.isNotEmpty() }?.let { orphaned ->
                    item(key = "orion-chat-pictures") { OrionPictureStrip(orphaned, onOpenAttachment) }
                }
                filesByLine[-1]?.takeIf { it.isNotEmpty() }?.let { orphaned ->
                    item(key = "orion-chat-attachments") {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            orphaned.forEach { OrionChatAttachmentCard(it, onOpenAttachment, onShareAttachment) }
                        }
                    }
                }
                // One living line instead of cards: the conversation is the surface, execution streams under it.
                item(key = "orion-live-stream") { OrionLiveStream(displayStatus, effectiveOrbMode) }
                // Task progress is represented by the single Activity Hub card above.
                // Do not append a second copy of the latest activity event to the transcript.
            }
            // Soft top fade: scrolled text melts into the metrics bar instead of cutting off under it.
            Box(Modifier.fillMaxWidth().height(18.dp).align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color(0xFF000000), Color.Transparent))))
            OrionLiveDock(busy = busy, onOpen = { showRunSheet = true }, modifier = Modifier.align(Alignment.BottomEnd))
            OrionPopupWindow(onOpenFull = { onBrowser(it) }, modifier = Modifier.align(Alignment.Center))
            androidx.compose.animation.AnimatedVisibility(
                visible = showJumpToBottom,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 14.dp),
                enter = fadeIn(OrionMotion.instant()),
                exit = OrionMotion.chipExit()
            ) {
                Row(
                    Modifier.clip(RoundedCornerShape(22.dp)).background(OrionUiPalette.raised)
                        .softEdge(RoundedCornerShape(22.dp))
                        .clickable(role = Role.Button) {
                            val lastItem = listState.layoutInfo.totalItemsCount - 1
                            if (lastItem >= 0) chatScrollScope.launch { listState.animateScrollToItem(lastItem) }
                        }
                        .padding(horizontal = 13.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Rounded.ExpandMore, null, tint = OrionUiPalette.text, modifier = Modifier.size(17.dp))
                    Text("Latest", color = OrionUiPalette.text, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
            }
        }

        OrionSlashPalette(draft, onPick = { draft = "" })
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            AnimatedVisibility(
                visible = editingOriginal != null,
                enter = OrionMotion.chipEnter(),
                exit = OrionMotion.chipExit()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 7.dp).clip(RoundedCornerShape(9.dp))
                        .background(OrionUiPalette.panel).softEdge(RoundedCornerShape(9.dp))
                        .padding(start = 11.dp, end = 5.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                        Text("EDITING MESSAGE", color = OrionUiPalette.accent, fontSize = 9.sp,
                            fontWeight = FontWeight.Bold, letterSpacing = .7.sp)
                        Text("Your revised message will replace the previous one", color = ChatMuted,
                            fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text("CANCEL", color = ChatCopy, fontSize = 10.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(7.dp))
                            .clickable(role = Role.Button) { editingOriginal = null; draft = ""; pastedBlocks = emptyList() }
                            .semantics { contentDescription = "Cancel message editing"; role = Role.Button }
                            .padding(horizontal = 10.dp, vertical = 12.dp))
                }
            }
            queued.forEachIndexed { index, waiting ->
                Row(Modifier.fillMaxWidth().padding(bottom = 6.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x14FFFFFF)).padding(start = 12.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("Next · " + waiting.replace('\n', ' ').take(60), color = ChatMuted, fontSize = 12.sp, maxLines = 1, modifier = Modifier.weight(1f))
                    Icon(Icons.Rounded.Close, "Remove queued message", tint = ChatMuted, modifier = Modifier.clickable { queued.removeAt(index) }.padding(10.dp).size(14.dp))
                }
            }
            if (draft.isEmpty() && editingOriginal == null) OrionQuickBar(onEverything = { showEverything = true }, modifier = Modifier.padding(bottom = 8.dp))
            val hasPayload = draft.isNotBlank() || pastedBlocks.isNotEmpty()
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(OrionUiPalette.raised).animateContentSize(OrionMotion.resize()).padding(horizontal = 10.dp, vertical = 8.dp)) {
                AnimatedVisibility(selectedImages.isNotEmpty() || pastedBlocks.isNotEmpty(), enter = OrionMotion.panelEnter(), exit = OrionMotion.panelExit()) {
                    Column {
                    Text(
                        if (selectedImages.isNotEmpty()) "Attached · not sent yet. Press send to share with Orion." else "Pasted · not sent yet",
                        color = ChatMuted, fontSize = 11.sp, modifier = Modifier.padding(start = 6.dp, bottom = 6.dp)
                    )
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        selectedImages.take(4).forEachIndexed { index, uri ->
                            Box(Modifier.size(76.dp)) {
                                ImageThumbnail(uri, Modifier.fillMaxSize())
                                Box(
                                    Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).clip(CircleShape).background(Color(0xCC000000))
                                        .semantics { contentDescription = "Remove attached image ${index + 1}"; role = Role.Button }
                                        .clickable { onRemoveImage(index) },
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Rounded.Close, null, tint = Color.White, modifier = Modifier.size(13.dp)) }
                            }
                        }
                        pastedBlocks.forEachIndexed { index, block ->
                            Box(Modifier.height(76.dp).widthIn(min = 112.dp, max = 160.dp).clip(RoundedCornerShape(14.dp)).background(Color(0x1FFFFFFF))) {
                                Column(Modifier.padding(11.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("TXT", color = ChatMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp,
                                        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x1FFFFFFF)).padding(horizontal = 6.dp, vertical = 2.dp))
                                    Text("Pasted content", color = ChatCopy, fontSize = 12.sp, maxLines = 1)
                                    Text(OrionPaste.label(block), color = ChatMuted, fontSize = 10.sp, maxLines = 1)
                                }
                                Box(
                                    Modifier.align(Alignment.TopEnd).padding(5.dp).size(22.dp).clip(CircleShape).background(Color(0x33FFFFFF))
                                        .semantics { contentDescription = "Remove pasted content"; role = Role.Button }
                                        .clickable { pastedBlocks = pastedBlocks.filterIndexed { i, _ -> i != index } },
                                    contentAlignment = Alignment.Center
                                ) { Icon(Icons.Rounded.Close, null, tint = Color.White, modifier = Modifier.size(13.dp)) }
                            }
                        }
                    }
                    }
                }
                Box(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)) {
                    if (draft.isEmpty()) Text(if (busy || effectiveOrbMode != OrbView.Mode.IDLE) "Type to Orion while you talk…" else if (commandMode) "Describe the task…" else "Ask Orion anything…", color = ChatMuted, fontSize = 15.sp)
                    BasicTextField(
                        value = draft,
                        onValueChange = { v ->
                            val (kept, pasted) = OrionPaste.split(draft, v)
                            if (pasted != null) pastedBlocks = pastedBlocks + pasted
                            draft = kept
                            if (kept.isNotEmpty()) OrionCharacterBus.signal("typing")
                        },
                        modifier = Modifier.fillMaxWidth().focusRequester(composerFocusRequester).semantics { contentDescription = if (commandMode) "Describe a task for Orion" else "Message Orion" },
                        textStyle = TextStyle(color = ChatCopy, fontSize = 15.sp, lineHeight = 21.sp),
                        keyboardOptions = KeyboardOptions(
                            capitalization = if (commandMode) androidx.compose.ui.text.input.KeyboardCapitalization.None else androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
                            autoCorrect = !commandMode,
                            imeAction = ImeAction.Default
                        ),
                        maxLines = 8
                    )
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier.size(40.dp).clip(CircleShape).background(Color(0x1FFFFFFF)).clickable(role = Role.Button, onClick = onPickImage)
                            .semantics { contentDescription = "Attach file or image"; role = Role.Button },
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Rounded.Add, null, tint = ChatCopy, modifier = Modifier.size(21.dp)) }
                    Spacer(Modifier.width(8.dp))
                    Text(modelLabel, color = ChatCopy, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 170.dp).clip(RoundedCornerShape(50)).background(Color(0x1FFFFFFF))
                            .clickable(role = Role.Button) { showModelSheet = true }
                            .semantics { contentDescription = "Choose model; $shownProvider $modelLabel"; role = Role.Button }
                            .padding(horizontal = 12.dp, vertical = 9.dp))
                    Spacer(Modifier.weight(1f))
                    if (!hasPayload && selectedImages.isEmpty() && !busy) {
                        ComposerButton(Icons.Rounded.GraphicEq, "Start live voice", onVoice, secondary = false)
                    } else {
                        ComposerButton(
                            if (busy && !hasPayload) Icons.Rounded.Stop else Icons.Rounded.Send,
                            if (busy && !hasPayload) "Stop response" else "Send message",
                            { if (busy && !hasPayload) onStop() else submitDraft() },
                            secondary = busy && !hasPayload
                        )
                    }
                }
            }
        }
    }
        OrionSketchOverlay()
        OrionCharacterOverlay(mode = effectiveOrbMode, speech = orbSpeechAmplitude)
    }
    inlineBrowserUrl?.let { url ->
        ChatInlineBrowserDialog(
            initialUrl = url,
            onDismiss = { inlineBrowserUrl = null },
            onOpenFullBrowser = { target -> onBrowser(target) }
        )
    }
}

/** Empty chat: one quiet heading and a few things to try, so a fresh conversation is never a blank screen. */
@Composable
private fun OrionChatWelcome(onPrompt: (String) -> Unit, modifier: Modifier = Modifier) {
    val starters = listOf(
        Triple("Plan", "Turn a goal into clear steps", "Help me create a practical step-by-step plan. Ask what I want to achieve."),
        Triple("Phone action", "Open apps and run tasks on this phone", "Help me open an app or perform a phone action. Ask which app or action I want."),
        Triple("Look it up", "Search the web and sum up the answer", "Search the web for something I ask about and summarize the answer with sources."),
        Triple("Memory", "Recall what you saved before", "Recall my saved memories and summarize the relevant entries.")
    )
    val welcomeCtx = androidx.compose.ui.platform.LocalContext.current
    val welcomeName = androidx.compose.runtime.remember(welcomeCtx) { Prefs.orionEntityName(welcomeCtx) }
    Column(
        modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(welcomeName.uppercase(), color = ChatMint, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
        Spacer(Modifier.height(8.dp))
        Text("What shall we do today?", color = ChatCopy, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, lineHeight = 28.sp)
        Spacer(Modifier.height(6.dp))
        Text("Ask once. Orion can plan, use tools and bring the result back here.", color = ChatMuted, fontSize = 12.sp, lineHeight = 18.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(18.dp))
        starters.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { s ->
                    Column(
                        Modifier.weight(1f).heightIn(min = 78.dp).clip(RoundedCornerShape(16.dp)).background(OrionUiPalette.panel)
                            .border(1.dp, OrionUiPalette.border, RoundedCornerShape(16.dp))
                            .clickable(role = Role.Button) { onPrompt(s.third) }
                            .semantics { contentDescription = "Start with " + s.first; role = Role.Button }
                            .padding(horizontal = 13.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(s.first, color = ChatCopy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(s.second, color = ChatMuted, fontSize = 10.5.sp, lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

@Composable
private fun ChatInlineBrowserDialog(
    initialUrl: String,
    onDismiss: () -> Unit,
    onOpenFullBrowser: (String) -> Unit
) {
    var address by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    var currentUrl by rememberSaveable(initialUrl) { mutableStateOf(initialUrl) }
    var pageTitle by rememberSaveable { mutableStateOf("Chat browser") }
    var loading by remember { mutableStateOf(true) }
    var webView by remember { mutableStateOf<WebView?>(null) }
    fun safeWebUrl(raw: String): String? {
        val candidate = raw.trim().let { if (it.startsWith("https://", true) || it.startsWith("http://", true)) it else "https://$it" }
        val uri = runCatching { Uri.parse(candidate) }.getOrNull() ?: return null
        if (uri.scheme !in setOf("http", "https") || uri.host.isNullOrBlank() || !uri.userInfo.isNullOrBlank()) return null
        return uri.toString()
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.fillMaxWidth(.94f).fillMaxHeight(.72f).clip(RoundedCornerShape(20.dp))
                .background(OrionUiPalette.panel).softEdge(RoundedCornerShape(18.dp)).padding(10.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("BROWSER", color = ChatCopy, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
                Text("EXPAND", color = ChatMuted, fontSize = 10.sp, modifier = Modifier.clickable {
                    val target = safeWebUrl(currentUrl) ?: safeWebUrl(address) ?: "https://duckduckgo.com/"
                    onOpenFullBrowser(target)
                }.padding(6.dp))
                Text("Done", color = ChatCopy, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.clickable(onClick = onDismiss).padding(6.dp))
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.panel).padding(horizontal = 10.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                BasicTextField(value = address, onValueChange = { address = it }, modifier = Modifier.weight(1f), singleLine = true,
                    textStyle = TextStyle(color = ChatCopy, fontSize = 12.sp), keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { safeWebUrl(address)?.let { currentUrl = it; webView?.loadUrl(it); loading = true } })
                )
                Text("GO", color = ChatCopy, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clickable {
                    val target = safeWebUrl(address)
                    if (target != null) { currentUrl = target; webView?.loadUrl(target); loading = true }
                }.padding(4.dp))
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("‹ BACK", color = ChatMuted, fontSize = 10.sp, modifier = Modifier.clickable { if (webView?.canGoBack() == true) webView?.goBack() }.padding(4.dp))
                Text("RELOAD", color = ChatMuted, fontSize = 10.sp, modifier = Modifier.clickable { webView?.reload(); loading = true }.padding(4.dp))
                Text(if (loading) "LOADING…" else pageTitle.take(42), color = ChatMuted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
            AndroidView(
                modifier = Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(10.dp)),
                factory = { context ->
                    WebView(context).apply {
                        settings.javaScriptEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.domStorageEnabled = true
                        settings.loadsImagesAutomatically = true
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.setSupportMultipleWindows(false)
                        if (android.os.Build.VERSION.SDK_INT >= 26) settings.safeBrowsingEnabled = true
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: android.webkit.WebResourceRequest): Boolean {
                                val uri = request.url
                                return uri.scheme !in setOf("http", "https")
                            }
                            override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                                loading = true
                                if (!url.isNullOrBlank() && safeWebUrl(url) != null) { currentUrl = url; address = url }
                            }
                            override fun onPageFinished(view: WebView, url: String?) {
                                loading = false
                                pageTitle = view.title?.takeIf { it.isNotBlank() } ?: "Page loaded"
                                if (!url.isNullOrBlank() && safeWebUrl(url) != null) { currentUrl = url; address = url }
                            }
                        }
                        webChromeClient = object : android.webkit.WebChromeClient() {
                            override fun onReceivedTitle(view: WebView, title: String?) { if (!title.isNullOrBlank()) pageTitle = title }
                        }
                        webView = this
                        // The agent's browser tools must inspect the page shown in chat,
                        // not a separate hidden or external WebView.
                        BrowserAutomation.attach(this)
                        safeWebUrl(initialUrl)?.let { loadUrl(it) }
                    }
                },
                update = { if (webView !== it) webView = it }
            )
            DisposableEffect(Unit) {
                onDispose {
                    webView?.let { web ->
                        BrowserAutomation.detach(web)
                        web.stopLoading()
                        web.destroy()
                    }
                    webView = null
                }
            }
        }
        }
    }
}


/** Archived transcripts reuse the live chat message renderer to preserve rich formatting. */
@Composable
internal fun OrionArchivedConversationScreen(
    title: String,
    date: String,
    messages: List<Pair<String, String>>,
    structuredMessages: List<OrionChatLine> = emptyList(),
    activityEvents: List<OrionConversationRepository.ChatEvent> = emptyList(),
    attachments: List<OrionChatAttachmentStore.Attachment> = emptyList(),
    onOpenAttachment: (OrionChatAttachmentStore.Attachment) -> Unit = {},
    onShareAttachment: (OrionChatAttachmentStore.Attachment) -> Unit = {},
    onBack: () -> Unit,
    onCopy: () -> Unit,
    onContinue: () -> Unit,
    onOpenBrowser: (String?) -> Unit
) {
    val renderedMessages = if (structuredMessages.isNotEmpty()) structuredMessages else
        messages.mapIndexed { index, pair -> OrionChatLine(index.toLong(), pair.first, pair.second) }
    val activityCards = remember(activityEvents) {
        val projection = OrionActivityTimeline(maxEvents = 300)
        projection.replay(OrionActivityTimeline.fromPersisted(activityEvents))
        projection.compactForChat()
    }
    Column(Modifier.fillMaxSize().background(OrionUiPalette.background)) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                "‹ History",
                color = OrionUiPalette.secondaryText,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onBack)
                    .padding(horizontal = 10.dp, vertical = 12.dp)
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(title.ifBlank { "Conversation" }, color = OrionUiPalette.text,
                    fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                Text(date, color = OrionUiPalette.muted, fontSize = 11.sp)
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(OrionUiPalette.border))
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 22.dp, bottom = 22.dp)
        ) {
            if (renderedMessages.isEmpty() && activityEvents.isEmpty()) {
                item(key = "archive-empty") {
                    Box(Modifier.fillMaxWidth().padding(vertical = 28.dp), contentAlignment = Alignment.Center) {
                        Text("This conversation has no saved messages or activity.", color = OrionUiPalette.muted, fontSize = 13.sp)
                    }
                }
            }
            itemsIndexed(renderedMessages, key = { index, item -> "archive-" + index + "-" + item.id }) { _, item ->
                ChatBubble(
                    item = item,
                    onOpenBrowser = onOpenBrowser,
                    attachments = attachments,
                    onOpenAttachment = onOpenAttachment,
                    onShareAttachment = onShareAttachment
                )
            }
            val archiveFiles = OrionChatAttachmentPolicy.listed(attachments, emptySet())
            if (archiveFiles.isNotEmpty()) {
                item(key = "archive-attachments-heading") {
                    Text("FILES IN THIS CHAT · ${archiveFiles.size}", color = OrionUiPalette.muted, fontSize = 9.sp,
                        fontWeight = FontWeight.Bold, letterSpacing = .9.sp)
                }
                itemsIndexed(archiveFiles, key = { _, item -> "archive-attachment-${item.id}" }) { _, item ->
                    OrionChatAttachmentCard(item, onOpenAttachment, onShareAttachment)
                }
            }
            if (activityEvents.isNotEmpty()) {
                item(key = "archive-activity-heading") {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("ACTIVITY HISTORY", color = OrionUiPalette.secondaryText,
                            fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
                        Text("Persisted execution receipts for this conversation",
                            color = OrionUiPalette.muted, fontSize = 11.sp)
                    }
                }
                itemsIndexed(activityCards, key = { _, event -> "archive-task-${event.eventId}" }) { _, event ->
                    OrionComposeActivityCard(event)
                }
            }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(OrionUiPalette.border))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .background(OrionUiPalette.raised)
                    .softEdge(RoundedCornerShape(12.dp))
                    .clickable(onClick = onCopy).padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Copy transcript", color = OrionUiPalette.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Box(
                Modifier.weight(1f).clip(RoundedCornerShape(12.dp))
                    .background(OrionUiPalette.text)
                    .clickable(onClick = onContinue).padding(vertical = 13.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("Continue chat", color = OrionUiPalette.background, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}


/** Compose-native archive list; live and archived chat surfaces share the same visual tokens. */
@Composable
internal fun OrionChatHistoryScreen(
    chats: List<OrionSavedChat>,
    onClose: () -> Unit,
    onClearAll: () -> Unit,
    onOpen: (OrionSavedChat) -> Unit,
    onRename: (OrionSavedChat) -> Unit,
    onDelete: (OrionSavedChat) -> Unit,
    pinnedIds: Set<String> = emptySet(),
    onTogglePin: (OrionSavedChat) -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(chats, query, pinnedIds) {
        val needle = query.trim().lowercase()
        val matched = if (needle.isBlank()) chats else chats.filter { chat ->
            chat.title.lowercase().contains(needle) ||
                chat.messages.any { it.second.lowercase().contains(needle) }
        }
        matched.sortedWith(compareByDescending<OrionSavedChat> { it.sessionId in pinnedIds }.thenByDescending { it.timestamp })
    }
    val dateFormat = remember { java.text.SimpleDateFormat("d MMM yyyy · h:mm a", java.util.Locale.getDefault()) }
    Column(Modifier.fillMaxSize().background(OrionUiPalette.background)) {
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = 14.dp, top = 16.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text("CHAT HISTORY", color = OrionUiPalette.muted, fontSize = 10.sp,
                    fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                Text("Your conversations", color = OrionUiPalette.text, fontSize = 23.sp,
                    fontWeight = FontWeight.SemiBold)
                Text(chats.size.toString() + " saved conversations · stored on this device",
                    color = OrionUiPalette.muted, fontSize = 11.sp)
            }
            Text("Clear all", color = OrionUiPalette.secondaryText, fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.clickable(enabled = chats.isNotEmpty(), onClick = onClearAll)
                    .padding(horizontal = 8.dp, vertical = 12.dp))
            Text("Close", color = OrionUiPalette.text, fontSize = 12.sp,
                modifier = Modifier.clickable(onClick = onClose).padding(horizontal = 8.dp, vertical = 12.dp))
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(OrionUiPalette.border))
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)
                .clip(RoundedCornerShape(12.dp)).background(OrionUiPalette.panel)
                .softEdge(RoundedCornerShape(12.dp))
                .padding(horizontal = 13.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("⌕", color = OrionUiPalette.muted, fontSize = 20.sp)
            Spacer(Modifier.width(9.dp))
            Box(Modifier.weight(1f)) {
                if (query.isBlank()) Text("Search conversations", color = OrionUiPalette.muted, fontSize = 13.sp)
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = OrionUiPalette.text, fontSize = 13.sp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotBlank()) {
                Text("Clear", color = OrionUiPalette.secondaryText, fontSize = 11.sp,
                    modifier = Modifier.clickable { query = "" }.padding(start = 8.dp))
            }
        }
        if (filtered.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (chats.isEmpty()) "No saved conversations yet" else "No matching conversations",
                        color = OrionUiPalette.text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text(if (chats.isEmpty()) "Start a conversation and Orion will keep it here."
                        else "Try another title or phrase from the conversation.",
                        color = OrionUiPalette.muted, fontSize = 12.sp)
                }
            }
        } else {
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 22.dp)
            ) {
                itemsIndexed(filtered, key = { _, chat -> chat.sessionId }) { _, chat ->
                    val preview = chat.messages.lastOrNull()?.second.orEmpty().replace('\n', ' ').trim()
                    val pinned = chat.sessionId in pinnedIds
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                            .background(OrionUiPalette.panel)
                            .softEdge(RoundedCornerShape(13.dp))
                            .clickable { onOpen(chat) }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(chat.title.ifBlank { "Untitled conversation" }, color = OrionUiPalette.text,
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f))
                            Text(if (pinned) "Unpin" else "Pin", color = if (pinned) OrionUiPalette.accent else OrionUiPalette.secondaryText, fontSize = 10.sp,
                                fontWeight = if (pinned) FontWeight.SemiBold else FontWeight.Normal,
                                modifier = Modifier.clickable { onTogglePin(chat) }.padding(horizontal = 7.dp, vertical = 7.dp))
                            Text("Rename", color = OrionUiPalette.secondaryText, fontSize = 10.sp,
                                modifier = Modifier.clickable { onRename(chat) }.padding(horizontal = 7.dp, vertical = 7.dp))
                            Text("Delete", color = OrionUiPalette.muted, fontSize = 10.sp,
                                modifier = Modifier.clickable { onDelete(chat) }.padding(start = 5.dp, end = 2.dp, top = 7.dp, bottom = 7.dp))
                        }
                        Text((if (pinned) "PINNED  ·  " else "") + dateFormat.format(java.util.Date(chat.timestamp)) + "  ·  " +
                            chat.messages.size + " messages", color = if (pinned) OrionUiPalette.accent else OrionUiPalette.muted, fontSize = 10.sp,
                            fontWeight = if (pinned) FontWeight.SemiBold else FontWeight.Normal)
                        Text(preview.ifBlank { "Open conversation to view messages" },
                            color = OrionUiPalette.secondaryText, fontSize = 12.sp, lineHeight = 17.sp,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Thumbnails stored for this chat, shown directly under the message they were sent with. */
@Composable
private fun OrionPictureStrip(pictures: List<OrionChatAttachmentStore.Attachment>, onOpenAttachment: (OrionChatAttachmentStore.Attachment) -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var viewing by remember { mutableStateOf<OrionChatAttachmentStore.Attachment?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (pictures.size > 1) Text("${pictures.size} pictures", color = OrionUiPalette.muted, fontSize = 10.sp, fontWeight = FontWeight.Medium, letterSpacing = .1.sp)
        Row(Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            pictures.forEach { a ->
                OrionImageCard(Uri.fromFile(OrionChatAttachmentStore.file(ctx, a)), maxWidth = 240.dp, maxHeight = 320.dp, onClick = { viewing = a })
            }
        }
    }
    viewing?.let { a ->
        OrionImageViewer(Uri.fromFile(OrionChatAttachmentStore.file(ctx, a)), onDismiss = { viewing = null }, onOpenExternal = { viewing = null; onOpenAttachment(a) })
    }
}

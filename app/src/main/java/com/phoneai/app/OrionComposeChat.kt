package com.phoneai.app

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.TaskAlt
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
private val ORION_INLINE_TOKEN_PATTERN = Regex("""\[([^\]]+)]\((https?://[^\s)]+)\)|\*\*(.+?)\*\*|~~(.+?)~~|`([^`]+)`|(?<![*\w])\*([^*\n]+)\*(?!\w)|((?:https?://|(?<![\w/.:-])(?:localhost|127\.0\.0\.1):\d+)[^\s)]*)""")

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
                    out.addStyle(
                        androidx.compose.ui.text.SpanStyle(
                            color = OrionUiPalette.text,
                            fontWeight = FontWeight.Medium,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                            background = Color(0x1FFFFFFF)
                        ),
                        start, out.length
                    )
                }
                match.groups[6] != null -> {
                    out.append(match.groupValues[6])
                    out.addStyle(
                        androidx.compose.ui.text.SpanStyle(fontStyle = androidx.compose.ui.text.font.FontStyle.Italic),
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
    val accent = when (event.status) {
        OrionActivityStatus.ACTIVE -> Color(0xFFD1D1D1)
        OrionActivityStatus.WAITING -> Color(0xFFE0C58A)
        OrionActivityStatus.SUCCEEDED -> Color(0xFFB8CDBD)
        OrionActivityStatus.FAILED -> Color(0xFFE09B9B)
        else -> Color(0xFFAAAAAA)
    }
    val displayTitle = OrionActivityPresentation.title(event)
    val displaySummary = OrionActivityPresentation.summary(event)
    val safeEvidence = OrionActivityPresentation.evidence(event.evidence)
    val terminalOutput = safeEvidence.lastOrNull { it.contains("Python terminal", true) || it.contains("TASK:OUTPUT", true) }
        ?: displaySummary
    val alpha by animateFloatAsState(
        targetValue = if (active) 0.65f else 1f,
        animationSpec = tween(180),
        label = "task-status-alpha"
    )
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp))
            .background(OrionUiPalette.panel)
            .border(1.dp, OrionUiPalette.border, RoundedCornerShape(9.dp))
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
            .padding(horizontal = 9.dp, vertical = 6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(accent.copy(alpha = if (active) alpha else 1f)))
            Spacer(Modifier.width(7.dp))
            Text(displayTitle, color = OrionUiPalette.text, fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f))
            Text(
                when (event.status) {
                    OrionActivityStatus.ACTIVE -> "RUNNING"
                    OrionActivityStatus.WAITING -> if (event.kind == OrionActivityKind.CODING) "VERIFYING" else "WAITING"
                    OrionActivityStatus.SUCCEEDED -> "DONE"
                    OrionActivityStatus.FAILED -> "FAILED"
                    OrionActivityStatus.CANCELLED -> "STOPPED"
                    OrionActivityStatus.INTERRUPTED -> "PAUSED"
                }, color = accent, fontSize = 8.sp, fontWeight = FontWeight.Bold
            )
            Text(if (expanded) "LESS" else "DETAILS", color = OrionUiPalette.muted, fontSize = 8.sp,
                fontWeight = FontWeight.SemiBold)
        }
        // Status accent only. This is deliberately not a percentage-complete bar.
        Box(
            Modifier.fillMaxWidth().padding(top = 6.dp, start = 13.dp)
                .height(2.dp).clip(RoundedCornerShape(2.dp))
                .background(accent.copy(alpha = if (active) 0.55f else 1f))
        )
        val steps = OrionActivityTimeline.progressSteps(safeEvidence)
        if (steps.isNotEmpty()) {
            val shown = if (expanded) steps.takeLast(14) else steps.takeLast(4)
            val finished = steps.count { it.state == "DONE" }
            val verifying = steps.count { it.state == "VERIFYING" || it.state == "WAITING" }
            Text(
                "WHAT ORION DID  ·  $finished/${steps.size} steps completed" +
                    (if (verifying > 0) "  ·  $verifying to verify" else "") +
                    (event.elapsedMs?.let { "  ·  " + OrionActivityTimeline.elapsedLabel(0L, it) } ?: ""),
                color = OrionUiPalette.muted, fontSize = 9.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 13.dp, top = 6.dp)
            )
            shown.forEach { step ->
                val mark = when (step.state) {
                    "DONE" -> "✓"; "FAILED" -> "✕"; "WAITING", "VERIFYING" -> "…"
                    "CANCELLED" -> "■"; "INTERRUPTED" -> "Ⅱ"; else -> "▸"
                }
                val tint = when (step.state) {
                    "DONE" -> OrionUiPalette.success; "FAILED" -> OrionUiPalette.danger
                    "WAITING", "VERIFYING" -> OrionUiPalette.warning
                    "RUNNING" -> OrionUiPalette.text; else -> OrionUiPalette.muted
                }
                Column(Modifier.padding(start = 13.dp, top = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(mark, color = tint.copy(alpha = if (step.state == "RUNNING") alpha else 1f),
                            fontSize = 10.sp, modifier = Modifier.width(14.dp))
                        Text(step.title, color = tint, fontSize = 10.sp, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.weight(1f))
                        Text(step.state, color = tint, fontSize = 8.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (step.detail.isNotBlank()) {
                        Text(step.detail, color = OrionUiPalette.muted, fontSize = 9.sp, lineHeight = 12.sp,
                            maxLines = if (expanded) 3 else 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(start = 14.dp, top = 1.dp))
                    }
                }
            }
        } else if (displaySummary.isNotBlank()) {
            Text(displaySummary, color = OrionUiPalette.muted, fontSize = 9.sp,
                maxLines = if (expanded) 4 else 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 13.dp, top = 4.dp))
        }
        val terminalEvidence = event.typedEvidence.filterIsInstance<OrionActivityEvidence.Terminal>().lastOrNull()
        if (terminalEvidence != null) {
            Text(
                "$ " + terminalEvidence.commandLabel,
                color = OrionUiPalette.secondaryText, fontSize = 9.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                modifier = Modifier.padding(start = 13.dp, top = 4.dp)
            )
            if (terminalEvidence.outputTail.isNotBlank()) {
                Text(
                    terminalEvidence.outputTail.takeLast(400),
                    color = OrionUiPalette.success, fontSize = 9.sp, lineHeight = 12.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                    maxLines = if (expanded) 8 else 2, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().padding(start = 13.dp, top = 2.dp)
                        .clip(RoundedCornerShape(5.dp)).background(OrionUiPalette.background).padding(6.dp)
                )
            }
            terminalEvidence.exitCode?.let { code ->
                Text("exit $code", color = if (code == 0) OrionUiPalette.success else OrionUiPalette.danger,
                    fontSize = 8.sp, modifier = Modifier.padding(start = 13.dp, top = 2.dp))
            }
        } else if (event.kind == OrionActivityKind.TOOL && (event.title.contains("terminal", true) || event.summary.contains("TASK:OUTPUT", true))) {
            Text(
                terminalOutput.lineSequence().lastOrNull().orEmpty().takeLast(180).ifBlank { "Starting process…" },
                color = OrionUiPalette.success, fontSize = 9.sp, lineHeight = 11.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                maxLines = if (expanded) 6 else 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 13.dp, top = 3.dp)
            )
        } else if (event.summary.isNotBlank()) {
            Text(event.summary, color = OrionUiPalette.muted, fontSize = 9.sp,
                maxLines = if (expanded) 4 else 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 13.dp, top = 2.dp))
        }
        if (expanded) {
            event.evidence.takeLast(10).forEach { line ->
                Text(line, color = OrionUiPalette.muted, fontSize = 8.sp, lineHeight = 11.sp)
            }
            Text("Task ${event.taskId}", color = OrionUiPalette.muted, fontSize = 8.sp)
        }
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
    /** Typed at the message boundary; legacy rows are adapted once when restored. */
    val content: OrionMessageContent = OrionMessageContent.fromLegacy(kind, text),
    /** Epoch milliseconds for the small message time under a bubble. Zero means unknown (old saved rows). */
    val createdAt: Long = 0L
)

@Composable
internal fun OrionComposeChatScreen(
    lines: List<OrionChatLine>,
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
    onEditSend: (String, String) -> Unit,
    conversationKey: Int = 0
) {
    var draft by rememberSaveable { mutableStateOf("") }
    var editingOriginal by rememberSaveable { mutableStateOf<String?>(null) }
    var showSearch by rememberSaveable { mutableStateOf(false) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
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
    val shownProvider = remember(sheetTick, providerLabel) { if (sheetTick == 0) providerLabel else Prefs.provider(ctx, false).label }
    if (showModelSheet) OrionModelSheet(onDismiss = { showModelSheet = false }, onNeedKey = onProviderClick, onChanged = { sheetTick++ })
    var inlineBrowserUrl by rememberSaveable { mutableStateOf<String?>(null) }
    val composerFocusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val listState = rememberLazyListState()
    // A new chat or a restored conversation starts from a clean composer, search bar and scroll position.
    LaunchedEffect(conversationKey) {
        draft = ""
        editingOriginal = null
        showSearch = false
        searchQuery = ""
        runCatching { listState.scrollToItem(0) }
    }
    fun submitDraft() {
        if (listOf("think", "work", "act", "brows", "build", "draw", "run", "delegat").any { displayStatus.contains(it, true) }) {
            onStop()
            return
        }
        if (draft.isBlank() && selectedImages.isEmpty()) return
        val value = draft.trim()
        val original = editingOriginal
        if (original != null) {
            if (value.isNotBlank()) onEditSend(original, value)
        } else {
            onSend(value)
        }
        draft = ""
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
        animationSpec = tween(durationMillis = 260),
        label = "chat-status-dot"
    )
    // A restrained pulse gives Orion visible presence while it is listening, thinking,
    // speaking or acting. Idle stays still so the interface never feels artificially busy.
    val presenceActive = listOf("listen", "think", "speak", "work", "act", "brows", "build", "draw", "run", "delegat")
        .any { displayStatus.contains(it, true) }
    val presenceTransition = rememberInfiniteTransition(label = "orion-presence")
    val presenceAlpha by presenceTransition.animateFloat(
        initialValue = if (presenceActive) 0.22f else 0f,
        targetValue = if (presenceActive) 0.72f else 0f,
        animationSpec = infiniteRepeatable(tween(1050), repeatMode = RepeatMode.Reverse),
        label = "orion-presence-alpha"
    )
    val presenceScale by presenceTransition.animateFloat(
        initialValue = 0.78f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(tween(1050), repeatMode = RepeatMode.Reverse),
        label = "orion-presence-scale"
    )
    val modeChipFill by animateColorAsState(
        targetValue = if (commandMode) OrionUiPalette.border else OrionUiPalette.panel,
        animationSpec = tween(durationMillis = 220),
        label = "chat-mode-fill"
    )
    val modeChipAccent by animateColorAsState(
        targetValue = if (commandMode) ChatMint else ChatCopy,
        animationSpec = tween(durationMillis = 220),
        label = "chat-mode-accent"
    )
    // Scroll only when transcript length changes. Status updates can arrive frequently while
    // a tool/model is running; tying animation to status causes repeated scroll work and fights
    // users who are reading earlier messages.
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
    var openedAtBottom by rememberSaveable(conversationKey) { mutableStateOf(false) }
    LaunchedEffect(lines.isNotEmpty()) {
        if (openedAtBottom || lines.isEmpty()) return@LaunchedEffect
        openedAtBottom = true
        androidx.compose.runtime.snapshotFlow { listState.layoutInfo.totalItemsCount }.collect { count ->
            if (count > 0) { listState.scrollToItem(count - 1); throw kotlinx.coroutines.CancellationException("positioned") }
        }
    }
    LaunchedEffect(lines.lastOrNull()?.id, (lines.lastOrNull()?.text?.length ?: 0) / 120) {
        // Only follow new content when the reader is already near the end. Use the LazyColumn's
        // actual item count because task/attachment cards are additional list items.
        if (lines.isNotEmpty()) {
            val layout = listState.layoutInfo
            val lastVisible = layout.visibleItemsInfo.lastOrNull()?.index
            val nearBottom = lastVisible == null || layout.totalItemsCount - 1 - lastVisible <= 2
            if (lines.lastOrNull()?.kind == "me" || nearBottom) {
                kotlinx.coroutines.yield()
                val lastItem = listState.layoutInfo.totalItemsCount - 1
                if (lastItem >= 0) listState.animateScrollToItem(lastItem)
            }
        }
    }
    val busy = listOf("think", "work", "act", "brows", "build", "draw", "run", "delegat")
        .any { displayStatus.contains(it, true) }
    var showTranscript by rememberSaveable { mutableStateOf(true) }
    var showRunSheet by remember { mutableStateOf(false) }
    var showEverything by remember { mutableStateOf(false) }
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
    val modelShort = modelLabel.substringAfterLast('/').take(16).ifBlank { shownProvider }
    val modelPillLabel = if (busy) "LIVE" else modelShort.ifBlank { "LIVE" }
    if (showEverything) OrionEverythingSheet(onDismiss = { showEverything = false }, onAction = { if (it == "history") onHistory() else onMenuAction(it) })
    if (showRunSheet) OrionRunSheet(onDismiss = { showRunSheet = false }, onResume = { onSend(it) }, events = activityEvents)
    Column(Modifier.fillMaxSize().background(OrionUiPalette.background).imePadding()) {
        // Top bar: back, title + live link count, model/status pill, Chat/Live toggle, overflow.
        Row(Modifier.fillMaxWidth().padding(start = 12.dp, end = 8.dp, top = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(44.dp).clip(CircleShape)
                    .semantics { contentDescription = "Back"; role = Role.Button }.clickable(role = Role.Button, onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Rounded.ArrowBack, null, tint = ChatCopy, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.width(4.dp))
            Column(Modifier.weight(1f)) {
                Text(chatTitle.ifBlank { "Orion" }, color = ChatCopy, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(OrionNodes.headline(linked), color = ChatMuted, fontSize = 10.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Row(
                Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(50)).background(OrionUiPalette.panel)
                    .border(1.dp, if (providerReady) OrionUiPalette.border else OrionUiPalette.warning, RoundedCornerShape(50))
                    .clickable(role = Role.Button) { showModelSheet = true }
                    .semantics { contentDescription = "Choose model; $shownProvider $modelLabel"; role = Role.Button }
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(statusDotColor.copy(alpha = if (presenceActive) .5f + presenceAlpha * .5f else .9f)))
                Spacer(Modifier.width(6.dp))
                Text(modelPillLabel, color = OrionUiPalette.secondaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp, maxLines = 1)
            }
            Spacer(Modifier.width(8.dp))
            Row(
                Modifier.clip(RoundedCornerShape(50)).background(OrionUiPalette.panel)
                    .border(1.dp, OrionUiPalette.border, RoundedCornerShape(50)).padding(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TopBarTab("Chat", showTranscript) { showTranscript = true }
                TopBarTab("Live", !showTranscript) { showTranscript = false }
            }
            Box {
                Box(
                    Modifier.size(44.dp).clip(CircleShape).semantics { contentDescription = "More options"; role = Role.Button }.clickable { menuExpanded = true },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.MoreVert, "More options", tint = ChatCopy, modifier = Modifier.size(19.dp)) }
                DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }, modifier = Modifier.background(OrionUiPalette.elevated)) {
                    @Composable fun item(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, danger: Boolean = false, onClick: () -> Unit) =
                        DropdownMenuItem(
                            text = { Text(label, color = if (danger) OrionUiPalette.danger else ChatCopy) },
                            leadingIcon = { Icon(icon, null, tint = if (danger) OrionUiPalette.danger else ChatMuted, modifier = Modifier.size(18.dp)) },
                            onClick = { menuExpanded = false; onClick() })
                    item("Search chat", Icons.Rounded.Search) { showSearch = !showSearch; if (!showSearch) searchQuery = "" }
                    item(if (commandMode) "Talk mode" else "Command mode", Icons.Rounded.Bolt) { onModeChange(!commandMode) }
                    item("New chat", Icons.Rounded.Add) { onNewChat() }
                    item("History", Icons.Rounded.History) { onHistory() }
                    item("Rename", Icons.Rounded.Edit) { onMenuAction("rename_chat") }
                    item("Share transcript", Icons.Rounded.Share) { onMenuAction("share_chat") }
                    item("Model", Icons.Rounded.Tune) { onMenuAction("model") }
                    item("Command palette", Icons.Rounded.AutoAwesome) { onMenuAction("palette") }
                    item("Keyboard", Icons.Rounded.Keyboard) { onMenuAction("keyboard") }
                    item("Live stage", Icons.Rounded.Waves) { showTranscript = false }
                    item("Everything", Icons.Rounded.Apps) { showEverything = true }
                    item("Clear chat", Icons.Rounded.Delete, danger = true) { onMenuAction("clear_chat") }
                }
            }
        }
        if (showTranscript && showSearch) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp)).background(OrionUiPalette.panel)
                    .border(1.dp, OrionUiPalette.border, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Search, null, tint = ChatMuted, modifier = Modifier.size(17.dp))
                Box(Modifier.weight(1f).padding(vertical = 7.dp)) {
                    if (searchQuery.isEmpty()) Text("Search this conversation", color = ChatMuted, fontSize = 13.sp)
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        singleLine = true,
                        textStyle = TextStyle(color = ChatCopy, fontSize = 13.sp),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search messages in this chat" }
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    Text("Clear", color = OrionUiPalette.secondaryText, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(8.dp))
                            .clickable(role = Role.Button) { searchQuery = "" }
                            .padding(horizontal = 8.dp, vertical = 9.dp))
                }
                Text("Close", color = ChatMuted, fontSize = 11.sp,
                    modifier = Modifier.heightIn(min = 36.dp).clip(RoundedCornerShape(8.dp))
                        .clickable(role = Role.Button) { showSearch = false; searchQuery = "" }
                        .padding(horizontal = 8.dp, vertical = 9.dp))
            }
        }

        if (!showTranscript) {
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
            OrionPresenceStrip(line = pillText, busy = busy, onOpenWorld = { showWorld = true })
            OrionLiveMetricsBar()
            val allVisibleLines = OrionChatFlood.fold(lines.filterNot(::isCompactExecutionNote))
            val searchNeedle = searchQuery.trim().lowercase()
            val searching = showSearch && searchNeedle.isNotEmpty()
            val visibleLines = if (searching) allVisibleLines.filter { it.text.lowercase().contains(searchNeedle) } else allVisibleLines
            Box(Modifier.weight(1f).fillMaxWidth()) {
            if (allVisibleLines.isEmpty() && !searching && !busy) {
                // Empty conversation: offer a calm welcome and one-tap starters instead of a blank screen.
                OrionWelcomeState(onPrompt = { prompt -> onSend(prompt) })
            } else LazyColumn(
                modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                state = listState,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(top = 14.dp, bottom = 22.dp)
            ) {
                if (visibleLines.isEmpty()) {
                    item(key = "orion-empty-search") {
                        Box(Modifier.fillMaxWidth().padding(vertical = 44.dp), contentAlignment = Alignment.Center) {
                            Text(if (searching) "No messages match \"" + searchQuery.trim() + "\"" else "No messages yet", color = ChatMuted, fontSize = 13.sp, textAlign = TextAlign.Center)
                        }
                    }
                }
                // Pictures come back after you leave and return: the stored copies are shown unless this session already shows them inline.
                val pictures = if (lines.any { it.imageUri != null }) emptyList() else attachments.filter { OrionChatAttachmentPolicy.isImage(it) }.distinctBy { it.sha256.ifBlank { it.id } }
                val pictureAnchors = OrionPicturePlacement.anchors(visibleLines.map { it.id }, visibleLines.map { it.kind == "me" }, pictures.map { it.createdAt })
                val picturesByLine = pictures.indices.groupBy({ pictureAnchors[it] }, { pictures[it] })
                itemsIndexed(visibleLines, key = { _, item -> item.id }) { index, item ->
                    val previousUserMessage = if (item.kind == "ai") {
                        visibleLines.take(index).lastOrNull { it.kind == "me" }?.text
                    } else null
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ChatBubble(
                        item = item,
                        onOpenBrowser = { url -> inlineBrowserUrl = url ?: "https://duckduckgo.com/" },
                        attachments = attachments,
                        onOpenAttachment = onOpenAttachment,
                        onShareAttachment = onShareAttachment,
                        onRetry = previousUserMessage?.takeIf { it.isNotBlank() }?.let { prompt ->
                            { onRetry(prompt) }
                        },
                        onEdit = if (item.kind == "me") { message ->
                            editingOriginal = message
                            draft = message
                            composerFocusRequester.requestFocus()
                            keyboardController?.show()
                        } else null
                    )
                    picturesByLine[index]?.let { OrionPictureStrip(it, onOpenAttachment) }
                    }
                }
                val inlineArtifactIds = lines.flatMap { line ->
                    line.content.blocks.filterIsInstance<OrionMessageBlock.GeneratedFile>().map { it.artifactId }
                }.toSet()
                picturesByLine[-1]?.takeIf { it.isNotEmpty() }?.let { orphaned ->
                    item(key = "orion-chat-pictures") { OrionPictureStrip(orphaned, onOpenAttachment) }
                }
                val unattached = OrionChatAttachmentPolicy.listed(attachments, inlineArtifactIds)
                if (unattached.isNotEmpty()) {
                    item(key = "orion-chat-attachments") {
                        var showFiles by rememberSaveable { mutableStateOf(true) }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(Modifier.clip(RoundedCornerShape(14.dp)).clickable { showFiles = !showFiles }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text("FILES IN THIS CHAT · ${unattached.size}", color = OrionUiPalette.muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = .9.sp)
                                Icon(if (showFiles) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = OrionUiPalette.muted, modifier = Modifier.size(16.dp))
                            }
                            if (showFiles) unattached.forEach { OrionChatAttachmentCard(it, onOpenAttachment, onShareAttachment) }
                        }
                    }
                }
                // One living line instead of cards: the conversation is the surface, execution streams under it.
                item(key = "orion-live-stream") { OrionLiveStream(displayStatus, effectiveOrbMode) }
                // Task progress is represented by the single Activity Hub card above.
                // Do not append a second copy of the latest activity event to the transcript.
            }
            androidx.compose.animation.AnimatedVisibility(
                visible = showJumpToBottom,
                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 22.dp, bottom = 14.dp),
                enter = fadeIn(tween(120)),
                exit = androidx.compose.animation.fadeOut(tween(100))
            ) {
                Row(
                    Modifier.clip(RoundedCornerShape(22.dp)).background(OrionUiPalette.raised)
                        .border(1.dp, OrionUiPalette.borderStrong, RoundedCornerShape(22.dp))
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
        AnimatedVisibility(selectedImages.isNotEmpty(), enter = fadeIn(animationSpec = tween(180)) + slideInVertically(animationSpec = tween(180)) { it / 3 }) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 17.dp, vertical = 5.dp)
                    .clip(RoundedCornerShape(14.dp)).background(ChatPanelRaised)
                    .border(1.dp, ChatHairline, RoundedCornerShape(14.dp)).padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                selectedImages.take(4).forEachIndexed { index, uri ->
                    Box(Modifier.size(46.dp)) {
                        ImageThumbnail(uri, Modifier.fillMaxSize())
                        Box(
                            Modifier.align(Alignment.TopEnd).size(32.dp).clip(CircleShape)
                                .background(OrionUiPalette.background)
                                .semantics { contentDescription = "Remove attached image ${index + 1}"; role = Role.Button }
                                .clickable { onRemoveImage(index) },
                            contentAlignment = Alignment.Center
                        ) { Text("×", color = ChatCopy, fontSize = 15.sp, lineHeight = 16.sp) }
                    }
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text("${selectedImages.size} image${if (selectedImages.size == 1) "" else "s"} attached", color = ChatCopy, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Text("Ready to analyse together", color = ChatMuted, fontSize = 11.sp)
                }
                Text("Clear", color = ChatMuted, fontSize = 10.sp, modifier = Modifier.heightIn(min = 44.dp)
                    .clickable(role = Role.Button) { selectedImages.indices.reversed().forEach(onRemoveImage) }
                    .semantics { contentDescription = "Remove all attached images"; role = Role.Button }
                    .padding(horizontal = 8.dp, vertical = 10.dp))
            }
        }

        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            AnimatedVisibility(
                visible = editingOriginal != null,
                enter = fadeIn(animationSpec = tween(150)) + slideInVertically(animationSpec = tween(150)) { it / 3 },
                exit = androidx.compose.animation.fadeOut(animationSpec = tween(120))
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 7.dp).clip(RoundedCornerShape(9.dp))
                        .background(OrionUiPalette.panel).border(1.dp, OrionUiPalette.border, RoundedCornerShape(9.dp))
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
                            .clickable(role = Role.Button) { editingOriginal = null; draft = "" }
                            .semantics { contentDescription = "Cancel message editing"; role = Role.Button }
                            .padding(horizontal = 10.dp, vertical = 12.dp))
                }
            }
            if (draft.isEmpty() && editingOriginal == null) OrionQuickBar(onEverything = { showEverything = true }, modifier = Modifier.padding(bottom = 8.dp))
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp))
                    .background(OrionUiPalette.panel)
                    .border(1.dp, OrionUiPalette.border, RoundedCornerShape(26.dp)).padding(start = 7.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(38.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onPickImage)
                        .semantics { contentDescription = "Attach file or image"; role = Role.Button },
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.Add, null, tint = ChatMuted, modifier = Modifier.size(22.dp)) }
                Box(Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 9.dp)) {
                    if (draft.isEmpty()) Text(if (busy || effectiveOrbMode != OrbView.Mode.IDLE) "Type to Orion while you talk…" else if (commandMode) "Describe the task…" else "Ask Orion anything…", color = OrionUiPalette.muted.copy(alpha = .85f), fontSize = 15.sp)
                    BasicTextField(
                        value = draft, onValueChange = { draft = it },
                        modifier = Modifier.fillMaxWidth().focusRequester(composerFocusRequester).semantics { contentDescription = if (commandMode) "Describe a task for Orion" else "Message Orion" },
                        textStyle = TextStyle(color = ChatCopy, fontSize = 15.sp, lineHeight = 21.sp),
                        keyboardOptions = KeyboardOptions(
                            capitalization = if (commandMode) androidx.compose.ui.text.input.KeyboardCapitalization.None else androidx.compose.ui.text.input.KeyboardCapitalization.Sentences,
                            autoCorrect = !commandMode,
                            imeAction = ImeAction.Default
                        ),
                        maxLines = 5
                    )
                }
                if (draft.isBlank() && selectedImages.isEmpty() && !busy) {
                    ComposerButton(Icons.Rounded.GraphicEq, "Start live voice", onVoice, secondary = false)
                } else {
                    ComposerButton(
                        if (busy && draft.isBlank()) Icons.Rounded.Stop else Icons.Rounded.Send,
                        if (busy && draft.isBlank()) "Stop response" else "Send message",
                        { if (busy && draft.isBlank()) onStop() else submitDraft() },
                        secondary = busy && draft.isBlank()
                    )
                }
            }
        }
    }
    inlineBrowserUrl?.let { url ->
        ChatInlineBrowserDialog(
            initialUrl = url,
            onDismiss = { inlineBrowserUrl = null },
            onOpenFullBrowser = { target -> onBrowser(target) }
        )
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
            Modifier.fillMaxWidth(.76f).fillMaxHeight(.58f).clip(RoundedCornerShape(20.dp))
                .background(OrionUiPalette.panel).border(1.dp, OrionUiPalette.borderStrong, RoundedCornerShape(18.dp)).padding(10.dp)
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
                    .border(1.dp, OrionUiPalette.borderStrong, RoundedCornerShape(12.dp))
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
    onDelete: (OrionSavedChat) -> Unit
) {
    var query by rememberSaveable { mutableStateOf("") }
    val filtered = remember(chats, query) {
        val needle = query.trim().lowercase()
        if (needle.isBlank()) chats else chats.filter { chat ->
            chat.title.lowercase().contains(needle) ||
                chat.messages.any { it.second.lowercase().contains(needle) }
        }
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
                .border(1.dp, OrionUiPalette.borderStrong, RoundedCornerShape(12.dp))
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
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
                            .background(OrionUiPalette.panel)
                            .border(1.dp, OrionUiPalette.border, RoundedCornerShape(13.dp))
                            .clickable { onOpen(chat) }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(chat.title.ifBlank { "Untitled conversation" }, color = OrionUiPalette.text,
                                fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f))
                            Text("Rename", color = OrionUiPalette.secondaryText, fontSize = 10.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(8.dp))
                                    .clickable(role = Role.Button) { onRename(chat) }
                                    .semantics { contentDescription = "Rename conversation"; role = Role.Button }
                                    .padding(horizontal = 8.dp, vertical = 12.dp))
                            Text("Delete", color = OrionUiPalette.danger.copy(alpha = .85f), fontSize = 10.sp,
                                modifier = Modifier.heightIn(min = 40.dp).clip(RoundedCornerShape(8.dp))
                                    .clickable(role = Role.Button) { onDelete(chat) }
                                    .semantics { contentDescription = "Delete conversation"; role = Role.Button }
                                    .padding(horizontal = 8.dp, vertical = 12.dp))
                        }
                        Text(dateFormat.format(java.util.Date(chat.timestamp)) + "  ·  " +
                            chat.messages.size + " messages", color = OrionUiPalette.muted, fontSize = 10.sp)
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
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("PICTURES · ${pictures.size}", color = OrionUiPalette.muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = .9.sp)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(start = 2.dp, end = 22.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            pictures.forEach { a ->
                ImageThumbnail(
                    Uri.fromFile(OrionChatAttachmentStore.file(ctx, a)),
                    Modifier.size(width = 172.dp, height = 172.dp).clip(RoundedCornerShape(16.dp))
                        .border(1.dp, OrionUiPalette.border, RoundedCornerShape(16.dp))
                        .clickable { onOpenAttachment(a) }
                )
            }
        }
    }
}

@Composable
private fun TopBarTab(label: String, active: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(
        targetValue = if (active) OrionUiPalette.elevated else Color.Transparent,
        animationSpec = tween(180),
        label = "topbar-tab-fill-" + label
    )
    val tint by animateColorAsState(
        targetValue = if (active) OrionUiPalette.text else OrionUiPalette.muted,
        animationSpec = tween(180),
        label = "topbar-tab-tint-" + label
    )
    Box(
        Modifier.heightIn(min = 32.dp).clip(RoundedCornerShape(50)).background(fill)
            .clickable(role = Role.Button) { onClick() }
            .semantics { contentDescription = label + " view"; role = Role.Button }
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = tint, fontSize = 10.5.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium)
    }
}

private data class OrionStarter(val title: String, val detail: String, val prompt: String)

/** Calm first-run state for an empty conversation: one clear welcome and a few one-tap starters. */
@Composable
private fun OrionWelcomeState(onPrompt: (String) -> Unit) {
    val ctx = LocalContext.current
    val entityName = remember { Prefs.orionEntityName(ctx) }
    val starters = remember {
        listOf(
            OrionStarter("Research", "Investigate a topic with sources", "Help me research a topic. Ask what topic I want to investigate."),
            OrionStarter("Plan", "Turn a goal into clear steps", "Help me create a practical step-by-step plan. Ask what I want to achieve."),
            OrionStarter("Explain", "Make a hard idea simple", "Explain a difficult idea with a practical example."),
            OrionStarter("Phone action", "Open apps and run tasks on this phone", "Help me open an app or perform a phone action. Ask which app or action I want."),
            OrionStarter("Memory", "Recall what you saved before", "Recall my saved memories and summarize the relevant entries."),
            OrionStarter("Skills", "See what Orion can do", "List my registered Orion skills, show which are enabled, their purpose and allowed tools. Do not run a skill.")
        )
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(Modifier.size(112.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.size(108.dp).clip(CircleShape).background(Brush.radialGradient(listOf(ChatMint.copy(alpha = .16f), Color.Transparent))))
            OrionOrb(Modifier.size(78.dp), busy = false)
        }
        Spacer(Modifier.height(10.dp))
        Text(entityName.uppercase(), color = ChatMint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.2.sp)
        Spacer(Modifier.height(8.dp))
        Text("What shall we do today?", color = ChatCopy, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center, lineHeight = 30.sp)
        Spacer(Modifier.height(8.dp))
        Text("Ask once. Orion can plan, use tools and bring the result back here.", color = ChatMuted, fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center)
        Spacer(Modifier.height(22.dp))
        starters.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                row.forEach { starter ->
                    Column(
                        Modifier.weight(1f).heightIn(min = 82.dp).clip(RoundedCornerShape(16.dp))
                            .background(OrionUiPalette.panel).border(1.dp, OrionUiPalette.border, RoundedCornerShape(16.dp))
                            .clickable(role = Role.Button) { onPrompt(starter.prompt) }
                            .semantics { contentDescription = "Start with " + starter.title; role = Role.Button }
                            .padding(horizontal = 13.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(starter.title, color = ChatCopy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(starter.detail, color = ChatMuted, fontSize = 10.5.sp, lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}

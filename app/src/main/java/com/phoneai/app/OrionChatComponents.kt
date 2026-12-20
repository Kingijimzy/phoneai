package com.phoneai.app

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.VolumeUp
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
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
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.sp
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.draw.scale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.animation.fadeOut
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically

private val ChatInk = OrionUiPalette.background
private val ChatPanel = OrionUiPalette.panel
private val ChatPanelRaised = OrionUiPalette.raised
private val ChatMint = OrionUiPalette.accent
private val ChatCopy = OrionUiPalette.text
private val ChatMuted = OrionUiPalette.muted
private val ChatHairline = OrionUiPalette.border

@Composable
internal fun ImageThumbnail(uri: Uri, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<Bitmap?>(initialValue = null, uri) {
        value = withContext(Dispatchers.IO) {
            try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
                    val options = BitmapFactory.Options().apply {
                        inSampleSize = orionImageSampleSize(bounds.outWidth, bounds.outHeight)
                    }
                    BitmapFactory.decodeStream(input, null, options)
                }
            } catch (_: Exception) { null }
        }
    }
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(ChatPanelRaised)
            .softEdge(RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(bitmap!!.asImageBitmap(), contentDescription = "Selected image preview",
                modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        } else {
            Box(Modifier.fillMaxSize().background(ChatHairline.copy(alpha = 0.5f)))
        }
    }
}

@Composable
private fun ModePill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val pillFill by animateColorAsState(
        targetValue = if (selected) OrionUiPalette.border else Color.Transparent,
        animationSpec = OrionMotion.resize(),
        label = "mode-pill-fill"
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) ChatMint else ChatMuted,
        animationSpec = OrionMotion.short(),
        label = "mode-pill-label"
    )
    Box(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .background(pillFill)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = "$label mode"; role = Role.Button }
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = labelColor, fontSize = 12.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
    }
}

private enum class OrionReplyType { NORMAL, RESEARCH, CODE, TASK, MCP, DIAGRAM }

private fun classifyOrionReply(item: OrionChatLine): OrionReplyType {
    if (item.kind == "note") return OrionReplyType.TASK
    // New messages carry explicit block types. Legacy text is adapted at restoration time;
    // ordinary prose is never promoted to a tool/task card because it contains a keyword.
    val blocks = item.content.blocks
    if (blocks.any { it is OrionMessageBlock.Code }) return OrionReplyType.CODE
    if (blocks.any { it is OrionMessageBlock.Terminal || it is OrionMessageBlock.Approval ||
            it is OrionMessageBlock.TaskReceipt || it is OrionMessageBlock.GeneratedFile }) return OrionReplyType.TASK
    if (blocks.any { it is OrionMessageBlock.ToolResult }) return OrionReplyType.MCP
    if (blocks.any { it is OrionMessageBlock.Research }) return OrionReplyType.RESEARCH
    if (parseOrionDiagram(item.text) != null) return OrionReplyType.DIAGRAM
    return OrionReplyType.NORMAL
}

/** Saved code and files get a tappable chip under the reply; the plain-text marker line for the same file is noise. */
internal fun withoutSavedFileLines(text: String): String {
    if (!text.contains("saved to", true)) return text
    val kept = text.lines().filterNot { line ->
        val t = line.trim()
        (t.startsWith("▣ ") && t.contains("saved to workspace", true)) || (t.startsWith("▤ code") && t.contains("saved to your workspace", true))
    }
    return kept.joinToString("\n").trim().ifBlank { text }
}

@Composable
private fun OrionStructuredBlockCard(
    block: OrionMessageBlock,
    onOpenBrowser: (String?) -> Unit,
    attachment: OrionChatAttachmentStore.Attachment?,
    onOpenAttachment: (OrionChatAttachmentStore.Attachment) -> Unit,
    onShareAttachment: (OrionChatAttachmentStore.Attachment) -> Unit
) {
    val mono = androidx.compose.ui.text.font.FontFamily.Monospace
    val clipboard = LocalClipboardManager.current
    when (block) {
        is OrionMessageBlock.Text -> Text(block.markdown, color = ChatCopy, fontSize = 13.sp, lineHeight = 20.sp)
        is OrionMessageBlock.Code -> OrionCompactCodeCard(block)
        is OrionMessageBlock.Terminal -> OrionCompactTerminalCard(block)
        is OrionMessageBlock.GeneratedFile -> {
            val stored = resolveGeneratedFileAttachment(block, attachment)
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.panel)
                    .softEdge(RoundedCornerShape(10.dp)).padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.background)
                            .softEdge(RoundedCornerShape(10.dp)),
                        contentAlignment = Alignment.Center
                    ) { Text(orionFileKind(block.fileName, block.mimeType), color = OrionUiPalette.text, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = .6.sp) }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(block.fileName, color = ChatCopy, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
                        Text(orionHumanSize(block.sizeBytes) + " · " + block.state, color = ChatMuted, fontSize = 11.sp)
                    }
                }
                if (stored != null) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("OPEN", color = OrionUiPalette.text, fontSize = 11.sp,
                            fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onOpenAttachment(stored) }.padding(vertical = 8.dp))
                        Text("SHARE", color = OrionUiPalette.secondaryText, fontSize = 10.sp,
                            fontWeight = FontWeight.Bold, modifier = Modifier.clickable { onShareAttachment(stored) }.padding(vertical = 8.dp))
                    }
                } else {
                    Text("The saved artifact is unavailable in this conversation. No file action is available.",
                        color = ChatMuted, fontSize = 9.sp, lineHeight = 13.sp)
                }
            }
        }
        is OrionMessageBlock.Approval -> {
            val accent = if (block.state.equals("pending", true)) OrionUiPalette.warning else OrionUiPalette.secondaryText
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.panel)
                    .border(1.dp, accent, RoundedCornerShape(10.dp)).padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("APPROVAL", color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.weight(1f))
                    Text(block.state.uppercase(), color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
                Text(block.title, color = ChatCopy, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                Text(block.details, color = OrionUiPalette.secondaryText, fontSize = 11.sp, lineHeight = 16.sp)
                Text("Risk: " + block.risk, color = accent, fontSize = 10.sp)
            }
        }
        is OrionMessageBlock.TaskReceipt -> {
            val receiptAccent = when (block.status.lowercase()) {
                "failed", "error" -> OrionUiPalette.danger
                "cancelled", "canceled", "interrupted" -> OrionUiPalette.warning
                "waiting", "pending", "approval_required" -> OrionUiPalette.warning
                "completed", "success", "succeeded", "verified" -> OrionUiPalette.success
                else -> OrionUiPalette.secondaryText
            }
            Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.panel)
                .softEdge(RoundedCornerShape(10.dp)).padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("TASK RECEIPT", color = OrionUiPalette.secondaryText, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                Text(block.status.uppercase(), color = receiptAccent, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            }
            Text(block.objective, color = ChatCopy, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            block.steps.forEachIndexed { index, step ->
                Text((index + 1).toString() + ". " + step, color = ChatMuted, fontSize = 10.sp)
            }
            if (block.evidence.isNotBlank()) Text(block.evidence.take(1600), color = ChatMuted, fontSize = 9.sp, lineHeight = 13.sp)
            }
        }
        is OrionMessageBlock.Thinking -> Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(9.dp)).background(OrionUiPalette.panel).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            TaskGlyph(OrionTaskMotion.kindForPhase(block.phase))
            Text(orionWorkingPhrase(block.phase), color = OrionUiPalette.secondaryText, fontSize = 11.sp)
        }
        is OrionMessageBlock.ToolResult -> Text(block.summary, color = ChatCopy, fontSize = 12.sp, lineHeight = 18.sp)
        is OrionMessageBlock.Research -> Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(block.summary, color = ChatCopy, fontSize = 12.sp, lineHeight = 18.sp)
            block.sources.forEach { source ->
                Text(source, color = OrionUiPalette.secondaryText, fontSize = 10.sp,
                    modifier = Modifier.clickable { onOpenBrowser(source) })
            }
        }
        is OrionMessageBlock.Image -> ImageResultCard(block.legacyPayload)
        is OrionMessageBlock.Preview -> PagePreviewCard(block.legacyPayload)
        is OrionMessageBlock.Chart -> OrionChartCard(block)
        is OrionMessageBlock.Ui -> OrionGenUiView(block.spec)
    }
}

@Composable
private fun OrionCompactCodeCard(block: OrionMessageBlock.Code) {
    var expanded by remember(block.filename, block.source.hashCode()) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val lines = remember(block.source) { block.source.lines() }
    val shape = RoundedCornerShape(14.dp)
    Column(Modifier.fillMaxWidth().clip(shape).background(Color(0xFF0B0B0C)).animateContentSize(OrionMotion.resize())) {
        Row(
            Modifier.fillMaxWidth().background(Color(0x14FFFFFF)).clickable { expanded = !expanded }.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(block.language.ifBlank { "code" }.uppercase(), color = ChatMuted, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp,
                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0x1FFFFFFF)).padding(horizontal = 7.dp, vertical = 2.dp))
            Text(block.filename ?: "${lines.size} lines", color = ChatCopy, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("Copy", color = OrionUiPalette.secondaryText, fontSize = 11.sp,
                modifier = Modifier.clip(RoundedCornerShape(50)).clickable { clipboard.setText(AnnotatedString(block.source)) }.padding(horizontal = 8.dp, vertical = 4.dp))
            Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = ChatMuted, modifier = Modifier.size(18.dp))
        }
        val shown = if (expanded) lines.take(400) else lines.take(4)
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(shown.indices.joinToString("\n") { (it + 1).toString() }, color = ChatMuted.copy(alpha = .55f), fontSize = 11.sp, lineHeight = 16.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, textAlign = androidx.compose.ui.text.style.TextAlign.End)
            Column {
                shown.forEach { line ->
                    Text(highlightCode(line.take(400)), color = ChatCopy, fontSize = 11.sp, lineHeight = 16.sp, softWrap = false,
                        fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                }
            }
        }
        if (!expanded && lines.size > 4) Text("${lines.size - 4} more lines", color = ChatMuted, fontSize = 11.sp,
            modifier = Modifier.clickable { expanded = true }.padding(start = 12.dp, end = 12.dp, bottom = 10.dp))
    }
}

@Composable
private fun OrionCompactTerminalCard(block: OrionMessageBlock.Terminal) {
    // Commands live in the Orion Computer sheet (tap the live line); the conversation stays clean.
    if (!block.state.equals("failed", true) && (block.exitCode == null || block.exitCode == 0)) return
    var expanded by remember(block.command, block.state, block.exitCode) { mutableStateOf(false) }
    val failed = block.state.equals("failed", true) || (block.exitCode != null && block.exitCode != 0)
    val accent = if (failed) OrionUiPalette.danger else if (block.state.equals("running", true)) OrionUiPalette.warning else OrionUiPalette.success
    Column(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
            Text(if (failed) "✕" else if (block.state.equals("running", true)) "…" else "✓", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text("  " + (block.command.ifBlank { "command" }), color = ChatCopy, fontSize = 11.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text((block.exitCode?.let { "exit $it  " } ?: "") + if (expanded) "⌃" else "⌄", color = ChatMuted, fontSize = 10.sp)
        }
        if (expanded) {
            if (block.source.isNotBlank()) Text(block.source.take(1200), color = ChatMuted, fontSize = 9.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
            if (block.stdout.isNotBlank()) Text(block.stdout.takeLast(1600), color = ChatCopy, fontSize = 10.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, lineHeight = 14.sp)
            if (block.stderr.isNotBlank()) Text(block.stderr.takeLast(1200), color = OrionUiPalette.danger,
                fontSize = 10.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace, lineHeight = 14.sp)
        }
    }
}

internal fun resolveGeneratedFileAttachment(
    block: OrionMessageBlock.GeneratedFile,
    attachment: OrionChatAttachmentStore.Attachment?
): OrionChatAttachmentStore.Attachment? {
    if (block.artifactId.isBlank() || block.sha256.isBlank()) return null
    return attachment?.takeIf {
        it.id == block.artifactId &&
            it.name == block.fileName &&
            it.mimeType == block.mimeType &&
            it.sizeBytes == block.sizeBytes &&
            it.sha256.equals(block.sha256, ignoreCase = true)
    }
}

@Composable
internal fun ChatBubble(
    item: OrionChatLine,
    onOpenBrowser: (String?) -> Unit,
    attachments: List<OrionChatAttachmentStore.Attachment> = emptyList(),
    onOpenAttachment: (OrionChatAttachmentStore.Attachment) -> Unit = {},
    onShareAttachment: (OrionChatAttachmentStore.Attachment) -> Unit = {},
    onRetry: (() -> Unit)? = null,
    onEdit: ((original: String, draft: String) -> Unit)? = null
) {
    val chatContext = LocalContext.current
    val mine = item.kind == "me"
    val note = item.kind == "note"
    val replyType = if (mine) OrionReplyType.NORMAL else classifyOrionReply(item)
    val primaryBlock = item.content.blocks.firstOrNull()
    val clipboard = LocalClipboardManager.current
    var actionsVisible by remember(item.id) { mutableStateOf(false) }
    var openBlock by remember(item.id) { mutableStateOf(false) }
    // Only things that need attention stay boxed (approvals, files, images, diagrams, notes); ordinary replies flow as plain text.
    val framed = !mine && replyType != OrionReplyType.NORMAL && (replyType == OrionReplyType.DIAGRAM ||
        primaryBlock is OrionMessageBlock.Approval || primaryBlock is OrionMessageBlock.GeneratedFile || primaryBlock is OrionMessageBlock.Image || primaryBlock is OrionMessageBlock.Preview || primaryBlock is OrionMessageBlock.Chart)
    // Terminal runs are already a one-line chip; they get no second frame, header or ORION tag.
    val needsAttention = item.content.blocks.any { it is OrionMessageBlock.Approval } || item.text.contains("APPROVAL REQUIRED")
    val bare = note && ((item.content.blocks.isNotEmpty() && item.content.blocks.all { it is OrionMessageBlock.Terminal }) || !needsAttention)
    val pictureOnly = mine && item.imageUri != null && item.text.isBlank()
    val boxed = framed && primaryBlock is OrionMessageBlock.Approval
    val collapsible = !mine && ((boxed) || (note && !bare && !item.text.startsWith("[")))
    AnimatedVisibility(
        visible = true,
        enter = OrionMotion.messageEnter()
    ) {
        Column(
            Modifier.fillMaxWidth().animateContentSize(animationSpec = OrionMotion.resize()),
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start
        ) {
            Column(
                (if (mine) Modifier.widthIn(max = 336.dp) else Modifier.fillMaxWidth(if (note) 1f else .98f))
                    .then(
                        if (pictureOnly) Modifier
                        else if (mine) Modifier.clip(RoundedCornerShape(22.dp)).background(Color(0xFF1C1C21))
                        else if (note && !bare) Modifier
                        else if (boxed) Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(when (replyType) {
                                OrionReplyType.RESEARCH -> OrionUiPalette.panel
                                OrionReplyType.CODE -> OrionUiPalette.panel
                                OrionReplyType.TASK -> OrionUiPalette.panel
                                OrionReplyType.MCP -> OrionUiPalette.panel
                                OrionReplyType.DIAGRAM -> OrionUiPalette.panel
                                else -> Color.Transparent
                            })
                        else Modifier
                    )
                    .padding(
                        horizontal = if ((mine && !pictureOnly) || boxed) 15.dp else 0.dp,
                        vertical = if ((mine && !pictureOnly) || boxed) 13.dp else if (note && !bare) 2.dp else 0.dp
                    )
            ) {
                if ((note && !bare) || boxed) {
                    Row(Modifier.fillMaxWidth().heightIn(min = 44.dp).clickable(enabled = collapsible) { openBlock = !openBlock }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                        if ((primaryBlock as? OrionMessageBlock.Terminal)?.state == "running") TaskGlyph(OrionTaskMotion.Kind.CODE)
                        Text(
                            when (primaryBlock) {
                                is OrionMessageBlock.Approval -> "Needs your approval"
                                is OrionMessageBlock.Terminal -> "Running a command"
                                is OrionMessageBlock.TaskReceipt -> "Task summary"
                                is OrionMessageBlock.GeneratedFile -> "File created"
                                is OrionMessageBlock.ToolResult -> "Tool result"
                                is OrionMessageBlock.Research -> "Research"
                                is OrionMessageBlock.Thinking -> "Working"
                                is OrionMessageBlock.Image -> "Image"
                                is OrionMessageBlock.Preview -> "Preview"
                                is OrionMessageBlock.Chart -> "Chart"
                                is OrionMessageBlock.Ui -> "Interface"
                                is OrionMessageBlock.Code -> "Writing code"
                                else -> when (replyType) {
                                    OrionReplyType.RESEARCH -> "Research"
                                    OrionReplyType.CODE -> "Writing code"
                                    OrionReplyType.TASK -> "Update"
                                    OrionReplyType.MCP -> "Tool result"
                                    OrionReplyType.DIAGRAM -> "Diagram"
                                    OrionReplyType.NORMAL -> "Activity"
                                }
                            },
                            color = when (primaryBlock) {
                                is OrionMessageBlock.Approval -> OrionUiPalette.warning
                                is OrionMessageBlock.GeneratedFile -> OrionUiPalette.success
                                is OrionMessageBlock.Terminal -> OrionUiPalette.secondaryText
                                else -> if (replyType == OrionReplyType.NORMAL) ChatMint else OrionUiPalette.secondaryText
                            },
                            fontSize = 12.sp, fontWeight = FontWeight.Medium
                        )
                        Spacer(Modifier.weight(1f))
                        // no brand tag: the assistant name already identifies the speaker
                        if (collapsible) Icon(if (openBlock) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = ChatMuted, modifier = Modifier.size(16.dp))
                    }
                    Spacer(Modifier.height(7.dp))
                }
                when {
                    item.content.blocks.any { it !is OrionMessageBlock.Text } -> Column(
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        item.content.blocks.forEach { block ->
                            when (block) {
                                is OrionMessageBlock.Text -> OrionRichText(
                                    OrionThinkTags.strip(block.markdown), onOpenBrowser, onTap = { actionsVisible = !actionsVisible }
                                )
                                else -> OrionStructuredBlockCard(
                                    block = block,
                                    onOpenBrowser = onOpenBrowser,
                                    attachment = (block as? OrionMessageBlock.GeneratedFile)?.let { generated ->
                                        attachments.firstOrNull { resolveGeneratedFileAttachment(generated, it) != null }
                                    },
                                    onOpenAttachment = onOpenAttachment,
                                    onShareAttachment = onShareAttachment
                                )
                            }
                        }
                    }
                    note && item.text.startsWith("[BROWSER:") -> BrowserActivityCard(item.text) { url -> onOpenBrowser(url) }
                    !mine && !note && replyType == OrionReplyType.DIAGRAM -> DiagramCard(item.text)
                    else -> {
                        if (!mine && !note) {
                            val (shownBody, stickers) = remember(item.text) { OrionStickers.split(OrionThinkTags.strip(withoutSavedFileLines(item.text))) }
                            if (stickers.isNotEmpty()) {
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    stickers.forEach { Text(it, fontSize = 46.sp) }
                                }
                            }
                            if (shownBody.isNotBlank()) OrionRichText(
                                shownBody, onOpenBrowser, onTap = { actionsVisible = !actionsVisible },
                                maxLines = if (collapsible && !openBlock) 3 else Int.MAX_VALUE
                            )
                        } else {
                            val (mineBody, mineFiles, minePasted) = remember(item.text) {
                                if (mine && !note) {
                                    val (afterPaste, pasted) = OrionPaste.extract(item.text)
                                    val (body, files) = OrionSentFiles.split(afterPaste)
                                    Triple(body, files, pasted)
                                } else Triple(item.text, emptyList<String>(), emptyList<String>())
                            }
                            val longMine = mine && !note && (mineBody.length > 900 || mineBody.count { it == '\n' } > 14)
                            var mineOpen by remember(item.text) { mutableStateOf(false) }
                            if (mineBody.isNotBlank()) Text(
                                text = AnnotatedString(mineBody),
                                color = if (note) ChatMuted else ChatCopy,
                                fontSize = if (note) 12.sp else 14.sp,
                                lineHeight = if (note) 18.sp else 22.sp,
                                maxLines = if (longMine && !mineOpen) 14 else if ((collapsible || note) && !openBlock) (if (note) 2 else 3) else Int.MAX_VALUE,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.animateContentSize(OrionMotion.resize()).clickable { if (longMine) mineOpen = !mineOpen else if (collapsible || note) openBlock = !openBlock else actionsVisible = !actionsVisible }
                            )
                            mineFiles.forEach { fileName ->
                                val saved = attachments.firstOrNull { it.name == fileName }
                                Spacer(Modifier.height(8.dp))
                                Row(
                                    Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF26262D))
                                        .clickable(enabled = saved != null, role = Role.Button) { saved?.let(onOpenAttachment) }
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFF34343D)), contentAlignment = Alignment.Center) {
                                        Text(OrionSentFiles.extension(fileName), color = ChatMint, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                                    }
                                    Column(Modifier.weight(1f)) {
                                        Text(fileName, color = ChatCopy, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(listOfNotNull("Attached", saved?.sizeBytes?.let { OrionSentFiles.size(it) }?.takeIf { it.isNotBlank() }).joinToString(" · "), color = ChatMuted, fontSize = 11.sp)
                                    }
                                }
                            }
                            minePasted.forEachIndexed { i, block ->
                                Spacer(Modifier.height(8.dp))
                                PastedContentCard(block, key = "${item.id}:$i")
                            }
                            if (longMine) Row(
                                Modifier.padding(top = 6.dp).heightIn(min = 40.dp).clip(RoundedCornerShape(50))
                                    .background(Color(0x14FFFFFF)).clickable(role = Role.Button) { mineOpen = !mineOpen }
                                    .semantics { contentDescription = if (mineOpen) "Show less of this message" else "Show the full message"; role = Role.Button }
                                    .padding(horizontal = 11.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(if (mineOpen) "Show less" else "Show full message", color = ChatCopy, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                Icon(if (mineOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = ChatMint, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
                if (pictureOnly) {
                    var viewing by remember(item.id) { mutableStateOf<Uri?>(null) }
                    OrionImageGrid(listOf(item.imageUri!!) + item.moreImages, onOpen = { viewing = it })
                    viewing?.let { OrionImageViewer(it, onDismiss = { viewing = null }) }
                } else if (item.imageUri != null) {
                    Spacer(Modifier.height(9.dp))
                    var viewImage by remember { mutableStateOf(false) }
                    OrionImageCard(item.imageUri, maxWidth = if (mine) 240.dp else 360.dp, maxHeight = if (mine) 300.dp else 480.dp, onClick = { viewImage = true })
                    if (viewImage) OrionImageViewer(item.imageUri, onDismiss = { viewImage = false })
                }
                if (!mine && !note) OrionSourcesRow(item.text, onOpenBrowser)
                if (!mine && !note) OrionArtifactCardRow(item.text)
                AnimatedVisibility(visible = actionsVisible && !note, enter = OrionMotion.chipEnter(), exit = OrionMotion.chipExit()) {
                    val actionShape = RoundedCornerShape(20.dp)
                    Row(
                        Modifier.padding(top = 8.dp).clip(actionShape).background(OrionUiPalette.panel)
                            .border(1.dp, OrionUiPalette.border, actionShape).padding(horizontal = 4.dp, vertical = 3.dp),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ChatActionChip(Icons.Rounded.ContentCopy, "Copy", ChatCopy) {
                            clipboard.setText(AnnotatedString(OrionPaste.plain(item.text))); actionsVisible = false
                        }
                        ChatActionChip(Icons.Rounded.VolumeUp, "Speak", ChatCopy) {
                            val service = PhoneAiService.instance
                            if (service != null) service.speakMessage(OrionPaste.plain(item.text))
                            else android.widget.Toast.makeText(chatContext, "Orion is not running yet.", android.widget.Toast.LENGTH_SHORT).show()
                            actionsVisible = false
                        }
                        ChatActionChip(Icons.Rounded.Share, "Share", ChatCopy) {
                            orionShareMessage(chatContext, OrionPaste.plain(item.text)); actionsVisible = false
                        }
                        if (mine && onEdit != null && OrionPaste.plain(item.text).isNotBlank()) {
                            ChatActionChip(Icons.Rounded.Edit, "Edit", ChatCopy) {
                                actionsVisible = false
                                onEdit(item.text, OrionPaste.plain(item.text))
                            }
                        }
                        if (!mine && onRetry != null) ChatActionChip(Icons.Rounded.Refresh, "Retry", ChatCopy) {
                            actionsVisible = false; onRetry()
                        }
                        ChatActionChip(Icons.Rounded.VisibilityOff, "Close", ChatMuted) { actionsVisible = false }
                    }
                }
            }
            if (!note) {
                val timeLabel = remember(item.id) { orionMessageTime(item.id) }
                if (timeLabel != null) Text(
                    timeLabel, color = ChatMuted, fontSize = 10.sp,
                    modifier = Modifier.padding(top = 4.dp, start = if (mine) 0.dp else 2.dp, end = if (mine) 2.dp else 0.dp)
                )
            }
        }
    }
}

/** Share one message as plain text through the Android share sheet. */
internal fun orionShareMessage(context: android.content.Context, text: String) {
    val body = text.trim()
    if (body.isEmpty()) return
    runCatching {
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(android.content.Intent.EXTRA_TEXT, body)
        }
        context.startActivity(android.content.Intent.createChooser(send, "Share message"))
    }
}

/** Calendar day of a message id, or null for legacy ids that carry no time. */
internal fun orionDayKey(id: Long): String? {
    if (id !in 1_000_000_000_000L..4_000_000_000_000L) return null
    return runCatching { java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.getDefault()).format(java.util.Date(id)) }.getOrNull()
}

/** Day heading between messages: Today, Yesterday, or a short date. */
internal fun orionDayLabel(id: Long, now: Long = System.currentTimeMillis()): String? {
    val key = orionDayKey(id) ?: return null
    val today = orionDayKey(now) ?: return null
    if (key == today) return "Today"
    val cal = java.util.Calendar.getInstance().apply { timeInMillis = now; add(java.util.Calendar.DAY_OF_YEAR, -1) }
    if (key == orionDayKey(cal.timeInMillis)) return "Yesterday"
    return runCatching {
        val sameYear = java.text.SimpleDateFormat("yyyy", java.util.Locale.getDefault()).format(java.util.Date(id)) ==
            java.text.SimpleDateFormat("yyyy", java.util.Locale.getDefault()).format(java.util.Date(now))
        java.text.SimpleDateFormat(if (sameYear) "EEEE, d MMMM" else "d MMMM yyyy", java.util.Locale.getDefault()).format(java.util.Date(id))
    }.getOrNull()
}

/** Small local time under a message; only real epoch ids (new messages and saved history) show it. */
internal fun orionMessageTime(id: Long): String? {
    if (id !in 1_000_000_000_000L..4_000_000_000_000L) return null
    return runCatching {
        val fmt = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.getDefault())
        val sameDay = fmt.format(java.util.Date(id)) == fmt.format(java.util.Date(System.currentTimeMillis()))
        java.text.SimpleDateFormat(if (sameDay) "HH:mm" else "d MMM, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(id))
    }.getOrNull()
}

@Composable
private fun DiagramCard(raw: String) {
    val model = remember(raw) { parseOrionDiagram(raw) }
    if (model == null) {
        Text(raw, color = ChatCopy, fontSize = 13.sp, lineHeight = 19.sp)
        return
    }
    val horizontal = model.direction == "LR" || model.direction == "RL"
    val orderedIds = remember(model) {
        val connected = model.edges.flatMap { listOf(it.from, it.to) }.distinct()
        (connected + model.nodes.map { it.id }).distinct().let {
            if (model.direction == "RL" || model.direction == "BT") it.reversed() else it
        }
    }
    val byId = remember(model) { model.nodes.associateBy { it.id } }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
            .background(OrionUiPalette.panel)
            .softEdge(RoundedCornerShape(12.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Text("FLOW", color = OrionUiPalette.muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
        if (horizontal) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                orderedIds.forEachIndexed { index, id ->
                    DiagramNodeChip(byId[id]?.label ?: id, index == 0)
                    if (index < orderedIds.lastIndex) Text("→", color = OrionUiPalette.accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                }
            }
        } else {
            Column(
                Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                orderedIds.forEachIndexed { index, id ->
                    DiagramNodeChip(byId[id]?.label ?: id, index == 0)
                    if (index < orderedIds.lastIndex) Text("↓", color = OrionUiPalette.accent, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text(
            "${model.nodes.size} nodes · ${model.edges.size} connections",
            color = OrionUiPalette.muted, fontSize = 9.sp
        )
    }
}

@Composable
private fun DiagramNodeChip(label: String, first: Boolean) {
    Box(
        Modifier.widthIn(min = 120.dp, max = 250.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (first) OrionUiPalette.raised else OrionUiPalette.background)
            .border(1.dp, if (first) OrionUiPalette.accent.copy(alpha = .75f) else OrionUiPalette.borderStrong, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, color = OrionUiPalette.text, fontSize = 12.sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center)
    }
}

@Composable
private fun ShellActivityCard(raw: String) {
    val transcript = remember(raw) { OrionShellTranscriptParser.parse(raw) }
    val failed = transcript.failed
    val running = transcript.running
    val command = transcript.command
    val code = transcript.code
    val output = transcript.output
    val title = when {
        command.startsWith("python", true) -> "Running Python"
        command.startsWith("write ", true) -> "Writing code"
        command.startsWith("cat ", true) -> "Reading a file"
        else -> "Running a command"
    }
    val stateColor = when {
        failed -> OrionUiPalette.danger
        running -> OrionUiPalette.warning
        transcript.phase in setOf("COMPLETE", "DONE", "SUCCESS") -> OrionUiPalette.success
        else -> OrionUiPalette.secondaryText
    }
    val stateLabel = when {
        failed -> "Didn't work"
        running -> "In progress"
        transcript.phase in setOf("COMPLETE", "DONE", "SUCCESS") -> "Done"
        else -> OrionActivityWords.status(transcript.phase)
    }
    val clipboard = LocalClipboardManager.current
    var expanded by remember(raw) { mutableStateOf(false) }
    var open by remember(raw) { mutableStateOf(failed || running) }
    val mono = androidx.compose.ui.text.font.FontFamily.Monospace
    val outputPreview = if (expanded) output.takeLast(8000) else output.takeLast(900)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).animateContentSize(animationSpec = OrionMotion.resize())
            .background(OrionUiPalette.panel)
            .border(1.dp, if (failed) OrionUiPalette.danger else OrionUiPalette.borderStrong, RoundedCornerShape(12.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth().clickable { open = !open }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            Box(Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(stateColor))
            Text(title, color = ChatCopy, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = .8.sp)
            Spacer(Modifier.weight(1f))
            Text(stateLabel, color = stateColor, fontSize = 11.sp)
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = ChatMuted, modifier = Modifier.size(16.dp))
        }
        if (!open) Text(command.take(100), color = ChatMuted, fontSize = 11.sp, fontFamily = mono, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (open) {
            Text(buildAnnotatedString {
                withStyle(SpanStyle(color = stateColor)) { append("\$ ") }
                append(command)
            }, color = OrionUiPalette.text, fontSize = 12.sp, fontFamily = mono)
            if (code.isNotBlank()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("SOURCE", color = OrionUiPalette.muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = .7.sp)
                    Spacer(Modifier.weight(1f))
                    Text("${code.lineSequence().count()} LINES", color = OrionUiPalette.muted, fontSize = 8.sp)
                }
                val lines = code.lines()
                val shown = if (expanded) lines.take(240) else lines.take(10)
                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                        .background(OrionUiPalette.background).padding(8.dp)
                ) {
                    shown.forEachIndexed { n, line ->
                        Row(Modifier.fillMaxWidth()) {
                            Text("${n + 1}".padStart(3), color = OrionUiPalette.muted, fontSize = 10.sp, fontFamily = mono)
                            Spacer(Modifier.width(8.dp))
                            Text(highlightCode(line.take(240)), color = OrionUiPalette.secondaryText,
                                fontSize = 11.sp, lineHeight = 15.sp, fontFamily = mono)
                        }
                    }
                    if (lines.size > 10) Text(
                        if (expanded) "SHOW LESS" else "+${lines.size - 10} more lines",
                        color = OrionUiPalette.secondaryText, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { expanded = !expanded }.padding(top = 6.dp)
                    )
                }
            }
            if (output.isNotBlank()) {
                Text("OUTPUT", color = OrionUiPalette.muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = .6.sp)
                Text(outputPreview, color = if (failed) OrionUiPalette.danger else OrionUiPalette.secondaryText,
                    fontSize = 11.sp, lineHeight = 16.sp, fontFamily = mono)
                if (output.length > 900) {
                    Text(if (expanded) "SHOW LESS OUTPUT" else "SHOW FULL OUTPUT",
                        color = OrionUiPalette.secondaryText, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { expanded = !expanded }.padding(vertical = 2.dp))
                }
            }
            Text("COPY TRANSCRIPT", color = ChatMuted, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable {
                    val complete = buildString {
                        if (command.isNotBlank()) append("\$ ").append(command).append("\n")
                        if (code.isNotBlank()) append("\n").append(code).append("\n")
                        if (output.isNotBlank()) append("\n").append(output)
                    }
                    clipboard.setText(AnnotatedString(complete))
                }.padding(vertical = 2.dp))
        }
    }
}
@Composable
private fun BrowserActivityCard(raw: String, onOpenBrowser: (String?) -> Unit) {
    val failed = raw.startsWith("[BROWSER:FAILED]")
    val url = Regex("(?m)^URL: (https?://\\S+)").find(raw)?.groupValues?.getOrNull(1).orEmpty()
    val result = OrionChatFlood.cleanResult(raw.substringAfter("RESULT:", "").trim().take(700))
    val hasUrl = url.startsWith("https://") || url.startsWith("http://")
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(OrionUiPalette.panel)
            .then(if (hasUrl) Modifier.clickable { onOpenBrowser(url) } else Modifier)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Rounded.Public, contentDescription = null, tint = if (failed) OrionUiPalette.danger else OrionUiPalette.secondaryText, modifier = Modifier.size(20.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (hasUrl) OrionActivityWords.site(url) else "Browsing", color = ChatCopy, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (failed) "Couldn't open this page" + result.takeIf { it.isNotBlank() }?.let { ": " + it.take(90) }.orEmpty()
                else result.takeIf { it.isNotBlank() }?.take(110) ?: "Reading the page…",
                color = ChatMuted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ToolActivityCard(raw: String) {
    val marker = raw.lineSequence().firstOrNull().orEmpty()
    val detail = OrionChatFlood.cleanResult(raw.substringAfter("\n", "")).take(2400)
    val clipboard = LocalClipboardManager.current
    var expanded by remember(raw) { mutableStateOf(false) }
    val warning = marker.startsWith("[APPROVAL:")
    val result = marker.startsWith("[TOOL_RESULT:")
    val failed = marker.contains("ERROR") || marker.contains("FAILED") || marker.contains("DENIED")
    val waiting = marker.contains("WAITING") || marker.contains("PENDING")
    val status = marker.substringAfter(":", "").substringBefore("]").replace("_", " ").ifBlank { "UPDATE" }
    val active = marker.contains("ACTIVE") || marker.contains("RUNNING") || marker.contains("STARTED") || marker.contains("IN_PROGRESS") || marker.contains("WORKING")
    val performance = when {
        detail.contains("browser", true) || detail.contains("http", true) -> "Browsing"
        detail.contains("python", true) || detail.contains("build", true) || detail.contains("code", true) -> "Building"
        detail.contains("screen", true) || detail.contains("click", true) || detail.contains("tap", true) -> "Using phone"
        detail.contains("voice", true) || detail.contains("speech", true) -> "Speaking"
        detail.contains("search", true) || detail.contains("research", true) -> "Researching"
        detail.contains("mcp", true) || detail.contains("connect", true) -> "Connecting"
        else -> "Working"
    }
    val companionStatus = when {
        performance == "Speaking" -> "Speaking"
        performance == "Listening" -> "Listening"
        active -> performance
        else -> "Ready"
    }
    val companionMood = when {
        failed -> CompanionMood.Mood.ALERT
        warning || waiting -> CompanionMood.Mood.WORRIED
        result -> CompanionMood.Mood.HAPPY
        else -> CompanionMood.Mood.CALM
    }
    val title = when {
        warning -> "Needs your approval"
        result -> "Tool result"
        marker.startsWith("[TOOL:") -> "Using a tool"
        else -> "Activity"
    }
    val accent = when {
        failed -> OrionUiPalette.danger
        waiting -> OrionUiPalette.warning
        else -> OrionUiPalette.secondaryText
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(11.dp))
            .background(OrionUiPalette.panel)
            .softEdge(RoundedCornerShape(11.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            AndroidView(
                modifier = Modifier.size(38.dp),
                factory = { context -> CompanionView(context).apply { character = Prefs.avatar(context) } },
                update = { companion ->
                    companion.activity = companionActivityForChatStatus(companionStatus)
                    companion.setMood(companionMood)
                    val eventKey = marker + "|" + detail.take(180)
                    if (companion.tag != eventKey) {
                        companion.tag = eventKey
                        when {
                            failed -> companion.react(CompanionLife.Reaction.FLINCH)
                            result -> companion.react(CompanionLife.Reaction.CELEBRATE)
                        }
                    }
                }
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(title, color = OrionUiPalette.text, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = .6.sp)
                Text(performance, color = OrionUiPalette.muted, fontSize = 9.sp)
            }
            Spacer(Modifier.weight(1f))
            Text(status, color = accent, fontSize = 9.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
        if (detail.isNotBlank()) {
            Text(
                detail,
                color = OrionUiPalette.secondaryText,
                fontSize = 11.sp,
                lineHeight = 16.sp,
                maxLines = if (expanded) 12 else 3,
                overflow = TextOverflow.Ellipsis
            )
            if (detail.length > 150) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (expanded) "SHOW LESS" else "SHOW DETAILS",
                        color = OrionUiPalette.secondaryText,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { expanded = !expanded }.padding(vertical = 5.dp)
                    )
                    Text(
                        "COPY",
                        color = ChatMuted,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            clipboard.setText(AnnotatedString(detail))
                        }.padding(vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskActivityCard(raw: String) {
    val state = Regex("^\\[TASK:([A-Z_]+)]").find(raw)?.groupValues?.getOrNull(1).orEmpty()
    val failed = state == "FAILED"
    val running = state == "RUNNING" || state == "EXECUTE"
    val blocked = state == "BLOCKED" || state == "DENIED"
    val cancelled = state == "CANCELLED"
    val recovering = state == "RECOVER"
    val detail = raw.substringAfter("\n", raw).trim()
    val label = when {
        failed -> "Step didn't work"
        running -> "Working on a step"
        blocked -> "Waiting for you"
        cancelled -> "Stopped"
        recovering -> "Trying another way"
        state == "APPROVAL" -> "Continuing with care"
        state == "APPROVED" -> "Continuing"
        state == "DENIED" -> "Action didn't go through"
        state == "PLANNED" -> "Plan"
        state == "PLAN" -> "Planning"
        state == "CHECK_CAPABILITIES" -> "Checking what's available"
        state == "AUTHORIZE" -> "Checking access"
        state == "VERIFY" -> "Checking the result"
        state == "COMPLETE" -> "Done"
        state == "RECORD" -> "Saving what happened"
        state == "RESULT" -> "Step finished"
        else -> "Update"
    }
    val accent = if (failed || blocked) OrionUiPalette.danger else OrionUiPalette.secondaryText
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
            .background(OrionUiPalette.panel)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            if (failed || cancelled) Icons.Rounded.Stop else if (running || recovering) Icons.Rounded.Bolt else Icons.Rounded.TaskAlt,
            contentDescription = null, tint = accent, modifier = Modifier.size(16.dp)
        )
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, color = ChatCopy, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(OrionActivityWords.cleanNote(detail).take(if (state == "PLANNED") 560 else 300), color = ChatMuted, fontSize = 12.sp, lineHeight = 17.sp)
        }
    }
}

internal fun orionWorkingPhrase(status: String): String {
    val value = status.lowercase()
    return if (listOf("approval", "permission", "awaiting owner", "waiting for you").any { it in value }) "Waiting for your approval"
    else OrionVoice.status(status)
}

internal fun orionModeForStatus(status: String, current: OrbView.Mode): OrbView.Mode {
    if (current != OrbView.Mode.IDLE) return current
    val value = status.lowercase()
    return when {
        listOf("approval", "permission", "awaiting owner", "waiting for you").any { it in value } -> OrbView.Mode.WAITING_APPROVAL
        listOf("error", "failed", "blocked").any { it in value } -> OrbView.Mode.ERROR
        "listen" in value -> OrbView.Mode.LISTENING
        "speak" in value -> OrbView.Mode.SPEAKING
        listOf("execut", "running", "tool", "build", "fix", "repair", "browser", "delegat", "act").any { it in value } -> OrbView.Mode.ACTING
        listOf("think", "plan", "analyz", "research", "search", "work", "solve", "tackl").any { it in value } -> OrbView.Mode.THINKING
        else -> OrbView.Mode.IDLE
    }
}

internal fun orionStatusLabel(status: String, mode: OrbView.Mode, busy: Boolean): String = when (mode) {
    OrbView.Mode.LISTENING -> "Listening"
    OrbView.Mode.SPEAKING -> "Speaking"
    OrbView.Mode.THINKING -> orionWorkingPhrase(status)
    OrbView.Mode.ACTING -> orionWorkingPhrase(status)
    OrbView.Mode.WAITING_APPROVAL -> "Waiting for approval"
    OrbView.Mode.ERROR -> "Needs attention"
    OrbView.Mode.IDLE -> if (busy) orionWorkingPhrase(status) else "Ready"
}

@Composable
fun ThinkingIndicator(status: String = "Thinking", mode: OrbView.Mode = OrbView.Mode.THINKING) {
    val phrase = remember(status) { orionWorkingPhrase(status) }
    val transition = rememberInfiniteTransition(label = "thinking-dots")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(OrionMotion.SHIMMER_PERIOD_MS), RepeatMode.Restart),
        label = "thinking-phase"
    )
    Row(
        Modifier.fillMaxWidth().padding(start = 1.dp, top = 3.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!OrionAppearance.character) OrionOrb(Modifier.size(44.dp), busy = true, mode = mode)
        OrionThinkingText(phrase, ChatMint)
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
            repeat(3) { index ->
                val distance = kotlin.math.abs(((phase * 3f + index) % 3f) - 1.5f) / 1.5f
                Box(Modifier.size(4.dp).scale(0.7f + (1f - distance) * .55f)
                    .clip(CircleShape).background(ChatMint.copy(alpha = .35f + (1f - distance) * .65f)))
            }
        }
    }
}

@Composable
internal fun ComposerButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, onClick: () -> Unit, secondary: Boolean) {
    // The primary action carries a soft halo instead of an outline: one clear point of invitation,
    // and stop/secondary stays quiet and unfilled so the two never compete.
    Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
        if (!secondary) {
            Box(Modifier.size(46.dp).clip(CircleShape).background(ChatMint.copy(alpha = 0.14f)))
        }
        Box(
            Modifier.pressScale().size(if (secondary) 42.dp else 44.dp).clip(CircleShape)
                .background(if (secondary) Color(0x1FFFFFFF) else ChatMint)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description; role = Role.Button },
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.animation.Crossfade(icon, animationSpec = OrionMotion.short(), label = "composer-icon") { shown ->
                Icon(shown, contentDescription = description, tint = if (secondary) ChatCopy else ChatInk, modifier = Modifier.size(19.dp))
            }
        }
    }
}

@Composable
private fun DockAction(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(
        modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp)).background(if (selected) OrionUiPalette.border else Color.Transparent)
            .clickable(onClick = onClick).semantics { role = Role.Button; contentDescription = title }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(icon, null, tint = if (selected) ChatMint else ChatMuted, modifier = Modifier.size(19.dp))
        Text(title, color = if (selected) ChatMint else ChatMuted, fontSize = 9.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
    }
}

private val codeToken = Regex("(#.*$)|(\"\"\".*?\"\"\"|\"[^\"]*\"|'[^']*')|\\b(def|class|import|from|return|if|elif|else|for|while|try|except|finally|with|as|in|not|and|or|None|True|False|lambda|yield|raise|pass|break|continue|print)\\b|\\b(\\d+(?:\\.\\d+)?)\\b")

/** Light syntax colouring so code cards read like an editor, not a black wall of text. */
private fun highlightCode(line: String): AnnotatedString = buildAnnotatedString {
    var last = 0
    for (m in codeToken.findAll(line)) {
        append(line.substring(last, m.range.first))
        val color = when {
            m.groups[1] != null -> Color(0xFF6A737D)
            m.groups[2] != null -> Color(0xFFA5D6A7)
            m.groups[3] != null -> Color(0xFFC792EA)
            else -> Color(0xFFF2A65A)
        }
        withStyle(SpanStyle(color = color)) { append(m.value) }
        last = m.range.last + 1
    }
    append(line.substring(last))
}

/** A generated or shown image drawn inline in the conversation. */
@Composable
internal fun ImageResultCard(raw: String) {
    val lines = raw.lines()
    val rawPath = lines.getOrNull(1).orEmpty()
    val caption = lines.getOrNull(2).orEmpty()
    val context = LocalContext.current
    // The payload can arrive as an absolute path, a workspace-relative path, or a bare file name.
    // Resolve all three before deciding the file is missing, so an "unavailable" card never stands
    // in for a picture that is actually on disk.
    val file = remember(rawPath) { orionResolveImageFile(context, rawPath) }
    val uri = file?.let { Uri.fromFile(it) }
    var viewing by remember(rawPath) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth()) {
        if (uri != null) {
            // Same card the composer uses for attachments: true aspect ratio, height capped so a
            // tall page capture cannot flood the transcript, and a tap that opens the full viewer.
            OrionImageCard(uri, maxWidth = 360.dp, maxHeight = 480.dp, onClick = { viewing = true })
            if (viewing) OrionImageViewer(uri, onDismiss = { viewing = false })
        } else {
            Box(
                Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(14.dp))
                    .background(OrionUiPalette.panel).softEdge(RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text("Picture unavailable: " + rawPath.substringAfterLast('/'), color = ChatMuted, fontSize = 11.sp)
            }
        }
        if (caption.isNotBlank()) Text(caption, color = ChatMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
    }
}

/** Pure: the files a chat image path could mean, in the order they should be tried. */
internal fun orionImageCandidates(filesDir: java.io.File, rawPath: String): List<java.io.File> {
    val p = rawPath.trim().trim('"', '\'', ' ')
    if (p.isBlank()) return emptyList()
    val name = p.substringAfterLast('/')
    return listOf(
        java.io.File(p),
        java.io.File(filesDir, p),
        java.io.File(filesDir, "orion-python/workspace/" + p.removePrefix("/workspace/").removePrefix("/")),
        java.io.File(filesDir, "orion-python/workspace/images/" + name)
    )
}

/** The first candidate that exists on disk and can be read, or null. */
internal fun orionResolveImageFile(context: android.content.Context, rawPath: String): java.io.File? =
    orionImageCandidates(context.filesDir, rawPath).firstOrNull { it.isFile && it.canRead() }

/**
 * A chart Orion chose to show instead of just describing numbers in prose — present_chart's
 * whole point. Drawn natively (no charting library needed for a handful of points): a HUD-style
 * card with a thin baseline grid, a sweep-in reveal the first time it appears, and bars/line in
 * the app's own accent rather than a library's default palette, so it reads as part of this UI
 * and not a dropped-in widget.
 */
@Composable
internal fun OrionChartCard(block: OrionMessageBlock.Chart) {
    val sweep = remember(block.title, block.values) { Animatable(0f) }
    LaunchedEffect(block.title, block.values) { sweep.animateTo(1f, tween(OrionMotion.CHART_SWEEP_MS, easing = OrionMotion.standard)) }
    // Tap a bar or point to read its exact value — the first bit of interactivity on top of the
    // static render, so the card is something to poke at, not just a picture.
    var selected by remember(block.title, block.values) { mutableStateOf<Int?>(null) }
    val n = block.values.size
    val maxValue = (block.values.maxOrNull() ?: 0.0).let { if (it <= 0.0) 1.0 else it }
    val minValue = (block.values.minOrNull() ?: 0.0).coerceAtMost(0.0)
    val span = (maxValue - minValue).let { if (it <= 0.0) 1.0 else it }
    fun fmt(v: Double) = if (v == v.toLong().toDouble()) v.toLong().toString() else "%.2f".format(v)
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(OrionUiPalette.background)
            .softEdge(RoundedCornerShape(14.dp)).padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(block.title.uppercase(), color = OrionUiPalette.secondaryText, fontSize = 10.sp,
                fontWeight = FontWeight.Bold, letterSpacing = 1.sp, modifier = Modifier.weight(1f))
            val readout = selected?.let { i ->
                (block.labels.getOrNull(i)?.let { "$it  " } ?: "") + fmt(block.values[i]) + (if (block.unit.isNotBlank()) " ${block.unit}" else "")
            } ?: block.unit.takeIf { it.isNotBlank() }
            if (readout != null) Text(readout, color = ChatMint, fontSize = 9.sp,
                fontWeight = if (selected != null) FontWeight.Bold else FontWeight.Normal,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
        }
        androidx.compose.foundation.Canvas(
            Modifier.fillMaxWidth().height(120.dp).pointerInput(block.title, block.values) {
                detectTapGestures { offset ->
                    if (n == 0) return@detectTapGestures
                    val slot = size.width / n.toFloat()
                    val tapped = (offset.x / slot).toInt().coerceIn(0, n - 1)
                    selected = if (selected == tapped) null else tapped
                }
            }
        ) {
            if (n == 0) return@Canvas
            val baselineY = size.height - 2f
            // Four faint horizontal gridlines, the one HUD touch this chart needs; everything
            // else stays plain so a handful of points still reads clearly at phone width.
            for (g in 1..3) {
                val y = size.height * g / 4f
                drawLine(ChatHairline, androidx.compose.ui.geometry.Offset(0f, y), androidx.compose.ui.geometry.Offset(size.width, y), strokeWidth = 1f)
            }
            fun yFor(v: Double) = (baselineY - ((v - minValue) / span * (size.height - 6f)).toFloat()).coerceIn(2f, baselineY)
            if (block.kind == "line") {
                val points = block.values.mapIndexed { i, v ->
                    androidx.compose.ui.geometry.Offset(size.width * (i + 0.5f) / n, yFor(v))
                }
                if (points.size > 1) {
                    val fill = androidx.compose.ui.graphics.Path().apply {
                        moveTo(points.first().x, baselineY)
                        points.forEach { lineTo(it.x, it.y) }
                        lineTo(points.last().x, baselineY)
                        close()
                    }
                    drawPath(fill, ChatMint.copy(alpha = 0.10f * sweep.value))
                }
                for (i in 1 until points.size) {
                    val a = points[i - 1]; val b = points[i]
                    val reveal = ((sweep.value * n) - (i - 1)).coerceIn(0f, 1f)
                    if (reveal > 0f) drawLine(ChatMint, a, androidx.compose.ui.geometry.Offset(a.x + (b.x - a.x) * reveal, a.y + (b.y - a.y) * reveal), strokeWidth = 3f, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                }
                points.forEachIndexed { i, p ->
                    val isSelected = selected == i
                    if (isSelected) drawCircle(ChatMint.copy(alpha = 0.25f), 8f, p)
                    drawCircle(ChatMint, if (isSelected) 5f else 3.5f, p)
                }
            } else {
                val slot = size.width / n
                val barWidth = slot * 0.56f
                block.values.forEachIndexed { i, v ->
                    val top = yFor(v)
                    val reveal = ((sweep.value * n) - i).coerceIn(0f, 1f)
                    if (reveal <= 0f) return@forEachIndexed
                    val isSelected = selected == i
                    val x = slot * i + (slot - barWidth) / 2f
                    val h = (baselineY - top) * reveal
                    drawRoundRect(
                        if (isSelected) ChatCopy else ChatMint,
                        androidx.compose.ui.geometry.Offset(x, baselineY - h), androidx.compose.ui.geometry.Size(barWidth, h.coerceAtLeast(2f)),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(3f, 3f)
                    )
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            block.labels.forEachIndexed { i, label ->
                Text(label, color = if (selected == i) ChatMint else ChatMuted, fontSize = 10.sp,
                    fontWeight = if (selected == i) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        }
        if (n > 1) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            val unit = if (block.unit.isNotBlank()) " ${block.unit}" else ""
            listOf("High" to (block.values.maxOrNull() ?: 0.0), "Low" to (block.values.minOrNull() ?: 0.0), "Latest" to block.values.last()).forEach { (name, v) ->
                Text(name + "  " + fmt(v) + unit, color = ChatMuted, fontSize = 10.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
            }
        }
    }
}


/** A small living glyph per kind of work: typing bars, ripples, a scan line, memory pulse, orbit, equalizer, breathing. */
@Composable
internal fun TaskGlyph(kind: OrionTaskMotion.Kind, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "task-glyph")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(OrionMotion.PULSE_PERIOD_MS), RepeatMode.Restart), label = "phase")
    val accent = ChatMint
    androidx.compose.foundation.Canvas(modifier.size(18.dp)) {
        val w = size.width; val h = size.height; val c = androidx.compose.ui.geometry.Offset(w / 2, h / 2)
        fun wave(i: Int, n: Int) = kotlin.math.abs(kotlin.math.sin((phase + i.toFloat() / n) * Math.PI.toFloat()))
        when (kind) {
            OrionTaskMotion.Kind.CODE -> for (i in 0 until 3) {            // typing bars of different lengths
                val len = w * (0.35f + 0.55f * wave(i, 3))
                drawRect(accent, androidx.compose.ui.geometry.Offset(1f, h * (0.2f + i * 0.28f)), androidx.compose.ui.geometry.Size(len, h * 0.14f))
            }
            OrionTaskMotion.Kind.WEB -> for (i in 0 until 2) {             // ripples leaving the centre
                val p = (phase + i * 0.5f) % 1f
                drawCircle(accent.copy(alpha = 1f - p), radius = (w / 2) * p, center = c, style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
            }
            OrionTaskMotion.Kind.DEVICE -> {                               // scan line over a screen frame
                drawRect(accent.copy(alpha = 0.5f), androidx.compose.ui.geometry.Offset(w * 0.2f, 1f), androidx.compose.ui.geometry.Size(w * 0.6f, h - 2f), style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
                drawRect(accent, androidx.compose.ui.geometry.Offset(w * 0.2f, 1f + (h - 4f) * phase), androidx.compose.ui.geometry.Size(w * 0.6f, 2f))
            }
            OrionTaskMotion.Kind.MEMORY -> drawCircle(accent.copy(alpha = 0.35f + 0.65f * wave(0, 1)), radius = w * (0.18f + 0.22f * wave(0, 1)), center = c)
            OrionTaskMotion.Kind.LINK -> for (i in 0 until 3) {            // dots orbiting a core
                val a = (phase + i / 3f) * 2 * Math.PI.toFloat()
                drawCircle(accent, 2.2f, androidx.compose.ui.geometry.Offset(c.x + (w * 0.36f) * kotlin.math.cos(a), c.y + (h * 0.36f) * kotlin.math.sin(a)))
            }
            OrionTaskMotion.Kind.MUSIC -> for (i in 0 until 4) {           // equalizer
                val bar = h * (0.2f + 0.7f * wave(i, 4))
                drawRect(accent, androidx.compose.ui.geometry.Offset(1f + i * (w / 4.2f), h - bar), androidx.compose.ui.geometry.Size(w / 6f, bar))
            }
            OrionTaskMotion.Kind.THINK -> drawCircle(accent.copy(alpha = 0.5f), radius = w * (0.2f + 0.2f * wave(0, 1)), center = c)
        }
    }
}

/** A page Orion built, running inside the chat. The file is read here and rendered with no file or network access. */
@Composable
internal fun PagePreviewCard(raw: String) {
    val lines = raw.lines()
    val path = lines.getOrNull(1).orEmpty()
    val title = lines.getOrNull(2).orEmpty().ifBlank { path.substringAfterLast('/') }
    val html by produceState<String?>(initialValue = null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching { java.io.File(path).takeIf { it.isFile && it.length() <= 600_000 }?.readText() }.getOrNull()
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(OrionUiPalette.panel).softEdge(RoundedCornerShape(18.dp))) {
        val page = html
        if (page == null) {
            Box(Modifier.fillMaxWidth().height(120.dp), contentAlignment = Alignment.Center) {
                Text("Preview unavailable: ${path.substringAfterLast('/')}", color = ChatMuted, fontSize = 12.sp)
            }
        } else {
            AndroidView(
                modifier = Modifier.fillMaxWidth().height(320.dp),
                factory = { ctx ->
                    WebView(ctx).apply {
                        settings.javaScriptEnabled = true
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.blockNetworkLoads = true
                        webViewClient = WebViewClient()
                        loadDataWithBaseURL(null, page, "text/html", "utf-8", null)
                    }
                }
            )
        }
        Text(title, color = ChatMuted, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
    }
}

/** Renders a durable SQLite activity receipt without inferring its state from free-form text. */
@Composable
internal fun OrionPersistedActivityCard(event: OrionConversationRepository.ChatEvent) {
    val clipboard = LocalClipboardManager.current
    val failed = event.status.equals("failed", true) ||
        event.status.equals("error", true) || event.status.equals("denied", true)
    val waiting = event.status.equals("waiting", true) ||
        event.status.equals("pending", true) || event.status.equals("approval", true)
    val accent = when {
        failed -> OrionUiPalette.danger
        waiting -> OrionUiPalette.warning
        event.status.equals("completed", true) || event.status.equals("success", true) ->
            OrionUiPalette.success
        else -> OrionUiPalette.secondaryText
    }
    var expanded by remember(event.id) { mutableStateOf(false) }
    val evidence = event.evidenceJson.orEmpty()
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(OrionUiPalette.panel)
            .softEdge(RoundedCornerShape(12.dp))
            .padding(horizontal = 13.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(7.dp).clip(CircleShape).background(accent))
            Text(event.type.replace('_', ' ').uppercase(), color = OrionUiPalette.text,
                fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = .5.sp)
            Spacer(Modifier.weight(1f))
            Text(event.status.replace('_', ' ').uppercase(), color = accent,
                fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
        Text(event.summary, color = OrionUiPalette.secondaryText, fontSize = 12.sp, lineHeight = 17.sp)
        if (evidence.isNotBlank()) {
            Text(
                if (expanded) "HIDE STORED EVIDENCE" else "VIEW STORED EVIDENCE",
                color = OrionUiPalette.muted, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { expanded = !expanded }.padding(vertical = 3.dp)
            )
            if (expanded) {
                Text(evidence, color = OrionUiPalette.secondaryText,
                    fontSize = 10.sp, lineHeight = 14.sp,
                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Receipt " + event.id.take(8), color = OrionUiPalette.muted, fontSize = 9.sp)
            Spacer(Modifier.weight(1f))
            Text("COPY", color = OrionUiPalette.muted, fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable {
                    clipboard.setText(AnnotatedString(event.summary + if (evidence.isNotBlank()) "\n" + evidence else ""))
                }.padding(5.dp))
        }
    }
}



@Composable
internal fun OrionChatAttachmentCard(
    attachment: OrionChatAttachmentStore.Attachment,
    onOpen: (OrionChatAttachmentStore.Attachment) -> Unit,
    onShare: (OrionChatAttachmentStore.Attachment) -> Unit
) {
    val extension = attachment.name.substringAfterLast('.', "").uppercase().ifBlank { "FILE" }
    val sizeLabel = when {
        attachment.sizeBytes >= 1024L * 1024L -> String.format(java.util.Locale.ROOT, "%.1f MB", attachment.sizeBytes / (1024f * 1024f))
        attachment.sizeBytes >= 1024L -> String.format(java.util.Locale.ROOT, "%.0f KB", attachment.sizeBytes / 1024f)
        else -> attachment.sizeBytes.toString() + " B"
    }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(13.dp))
            .background(OrionUiPalette.panel)
            .softEdge(RoundedCornerShape(13.dp))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            Modifier.size(42.dp).clip(RoundedCornerShape(10.dp))
                .background(OrionUiPalette.raised)
                .softEdge(RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                when (extension) {
                    "PDF" -> "PDF"
                    "DOCX", "DOC" -> "DOC"
                    "XLSX", "XLS", "CSV" -> "XLS"
                    "PPTX", "PPT" -> "PPT"
                    "PNG", "JPG", "JPEG", "WEBP" -> "IMG"
                    else -> "FILE"
                },
                color = OrionUiPalette.accent, fontSize = 9.sp, fontWeight = FontWeight.Bold
            )
        }
        Column(
            Modifier.weight(1f).heightIn(min = 44.dp)
                .clickable(role = Role.Button) { onOpen(attachment) }
                .semantics { contentDescription = "Open ${attachment.name}"; role = Role.Button },
            verticalArrangement = Arrangement.Center
        ) {
            Text(attachment.name, color = OrionUiPalette.text, fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(extension + " · " + sizeLabel, color = OrionUiPalette.muted, fontSize = 10.sp)
        }
        Text("OPEN", color = OrionUiPalette.secondaryText, fontSize = 9.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button) { onOpen(attachment) }
                .semantics { contentDescription = "Open ${attachment.name}"; role = Role.Button }
                .padding(horizontal = 5.dp, vertical = 12.dp))
        Text("SHARE", color = OrionUiPalette.accent, fontSize = 9.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.heightIn(min = 44.dp).clickable(role = Role.Button) { onShare(attachment) }
                .semantics { contentDescription = "Share ${attachment.name}"; role = Role.Button }
                .padding(horizontal = 5.dp, vertical = 12.dp))
    }
}

/** Live, measured run metrics (elapsed, first word, tok/s, tools, model). Appears while Orion works and lingers briefly after. */
@Composable
internal fun OrionLiveMetricsBar() {
    val s = OrionLiveMetrics.state
    var now by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(s.active) {
        while (s.active) { now = System.currentTimeMillis(); kotlinx.coroutines.delay(200) }
        now = System.currentTimeMillis()
    }
    val visible = s.startedAt != 0L && (s.active || now - s.endedAt < 15_000L)
    androidx.compose.animation.AnimatedVisibility(
        visible = visible,
        enter = fadeIn(OrionMotion.enter()) + expandVertically(OrionMotion.enter()),
        exit = fadeOut(OrionMotion.lingerExit()) + shrinkVertically(OrionMotion.lingerExit())
    ) {
        val pulse = rememberInfiniteTransition(label = "metrics-live")
        val dot by pulse.animateFloat(0.25f, 1f, infiniteRepeatable(tween(OrionMotion.DOT_PERIOD_MS), RepeatMode.Reverse), label = "metrics-dot")
        val chips = OrionLiveMetrics.chips(s, now)
        val anyFailure = chips.any { it.endsWith("failed") }
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                Modifier.size(5.dp).clip(CircleShape)
                    .background(if (anyFailure) Color(0xFFFF8A8A) else (if (s.active) ChatMint else ChatMuted).copy(alpha = if (s.active) dot else .5f))
            )
            Text(
                chips.joinToString("  ·  "),
                color = if (anyFailure) Color(0xFFFF9A9A) else OrionUiPalette.secondaryText,
                fontSize = 10.sp,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                letterSpacing = .2.sp,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
/** One labelled action inside a message action bar. */
@Composable
private fun ChatActionChip(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 38.dp).clip(RoundedCornerShape(16.dp)).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label + " message"; role = Role.Button }
            .padding(horizontal = 9.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(15.dp))
        Text(label, color = tint, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun ChatActionIcon(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, tint: Color, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Box(
        Modifier.size(44.dp).clip(androidx.compose.foundation.shape.CircleShape).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center
    ) { Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp)) }
}

/** A long paste the owner sent: a file-style card with a preview that opens in place, instead of a wall of text. */
@Composable
private fun PastedContentCard(block: String, key: String) {
    var open by remember(key) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val preview = remember(block) { block.lineSequence().firstOrNull { it.isNotBlank() }.orEmpty().trim().take(90) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Color(0xFF26262D)).animateContentSize(OrionMotion.resize())
            .clickable(role = Role.Button) { open = !open }.padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            androidx.compose.foundation.layout.Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(Color(0xFF34343D)), contentAlignment = Alignment.Center) {
                Text("TXT", color = ChatMint, fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
            Column(Modifier.weight(1f)) {
                Text(preview.ifBlank { "Pasted content" }, color = ChatCopy, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Pasted · " + OrionPaste.label(block), color = ChatMuted, fontSize = 11.sp)
            }
            ChatActionIcon(Icons.Rounded.ContentCopy, "Copy pasted content", ChatMuted) { clipboard.setText(AnnotatedString(block)) }
            Icon(if (open) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null, tint = ChatMuted, modifier = Modifier.size(20.dp))
        }
        if (open) {
            Spacer(Modifier.height(8.dp))
            Text(block.take(6000) + if (block.length > 6000) "\n…" else "", color = ChatCopy, fontSize = 12.sp, lineHeight = 18.sp, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
        }
    }
}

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
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Send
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

private val ChatInk = OrionUiPalette.background
private val ChatPanel = OrionUiPalette.panel
private val ChatPanelRaised = OrionUiPalette.raised
private val ChatMint = OrionUiPalette.accent
private val ChatCopy = OrionUiPalette.text
private val ChatMuted = OrionUiPalette.muted
private val ChatHairline = OrionUiPalette.border

/** Small LRU cache so scrolling or recomposing a picture does not decode the same bitmap again. */
private object OrionImageThumbCache {
    private val cache = object : android.util.LruCache<String, Bitmap>(24) {
        override fun sizeOf(key: String, value: Bitmap): Int = 1
    }
    fun get(key: String): Bitmap? = cache.get(key)
    fun put(key: String, bitmap: Bitmap) { if (bitmap.width > 0 && bitmap.height > 0) cache.put(key, bitmap) }
}

/**
 * Decodes an image from a content URI, a file URI or a plain path, with a power-of-two sample
 * so large photos never allocate a full-size bitmap. File paths are decoded directly so the
 * stored chat attachment copies always render even after the original picker permission is gone.
 */
private fun loadOrionImageBitmap(context: android.content.Context, uri: Uri, maxDimension: Int = 1200): Bitmap? {
    return try {
        val path = if (uri.scheme == "file" || uri.scheme == null) uri.path else null
        if (path != null) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            BitmapFactory.decodeFile(path, BitmapFactory.Options().apply {
                inSampleSize = orionImageSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
            })
        } else {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
            val options = BitmapFactory.Options().apply {
                inSampleSize = orionImageSampleSize(bounds.outWidth, bounds.outHeight, maxDimension)
            }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
        }
    } catch (_: Exception) { null }
}

@Composable
internal fun ImageThumbnail(uri: Uri, modifier: Modifier = Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val context = LocalContext.current
    val key = uri.toString()
    val bitmap by produceState<Bitmap?>(initialValue = OrionImageThumbCache.get(key), key) {
        if (value == null) {
            val loaded = withContext(Dispatchers.IO) { loadOrionImageBitmap(context, uri) }
            if (loaded != null) OrionImageThumbCache.put(key, loaded)
            value = loaded
        }
    }
    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(ChatPanelRaised)
            .border(1.dp, ChatHairline, RoundedCornerShape(14.dp)),
        contentAlignment = Alignment.Center
    ) {
        val shown = bitmap
        if (shown != null) {
            Image(shown.asImageBitmap(), contentDescription = "Image preview",
                modifier = Modifier.fillMaxSize(), contentScale = contentScale)
        } else {
            Icon(Icons.Rounded.AddPhotoAlternate, contentDescription = "Image preview unavailable",
                tint = ChatMuted, modifier = Modifier.size(24.dp))
        }
    }
}

@Composable
private fun ModePill(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val pillFill by animateColorAsState(
        targetValue = if (selected) OrionUiPalette.border else Color.Transparent,
        animationSpec = tween(durationMillis = 220),
        label = "mode-pill-fill"
    )
    val labelColor by animateColorAsState(
        targetValue = if (selected) ChatMint else ChatMuted,
        animationSpec = tween(durationMillis = 180),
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
                    .border(1.dp, OrionUiPalette.borderStrong, RoundedCornerShape(10.dp)).padding(11.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        Modifier.size(46.dp).clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.background)
                            .border(1.dp, OrionUiPalette.borderStrong, RoundedCornerShape(10.dp)),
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
                .border(1.dp, OrionUiPalette.borderStrong, RoundedCornerShape(10.dp)).padding(11.dp),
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
    }
}

@Composable
private fun OrionCompactCodeCard(block: OrionMessageBlock.Code) {
    var expanded by remember(block.filename, block.source.hashCode()) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    val lines = remember(block.source) { block.source.lines() }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .background(OrionUiPalette.background)
            .border(1.dp, OrionUiPalette.borderStrong, RoundedCornerShape(10.dp))
            .padding(horizontal = 11.dp, vertical = 9.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }, verticalAlignment = Alignment.CenterVertically) {
            Text("‹›", color = OrionUiPalette.secondaryText, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text("  " + (block.filename ?: block.language.ifBlank { "code" }), color = ChatCopy,
                fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f),
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${lines.size} lines  " + if (expanded) "⌃" else "⌄", color = ChatMuted, fontSize = 10.sp)
        }
        if (expanded) {
            Text(block.source.take(12000), color = ChatCopy, fontSize = 10.sp, lineHeight = 14.sp,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Text("COPY", color = OrionUiPalette.secondaryText, fontSize = 9.sp,
                    modifier = Modifier.clickable { clipboard.setText(AnnotatedString(block.source)) }.padding(vertical = 5.dp))
                Text("HIDE CODE", color = ChatMuted, fontSize = 9.sp,
                    modifier = Modifier.clickable { expanded = false }.padding(vertical = 5.dp))
            }
        }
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
    onEdit: ((String) -> Unit)? = null
) {
    val mine = item.kind == "me"
    val note = item.kind == "note"
    val replyType = if (mine) OrionReplyType.NORMAL else classifyOrionReply(item)
    val primaryBlock = item.content.blocks.firstOrNull()
    val clipboard = LocalClipboardManager.current
    var openBlock by remember(item.id) { mutableStateOf(false) }
    // Only things that need attention stay boxed (approvals, files, diagrams, notes); ordinary replies,
    // images, charts and page previews render their own card and never get a second outer frame.
    val selfFramed = primaryBlock is OrionMessageBlock.Image || primaryBlock is OrionMessageBlock.Preview || primaryBlock is OrionMessageBlock.Chart
    val framed = !mine && !selfFramed && replyType != OrionReplyType.NORMAL && (replyType == OrionReplyType.DIAGRAM ||
        primaryBlock is OrionMessageBlock.Approval || primaryBlock is OrionMessageBlock.GeneratedFile)
    // Terminal runs are already a one-line chip; they get no second frame, header or ORION tag.
    val bare = note && item.content.blocks.isNotEmpty() && item.content.blocks.all { it is OrionMessageBlock.Terminal }
    // Image, chart and page-preview notes carry their own card, so they need no outer box or header.
    val boxedNote = note && !bare && !selfFramed
    val collapsible = !mine && (framed || (boxedNote && !item.text.startsWith("[")))
                    Column(
            Modifier.fillMaxWidth().animateContentSize(animationSpec = tween(180)),
            horizontalAlignment = if (mine) Alignment.End else Alignment.Start
        ) {
            Column(
                (if (mine) Modifier.widthIn(max = 320.dp) else Modifier.fillMaxWidth(if (note) 1f else .98f))
                    .then(
                        if (mine || boxedNote) Modifier.clip(RoundedCornerShape(if (mine) 22.dp else 17.dp))
                            .background(if (note) OrionUiPalette.panel else OrionUiPalette.elevated)
                            .border(1.dp, if (mine) Color(0x00000000) else OrionUiPalette.border, RoundedCornerShape(17.dp))
                        else if (framed) Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(when (replyType) {
                                OrionReplyType.RESEARCH -> OrionUiPalette.panel
                                OrionReplyType.CODE -> OrionUiPalette.panel
                                OrionReplyType.TASK -> OrionUiPalette.panel
                                OrionReplyType.MCP -> OrionUiPalette.panel
                                OrionReplyType.DIAGRAM -> OrionUiPalette.panel
                                else -> Color.Transparent
                            })
                            .border(1.dp, when (replyType) {
                                OrionReplyType.RESEARCH -> OrionUiPalette.borderStrong
                                OrionReplyType.CODE -> OrionUiPalette.borderStrong
                                OrionReplyType.TASK -> OrionUiPalette.borderStrong
                                OrionReplyType.MCP -> OrionUiPalette.borderStrong
                                OrionReplyType.DIAGRAM -> OrionUiPalette.borderStrong
                                else -> Color.Transparent
                            }, RoundedCornerShape(16.dp))
                        else Modifier
                    )
                    .padding(
                        horizontal = if (mine || boxedNote || framed) 15.dp else 0.dp,
                        vertical = if (mine || boxedNote || framed) 13.dp else 0.dp
                    )
            ) {
                if (boxedNote || framed) {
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
                                is OrionMessageBlock.Text -> {
                                    val formattedBlock = formatOrionMarkdown(block.markdown)
                                    ClickableText(
                                        text = formattedBlock,
                                        style = TextStyle(color = ChatCopy, fontSize = 15.sp, lineHeight = 25.sp),
                                        onClick = { offset ->
                                            val url = formattedBlock.getStringAnnotations("URL", offset,
                                                (offset + 1).coerceAtMost(formattedBlock.length)).firstOrNull()?.item
                                            if (url != null && (url.startsWith("https://") || url.startsWith("http://"))) onOpenBrowser(url)
                                        }
                                    )
                                }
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
                            val formatted = formatOrionMarkdown(item.text)
                            ClickableText(
                                maxLines = if (collapsible && !openBlock) 3 else Int.MAX_VALUE,
                                text = formatted,
                                style = TextStyle(color = ChatCopy, fontSize = 15.sp, lineHeight = 25.sp),
                                onClick = { offset ->
                                    val url = formatted.getStringAnnotations("URL", offset, (offset + 1).coerceAtMost(formatted.length)).firstOrNull()?.item
                                    if (url != null && (url.startsWith("https://") || url.startsWith("http://"))) {
                                        onOpenBrowser(url)
                                    }
                                }
                            )
                        } else if (item.text.isNotBlank() || item.imageUri == null) {
                            Text(
                                text = AnnotatedString(item.text),
                                color = if (note) ChatMuted else ChatCopy,
                                fontSize = 14.sp,
                                lineHeight = 22.sp,
                                maxLines = if (collapsible && !openBlock) 3 else Int.MAX_VALUE,
                                modifier = Modifier.clickable { if (collapsible) openBlock = !openBlock }
                            )
                        }
                    }
                }
                if (item.imageUri != null) {
                    if (item.text.isNotBlank()) Spacer(Modifier.height(9.dp))
                    ImageThumbnail(item.imageUri, Modifier.fillMaxWidth().height(if (item.text.isBlank()) 200.dp else 210.dp))
                }
                if (!mine && !note) OrionSourcesRow(item.text, onOpenBrowser)
                if (!mine && !note) OrionArtifactCardRow(item.text)
                if (!note) {
                    // Always visible, quiet actions: users no longer have to discover that tapping text reveals them.
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (item.createdAt > 0L) {
                            val time = remember(item.createdAt) {
                                java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()).format(java.util.Date(item.createdAt))
                            }
                            Text(time, color = ChatMuted.copy(alpha = .7f), fontSize = 10.sp,
                                modifier = Modifier.padding(start = if (mine) 0.dp else 2.dp, end = 6.dp))
                        }
                        Spacer(Modifier.weight(1f))
                        if (item.text.isNotBlank()) {
                            MessageAction("Copy", "Copy message") { clipboard.setText(AnnotatedString(item.text)) }
                        }
                        if (mine && onEdit != null && item.text.isNotBlank()) {
                            MessageAction("Edit", "Edit and resend message") { onEdit(item.text) }
                        }
                        if (!mine && onRetry != null) {
                            MessageAction("Retry", "Retry response") { onRetry() }
                        }
                    }
                }
            }
        }
}

@Composable
private fun MessageAction(label: String, description: String, onClick: () -> Unit) {
    Text(
        label,
        color = ChatMuted,
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .heightIn(min = 40.dp)
            .clip(RoundedCornerShape(9.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { role = Role.Button; contentDescription = description }
            .padding(horizontal = 9.dp, vertical = 10.dp)
    )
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
            .border(1.dp, OrionUiPalette.borderStrong, RoundedCornerShape(12.dp))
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
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).animateContentSize(animationSpec = tween(220))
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
            .border(1.dp, OrionUiPalette.borderStrong, RoundedCornerShape(11.dp))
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
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Restart),
        label = "thinking-phase"
    )
    Row(
        Modifier.fillMaxWidth().padding(start = 1.dp, top = 3.dp, bottom = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        OrionOrb(Modifier.size(44.dp), busy = true, mode = mode)
        Text(phrase, color = ChatMuted, fontSize = 12.sp)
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
    // Primary action carries a soft silver halo so the composer has one clear focal point, the way a
    // premium assistant surface does; stop/secondary stays quiet and unfilled.
    Box(Modifier.size(50.dp), contentAlignment = Alignment.Center) {
        if (!secondary) {
            Box(
                Modifier.size(50.dp).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(ChatMint.copy(alpha = 0.26f), Color.Transparent)))
            )
        }
        Box(
            Modifier.pressScale().size(if (secondary) 42.dp else 44.dp).clip(CircleShape)
                .background(if (secondary) Color(0x1FFFFFFF) else ChatMint)
                .border(1.dp, if (secondary) Color(0x22FFFFFF) else ChatMint.copy(alpha = .9f), CircleShape)
                .clickable(role = Role.Button, onClick = onClick)
                .semantics { contentDescription = description; role = Role.Button },
            contentAlignment = Alignment.Center
        ) {
            androidx.compose.animation.Crossfade(icon, animationSpec = androidx.compose.animation.core.tween(160), label = "composer-icon") { shown ->
                Icon(shown, contentDescription = description, tint = if (secondary) ChatCopy else ChatInk, modifier = Modifier.size(20.dp))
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
    val path = lines.getOrNull(1).orEmpty().trim()
    val caption = lines.getOrNull(2).orEmpty()
    val context = LocalContext.current
    val uri = remember(path) {
        if (path.startsWith("file://") || path.startsWith("content://")) Uri.parse(path) else Uri.fromFile(java.io.File(path))
    }
    val bitmap by produceState<Bitmap?>(initialValue = OrionImageThumbCache.get(uri.toString()), path) {
        if (value == null) {
            val loaded = withContext(Dispatchers.IO) { loadOrionImageBitmap(context, uri, maxDimension = 1600) }
            if (loaded != null) OrionImageThumbCache.put(uri.toString(), loaded)
            value = loaded
        }
    }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(OrionUiPalette.panel).border(1.dp, OrionUiPalette.border, RoundedCornerShape(18.dp))) {
        val bmp = bitmap
        if (bmp != null) {
            Image(bmp.asImageBitmap(), contentDescription = caption.ifBlank { "Image from Orion" },
                modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp), contentScale = ContentScale.Fit)
        } else {
            Box(Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                Text(if (java.io.File(path).exists() || path.startsWith("content://")) "Loading image…" else "Image file not found: ${path.substringAfterLast('/')}", color = ChatMuted, fontSize = 12.sp)
            }
        }
        if (caption.isNotBlank()) {
            Text(caption, color = ChatMuted, fontSize = 11.sp, lineHeight = 16.sp,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 9.dp))
        }
    }
}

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
    LaunchedEffect(block.title, block.values) { sweep.animateTo(1f, tween(650, easing = androidx.compose.animation.core.FastOutSlowInEasing)) }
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
            .border(1.dp, OrionUiPalette.borderStrong, RoundedCornerShape(14.dp)).padding(13.dp),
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
                Text(label, color = if (selected == i) ChatMint else ChatMuted, fontSize = 9.sp,
                    fontWeight = if (selected == i) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            }
        }
    }
}


/** A small living glyph per kind of work: typing bars, ripples, a scan line, memory pulse, orbit, equalizer, breathing. */
@Composable
internal fun TaskGlyph(kind: OrionTaskMotion.Kind, modifier: Modifier = Modifier) {
    val t = rememberInfiniteTransition(label = "task-glyph")
    val phase by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1400), RepeatMode.Restart), label = "phase")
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
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(OrionUiPalette.panel).border(1.dp, OrionUiPalette.border, RoundedCornerShape(18.dp))) {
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
            .border(1.dp, OrionUiPalette.borderStrong, RoundedCornerShape(12.dp))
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
    val kindLabel = when (extension) {
        "PDF" -> "PDF"
        "DOCX", "DOC" -> "DOC"
        "XLSX", "XLS", "CSV" -> "SHEET"
        "PPTX", "PPT" -> "SLIDES"
        "PNG", "JPG", "JPEG", "WEBP", "GIF" -> "IMAGE"
        "TXT", "MD" -> "TEXT"
        "JSON", "XML", "YAML", "YML" -> "DATA"
        "KT", "JAVA", "PY", "JS", "TS", "SH" -> "CODE"
        "ZIP", "TAR", "GZ" -> "ARCHIVE"
        else -> "FILE"
    }
    val accent = when (kindLabel) {
        "PDF", "DOC" -> Color(0xFFE6A8A8)
        "SHEET" -> Color(0xFF9FC9AB)
        "SLIDES" -> Color(0xFFE8C27A)
        "IMAGE" -> Color(0xFFA9C3E6)
        "CODE" -> Color(0xFFC7B3E8)
        else -> ChatMint
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(OrionUiPalette.panel)
            .border(1.dp, OrionUiPalette.border, RoundedCornerShape(16.dp))
            .padding(11.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
            Box(
                Modifier.size(46.dp).clip(RoundedCornerShape(12.dp))
                    .background(OrionUiPalette.raised)
                    .border(1.dp, accent.copy(alpha = .35f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Text(kindLabel, color = accent, fontSize = 8.sp, fontWeight = FontWeight.Bold, letterSpacing = .4.sp, maxLines = 1)
            }
            Column(Modifier.weight(1f).heightIn(min = 44.dp).clickable(role = Role.Button) { onOpen(attachment) }
                .semantics { contentDescription = "Open ${attachment.name}"; role = Role.Button }, verticalArrangement = Arrangement.Center) {
                Text(attachment.name, color = OrionUiPalette.text, fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(extension + "  ·  " + sizeLabel, color = OrionUiPalette.muted, fontSize = 10.sp)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp))
                    .background(OrionUiPalette.raised).border(1.dp, OrionUiPalette.border, RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { onOpen(attachment) }
                    .semantics { contentDescription = "Open ${attachment.name}"; role = Role.Button },
                contentAlignment = Alignment.Center
            ) { Text("OPEN", color = OrionUiPalette.text, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = .6.sp) }
            Box(
                Modifier.weight(1f).heightIn(min = 40.dp).clip(RoundedCornerShape(10.dp))
                    .background(OrionUiPalette.raised).border(1.dp, OrionUiPalette.border, RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button) { onShare(attachment) }
                    .semantics { contentDescription = "Share ${attachment.name}"; role = Role.Button },
                contentAlignment = Alignment.Center
            ) { Text("SHARE", color = ChatMint, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = .6.sp) }
        }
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
        enter = androidx.compose.animation.fadeIn(tween(220)) + androidx.compose.animation.expandVertically(tween(220)),
        exit = androidx.compose.animation.fadeOut(tween(400)) + androidx.compose.animation.shrinkVertically(tween(400))
    ) {
        val pulse = rememberInfiniteTransition(label = "metrics-live")
        val dot by pulse.animateFloat(0.25f, 1f, infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "metrics-dot")
        val chips = OrionLiveMetrics.chips(s, now)
        val hasFailure = chips.any { it.endsWith("failed") }
        Row(
            Modifier.fillMaxWidth().horizontalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, top = 2.dp, bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(Modifier.size(5.dp).clip(CircleShape)
                .background(if (hasFailure) Color(0xFFFF8A8A) else (if (s.active) ChatMint else ChatMuted).copy(alpha = if (s.active) dot else .5f)))
            Text(
                chips.joinToString("  \u00b7  "),
                color = if (hasFailure) Color(0xFFFF9A9A) else OrionUiPalette.secondaryText,
                fontSize = 10.sp,
                maxLines = 1,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                letterSpacing = .2.sp
            )
        }
    }
}

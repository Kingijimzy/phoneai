package com.phoneai.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar

/** Which heading a saved chat sits under, counted in calendar days. */
internal object OrionHistoryGroups {
    fun label(timestamp: Long, now: Long): String {
        fun midnight(at: Long) = Calendar.getInstance().apply {
            timeInMillis = at
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val days = Math.round((midnight(now) - midnight(timestamp)) / 86_400_000.0)
        return when {
            days <= 0L -> "Today"
            days == 1L -> "Yesterday"
            days <= 7L -> "Previous 7 days"
            days <= 30L -> "Previous 30 days"
            else -> "Older"
        }
    }
}

/**
 * The side panel of saved conversations. It slides over the chat so switching never leaves the page:
 * tap a title to switch, the dots for view, rename and delete. [chats] is null while loading.
 */
@Composable
internal fun OrionHistoryDrawer(
    open: Boolean,
    chats: List<OrionSavedChat>?,
    onDismiss: () -> Unit,
    onNewChat: () -> Unit,
    onSwitch: (OrionSavedChat) -> Unit,
    onView: (OrionSavedChat) -> Unit,
    onRename: (OrionSavedChat) -> Unit,
    onDelete: (OrionSavedChat) -> Unit,
    onClearAll: () -> Unit
) {
    BackHandler(open, onDismiss)
    var query by remember { mutableStateOf("") }
    var expanded by remember { mutableStateOf<String?>(null) }
    val quiet = remember { MutableInteractionSource() }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(open, enter = fadeIn(tween(220)), exit = fadeOut(tween(180))) {
            Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable(quiet, null, onClick = onDismiss))
        }
        AnimatedVisibility(
            open,
            enter = slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { -it },
            exit = slideOutHorizontally(tween(200, easing = FastOutSlowInEasing)) { -it }
        ) {
            var dragged = 0f
            Column(
                Modifier.fillMaxHeight().fillMaxWidth(.82f)
                    .clip(RoundedCornerShape(topEnd = 22.dp, bottomEnd = 22.dp))
                    .background(OrionUiPalette.background)
                    .background(Color(0x0AFFFFFF))
                    .clickable(quiet, null) {}
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(onDragStart = { dragged = 0f }, onDragEnd = { if (dragged < -90f) onDismiss() }) { _, amount -> dragged += amount }
                    }
                    .imePadding()
            ) {
                Box(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 14.dp).clip(RoundedCornerShape(50)).background(Color(0x14FFFFFF)).padding(horizontal = 16.dp, vertical = 11.dp)) {
                    if (query.isEmpty()) Text("Search chats", color = OrionUiPalette.muted, fontSize = 14.sp)
                    BasicTextField(query, { query = it }, singleLine = true, cursorBrush = SolidColor(OrionUiPalette.accent),
                        textStyle = TextStyle(color = OrionUiPalette.text, fontSize = 14.sp, fontFamily = OrionFont),
                        modifier = Modifier.fillMaxWidth().semantics { contentDescription = "Search conversations" })
                }
                Text("+   New chat", color = OrionUiPalette.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp).clickable(role = Role.Button, onClick = onNewChat).padding(horizontal = 22.dp, vertical = 14.dp))
                val needle = query.trim().lowercase()
                val shown = remember(chats, needle) {
                    chats.orEmpty().filter { c -> needle.isEmpty() || c.title.lowercase().contains(needle) || c.messages.any { it.second.lowercase().contains(needle) } }
                }
                val now = remember(open) { System.currentTimeMillis() }
                LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                    if (shown.isEmpty()) item {
                        Text(if (chats == null) "Loading…" else if (needle.isEmpty()) "No saved conversations yet" else "No matching conversations",
                            color = OrionUiPalette.muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp))
                    }
                    shown.groupBy { OrionHistoryGroups.label(it.timestamp, now) }.forEach { (group, rows) ->
                        item(key = "group-$group") {
                            Text(group, color = OrionUiPalette.muted, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(start = 22.dp, top = 16.dp, bottom = 4.dp))
                        }
                        items(rows, key = { it.sessionId }) { chat ->
                            Column(Modifier.fillMaxWidth().animateContentSize()) {
                                Row(Modifier.fillMaxWidth().clickable { onSwitch(chat) }.padding(start = 22.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(chat.title.ifBlank { "Untitled conversation" }.replace('\n', ' '), color = OrionUiPalette.text, fontSize = 15.sp,
                                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(vertical = 11.dp))
                                    Text("⋯", color = OrionUiPalette.muted, fontSize = 18.sp,
                                        modifier = Modifier.clickable { expanded = if (expanded == chat.sessionId) null else chat.sessionId }
                                            .semantics { contentDescription = "Conversation options" }.padding(horizontal = 14.dp, vertical = 8.dp))
                                }
                                if (expanded == chat.sessionId) Row(Modifier.fillMaxWidth().padding(start = 10.dp, bottom = 4.dp)) {
                                    listOf("View" to onView, "Rename" to onRename, "Delete" to onDelete).forEach { (name, run) ->
                                        Text(name, color = if (name == "Delete") OrionUiPalette.danger else OrionUiPalette.secondaryText, fontSize = 13.sp,
                                            modifier = Modifier.clickable(role = Role.Button) { expanded = null; run(chat) }.padding(horizontal = 12.dp, vertical = 9.dp))
                                    }
                                }
                            }
                        }
                    }
                }
                if (!chats.isNullOrEmpty()) Text("Clear all history", color = OrionUiPalette.muted, fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClearAll).padding(horizontal = 22.dp, vertical = 16.dp))
            }
        }
    }
}

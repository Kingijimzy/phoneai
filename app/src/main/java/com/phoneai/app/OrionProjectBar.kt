package com.phoneai.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** The current project above the chat: how far it is, what is being done now, and on tap every stage with the check that proved it. */
@Composable
internal fun OrionProjectBar(busy: Boolean, lineCount: Int) {
    val ctx = LocalContext.current.applicationContext
    var spine by remember { mutableStateOf<OrionProjectSpine.Spine?>(null) }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(busy, lineCount) {
        do {
            spine = withContext(Dispatchers.IO) { runCatching { OrionProjectSpine.forChat(ctx) }.getOrNull() }
            if (busy) delay(3000)
        } while (busy)
    }
    AnimatedVisibility(visible = spine != null, enter = fadeIn(tween(220)) + expandVertically(tween(220)), exit = fadeOut(tween(140)) + shrinkVertically(tween(160))) {
        val s = spine ?: return@AnimatedVisibility
        val done = s.stages.count { it.done }
        val next = s.stages.indexOfFirst { !it.done }
        val fraction by animateFloatAsState(OrionProjectSpine.progress(s), tween(600), label = "project")
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(18.dp)).background(OrionUiPalette.raised)
                .border(1.dp, OrionUiPalette.border, RoundedCornerShape(18.dp)).clickable { open = !open }.animateContentSize(tween(220))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.title.ifBlank { "Project" }, color = OrionUiPalette.text, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Text("$done/${s.stages.size}", color = OrionUiPalette.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp))
                Icon(Icons.Rounded.Close, "Hide progress", tint = OrionUiPalette.muted, modifier = Modifier.clip(CircleShape).clickable { OrionProjectSpine.hide(ctx, s); spine = null }.padding(4.dp).size(16.dp))
            }
            LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth().height(5.dp).clip(CircleShape), color = OrionUiPalette.accent, trackColor = OrionUiPalette.muted.copy(alpha = .22f))
            if (!open) Text(
                if (next < 0) "All stages checked" else (if (busy) "Now: " else "Next: ") + s.stages[next].name,
                color = OrionUiPalette.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            else Column(Modifier.fillMaxWidth().heightIn(max = 260.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                s.stages.forEachIndexed { i, stage ->
                    Column {
                        Text(
                            (if (stage.done) "✓  " else if (i == next) "●  " else "○  ") + stage.name,
                            color = if (i == next) OrionUiPalette.text else OrionUiPalette.muted, fontSize = 12.sp,
                            fontWeight = if (i == next) FontWeight.Bold else FontWeight.Normal
                        )
                        if (stage.done && stage.check.isNotBlank()) Text("Checked: " + stage.check, color = OrionUiPalette.muted.copy(alpha = .7f), fontSize = 10.sp, modifier = Modifier.padding(start = 18.dp))
                    }
                }
            }
        }
    }
}

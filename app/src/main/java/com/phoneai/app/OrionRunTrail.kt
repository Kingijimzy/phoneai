package com.phoneai.app

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The terminal mark used wherever Orion is working: its colour says what kind of work, the cursor blinks while it runs. */
@Composable
internal fun OrionTerminalTile(tint: Color, active: Boolean, modifier: Modifier = Modifier) {
    val color by animateColorAsState(tint, tween(400), label = "tile-tint")
    val blink = if (active) {
        val v by rememberInfiniteTransition(label = "cursor").animateFloat(0f, 1f, infiniteRepeatable(tween(620), RepeatMode.Reverse), label = "cursor-alpha")
        v
    } else 1f
    Row(
        modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(color.copy(alpha = .14f))
            .border(0.7.dp, color.copy(alpha = if (active) .55f else .22f), RoundedCornerShape(9.dp)),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically
    ) {
        Text(">", color = color, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        Text("_", color = color.copy(alpha = if (blink > .5f) 1f else .15f), fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
    }
}

internal object OrionTrailText {
    fun header(total: Int, done: Int, running: Int): String {
        val word = if (total == 1) "command" else "commands"
        return if (running > 0) "Running $total $word…  $done/$total" else "Ran $total $word"
    }

    fun used(ms: Long): String {
        val s = (ms / 1000).coerceAtLeast(0)
        return if (s < 60) "used $s sec" else "used ${s / 60} min ${s % 60} sec"
    }
}

/** The run as a folding list: a heading with the count, a guide line, one line per command and a dot for how it went. */
@Composable
internal fun OrionRunTrail(steps: List<OrionRunLog.Step>, busy: Boolean, onOpen: () -> Unit) {
    if (steps.isEmpty()) return
    var chosen by remember(steps.first().id) { mutableStateOf<Boolean?>(null) }
    val open = chosen ?: busy
    val running = steps.count { it.status == OrionRunLog.Status.RUNNING }
    val head = steps.lastOrNull { it.status == OrionRunLog.Status.RUNNING } ?: steps.last()
    val tint = orionLaneColor(OrionActivityHub.lane(head))
    val turn by animateFloatAsState(if (open) 0f else -90f, tween(220), label = "chevron")
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable { chosen = !open },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OrionTerminalTile(tint, running > 0)
            Text(OrionTrailText.header(steps.size, steps.size - running, running), color = OrionUiPalette.secondaryText, fontSize = 14.sp)
            Icon(Icons.Rounded.ExpandMore, if (open) "Hide commands" else "Show commands", tint = OrionUiPalette.muted, modifier = Modifier.size(18.dp).rotate(turn))
        }
        AnimatedVisibility(open, enter = expandVertically(tween(240)) + fadeIn(tween(240)), exit = shrinkVertically(tween(180)) + fadeOut(tween(120))) {
            val line = OrionUiPalette.border
            Column(Modifier.fillMaxWidth().padding(start = 15.dp).drawBehind { drawLine(line, Offset(0f, 0f), Offset(0f, size.height), 1.dp.toPx()) }) {
                if (steps.size > 6) Text("${steps.size - 6} earlier · tap for all", color = OrionUiPalette.muted, fontSize = 11.sp,
                    modifier = Modifier.clickable { onOpen() }.padding(start = 18.dp, top = 4.dp, bottom = 4.dp))
                steps.takeLast(6).forEach { step ->
                    val lane = OrionActivityHub.lane(step)
                    val dot = when (step.status) {
                        OrionRunLog.Status.RUNNING -> Color(0xFF5B8CFF)
                        OrionRunLog.Status.FAILED -> OrionUiPalette.danger
                        else -> OrionUiPalette.success
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 34.dp).orionEnter(12f, "trail:" + step.id + ":" + step.startedAt).clickable { onOpen() }.padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(lane.glyph, color = orionLaneColor(lane), fontSize = 12.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(24.dp), maxLines = 1)
                        Text(step.detail.ifBlank { step.title }.replace('\n', ' ').take(90), color = OrionUiPalette.muted, fontSize = 13.sp,
                            fontFamily = FontFamily.Monospace, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Box(Modifier.size(7.dp).clip(CircleShape).background(dot))
                    }
                }
            }
        }
    }
}

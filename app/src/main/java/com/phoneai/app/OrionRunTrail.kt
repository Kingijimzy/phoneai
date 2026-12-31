package com.phoneai.app

import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.animation.core.LinearEasing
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

/** The one terminal mark: while Orion works, a light in its state colour circles it and the cursor blinks; at rest it takes the colour of the work. */
@Composable
internal fun OrionTerminalTile(tint: Color, active: Boolean, modifier: Modifier = Modifier) {
    val color by animateColorAsState(tint, tween(400), label = "tile-tint")
    var turn = 0f
    var blink = 1f
    if (active) {
        val motion = rememberInfiniteTransition(label = "tile")
        val angle by motion.animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart), label = "spin")
        val cursor by motion.animateFloat(0f, 1f, infiniteRepeatable(tween(620), RepeatMode.Reverse), label = "cursor-alpha")
        turn = angle
        blink = cursor
    }
    val shape = RoundedCornerShape(9.dp)
    Box(modifier.size(30.dp).clip(shape).background(color.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
        if (active) {
            // The colour wheel turns under a dark centre, so only a ring of it shows.
            Box(Modifier.matchParentSize().drawBehind {
                rotate(turn) { drawCircle(Brush.sweepGradient(listOf(color.copy(alpha = 0f), color.copy(alpha = .15f), color)), radius = size.maxDimension) }
            })
            Box(Modifier.matchParentSize().padding(2.dp).clip(RoundedCornerShape(7.dp)).background(OrionUiPalette.background))
        } else Box(Modifier.matchParentSize().border(0.7.dp, color.copy(alpha = .22f), shape))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(">", color = color, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            Text("_", color = color.copy(alpha = if (blink > .5f) 1f else .15f), fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
        }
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
internal fun OrionRunTrail(steps: List<OrionRunLog.Step>, busy: Boolean, phrase: String, phraseTint: Color, elapsed: Long, onOpen: () -> Unit) {
    if (steps.isEmpty()) return
    var chosen by remember(steps.first().id) { mutableStateOf<Boolean?>(null) }
    val open = chosen ?: busy
    val running = steps.count { it.status == OrionRunLog.Status.RUNNING }
    val head = steps.lastOrNull { it.status == OrionRunLog.Status.RUNNING } ?: steps.last()
    // Working takes the orb's colour of the moment; at rest it says how the run ended.
    val tint = when {
        busy || running > 0 -> phraseTint
        head.status == OrionRunLog.Status.FAILED -> OrionUiPalette.danger
        else -> OrionUiPalette.success
    }
    val turn by animateFloatAsState(if (open) 0f else -90f, tween(220), label = "chevron")
    Column(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable { chosen = !open },
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OrionTerminalTile(tint, busy || running > 0)
            val count = OrionTrailText.header(steps.size, steps.size - running, running)
            if (busy) Column {
                OrionThinkingText(phrase, phraseTint, icon = false)
                Text("$count · ${OrionTrailText.used(elapsed)}", color = OrionUiPalette.muted, fontSize = 11.sp, maxLines = 1)
            } else Text(count, color = OrionUiPalette.secondaryText, fontSize = 14.sp)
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

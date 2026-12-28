package com.phoneai.app

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * The scene she lives in when the chat is hidden: a lit room that follows her mood and the hour, a soft floor under her feet,
 * and her own words as live subtitles. She is drawn on top of this by the character overlay, large and centred.
 */
@Composable
internal fun OrionCompanionStage(lines: List<OrionChatLine>, busy: Boolean, modifier: Modifier = Modifier) {
    var mood by remember { mutableStateOf("neutral") }
    LaunchedEffect(Unit) { while (true) { mood = OrionCharacterBus.moodNow(); delay(600) } }
    val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    val night = hour < 6 || hour >= 20
    val glowTarget = when (mood) {
        "happy", "joyful" -> Color(0xFFFFB27A); "sad" -> Color(0xFF5C7CFA); "angry" -> Color(0xFFFF5C5C)
        "surprised" -> Color(0xFFFFE08A); "shy" -> Color(0xFFFF9EC4); "relaxed", "calm" -> Color(0xFF63D6B8)
        "focused" -> Color(0xFF4FD1E8); else -> if (night) Color(0xFF7C6CFF) else Color(0xFF8AA4FF)
    }
    val glow by animateColorAsState(glowTarget, tween(1400), label = "stage-glow")
    val pulse by rememberInfiniteTransition(label = "stage-breath").animateFloat(
        0.85f, 1f, infiniteRepeatable(tween(if (busy) 1600 else 3600), RepeatMode.Reverse), label = "stage-pulse"
    )
    val ai = lines.lastOrNull { it.kind == "ai" && it.text.isNotBlank() }?.text.orEmpty()
    val me = lines.lastOrNull { it.kind == "me" && it.text.isNotBlank() }?.text.orEmpty()
    Box(modifier) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            drawRect(Brush.verticalGradient(listOf(Color(0xFF05060B), if (night) Color(0xFF0B0A18) else Color(0xFF0E1220), Color(0xFF07080D))))
            drawCircle(
                Brush.radialGradient(listOf(glow.copy(alpha = 0.34f * pulse), glow.copy(alpha = 0.10f), Color.Transparent), center = Offset(w / 2f, h * 0.42f), radius = w * 0.95f),
                radius = w * 0.95f, center = Offset(w / 2f, h * 0.42f)
            )
            // a soft floor under her feet
            drawOval(
                Brush.radialGradient(listOf(glow.copy(alpha = 0.30f), Color.Transparent), center = Offset(w / 2f, h * 0.86f), radius = w * 0.46f),
                topLeft = Offset(w * 0.08f, h * 0.82f), size = androidx.compose.ui.geometry.Size(w * 0.84f, h * 0.09f)
            )
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)), startY = h * 0.55f))
        }
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp)
        ) {
            if (me.isNotEmpty()) Text(me.replace('\n', ' '), color = Color(0x99FFFFFF), fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
            if (ai.isNotEmpty()) Text(
                ai.replace('\n', ' ').takeLast(220), color = Color(0xFFF2F4FF), fontSize = 15.sp, lineHeight = 21.sp, maxLines = 3,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
            )
        }
    }
}

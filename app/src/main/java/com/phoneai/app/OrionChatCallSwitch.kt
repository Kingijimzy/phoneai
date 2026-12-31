package com.phoneai.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/**
 * A two-position switch: chat on the left, live call on the right. Tap a side, or drag the knob across to call.
 * The knob returns to chat once the page has opened.
 */
@Composable
internal fun OrionChatCallSwitch(onChat: () -> Unit, onCall: () -> Unit) {
    val scope = rememberCoroutineScope()
    val side = remember { Animatable(0f) }
    val travel = with(LocalDensity.current) { 44.dp.toPx() }
    fun settle(call: Boolean) {
        scope.launch {
            side.animateTo(if (call) 1f else 0f, spring(dampingRatio = .75f, stiffness = Spring.StiffnessMediumLow))
            if (call) { onCall(); kotlinx.coroutines.delay(500); side.snapTo(0f) }
        }
    }
    Box(
        Modifier.size(width = 90.dp, height = 44.dp).clip(CircleShape).background(Color(0x26FFFFFF))
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragEnd = { settle(side.value > .5f) }, onDragCancel = { settle(false) }) { change, amount ->
                    change.consume()
                    scope.launch { side.snapTo((side.value + amount / travel).coerceIn(0f, 1f)) }
                }
            }
    ) {
        Box(Modifier.padding(2.dp).offset(x = 46.dp * side.value).size(40.dp).clip(CircleShape).background(Color.White))
        Box(Modifier.align(Alignment.CenterStart).padding(start = 2.dp).size(40.dp).clip(CircleShape)
            .clickable(role = Role.Button) { onChat() }.semantics { contentDescription = "Open Orion chat" }, contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.ChatBubbleOutline, null, tint = if (side.value < .5f) Color(0xFF0A0A0A) else Color.White, modifier = Modifier.size(19.dp))
        }
        Box(Modifier.align(Alignment.CenterEnd).padding(end = 2.dp).size(40.dp).clip(CircleShape)
            .clickable(role = Role.Button) { settle(true) }.semantics { contentDescription = "Start live call" }, contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.GraphicEq, null, tint = if (side.value >= .5f) Color(0xFF0A0A0A) else Color.White,
                modifier = Modifier.size(20.dp).graphicsLayer { scaleX = 1f + side.value * .12f; scaleY = 1f + side.value * .12f })
        }
    }
}

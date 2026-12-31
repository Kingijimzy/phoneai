package com.phoneai.app

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** One place in Orion's web: an icon or a letter, a name, and what a tap does. */
internal class OrionWebNode(val label: String, val icon: ImageVector? = null, val glyph: String = "", val open: () -> Unit)

internal class OrionWebHub(val label: String, val icon: ImageVector, val nodes: List<OrionWebNode>)

/**
 * Home as one living web: Orion's orb in the middle, a few groups linked to it. Tapping a group brings it to the
 * centre and its places unfold around it, so everything stays connected without crowding the screen.
 */
@Composable
internal fun OrionHomeNetwork(hubs: List<OrionWebHub>, onVoice: () -> Unit, modifier: Modifier = Modifier) {
    var chosen by rememberSaveable { mutableStateOf<String?>(null) }
    val hub = hubs.firstOrNull { it.label == chosen }
    BackHandler(hub != null) { chosen = null }
    val unfold = remember { Animatable(0f) }
    LaunchedEffect(chosen) {
        unfold.snapTo(0f)
        unfold.animateTo(1f, spring(dampingRatio = .72f, stiffness = 260f))
    }
    val motion = rememberInfiniteTransition(label = "web")
    val drift by motion.animateFloat(0f, 1f, infiniteRepeatable(tween(11000, easing = LinearEasing), RepeatMode.Restart), label = "drift")
    val flow by motion.animateFloat(0f, 1f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "flow")

    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val w = with(density) { maxWidth.toPx() }
        val h = with(density) { maxHeight.toPx() }
        val node = with(density) { 52.dp.toPx() }
        val cell = with(density) { 76.dp.toPx() }
        val cx = w / 2f
        val cy = h / 2f
        val rx = (w - cell) / 2f
        val ry = ((h - cell) / 2f).coerceAtMost(rx * 1.35f)
        val count = hub?.nodes?.size ?: hubs.size
        fun at(i: Int): Offset {
            val a = -PI.toFloat() / 2f + i * 2f * PI.toFloat() / count.coerceAtLeast(1)
            val sway = sin(drift * 2f * PI.toFloat() + i * 1.9f) * with(density) { 3.dp.toPx() }
            val reach = unfold.value
            return Offset(cx + (cos(a) * rx + sway) * reach, cy + (sin(a) * ry + sway) * reach)
        }
        val accent = OrionUiPalette.accent
        Canvas(Modifier.fillMaxSize()) {
            val points = (0 until count).map { at(it) }
            points.forEachIndexed { i, p ->
                drawLine(accent.copy(alpha = .09f), p, points[(i + 1) % points.size], strokeWidth = 1f)
                drawLine(accent.copy(alpha = .28f), Offset(cx, cy), p, strokeWidth = 1.5f)
                val t = (flow + i * .17f) % 1f
                drawCircle(accent.copy(alpha = .8f * (1f - t)), 3.5f, Offset(cx + (p.x - cx) * t, cy + (p.y - cy) * t))
            }
        }

        @Composable
        fun Spot(at: Offset, label: String, icon: ImageVector?, glyph: String, size: Float, tap: () -> Unit) {
            Column(
                Modifier.align(Alignment.TopStart)
                    .offset { IntOffset((at.x - cell / 2f).roundToInt(), (at.y - size / 2f).roundToInt()) }
                    .width(with(density) { cell.toDp() }),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    Modifier.pressScale(0.86f).size(with(density) { size.toDp() }).orionGlass(CircleShape, 2)
                        .clickable(role = Role.Button, onClick = tap).semantics { contentDescription = label },
                    contentAlignment = Alignment.Center
                ) {
                    if (icon != null) Icon(icon, null, tint = OrionUiPalette.text, modifier = Modifier.size(22.dp))
                    else Text(glyph, color = OrionUiPalette.text, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Text(label, color = OrionUiPalette.secondaryText, fontSize = 11.sp, maxLines = 1, textAlign = TextAlign.Center)
            }
        }

        if (hub == null) {
            val orb = minOf(rx, ry) * 1.05f
            OrionOrb(
                Modifier.align(Alignment.TopStart)
                    .offset { IntOffset((cx - orb / 2f).roundToInt(), (cy - orb / 2f).roundToInt()) }
                    .size(with(density) { orb.toDp() }).pressScale(0.93f).clickable(role = Role.Button, onClick = onVoice)
                    .semantics { contentDescription = "Continue by voice" },
                level = 0f, mode = OrbView.Mode.IDLE, speechAmplitude = 0f, wordPulse = 0f
            )
            hubs.forEachIndexed { i, g -> Spot(at(i), g.label, g.icon, "", node) { chosen = g.label } }
        } else {
            Box(Modifier.fillMaxSize().graphicsLayer { alpha = unfold.value.coerceIn(0f, 1f) }) {
                Spot(Offset(cx, cy), "Back", hub.icon, "", node * 1.3f) { chosen = null }
            }
            hub.nodes.forEachIndexed { i, n -> Spot(at(i), n.label, n.icon, n.glyph, node, n.open) }
        }
    }
}

package com.phoneai.app

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.sin

/**
 * The job drawn as a constellation: one star per stage. A star lights only once its stage is proven, the line to it
 * fills, and the stage in hand is a small turning sphere of dots, like Orion's orb.
 */
@Composable
internal fun OrionConstellation(done: List<Boolean>, busy: Boolean, modifier: Modifier = Modifier) {
    // Moves only while he works and the page is in front, at a calm 20 frames a second, so it adds no heat at rest.
    val turn by produceState(0f, busy) {
        while (busy) {
            OrionVisibility.awaitForeground()
            value = (android.os.SystemClock.uptimeMillis() % 2600L) / 2600f
            kotlinx.coroutines.delay(50)
        }
    }
    val accent = OrionUiPalette.accent
    val faint = OrionUiPalette.muted
    val bright = OrionUiPalette.text
    val next = done.indexOfFirst { !it }
    Canvas(modifier.fillMaxWidth().height(44.dp).semantics { contentDescription = "${done.count { it }} of ${done.size} stages proven" }) {
        if (done.isEmpty()) return@Canvas
        val edge = 12.dp.toPx()
        val heights = floatArrayOf(.68f, .28f, .56f, .22f, .74f, .40f)
        val stars = done.indices.map { i ->
            val x = if (done.size == 1) size.width / 2 else edge + (size.width - 2 * edge) * i / (done.size - 1)
            Offset(x, size.height * heights[i % heights.size])
        }
        for (i in 1 until stars.size) {
            val from = stars[i - 1]; val to = stars[i]
            drawLine(faint.copy(alpha = .25f), from, to, 1.dp.toPx())
            if (done[i]) drawLine(accent, from, to, 2.dp.toPx())
            // Light travels toward the stage in hand.
            if (busy && i == next) repeat(3) { k ->
                val t = (turn + k / 3f) % 1f
                drawCircle(accent.copy(alpha = .9f - t * .5f), 1.8.dp.toPx(), Offset(from.x + (to.x - from.x) * t, from.y + (to.y - from.y) * t))
            }
        }
        stars.forEachIndexed { i, at ->
            when {
                done[i] -> {
                    drawCircle(accent.copy(alpha = .22f), 9.dp.toPx(), at)
                    drawCircle(bright, 3.6.dp.toPx(), at)
                }
                i == next -> {
                    val radius = 8.dp.toPx()
                    drawCircle(accent.copy(alpha = .16f), radius * 1.5f, at)
                    val spin = if (busy) turn * 6.2831855f else 0f
                    for (ring in -2..2) {
                        val y = ring / 2.6f
                        val r = kotlin.math.sqrt(1f - y * y)
                        for (p in 0 until 8) {
                            val a = spin + p * 0.785398f + ring * .4f
                            val depth = (sin(a) + 1f) / 2f
                            drawCircle(bright.copy(alpha = .25f + depth * .75f), (0.6f + depth * .6f).dp.toPx(), Offset(at.x + cos(a) * r * radius, at.y + y * radius))
                        }
                    }
                }
                else -> drawCircle(faint.copy(alpha = .55f), 2.6.dp.toPx(), at)
            }
        }
    }
}

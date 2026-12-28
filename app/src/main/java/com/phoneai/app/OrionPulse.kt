package com.phoneai.app

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember

/**
 * A looping pulse that exists only while [active]. An InfiniteTransition keeps asking the display for a new frame
 * every refresh even when nothing visibly changes, so an idle pulse that is merely "at rest" still burns battery and
 * competes with scrolling. When inactive this returns a plain constant and no animation is running at all.
 * Read the returned value inside a draw or graphicsLayer lambda so only drawing, not composition, repeats.
 */
@Composable
internal fun rememberPulse(active: Boolean, from: Float, to: Float, periodMs: Int, label: String): State<Float> {
    if (!active) return remember(from) { mutableStateOf(from) }
    val transition = rememberInfiniteTransition(label = label)
    return transition.animateFloat(from, to, infiniteRepeatable(tween(periodMs), RepeatMode.Reverse), label)
}

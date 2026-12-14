package com.phoneai.app

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically

/**
 * One motion vocabulary for the whole chat.
 *
 * Before this file the transcript carried twenty separate `tween(...)` literals — 100, 120, 140, 150,
 * 160, 180, 220, 260, 1050 — chosen one call site at a time. Two rows that appear together would
 * animate at different speeds, and nothing shared a curve, so the interface read as a set of parts
 * rather than a surface. The same defect shows up in any review of the app: the numbers are not
 * wrong individually, they are just unrepeatable.
 *
 * The scale below has four durations and two curves. It is deliberately small: every state change in
 * a conversation is one of enter, exit, resize or press.
 *
 * Durations follow the standard Material three-step (short / medium / long) tightened for a dark
 * surface, where a long fade reads as lag rather than polish. The streams (shimmer, cursor, pulse)
 * are the one place a period is allowed, and they are named so they cannot drift.
 */
internal object OrionMotion {

    // ---- Curves -------------------------------------------------------------------------------
    /** Standard easing: fast out of the gate, settles. Used for anything arriving. */
    val standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    /** Leaving easing: leaves immediately, decelerates out of frame. Used for anything departing. */
    val leaving: Easing = CubicBezierEasing(0.4f, 0f, 1f, 1f)

    // ---- Durations (ms) -----------------------------------------------------------------------
    /** A press, a ripple, a colour change. Below this a change looks instant; above it feels slow. */
    const val INSTANT_MS = 90

    /** Small arrivals: chips, captions, action rows. */
    const val SHORT_MS = 140

    /** The default. Message enter, panel resize, sheet content. */
    const val MEDIUM_MS = 220

    /** Large transitions: the composer expanding, a full-height view replacing the transcript. */
    const val LONG_MS = 280

    /** Streaming periods. Not transition durations — loop lengths. */
    const val SHIMMER_PERIOD_MS = 1050
    const val CURSOR_PERIOD_MS = 620
    const val PULSE_PERIOD_MS = 1400
    const val DOT_PERIOD_MS = 760
    /** A one-shot reveal that the eye should follow: a chart drawing itself. */
    const val CHART_SWEEP_MS = 650
    /** Exit for surfaces that stay briefly after their work finishes, so they do not blink out. */
    const val LINGER_EXIT_MS = 400

    // ---- Specs --------------------------------------------------------------------------------
    /** Default duration animation with the standard curve. */
    fun <T> enter(): FiniteAnimationSpec<T> = tween(MEDIUM_MS, easing = standard)

    /** Default duration animation with the leaving curve. */
    fun <T> exit(): FiniteAnimationSpec<T> = tween(SHORT_MS, easing = leaving)

    /** Resize of a container that changes height as its content grows. */
    fun <T> resize(): FiniteAnimationSpec<T> = tween(MEDIUM_MS, easing = standard)

    /** A short arrival for small pieces of chrome. */
    fun <T> short(): FiniteAnimationSpec<T> = tween(SHORT_MS, easing = standard)

    /** A press or a colour swap. */
    fun <T> instant(): FiniteAnimationSpec<T> = tween(INSTANT_MS, easing = standard)

    /** A slower exit for a surface that should not vanish the instant its work ends. */
    fun <T> lingerExit(): FiniteAnimationSpec<T> = tween(LINGER_EXIT_MS, easing = leaving)

    /** Steering curve for gesture-driven movement: slightly under-damped, never bouncy. */
    fun <T> springy(): FiniteAnimationSpec<T> = spring(dampingRatio = 0.9f, stiffness = 1400f)

    // ---- Composed transitions -----------------------------------------------------------------

    /** A message or card arriving: rises a fraction of its own height while fading in. */
    fun messageEnter() = fadeIn(tween(MEDIUM_MS, easing = standard)) +
        slideInVertically(tween(MEDIUM_MS, easing = standard)) { it / 6 }

    /** A message or card leaving: fades only. Movement on exit draws the eye to the wrong place. */
    fun messageExit() = fadeOut(tween(SHORT_MS, easing = leaving))

    /** A small row appearing under a parent: fade plus a shallow rise, short duration. */
    fun chipEnter() = fadeIn(tween(SHORT_MS, easing = standard)) +
        slideInVertically(tween(SHORT_MS, easing = standard)) { it / 4 }

    fun chipExit() = fadeOut(tween(INSTANT_MS, easing = leaving))

    /** The composer growing to hold attachments or pasted blocks. */
    fun panelEnter() = fadeIn(tween(SHORT_MS, easing = standard)) +
        expandVertically(tween(MEDIUM_MS, easing = standard), expandFrom = androidx.compose.ui.Alignment.Bottom)

    fun panelExit() = fadeOut(tween(INSTANT_MS, easing = leaving)) +
        shrinkVertically(tween(SHORT_MS, easing = leaving), shrinkTowards = androidx.compose.ui.Alignment.Bottom)

    /** A picture arriving in the transcript: scale from just under full size, no rotation. */
    fun imageEnter() = fadeIn(tween(MEDIUM_MS, easing = standard)) +
        scaleIn(
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 900f),
            initialScale = 0.94f,
            transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 0.5f)
        )
}

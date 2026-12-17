package com.phoneai.app

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Which face Orion shows everywhere his orb appears: the silver orb or his anime character. One switch, remembered. */
internal object OrionAppearance {
    private const val PREFS = "orion_appearance"
    private var loaded = false
    var anime by mutableStateOf(false)
        private set

    fun ensure(c: Context) {
        if (loaded) return
        loaded = true
        anime = runCatching { c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("anime", false) }.getOrDefault(false)
    }

    fun toggle(c: Context) {
        ensure(c)
        anime = !anime
        runCatching { c.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("anime", anime).apply() }
    }

    /** Pure: the eye colour for a state, so the character carries the same status colour language as the orb. */
    fun accent(mode: OrbView.Mode): Color = when (mode) {
        OrbView.Mode.IDLE -> Color(0xFF62D6C5)
        OrbView.Mode.LISTENING -> Color(0xFF62CBE8)
        OrbView.Mode.THINKING -> Color(0xFF9B91F2)
        OrbView.Mode.SPEAKING -> Color(0xFF62D6C5)
        OrbView.Mode.ACTING -> Color(0xFFFFB86B)
        OrbView.Mode.WAITING_APPROVAL -> Color(0xFFFFC857)
        OrbView.Mode.ERROR -> Color(0xFFFF7777)
    }

    /** Pure: 1 when open, near 0 during the short blink that happens every few seconds. */
    fun blink(t: Float): Float {
        val phase = t % 4.3f
        return if (phase < 0.13f) 1f - (sin(phase / 0.13f * PI.toFloat()) * 0.93f) else 1f
    }
}

/**
 * Orion's character: an original young man with night-blue hair that fades to silver at the tips, eyes that glow in the
 * colour of what he is doing, and three small stars (Orion's belt) in his hair and on his collar. It breathes, blinks,
 * looks around, sways its hair, and shows what he is doing: thinking, listening, talking, working, worried.
 */
@Composable
internal fun OrionAnimeAvatar(
    modifier: Modifier,
    level: Float = 0f,
    mode: OrbView.Mode = OrbView.Mode.IDLE,
    speechAmplitude: Float = 0f,
    wordPulse: Float = 0f
) {
    var t by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = System.nanoTime()
        var last = 0L
        while (true) {
            androidx.compose.runtime.withFrameNanos { frame ->
                // About 25 frames a second is smooth for a face and keeps the phone cool.
                if (frame - last >= 40_000_000L) { t = (frame - start) / 1_000_000_000f; last = frame }
            }
        }
    }
    Canvas(modifier.clipToBounds().semantics { contentDescription = "Orion" }) {
        drawOrionAnime(t, mode, level, maxOf(speechAmplitude, wordPulse), zoom = size.minDimension < 64.dp.toPx())
    }
}

private fun DrawScope.drawOrionAnime(t: Float, mode: OrbView.Mode, level: Float, speech: Float, zoom: Boolean) {
    val s = minOf(size.width, size.height)
    val cxp = size.width / 2f
    val cyp = size.height / 2f
    fun X(u: Float) = cxp + u * s
    fun Y(v: Float) = cyp + v * s

    val accent = OrionAppearance.accent(mode)
    val skinTop = Color(0xFFFBE6D8)
    val skinBottom = Color(0xFFF1CDB8)
    val hairDark = Color(0xFF1D2540)
    val hairTip = Color(0xFF7F93CC)
    val ink = Color(0xFF232A45)

    // ---- state
    val blink = OrionAppearance.blink(t)
    val breath = sin(t * 1.6f) * 0.006f
    val bob = sin(t * 1.3f) * 0.006f
    val tilt = when (mode) {
        OrbView.Mode.THINKING -> -4f
        OrbView.Mode.LISTENING -> sin(t * 1.1f) * 2.5f
        OrbView.Mode.WAITING_APPROVAL -> sin(t * 1.5f) * 2f
        else -> sin(t * 0.7f) * 0.8f
    }
    var gx = 0f
    var gy = 0f
    when (mode) {
        OrbView.Mode.IDLE -> { gx = sin(t * 0.6f) * 0.7f; gy = sin(t * 0.43f) * 0.3f }
        OrbView.Mode.THINKING -> { gx = 0.6f + sin(t * 1.7f) * 0.2f; gy = -0.8f }
        OrbView.Mode.ACTING -> { gx = sin(t * 3.2f); gy = 0.15f }
        OrbView.Mode.LISTENING -> gy = 0.05f
        OrbView.Mode.SPEAKING -> gx = sin(t * 0.9f) * 0.3f
        OrbView.Mode.WAITING_APPROVAL -> gy = 0.4f
        OrbView.Mode.ERROR -> gy = -0.2f
    }
    val mouth = if (mode == OrbView.Mode.SPEAKING) {
        if (speech > 0.02f) speech.coerceIn(0f, 1f) else 0.3f + 0.7f * abs(sin(t * 9f) * sin(t * 2.3f + 1f))
    } else 0f
    val sway = sin(t * 1.5f + 0.5f) * 0.008f
    val fringe = sin(t * 1.7f) * 0.006f

    val z = if (zoom) 1.55f else 1f
    scale(scale = z, pivot = Offset(X(0f), Y(-0.02f))) {
        // ---- glow
        drawCircle(
            Brush.radialGradient(listOf(accent.copy(alpha = 0.30f + level * 0.2f), Color.Transparent), center = Offset(X(0f), Y(0f)), radius = s * 0.62f),
            radius = s * 0.62f, center = Offset(X(0f), Y(0f))
        )

        // ---- shoulders and jacket
        translate(top = breath * s) {
            val jacket = Path().apply {
                moveTo(X(-0.42f), Y(0.5f))
                cubicTo(X(-0.42f), Y(0.33f), X(-0.22f), Y(0.27f), X(0f), Y(0.27f))
                cubicTo(X(0.22f), Y(0.27f), X(0.42f), Y(0.33f), X(0.42f), Y(0.5f))
                close()
            }
            drawPath(jacket, Brush.verticalGradient(listOf(Color(0xFF263052), Color(0xFF141A30)), startY = Y(0.27f), endY = Y(0.5f)))
            val shirt = Path().apply { moveTo(X(-0.09f), Y(0.27f)); lineTo(X(0f), Y(0.37f)); lineTo(X(0.09f), Y(0.27f)); close() }
            drawPath(shirt, Color(0xFFE9EEF8))
            drawPath(shirt, accent.copy(alpha = 0.85f), style = Stroke(width = s * 0.012f, cap = StrokeCap.Round))
            // Orion's belt on the chest: three stars in a slanted row.
            for (i in 0..2) {
                val sx = X(-0.22f + i * 0.055f)
                val sy = Y(0.395f + i * 0.016f)
                val tw = 0.65f + 0.35f * sin(t * 2f + i)
                drawCircle(accent.copy(alpha = 0.35f * tw), s * 0.024f, Offset(sx, sy))
                drawCircle(Color.White.copy(alpha = 0.9f), s * 0.009f, Offset(sx, sy))
            }
        }

        // ---- neck
        drawRoundRect(Color(0xFFE8C4AE), topLeft = Offset(X(-0.05f), Y(0.17f)), size = Size(s * 0.10f, s * 0.15f), cornerRadius = androidx.compose.ui.geometry.CornerRadius(s * 0.03f))

        translate(top = bob * s) {
            rotate(degrees = tilt, pivot = Offset(X(0f), Y(0.2f))) {
                // ---- back hair
                val back = Path().apply {
                    moveTo(X(-0.30f), Y(0.02f))
                    cubicTo(X(-0.36f), Y(-0.30f), X(-0.12f), Y(-0.40f), X(0f), Y(-0.40f))
                    cubicTo(X(0.12f), Y(-0.40f), X(0.36f), Y(-0.30f), X(0.30f), Y(0.02f))
                    lineTo(X(0.31f + sway), Y(0.22f))
                    cubicTo(X(0.28f + sway), Y(0.30f), X(0.22f), Y(0.28f), X(0.20f), Y(0.20f))
                    lineTo(X(-0.20f), Y(0.20f))
                    cubicTo(X(-0.22f), Y(0.28f), X(-0.28f + sway), Y(0.30f), X(-0.31f + sway), Y(0.22f))
                    close()
                }
                drawPath(back, Brush.verticalGradient(listOf(hairDark, hairTip), startY = Y(-0.35f), endY = Y(0.28f)))

                // ---- face
                val face = Path().apply {
                    moveTo(X(-0.235f), Y(-0.02f))
                    cubicTo(X(-0.235f), Y(-0.20f), X(0.235f), Y(-0.20f), X(0.235f), Y(-0.02f))
                    cubicTo(X(0.235f), Y(0.12f), X(0.12f), Y(0.235f), X(0f), Y(0.235f))
                    cubicTo(X(-0.12f), Y(0.235f), X(-0.235f), Y(0.12f), X(-0.235f), Y(-0.02f))
                    close()
                }
                drawPath(face, Brush.verticalGradient(listOf(skinTop, skinBottom), startY = Y(-0.15f), endY = Y(0.235f)))

                // ---- blush
                val blush = Color(0xFFFF8FA3).copy(alpha = if (mode == OrbView.Mode.SPEAKING) 0.38f else 0.26f)
                drawOval(blush, Offset(X(-0.185f), Y(0.095f)), Size(s * 0.075f, s * 0.038f))
                drawOval(blush, Offset(X(0.11f), Y(0.095f)), Size(s * 0.075f, s * 0.038f))

                // ---- eyes
                for (sign in intArrayOf(-1, 1)) {
                    val ex = X(sign * 0.105f)
                    val ey = Y(0.045f)
                    val ew = s * 0.052f
                    val eh = s * 0.066f * blink
                    drawOval(Color.White, Offset(ex - ew, ey - eh), Size(ew * 2f, eh * 2f))
                    val ir = s * 0.044f
                    val ix = ex + gx * s * 0.012f
                    val iy = ey + gy * s * 0.010f
                    val ih = ir * blink.coerceAtLeast(0.06f)
                    drawOval(
                        Brush.radialGradient(listOf(lerp(accent, Color.White, 0.45f), accent, lerp(accent, Color.Black, 0.55f)), center = Offset(ix, iy), radius = ir),
                        Offset(ix - ir, iy - ih), Size(ir * 2f, ih * 2f)
                    )
                    if (blink > 0.5f) {
                        drawOval(Color(0xFF10162B), Offset(ix - ir * 0.42f, iy - ih * 0.42f), Size(ir * 0.84f, ih * 0.84f))
                        drawCircle(Color.White.copy(alpha = 0.95f), ir * 0.30f, Offset(ix - ir * 0.36f, iy - ih * 0.42f))
                        drawCircle(Color.White.copy(alpha = 0.75f), ir * 0.13f, Offset(ix + ir * 0.34f, iy + ih * 0.38f))
                    }
                    val lash = Path().apply {
                        moveTo(ex - ew * 1.12f, ey + eh * 0.05f)
                        cubicTo(ex - ew * 0.6f, ey - eh * 1.25f, ex + ew * 0.6f, ey - eh * 1.25f, ex + ew * 1.12f, ey + eh * 0.05f)
                    }
                    drawPath(lash, ink, style = Stroke(width = s * 0.013f, cap = StrokeCap.Round))
                    drawLine(ink, Offset(ex + sign * ew * 1.12f, ey + eh * 0.05f), Offset(ex + sign * ew * 1.38f, ey - eh * 0.28f), strokeWidth = s * 0.009f, cap = StrokeCap.Round)
                }

                // ---- brows
                for (sign in intArrayOf(-1, 1)) {
                    var lift = 0f
                    var inner = 0.004f
                    when (mode) {
                        OrbView.Mode.THINKING -> if (sign < 0) lift = -0.02f
                        OrbView.Mode.ERROR -> { inner = -0.02f; lift = -0.008f }
                        OrbView.Mode.WAITING_APPROVAL -> inner = -0.012f
                        OrbView.Mode.ACTING -> inner = 0.012f
                        OrbView.Mode.LISTENING -> lift = -0.008f
                        else -> {}
                    }
                    val by = Y(-0.052f + lift)
                    drawLine(Color(0xFF2A3050), Offset(X(sign * 0.17f), by), Offset(X(sign * 0.06f), by + inner * s), strokeWidth = s * 0.011f, cap = StrokeCap.Round)
                }

                // ---- nose and mouth
                drawLine(Color(0xFFD9A58E), Offset(X(0f), Y(0.088f)), Offset(X(0.007f), Y(0.1f)), strokeWidth = s * 0.006f, cap = StrokeCap.Round)
                val my = Y(0.15f)
                when {
                    mouth > 0.08f -> {
                        val mw = s * 0.05f
                        val mh = s * (0.012f + mouth * 0.05f)
                        drawOval(Color(0xFF7A2E3E), Offset(X(0f) - mw / 2f, my - mh / 2f), Size(mw, mh))
                        drawOval(Color(0xFFE57A8E), Offset(X(0f) - mw * 0.32f, my + mh * 0.05f), Size(mw * 0.64f, mh * 0.4f))
                    }
                    mode == OrbView.Mode.THINKING -> drawCircle(Color(0xFFB5535F), s * 0.012f, Offset(X(0f), my), style = Stroke(width = s * 0.007f))
                    mode == OrbView.Mode.ERROR -> {
                        val p = Path().apply { moveTo(X(-0.035f), Y(0.16f)); quadraticBezierTo(X(0f), Y(0.138f), X(0.035f), Y(0.16f)) }
                        drawPath(p, Color(0xFFB5535F), style = Stroke(width = s * 0.008f, cap = StrokeCap.Round))
                    }
                    else -> {
                        val p = Path().apply { moveTo(X(-0.04f), Y(0.145f)); quadraticBezierTo(X(0f), Y(0.172f), X(0.04f), Y(0.145f)) }
                        drawPath(p, Color(0xFFB5535F), style = Stroke(width = s * 0.008f, cap = StrokeCap.Round))
                    }
                }

                // ---- front hair: fringe and the two side locks
                val front = Path().apply {
                    moveTo(X(-0.29f), Y(-0.02f))
                    cubicTo(X(-0.34f), Y(-0.28f), X(-0.10f), Y(-0.38f), X(0f), Y(-0.37f))
                    cubicTo(X(0.10f), Y(-0.38f), X(0.34f), Y(-0.28f), X(0.29f), Y(-0.02f))
                    cubicTo(X(0.30f), Y(0.08f), X(0.27f + sway), Y(0.17f), X(0.245f + sway), Y(0.19f))
                    cubicTo(X(0.22f), Y(0.10f), X(0.215f), Y(0f), X(0.20f), Y(-0.04f))
                    lineTo(X(0.14f + fringe), Y(-0.11f))
                    lineTo(X(0.115f), Y(-0.05f))
                    lineTo(X(0.055f + fringe), Y(-0.125f))
                    lineTo(X(0.03f), Y(-0.06f))
                    lineTo(X(-0.04f + fringe), Y(-0.13f))
                    lineTo(X(-0.06f), Y(-0.06f))
                    lineTo(X(-0.13f + fringe), Y(-0.115f))
                    lineTo(X(-0.14f), Y(-0.05f))
                    lineTo(X(-0.20f), Y(-0.04f))
                    cubicTo(X(-0.215f), Y(0f), X(-0.22f), Y(0.10f), X(-0.245f + sway), Y(0.19f))
                    cubicTo(X(-0.27f + sway), Y(0.17f), X(-0.30f), Y(0.08f), X(-0.29f), Y(-0.02f))
                    close()
                }
                drawPath(front, Brush.verticalGradient(listOf(hairDark, Color(0xFF4A5B94)), startY = Y(-0.37f), endY = Y(0.19f)))
                val shine = Path().apply { moveTo(X(-0.2f), Y(-0.24f)); quadraticBezierTo(X(-0.06f), Y(-0.34f), X(0.1f), Y(-0.31f)) }
                drawPath(shine, Color.White.copy(alpha = 0.22f), style = Stroke(width = s * 0.014f, cap = StrokeCap.Round))

                // ---- the three belt stars in his hair
                for (i in 0..2) {
                    val sx = X(0.115f + i * 0.04f)
                    val sy = Y(-0.275f + i * 0.02f)
                    val tw = 0.6f + 0.4f * sin(t * 2.2f + i * 1.3f)
                    drawCircle(accent.copy(alpha = 0.40f * tw), s * 0.022f, Offset(sx, sy))
                    drawCircle(Color.White.copy(alpha = 0.55f + 0.4f * tw), s * 0.009f, Offset(sx, sy))
                }
            }
        }

        // ---- state extras
        if (mode == OrbView.Mode.THINKING) {
            for (i in 0..2) {
                val a = 0.35f + 0.65f * abs(sin(t * 1.6f + i * 1.1f))
                drawCircle(accent.copy(alpha = a), s * (0.011f + i * 0.003f), Offset(X(0.30f + i * 0.045f), Y(-0.28f - i * 0.05f - sin(t * 1.2f + i) * 0.01f)))
            }
        }
        if (mode == OrbView.Mode.ERROR) {
            val p = Path().apply {
                moveTo(X(0.235f), Y(-0.07f))
                quadraticBezierTo(X(0.215f), Y(-0.03f), X(0.235f), Y(-0.01f))
                quadraticBezierTo(X(0.255f), Y(-0.03f), X(0.235f), Y(-0.07f))
                close()
            }
            drawPath(p, Color(0xFF8FD3FF).copy(alpha = 0.85f))
        }
    }
}

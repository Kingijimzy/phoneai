package com.phoneai.app

import androidx.compose.ui.graphics.toArgb
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.animation.ValueAnimator
import android.view.MotionEvent
import android.view.View
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Lightweight 2D live-call renderer. Draws directly to Canvas; no WebView, 3D engine,
 * per-frame allocations, synthetic audio meter, or network assets.
 */
class LiveCallVisualView(context: Context) : View(context) {
    enum class Style {
        DOT_MATRIX, EYES, ORB;
        companion object {
            fun fromPref(value: String?): Style =
                when (LiveCallStylePolicy.normalize(value)) { "eyes" -> EYES; "dot_matrix" -> DOT_MATRIX; else -> ORB }
        }
    }

    private val ball = Paint(Paint.ANTI_ALIAS_FLAG)
    private val halo = Paint(Paint.ANTI_ALIAS_FLAG)
    private var glowKey = ""
    private var level = 0f
    @Volatile var style: Style = Style.ORB
        set(value) { field = value; invalidate() }
    @Volatile var mode: OrbView.Mode = OrbView.Mode.IDLE
        set(value) { field = value; OrionCharacterBus.state(value); invalidate() }
    /** Real Android recognizer RMS level (0..1). */
    @Volatile var micLevel: Float = 0f
        set(value) { field = value.coerceIn(0f, 1f); invalidate() }
    /** Real RMS amplitude of a generated Piper PCM block (0..1); zero for Android TTS. */
    @Volatile var speechAmplitude: Float = 0f
        set(value) { field = value.coerceIn(0f, 1f); OrionCharacterBus.mouth(field); invalidate() }
    /** Event cue only, used for Android TTS word-range callbacks, never treated as amplitude. */
    @Volatile var wordPulse: Float = 0f
        set(value) { field = value.coerceIn(0f, 1f); invalidate() }
    @Volatile var errorState: Boolean = false
        set(value) { field = value; invalidate() }
    @Volatile var stepText: String = ""
        set(value) { field = value; invalidate() }

    var onVisualTap: (() -> Unit)? = null
    @Volatile var animationEnabled: Boolean = true

    private val silver = Theme.SILVER
    private val dimSilver = Theme.LINE_STRONG
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val eyePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val mouth = Path()
    private val eyeCurve = Path()
    private val eyeRect = RectF()
    private var frame = 0
    private var lastWordAt = 0L
    private var lastMode = mode
    private var lastMic = 0f
    private var lastSpeech = 0f
    private val power by lazy { context.getSystemService(Context.POWER_SERVICE) as? PowerManager }
    private var reducedMotion = false
    private var frameDelay = 34L
    private var fpsWindowStartMs = 0L
    private var fpsWindowFrames = 0

    companion object {
        @Volatile private var lastMeasuredFps: Float? = null
        @Volatile private var lastFpsMeasurementAtMs: Long? = null

        /** FPS is measured from actual onDraw callbacks, never inferred from frameDelay. */
        fun performanceSummary(): String {
            val fps = lastMeasuredFps
                ?: return "Live-call renderer FPS: not measured in this app session (open a live call and leave the visual running for at least one second)."
            val at = lastFpsMeasurementAtMs ?: return "Live-call renderer FPS: %.1f".format(fps)
            val age = ((SystemClock.elapsedRealtime() - at).coerceAtLeast(0L)) / 1000L
            return "Live-call renderer FPS: %.1f; measured $age second(s) ago.".format(fps)
        }
    }

    init {
        setLayerType(View.LAYER_TYPE_HARDWARE, null)
        isClickable = true
        contentDescription = "Live Orion visual. Tap to interrupt or speak."
        reducedMotion = try {
            (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled()) ||
                Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        } catch (_: Exception) { false }
    }

    fun pulseWord() { wordPulse = 1f; lastWordAt = System.currentTimeMillis(); invalidate() }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            performClick()
            onVisualTap?.invoke()
            return true
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); postInvalidateOnAnimation() }
    override fun onDetachedFromWindow() { super.onDetachedFromWindow() }
    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility == VISIBLE) invalidate()
    }

    private fun updatePowerPolicy() {
        val saver = try { power?.isPowerSaveMode == true } catch (_: Exception) { false }
        frameDelay = if (saver) 67L else 34L
        if (Build.VERSION.SDK_INT >= 29) {
            try {
                if (power != null && power!!.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE) frameDelay = 100L
            } catch (_: Exception) {}
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val now = System.currentTimeMillis()
        // Use a monotonic, session-relative clock; epoch seconds lose sub-minute Float precision.
        val t = if (reducedMotion) 0f else SystemClock.elapsedRealtime() / 1000f
        updatePowerPolicy()
        when (style) {
            Style.DOT_MATRIX -> drawDots(canvas, w, h, t, now)
            Style.EYES -> drawEyes(canvas, w, h, t, now)
            Style.ORB -> drawGlow(canvas, w, h, t)
        }
        if (errorState) { paint.color = android.graphics.Color.BLACK; paint.alpha = 125; canvas.drawRect(0f, 0f, w, h, paint) }
        if (wordPulse > 0f) wordPulse = max(0f, wordPulse - if (reducedMotion) 1f else 0.11f)
        if (speechAmplitude > 0f && mode != OrbView.Mode.SPEAKING) speechAmplitude = 0f
        frame++
        recordFrameForFps()
        if (animationEnabled && isShown && windowVisibility == VISIBLE && !reducedMotion) postInvalidateDelayed(frameDelay)
    }

    private fun drawGlow(canvas: Canvas, w: Float, h: Float, t: Float) {
        val cx = w / 2f
        val cy = h / 2f
        val r = minOf(w, h) * .27f
        val tint = orionMoodLight(mode, false).toArgb() or (0xFF shl 24)
        val key = "$tint:$w:$h"
        if (key != glowKey) {
            glowKey = key
            fun mix(a: Int, b: Int, k: Float): Int {
                fun part(shift: Int) = (((a shr shift and 0xFF) * (1 - k)) + ((b shr shift and 0xFF) * k)).toInt() shl shift
                return (0xFF shl 24) or part(16) or part(8) or part(0)
            }
            ball.shader = android.graphics.RadialGradient(cx - r * .3f, cy - r * .35f, r * 1.5f,
                intArrayOf(mix(tint, -1, .75f), tint, mix(tint, 0xFF000000.toInt(), .45f)), floatArrayOf(0f, .5f, 1f), android.graphics.Shader.TileMode.CLAMP)
            halo.shader = android.graphics.RadialGradient(cx, cy, r * 1.8f,
                intArrayOf((tint and 0x00FFFFFF) or (0x66 shl 24), tint and 0x00FFFFFF), floatArrayOf(.45f, 1f), android.graphics.Shader.TileMode.CLAMP)
        }
        // Ease towards the voice so the ball swells smoothly instead of jumping.
        level += (voiceEnergy() - level) * .3f
        val breath = if (reducedMotion) 0f else sin(t * 1.6f) * .03f
        val swell = 1f + breath + level * .2f
        canvas.save()
        canvas.scale(swell, swell, cx, cy)
        canvas.drawCircle(cx, cy, r * 1.8f, halo)
        canvas.drawCircle(cx, cy, r, ball)
        canvas.restore()
    }

    private fun recordFrameForFps() {
        val now = SystemClock.elapsedRealtime()
        if (fpsWindowStartMs == 0L) {
            fpsWindowStartMs = now
            fpsWindowFrames = 1
            return
        }
        fpsWindowFrames++
        val elapsed = now - fpsWindowStartMs
        if (elapsed >= 1000L) {
            lastMeasuredFps = fpsWindowFrames * 1000f / elapsed.toFloat()
            lastFpsMeasurementAtMs = now
            fpsWindowStartMs = now
            fpsWindowFrames = 0
        }
    }

    private fun drawDots(canvas: Canvas, w: Float, h: Float, t: Float, now: Long) {
        val cols = 24
        val rows = 11
        val spacingX = min(w / 29f, h / 14f)
        val spacingY = spacingX
        val cx = w * .5f
        val cy = h * .48f
        val maxR = spacingX * .23f
        val base = when (mode) {
            OrbView.Mode.IDLE -> .16f
            OrbView.Mode.LISTENING -> .24f + micLevel * .76f
            OrbView.Mode.THINKING -> .72f
            OrbView.Mode.ACTING -> .63f
            OrbView.Mode.SPEAKING -> if (speechAmplitude > 0f) .22f + speechAmplitude * 1.35f else .16f + wordPulse * .9f
            OrbView.Mode.WAITING_APPROVAL -> .48f
            OrbView.Mode.ERROR -> .10f
        }.coerceIn(0f, 1f)
        val scanRow = if (reducedMotion) rows / 2 else ((t * 2.2f).toInt() % rows)
        val diag = if (reducedMotion) 0f else t * 3.4f
        for (row in 0 until rows) {
            for (col in 0 until cols) {
                val dx = col - (cols - 1) * .5f
                val dy = row - (rows - 1) * .5f
                val radial = kotlin.math.sqrt((dx * dx + dy * dy).toDouble()).toFloat()
                val ripple = if (reducedMotion) 0f else abs(kotlin.math.sin((radial * .85f - t * 2.1f).toDouble())).toFloat()
                val columnVoice = when (mode) {
                    OrbView.Mode.LISTENING -> abs(sin(col * .58f)) * micLevel
                    OrbView.Mode.SPEAKING -> abs(sin(col * .51f)) * speechAmplitude + abs(sin(col * .51f)) * wordPulse * .48f
                    else -> 0f
                }
                val sweep = if (mode == OrbView.Mode.THINKING) (1f - abs(((col + row * 1.65f - diag).rem((cols + rows).toFloat()) / 4f) - .5f)).coerceIn(0f, 1f) else 0f
                val scan = if (mode == OrbView.Mode.ACTING) if (row == scanRow) .9f else .12f else 0f
                val energy = when (mode) {
                    OrbView.Mode.IDLE -> .13f + ripple * .16f
                    OrbView.Mode.LISTENING, OrbView.Mode.SPEAKING -> .12f + base * .35f + columnVoice * .55f
                    OrbView.Mode.THINKING -> .18f + sweep * .72f
                    OrbView.Mode.ACTING -> .16f + scan * .7f
                    OrbView.Mode.WAITING_APPROVAL -> .25f + (1f - min(1f, radial / 9f)) * .38f
            OrbView.Mode.ERROR -> .10f
                }.coerceIn(.08f, 1f)
                val pulse = if (mode == OrbView.Mode.IDLE && !reducedMotion) .75f + ripple * .35f else 1f
                val radius = max(1.05f, maxR * (.34f + energy * .85f) * pulse)
                paint.color = if (energy > .57f) silver else dimSilver
                paint.alpha = (55 + energy * 200f).toInt().coerceIn(0, 255)
                canvas.drawCircle(cx + dx * spacingX, cy + dy * spacingY, radius, paint)
            }
        }
    }

    private fun drawEyes(canvas: Canvas, w: Float, h: Float, t: Float, now: Long) {
        val cx = w * .5f
        val cy = h * .46f
        val unit = min(w / 6.2f, h / 4.6f)
        val eyeW = unit * when (mode) {
            OrbView.Mode.LISTENING -> 1.65f
            OrbView.Mode.THINKING, OrbView.Mode.ACTING -> 1.42f
            else -> 1.5f
        }
        var eyeH = unit * .66f
        val blinkPhase = if (reducedMotion) 0f else (t % 4.1f)
        val blinking = mode != OrbView.Mode.WAITING_APPROVAL && blinkPhase > 3.86f
        if (blinking) eyeH *= max(.08f, (4.1f - blinkPhase) / .24f)
        if (mode == OrbView.Mode.THINKING || mode == OrbView.Mode.ACTING) eyeH *= .58f
        if (mode == OrbView.Mode.SPEAKING && speechAmplitude <= 0f) eyeH *= 1f + wordPulse * .12f
        val gazeX = when (mode) {
            OrbView.Mode.THINKING -> -.13f
            OrbView.Mode.ACTING -> (if (reducedMotion) 0f else sin(t * 3.2f) * .17f)
            else -> if (reducedMotion) 0f else sin(t * .7f) * .055f
        } * unit
        val gazeY = if (mode == OrbView.Mode.THINKING) -unit * .16f else if (mode == OrbView.Mode.WAITING_APPROVAL) unit * .03f else 0f
        for (side in -1..1 step 2) {
            val ex = cx + side * unit * 1.12f
            if (mode == OrbView.Mode.SPEAKING) {
                linePaint.color = silver
                linePaint.alpha = 245
                linePaint.strokeWidth = max(2f, unit * .085f)
                eyeCurve.reset()
                eyeCurve.moveTo(ex - eyeW / 2f, cy + unit * .05f)
                eyeCurve.quadTo(ex, cy - eyeH * .85f, ex + eyeW / 2f, cy + unit * .05f)
                canvas.drawPath(eyeCurve, linePaint)
            } else {
                eyePaint.color = silver
                eyeRect.set(ex - eyeW / 2f, cy - eyeH / 2f, ex + eyeW / 2f, cy + eyeH / 2f)
                canvas.drawRoundRect(eyeRect, eyeH * .5f, eyeH * .5f, eyePaint)
                eyePaint.color = android.graphics.Color.BLACK
                val pupilR = max(2f, unit * .13f)
                canvas.drawCircle(ex + gazeX, cy + gazeY, pupilR, eyePaint)
            }
        }
        if (mode == OrbView.Mode.THINKING) {
            for (i in -1..1) {
                paint.color = silver
                paint.alpha = if (reducedMotion) 210 else (100 + abs(sin(t * 4f + i)) * 155).toInt()
                canvas.drawCircle(cx + i * unit * .34f, cy + unit * 1.0f, max(2f, unit * .075f), paint)
            }
        } else if (mode == OrbView.Mode.ACTING) {
            linePaint.color = silver
            linePaint.alpha = 200
            linePaint.strokeWidth = max(2f, unit * .035f)
            val scan = if (reducedMotion) .5f else .5f + sin(t * 2.8f) * .42f
            canvas.drawLine(cx - unit * 1.7f, cy + unit * 1.05f, cx - unit * 1.7f + unit * 3.4f * scan, cy + unit * 1.05f, linePaint)
        } else if (mode == OrbView.Mode.SPEAKING) {
            val mouthH = max(2f, unit * (.04f + speechAmplitude * .28f + wordPulse * .13f))
            linePaint.color = silver
            linePaint.alpha = 220
            linePaint.strokeWidth = max(2f, unit * .055f)
            mouth.reset()
            mouth.moveTo(cx - unit * .28f, cy + unit * .85f)
            mouth.quadTo(cx, cy + unit * (.85f + mouthH), cx + unit * .28f, cy + unit * .85f)
            canvas.drawPath(mouth, linePaint)
        } else if (mode == OrbView.Mode.WAITING_APPROVAL) {
            paint.color = silver
            paint.alpha = 170
            canvas.drawCircle(cx, cy + unit * 1.15f, max(2f, unit * .06f), paint)
        }
    }

    /** 0..1 energy shared by the orb and waveform: real mic RMS, real Piper RMS, or a gentle state idle level. */
    private fun voiceEnergy(): Float = when (mode) {
        OrbView.Mode.IDLE -> .08f
        OrbView.Mode.LISTENING -> .14f + micLevel * .86f
        OrbView.Mode.THINKING -> .34f
        OrbView.Mode.ACTING -> .3f
        OrbView.Mode.SPEAKING -> if (speechAmplitude > 0f) .18f + speechAmplitude * 1.4f else .14f + wordPulse * .7f
        OrbView.Mode.WAITING_APPROVAL -> .22f
            OrbView.Mode.ERROR -> .10f
    }.coerceIn(0f, 1f)

}

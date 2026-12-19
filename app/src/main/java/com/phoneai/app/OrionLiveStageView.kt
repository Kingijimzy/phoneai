package com.phoneai.app

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import kotlin.math.sin

/** Her room on the live call: a lit backdrop whose glow follows her mood and the hour, with a soft floor under her feet. */
internal class OrionLiveStageView(c: Context) : View(c) {
    private val bg = Paint()
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val floor = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shade = Paint()
    private var current = floatArrayOf(0.54f, 0.64f, 1f)
    private var attached = false

    init { isClickable = false; isFocusable = false }

    private fun target(mood: String, night: Boolean): Int = when (mood) {
        "happy", "joyful" -> 0xFFFFB27A.toInt(); "sad" -> 0xFF5C7CFA.toInt(); "angry" -> 0xFFFF5C5C.toInt()
        "surprised" -> 0xFFFFE08A.toInt(); "shy" -> 0xFFFF9EC4.toInt(); "relaxed", "calm" -> 0xFF63D6B8.toInt()
        "focused" -> 0xFF4FD1E8.toInt(); else -> if (night) 0xFF7C6CFF.toInt() else 0xFF8AA4FF.toInt()
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); attached = true; postInvalidateOnAnimation() }
    override fun onDetachedFromWindow() { attached = false; super.onDetachedFromWindow() }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
        val night = hour < 6 || hour >= 20
        val t = target(OrionCharacterBus.moodNow(), night)
        // ease toward the mood colour so a change of feeling washes over the room instead of snapping
        val want = floatArrayOf(Color.red(t) / 255f, Color.green(t) / 255f, Color.blue(t) / 255f)
        for (i in 0..2) current[i] += (want[i] - current[i]) * 0.04f
        val col = Color.rgb((current[0] * 255).toInt(), (current[1] * 255).toInt(), (current[2] * 255).toInt())
        val busy = OrionCharacterBus.modeNow() != "idle"
        val pulse = 0.85f + 0.15f * sin(System.currentTimeMillis() / (if (busy) 520.0 else 1150.0)).toFloat()

        bg.shader = LinearGradient(0f, 0f, 0f, h, intArrayOf(0xFF05060B.toInt(), if (night) 0xFF0B0A18.toInt() else 0xFF0E1220.toInt(), 0xFF07080D.toInt()), null, Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w, h, bg)
        val cy = h * 0.42f
        glow.shader = RadialGradient(w / 2f, cy, w * 0.95f, intArrayOf(withAlpha(col, 0.34f * pulse), withAlpha(col, 0.10f), Color.TRANSPARENT), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        canvas.drawCircle(w / 2f, cy, w * 0.95f, glow)
        floor.shader = RadialGradient(w / 2f, h * 0.86f, w * 0.46f, intArrayOf(withAlpha(col, 0.30f), Color.TRANSPARENT), null, Shader.TileMode.CLAMP)
        canvas.drawOval(RectF(w * 0.08f, h * 0.82f, w * 0.92f, h * 0.91f), floor)
        shade.shader = LinearGradient(0f, h * 0.55f, 0f, h, Color.TRANSPARENT, 0xCC000000.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, h * 0.55f, w, h, shade)
        if (attached) postInvalidateOnAnimation()
    }

    private fun withAlpha(color: Int, a: Float): Int = Color.argb((a.coerceIn(0f, 1f) * 255).toInt(), Color.red(color), Color.green(color), Color.blue(color))
}

package com.phoneai.app

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.Drawable

/** The call screen's ground: black above, Orion's lights rising from the bottom, the middle one in the colour of his state. */
internal class OrionAuroraDrawable(private val state: Int) : Drawable() {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun draw(canvas: Canvas) {
        val w = bounds.width().toFloat()
        val h = bounds.height().toFloat()
        if (w <= 0f || h <= 0f) return
        canvas.drawColor(0xFF000000.toInt())
        fun light(color: Int, alpha: Int, x: Float, y: Float, r: Float) {
            val rgb = color and 0x00FFFFFF
            paint.shader = RadialGradient(x, y, r, rgb or (alpha shl 24), rgb, Shader.TileMode.CLAMP)
            canvas.drawCircle(x, y, r, paint)
        }
        light(0x5A5F68, 0x80, 0f, h * .97f, w * .95f)
        light(0x44484F, 0x80, w * 1.04f, h * .93f, w * .9f)
        light(state, 0x40, w * .5f, h * 1.05f, w * 1.1f)
    }

    override fun setAlpha(alpha: Int) {}
    override fun setColorFilter(colorFilter: ColorFilter?) {}
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.OPAQUE
}

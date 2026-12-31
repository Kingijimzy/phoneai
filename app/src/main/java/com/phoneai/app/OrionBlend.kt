package com.phoneai.app

import android.content.res.ColorStateList
import android.content.res.Resources
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable

/** The classic pages in the chat's language: sections end in a hairline, controls are soft pills that ripple. */
internal object OrionBlend {
    private val density get() = Resources.getSystem().displayMetrics.density

    /** A section belongs to its page: no box, only a hairline where it ends. */
    fun section(): Drawable = BottomLine(density.toInt().coerceAtLeast(1).toFloat())

    /** Drawn by hand so it works on every Android version the app installs on. */
    private class BottomLine(private val height: Float) : Drawable() {
        private val paint = Paint().apply { color = 0x22FFFFFF }
        override fun draw(canvas: Canvas) {
            val b = bounds
            canvas.drawRect(b.left.toFloat(), b.bottom - height, b.right.toFloat(), b.bottom.toFloat(), paint)
        }
        override fun setAlpha(alpha: Int) { paint.alpha = alpha }
        override fun setColorFilter(filter: ColorFilter?) { paint.colorFilter = filter }
        @Deprecated("Required by Drawable")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** Buttons, chips and fields: a quiet fill, no outline, light under the finger. */
    fun control(): Drawable = RippleDrawable(ColorStateList.valueOf(0x33FFFFFF), GradientDrawable().apply {
        setColor(0x14FFFFFF)
        cornerRadius = 22 * density
    }, null)

    /** The body of a pop-up. */
    fun sheet(): Drawable = GradientDrawable().apply {
        setColor(Theme.PANEL)
        cornerRadius = 28 * density
    }
}

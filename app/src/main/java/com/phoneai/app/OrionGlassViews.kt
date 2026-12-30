package com.phoneai.app

import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.MotionEvent
import android.view.View
import androidx.compose.ui.graphics.toArgb

/** Glass, light and press feedback for plain Android views, matching the Compose surfaces. */
internal object OrionGlassViews {
    private fun mix(color: Int, alpha: Int) = (color and 0x00FFFFFF) or (alpha shl 24)

    /** A rounded glass surface with a lit hairline and a ripple where the finger is. */
    fun surface(view: View, radiusDp: Int, strong: Boolean = false): Drawable {
        val density = view.resources.displayMetrics.density
        val accent = OrionUiPalette.accent.toArgb()
        val body = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(mix(accent, if (strong) 56 else 34), mix(accent, if (strong) 26 else 12))).apply {
            cornerRadius = radiusDp * density
            setStroke(density.toInt().coerceAtLeast(1), mix(accent, 62))
        }
        return RippleDrawable(ColorStateList.valueOf(mix(accent, 70)), body, null)
    }

    /** The ground: black with a light in the colour of his state at the top. */
    fun ambient(view: View, state: Int): Drawable = GradientDrawable().apply {
        gradientType = GradientDrawable.RADIAL_GRADIENT
        gradientRadius = 420 * view.resources.displayMetrics.density
        setGradientCenter(.5f, .28f)
        colors = intArrayOf(mix(state, 64), OrionUiPalette.background.toArgb())
    }

    /** Sinks a little under the finger and springs back; the click itself is untouched. */
    @SuppressLint("ClickableViewAccessibility")
    fun press(view: View) {
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(.93f).scaleY(.93f).setDuration(90L).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(220L).start()
            }
            false
        }
    }
}

package com.phoneai.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Orion's character and pen over every other app. Windows are added through the accessibility service while none of
 * Orion's own screens is open (inside them the Compose / dock versions are used, so she is never on screen twice).
 * The character window is only as big as she is, so the rest of the screen stays fully usable; the pen layer is
 * full-screen but never takes touches.
 */
internal object OrionSystemOverlay {
    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var svc: PhoneAiService? = null
    private var wm: WindowManager? = null
    private var charView: OrionCharacterView? = null
    private var charParams: WindowManager.LayoutParams? = null
    private var sketchView: SketchView? = null

    /** Pure: whether she belongs on the system overlay right now. */
    fun shouldShow(character: Boolean, floating: Boolean, orionScreenOpen: Boolean): Boolean = character && floating && !orionScreenOpen

    /** Pure: top-left pixel of a window of the given size centred on a screen fraction, kept on screen. */
    fun topLeft(fx: Float, fy: Float, w: Int, h: Int, screenW: Int, screenH: Int): Pair<Int, Int> {
        val x = (fx * screenW - w / 2f).roundToInt().coerceIn(0, (screenW - w).coerceAtLeast(0))
        val y = (fy * screenH - h / 2f).roundToInt().coerceIn(0, (screenH - h).coerceAtLeast(0))
        return x to y
    }

    fun install(s: PhoneAiService) {
        svc = s
        OrionVisibility.onChange = { refresh() }
        refresh()
    }

    fun uninstall() {
        svc = null
        OrionVisibility.onChange = null
        main.post { hide() }
    }

    fun refresh() {
        main.post {
            val s = svc
            if (s == null) { hide(); return@post }
            OrionAppearance.ensure(s)
            if (shouldShow(OrionAppearance.character, OrionAppearance.floating, OrionVisibility.anyStarted)) show(s) else hide()
        }
    }

    /** The model changed: drop the view so the next show loads the new body. */
    fun rebuild() { main.post { if (charView != null) { hide(); refresh() } } }

    fun sketchChanged() { main.post { sketchView?.invalidate() } }

    @SuppressLint("ClickableViewAccessibility")
    private fun show(s: PhoneAiService) {
        if (charView != null) return
        val manager = s.getSystemService(Context.WINDOW_SERVICE) as? WindowManager ?: return
        wm = manager
        runCatching {
            val dm = s.resources.displayMetrics
            val density = dm.density
            val sk = SketchView(s.applicationContext)
            manager.addView(
                sk,
                WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT
                ).apply { gravity = Gravity.TOP or Gravity.START }
            )
            sketchView = sk

            val w = (OrionAppearance.widthDp * density).roundToInt()
            val h = (w * 1.32f).roundToInt()
            val v = OrionCharacterView(s.applicationContext)
            val (x0, y0) = topLeft(OrionAppearance.fx, OrionAppearance.fy, w, h, dm.widthPixels, dm.heightPixels)
            val lp = WindowManager.LayoutParams(
                w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START; x = x0; y = y0 }

            fun place() {
                val m = s.resources.displayMetrics
                val (x, y) = topLeft(OrionAppearance.fx, OrionAppearance.fy, lp.width, lp.height, m.widthPixels, m.heightPixels)
                lp.x = x; lp.y = y
                runCatching { manager.updateViewLayout(v, lp) }
            }

            var lastX = 0f
            var lastY = 0f
            var moved = 0f
            val scale = ScaleGestureDetector(s, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(d: ScaleGestureDetector): Boolean {
                    OrionAppearance.setWidthLive((OrionAppearance.widthDp * d.scaleFactor).roundToInt())
                    lp.width = (OrionAppearance.widthDp * density).roundToInt()
                    lp.height = (lp.width * 1.32f).roundToInt()
                    place()
                    return true
                }
            })
            v.setOnTouchListener { _, e ->
                scale.onTouchEvent(e)
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { lastX = e.rawX; lastY = e.rawY; moved = 0f }
                    MotionEvent.ACTION_MOVE -> if (e.pointerCount == 1 && !scale.isInProgress) {
                        val m = s.resources.displayMetrics
                        moved += abs(e.rawX - lastX) + abs(e.rawY - lastY)
                        OrionAppearance.setPlaceLive(OrionAppearance.fx + (e.rawX - lastX) / m.widthPixels, OrionAppearance.fy + (e.rawY - lastY) / m.heightPixels)
                        lastX = e.rawX; lastY = e.rawY
                        place()
                    }
                    MotionEvent.ACTION_UP -> { OrionAppearance.persist(s); if (moved < 16f * density) OrionCharacterBus.react("tap") }
                }
                true
            }
            manager.addView(v, lp)
            charView = v
            charParams = lp
        }.onFailure { hide() }
    }

    private fun hide() {
        val m = wm
        charView?.let { v -> runCatching { m?.removeViewImmediate(v) }; runCatching { v.release() } }
        sketchView?.let { v -> runCatching { m?.removeViewImmediate(v) } }
        charView = null; charParams = null; sketchView = null
    }

    /** Draws OrionSketch's current strokes in real screen pixels; touches pass through the window. */
    private class SketchView(c: Context) : View(c) {
        private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.DEFAULT_BOLD }

        private fun withAlpha(argb: Int, a: Float): Int = ((argb ushr 24) * a).roundToInt().coerceIn(0, 255) shl 24 or (argb and 0xFFFFFF)

        override fun onDraw(canvas: Canvas) {
            val r = OrionSketch.current
            val now = System.currentTimeMillis()
            if (r.startedAt == 0L || !OrionSketch.active(now)) return
            val a = OrionSketch.alpha(r, now)
            val d = resources.displayMetrics.density
            val w = width.toFloat(); val h = height.toFloat()
            r.strokes.forEachIndexed { i, s ->
                val k = OrionSketch.reveal(r, i, now)
                if (k <= 0f || s.points.size < 2) return@forEachIndexed
                val count = (1 + ((s.points.size - 1) * k)).toInt().coerceIn(2, s.points.size)
                val path = Path()
                s.points.take(count).forEachIndexed { j, p -> if (j == 0) path.moveTo(p.first * w, p.second * h) else path.lineTo(p.first * w, p.second * h) }
                pen.color = withAlpha(s.color.toInt(), a); pen.strokeWidth = s.widthDp * d
                canvas.drawPath(path, pen)
            }
            ink.textSize = 15f * d
            r.labels.forEach { l -> ink.color = withAlpha(l.color.toInt(), a); canvas.drawText(l.text, l.x * w, l.y * h + ink.textSize, ink) }
            postInvalidateOnAnimation()
        }
    }
}

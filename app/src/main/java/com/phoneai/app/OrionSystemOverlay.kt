package com.phoneai.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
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
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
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
    private var captionOff: (() -> Unit)? = null
    private var charRoot: View? = null
    private var shownOn: PhoneAiService? = null
    private var relayoutHook: (() -> Unit)? = null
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
            val app = s.applicationContext
            val dm = s.resources.displayMetrics
            val density = dm.density
            val sk = SketchView(app)
            manager.addView(
                sk,
                WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT
                ).apply { gravity = Gravity.TOP or Gravity.START }
            )
            sketchView = sk

            val w = OrionAppearance.widthPx(OrionAppearance.widthDp, density, dm.widthPixels)
            val h = (w * OrionAppearance.aspect()).roundToInt()
            val v = OrionCharacterView(app)
            val root = FrameLayout(app)
            root.addView(v, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            val cap = TextView(app).apply {
                textSize = 11f; setTextColor(0xFFE6E8F2.toInt()); gravity = Gravity.CENTER; visibility = View.GONE; maxLines = 1
                setPadding((10 * density).toInt(), (4 * density).toInt(), (10 * density).toInt(), (4 * density).toInt())
                background = GradientDrawable().apply { cornerRadius = 12f * density; setColor(0xB3101118.toInt()) }
            }
            root.addView(cap, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
            captionOff = OrionCharacterBus.onCaption { t -> cap.text = t; cap.visibility = if (t.isEmpty()) View.GONE else View.VISIBLE }
            val (x0, y0) = topLeft(OrionAppearance.fx, OrionAppearance.fy, w, h, dm.widthPixels, dm.heightPixels)
            // Without the hardware flag a window added by a service renders the page in software: slow, stuttering, stuck poses.
            val lp = WindowManager.LayoutParams(
                w, h, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                PixelFormat.TRANSLUCENT
            ).apply { gravity = Gravity.TOP or Gravity.START; x = x0; y = y0 }

            fun place() {
                val m = s.resources.displayMetrics
                val (x, y) = topLeft(OrionAppearance.fx, OrionAppearance.fy, lp.width, lp.height, m.widthPixels, m.heightPixels)
                lp.x = x; lp.y = y
                runCatching { manager.updateViewLayout(root, lp) }
            }
            fun fit() {
                val m = s.resources.displayMetrics
                lp.width = OrionAppearance.widthPx(OrionAppearance.widthDp, m.density, m.widthPixels)
                lp.height = (lp.width * OrionAppearance.aspect()).roundToInt()
                place()
            }
            relayoutHook = { fit() }
            fun resize(factor: Float) {
                val next = (OrionAppearance.widthDp * factor).roundToInt()
                OrionAppearance.setWidthLive(if (factor > 1f) maxOf(next, OrionAppearance.widthDp + 8) else minOf(next, OrionAppearance.widthDp - 8))
                fit(); OrionAppearance.persist(s)
            }

            // Long press shows a small bar: smaller, bigger, close.
            val bar = LinearLayout(app).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; visibility = View.GONE
                background = GradientDrawable().apply { cornerRadius = 24f * density; setColor(0xE6101118.toInt()) }
            }
            fun chip(label: String, onClick: () -> Unit) = TextView(app).apply {
                text = label; setTextColor(0xFFE6E8F2.toInt()); textSize = 19f; gravity = Gravity.CENTER
                setPadding((14 * density).toInt(), (6 * density).toInt(), (14 * density).toInt(), (6 * density).toInt())
                setOnClickListener { onClick() }
            }
            bar.addView(chip("\u2212") { resize(0.8f) })
            bar.addView(chip("+") { resize(1.25f) })
            bar.addView(chip("Chat") { s.openPanelFromCharacter() })
            bar.addView(chip("Talk") { s.listenFromCharacter() })
            bar.addView(chip("\u2715") {
                OrionAppearance.setCharacter(s, false)
                android.widget.Toast.makeText(app, "Character closed. Orion menu > Character to bring her back.", android.widget.Toast.LENGTH_LONG).show()
            })
            root.addView(bar, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP or Gravity.CENTER_HORIZONTAL))
            val hideBar = Runnable { bar.visibility = View.GONE }

            var lastX = 0f
            var lastY = 0f
            var moved = 0f
            val longPress = Runnable { moved = 9999f; bar.visibility = View.VISIBLE; main.removeCallbacks(hideBar); main.postDelayed(hideBar, 4500L) }
            val scale = ScaleGestureDetector(s, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScale(d: ScaleGestureDetector): Boolean {
                    OrionAppearance.setWidthLive((OrionAppearance.widthDp * d.scaleFactor).roundToInt())
                    fit()
                    return true
                }
            })
            v.setOnTouchListener { _, e ->
                scale.onTouchEvent(e)
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { lastX = e.rawX; lastY = e.rawY; moved = 0f; main.postDelayed(longPress, 550L) }
                    MotionEvent.ACTION_MOVE -> if (e.pointerCount == 1 && !scale.isInProgress) {
                        val m = s.resources.displayMetrics
                        moved += abs(e.rawX - lastX) + abs(e.rawY - lastY)
                        if (moved > 16f * density) main.removeCallbacks(longPress)
                        OrionAppearance.setPlaceLive(OrionAppearance.fx + (e.rawX - lastX) / m.widthPixels, OrionAppearance.fy + (e.rawY - lastY) / m.heightPixels)
                        lastX = e.rawX; lastY = e.rawY
                        place()
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        main.removeCallbacks(longPress)
                        OrionAppearance.persist(s)
                        if (e.actionMasked == MotionEvent.ACTION_UP && moved < 16f * density) OrionCharacterBus.react("tap")
                    }
                }
                true
            }
            manager.addView(root, lp)
            charView = v
            charRoot = root
            charParams = lp
            shownOn = s
            s.characterFloating(true)
        }.onFailure { hide() }
    }

    private fun hide() {
        val m = wm
        charRoot?.let { r -> runCatching { m?.removeViewImmediate(r) } }
        runCatching { captionOff?.invoke() }; captionOff = null
        charView?.let { v -> runCatching { v.release() } }
        sketchView?.let { v -> runCatching { m?.removeViewImmediate(v) } }
        runCatching { shownOn?.characterFloating(false) }
        shownOn = null; relayoutHook = null
        charView = null; charRoot = null; charParams = null; sketchView = null
    }

    /** Framing or size changed: resize the window to match, without reloading her. */
    fun relayout() { main.post { relayoutHook?.invoke() } }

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

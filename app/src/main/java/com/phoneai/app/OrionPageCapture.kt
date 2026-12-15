package com.phoneai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import android.webkit.WebView
import android.webkit.WebViewClient
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Takes a picture of a page (a site, or the HTML Orion just wrote) the way a phone would show it, and saves it as a
 * PNG in the workspace so it can be shown in chat and checked after code is built or deployed. The page is loaded in
 * a real WebView that is placed far off screen in an accessibility overlay, because a WebView that is not attached
 * to a window often paints nothing.
 */
internal object OrionPageCapture {
    private const val MAX_PX_HEIGHT = 4200

    /** Pure: the viewport size in pixels for a width in dp, clamped to something a phone can hold in memory. */
    fun viewport(widthDp: Int, heightDp: Int, density: Float): Pair<Int, Int> {
        val w = (widthDp.coerceIn(240, 1200) * density).toInt().coerceAtLeast(240)
        val h = (heightDp.coerceIn(320, 4000) * density).toInt().coerceIn(320, MAX_PX_HEIGHT)
        return w to h
    }

    /** Pure: accepts web addresses only (including a dev server on this phone). */
    fun source(url: String, html: String): String? = when {
        html.isNotBlank() -> "html"
        OrionGenUi.safeUrl(url) != null -> "url"
        else -> null
    }

    /** Blocks the calling (background) thread until the picture is saved or the timeout passes. Returns the workspace path or an error line. */
    fun capture(c: Context, url: String, html: String, widthDp: Int, heightDp: Int, fullPage: Boolean, timeoutMs: Long = 20_000L): String {
        if (Looper.myLooper() == Looper.getMainLooper()) return "error: capture_page must run off the main thread"
        val kind = source(url, html) ?: return "error: capture_page needs an http(s) url or html"
        val density = c.resources.displayMetrics.density
        val (w, h0) = viewport(widthDp, heightDp, density)
        val done = CountDownLatch(1)
        var result = "error: capture timed out after ${timeoutMs / 1000}s"
        val main = Handler(Looper.getMainLooper())
        val wm = c.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
        var view: WebView? = null
        main.post {
            runCatching {
                val wv = WebView(c.applicationContext)
                view = wv
                wv.settings.javaScriptEnabled = true
                wv.settings.useWideViewPort = true
                wv.settings.loadWithOverviewMode = true
                wv.settings.allowFileAccess = false
                wv.settings.allowContentAccess = false
                if (kind == "html") wv.settings.blockNetworkLoads = true
                wv.setBackgroundColor(0xFFFFFFFF.toInt())
                val params = WindowManager.LayoutParams(
                    w, h0, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS, PixelFormat.TRANSLUCENT
                ).apply { x = -20_000; y = 0; gravity = android.view.Gravity.TOP or android.view.Gravity.START }
                val attached = runCatching { wm?.addView(wv, params); true }.getOrDefault(false)
                if (!attached) { wv.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h0, View.MeasureSpec.EXACTLY)); wv.layout(0, 0, w, h0) }
                wv.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(v: WebView, u: String?) {
                        main.postDelayed({
                            runCatching {
                                val h = if (fullPage) (v.contentHeight * density).toInt().coerceIn(h0, MAX_PX_HEIGHT) else h0
                                if (h != h0) {
                                    if (attached) { params.height = h; wm?.updateViewLayout(v, params) }
                                    else { v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); v.layout(0, 0, w, h) }
                                }
                                main.postDelayed({
                                    runCatching {
                                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                        v.draw(Canvas(bmp))
                                        val dir = File(c.filesDir, "orion-python/workspace/images").apply { mkdirs() }
                                        val name = "page-" + System.currentTimeMillis() + ".png"
                                        val out = File(dir, name)
                                        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                                        bmp.recycle()
                                        result = if (out.length() > 0) "image saved: images/$name (${w}x$h px; page captured from ${if (kind == "url") url.take(80) else "html"}). Call show_file with path images/$name to display it in chat."
                                        else "error: capture produced an empty file"
                                    }.onFailure { result = "error: capture failed: " + (it.message ?: it.javaClass.simpleName).take(120) }
                                    done.countDown()
                                }, 450)
                            }.onFailure { result = "error: capture failed: " + (it.message ?: it.javaClass.simpleName).take(120); done.countDown() }
                        }, 700)
                    }
                    override fun onReceivedError(v: WebView, request: android.webkit.WebResourceRequest, error: android.webkit.WebResourceError) {
                        if (request.isForMainFrame) { result = "error: page failed to load: ${error.description}"; done.countDown() }
                    }
                }
                if (kind == "html") wv.loadDataWithBaseURL(null, html.take(400_000), "text/html", "utf-8", null) else wv.loadUrl(url.trim())
            }.onFailure { result = "error: capture could not start: " + (it.message ?: it.javaClass.simpleName).take(120); done.countDown() }
        }
        val finished = done.await(timeoutMs, TimeUnit.MILLISECONDS)
        main.post { runCatching { view?.let { v -> runCatching { wm?.removeView(v) }; v.destroy() } } }
        return if (finished) result else "error: capture timed out after ${timeoutMs / 1000}s"
    }
}

package com.phoneai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import java.io.ByteArrayOutputStream

/**
 * Lives inside the Shizuku UserService process (shell identity). Owns one virtual display that renders
 * an app off the owner's screen, plus the latest frame. Input goes to that display id only, never display 0.
 */
internal class OrionSideScreenHost(private val run: (List<String>, Long) -> String) {
    private var display: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var thread: HandlerThread? = null
    private var latest: Image? = null
    private var pkg = ""
    private var lastUseAt = 0L
    private val lock = Any()

    private fun id(): Int = display?.display?.displayId ?: -1

    @Synchronized fun status(): String =
        if (display == null) "side screen: not running" else "side screen: running display=${id()} app=$pkg ${OrionSideScreenPolicy.WIDTH}x${OrionSideScreenPolicy.HEIGHT}"

    @Synchronized fun start(packageName: String): String {
        if (!OrionSideScreenPolicy.validPackage(packageName)) return "error: side_screen_start needs a package name like com.example.app"
        val resolved = run(listOf("cmd", "package", "resolve-activity", "--brief", "-c", "android.intent.category.LAUNCHER", packageName), 5_000L)
        val component = OrionSideScreenPolicy.parseComponent(resolved, packageName)
            ?: return "error: no launchable activity found for $packageName"
        if (display == null) {
            val failure = createDisplay()
            if (failure != null) { close(); return failure }
        }
        val launched = run(listOf("am", "start", "-W", "--display", id().toString(), "-n", component), 15_000L)
        if (launched.startsWith("error")) return "error: could not launch $packageName on the side screen: " + launched.take(160)
        pkg = packageName
        lastUseAt = SystemClock.elapsedRealtime()
        return "started $packageName on side screen display=${id()} (${OrionSideScreenPolicy.WIDTH}x${OrionSideScreenPolicy.HEIGHT}). Use side_screen_shot to see it."
    }

    private fun createDisplay(): String? = try {
        val w = OrionSideScreenPolicy.WIDTH; val h = OrionSideScreenPolicy.HEIGHT
        val worker = HandlerThread("orion-side-frames").also { it.start() }
        thread = worker
        val capture = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 3)
        reader = capture
        capture.setOnImageAvailableListener({ src ->
            runCatching {
                src.acquireLatestImage()?.let { image ->
                    synchronized(lock) { latest?.close(); latest = image }
                }
            }
        }, Handler(worker.looper))
        val threadClass = Class.forName("android.app.ActivityThread")
        val at = threadClass.getMethod("currentActivityThread").invoke(null) ?: threadClass.getMethod("systemMain").invoke(null)
        val system = threadClass.getMethod("getSystemContext").invoke(at) as Context
        val shell = system.createPackageContext("com.android.shell", 0)
        val ctor = DisplayManager::class.java.getDeclaredConstructor(Context::class.java).apply { isAccessible = true }
        val manager = ctor.newInstance(shell)
        // PUBLIC | OWN_CONTENT_ONLY | SUPPORTS_TOUCH | DESTROY_CONTENT_ON_REMOVAL: never mirrors the main screen.
        val flags = DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC or DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or (1 shl 6) or (1 shl 8)
        @android.annotation.SuppressLint("WrongConstant")
        val created = manager.createVirtualDisplay("Orion side screen", w, h, OrionSideScreenPolicy.DPI, capture.surface, flags)
        display = created
        if (id() <= 0) "error: the system did not create a separate display on this device" else null
    } catch (e: Throwable) {
        "error: side screen could not be created (" + e.javaClass.simpleName + ")"
    }

    /** JPEG of the newest frame as "jpg:<base64>", or an error line. */
    @Synchronized fun shot(): String {
        if (display == null) return "error: side screen is not running; call side_screen_start first"
        lastUseAt = SystemClock.elapsedRealtime()
        val image = synchronized(lock) { latest } ?: return "error: no frame yet; wait a moment and retry (the app may still be launching)"
        return try {
            val plane = synchronized(lock) { image.planes[0] }
            val w = image.width; val h = image.height
            val row = plane.rowStride; val px = plane.pixelStride
            if (px != 4) return "error: unsupported frame format"
            val bmp = Bitmap.createBitmap(row / px, h, Bitmap.Config.ARGB_8888)
            synchronized(lock) { plane.buffer.rewind(); bmp.copyPixelsFromBuffer(plane.buffer) }
            val cropped = if (bmp.width != w) Bitmap.createBitmap(bmp, 0, 0, w, h) else bmp
            val out = ByteArrayOutputStream()
            cropped.compress(Bitmap.CompressFormat.JPEG, 70, out)
            val bytes = out.toByteArray()
            if (bytes.size > 700_000) "error: frame too large"
            else "jpg:" + android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
        } catch (e: Throwable) { "error: frame capture failed (" + e.javaClass.simpleName + ")" }
    }

    private fun input(vararg args: String): String {
        if (display == null) return "error: side screen is not running; call side_screen_start first"
        lastUseAt = SystemClock.elapsedRealtime()
        // -d pins the event to the side display; there is no code path that omits it.
        return run(listOf("/system/bin/input", "-d", id().toString()) + args, 8_000L)
    }

    @Synchronized fun tap(x: Int, y: Int): String = input("tap", x.toString(), y.toString()).let { if (it.startsWith("error")) it else "tapped $x,$y on side screen" }
    @Synchronized fun swipe(x1: Int, y1: Int, x2: Int, y2: Int, ms: Int): String =
        input("swipe", x1.toString(), y1.toString(), x2.toString(), y2.toString(), ms.toString()).let { if (it.startsWith("error")) it else "swiped on side screen" }
    @Synchronized fun text(encoded: String): String = input("text", encoded).let { if (it.startsWith("error")) it else "typed text on side screen" }
    @Synchronized fun key(code: String): String = input("keyevent", code).let { if (it.startsWith("error")) it else "pressed $code on side screen" }

    /** Called periodically by the service; closes an unused display so nothing keeps rendering in the background. */
    @Synchronized fun closeIfIdle() {
        if (display != null && SystemClock.elapsedRealtime() - lastUseAt > OrionSideScreenPolicy.IDLE_STOP_MS) close()
    }

    @Synchronized fun close(): String {
        runCatching { display?.release() }
        display = null
        synchronized(lock) { runCatching { latest?.close() }; latest = null }
        runCatching { reader?.close() }; reader = null
        runCatching { thread?.quitSafely() }; thread = null
        pkg = ""
        return "side screen closed"
    }
}

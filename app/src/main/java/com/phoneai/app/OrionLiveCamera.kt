package com.phoneai.app

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.OutputConfiguration
import android.hardware.camera2.params.SessionConfiguration
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import java.util.concurrent.Executor

/**
 * A live video feed for Orion: the camera runs with no preview and hands one JPEG frame about every [intervalMs]
 * to [onFrame], which a live session forwards to the model. Frames in between are dropped, so the stream stays
 * light on battery, data and quota. One instance runs one camera; call [stop] when the screen leaves.
 */
internal class OrionLiveCamera(private val context: Context, private val intervalMs: Long = 1000L) {
    private var thread: HandlerThread? = null
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    @Volatile private var lastFrameAt = 0L
    @Volatile var running = false
        private set

    enum class Facing { BACK, FRONT }

    fun hasPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    /** Returns an empty string when the camera started, otherwise a plain reason it did not. */
    @Suppress("MissingPermission")
    fun start(facing: Facing, onFrame: (ByteArray) -> Unit, onError: (String) -> Unit, preview: android.view.Surface? = null): String {
        if (running) stop()
        if (!hasPermission()) return "Camera permission is not granted."
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val want = if (facing == Facing.FRONT) CameraCharacteristics.LENS_FACING_FRONT else CameraCharacteristics.LENS_FACING_BACK
        val id = manager.cameraIdList.firstOrNull { manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == want }
            ?: return "No ${if (facing == Facing.FRONT) "front" else "back"} camera found."
        val sizes = manager.getCameraCharacteristics(id).get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?.getOutputSizes(ImageFormat.JPEG).orEmpty()
        val size = sizes.filter { it.width <= 1280 }.maxByOrNull { it.width * it.height } ?: sizes.minByOrNull { it.width * it.height }
            ?: return "This camera cannot produce pictures."
        val t = HandlerThread("orion-live-camera").also { it.start() }
        thread = t
        val handler = Handler(t.looper)
        val executor = Executor { handler.post(it) }
        val r = ImageReader.newInstance(size.width, size.height, ImageFormat.JPEG, 2)
        reader = r
        r.setOnImageAvailableListener({ rd ->
            val image = runCatching { rd.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            try {
                val now = System.currentTimeMillis()
                if (now - lastFrameAt >= intervalMs) {
                    lastFrameAt = now
                    val buffer = image.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining()).also { buffer.get(it) }
                    onFrame(bytes)
                }
            } finally { image.close() }
        }, handler)
        running = true
        try {
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    device = camera
                    try {
                        val config = SessionConfiguration(
                            SessionConfiguration.SESSION_REGULAR,
                            listOfNotNull(OutputConfiguration(r.surface), preview?.let { OutputConfiguration(it) }),
                            executor,
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(s: CameraCaptureSession) {
                                    session = s
                                    try {
                                        val req = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                            addTarget(r.surface)
                                            preview?.let { addTarget(it) }
                                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                                            set(CaptureRequest.JPEG_ORIENTATION, if (facing == Facing.FRONT) 270 else 90)
                                        }
                                        s.setRepeatingRequest(req.build(), null, handler)
                                    } catch (e: Exception) { fail(onError, e.message) }
                                }
                                override fun onConfigureFailed(s: CameraCaptureSession) { fail(onError, "the camera session could not be configured") }
                            }
                        )
                        camera.createCaptureSession(config)
                    } catch (e: Exception) { fail(onError, e.message) }
                }
                override fun onDisconnected(camera: CameraDevice) { fail(onError, "the camera was taken by another app") }
                override fun onError(camera: CameraDevice, error: Int) { fail(onError, "camera error $error") }
            }, handler)
        } catch (e: Exception) {
            stop()
            return "Could not open the camera: ${e.message ?: "unknown error"}"
        }
        return ""
    }

    private fun fail(onError: (String) -> Unit, reason: String?) {
        stop()
        onError("Camera stopped: ${reason ?: "unknown error"}")
    }

    fun stop() {
        running = false
        runCatching { session?.close() }; session = null
        runCatching { device?.close() }; device = null
        runCatching { reader?.close() }; reader = null
        runCatching { thread?.quitSafely() }; thread = null
    }
}

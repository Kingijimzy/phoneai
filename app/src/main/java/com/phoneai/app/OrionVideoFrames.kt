package com.phoneai.app

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import java.io.File

/** Turns a picked video into a few evenly spaced still frames so a picture-reading model can see it. */
internal object OrionVideoFrames {
    data class Result(val frames: List<Uri>, val durationMs: Long)

    /** Pure: evenly spaced sample times, first and last frames inside the clip. */
    fun sampleTimesMs(durationMs: Long, count: Int): List<Long> {
        if (durationMs <= 0 || count <= 0) return listOf(0L)
        if (count == 1) return listOf(durationMs / 2)
        val last = (durationMs - 1).coerceAtLeast(0)
        return (0 until count).map { i -> last * i / (count - 1) }
    }

    fun extract(c: Context, uri: Uri, count: Int = 4): Result {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(c, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val dir = File(c.cacheDir, "video-frames").apply { mkdirs() }
            val stamp = System.currentTimeMillis()
            val frames = sampleTimesMs(duration, count).mapIndexedNotNull { i, t ->
                val bmp = retriever.getFrameAtTime(t * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: return@mapIndexedNotNull null
                val scaled = if (maxOf(bmp.width, bmp.height) > 1280) {
                    val k = 1280f / maxOf(bmp.width, bmp.height)
                    Bitmap.createScaledBitmap(bmp, (bmp.width * k).toInt(), (bmp.height * k).toInt(), true)
                } else bmp
                val file = File(dir, "frame-$stamp-$i.jpg")
                file.outputStream().use { scaled.compress(Bitmap.CompressFormat.JPEG, 85, it) }
                Uri.fromFile(file)
            }
            Result(frames, duration)
        } catch (_: Throwable) {
            Result(emptyList(), 0L)
        } finally {
            runCatching { retriever.release() }
        }
    }
}

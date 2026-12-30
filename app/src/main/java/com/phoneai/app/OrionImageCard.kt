package com.phoneai.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A decoded picture plus its real pixel size, so the card can keep the true aspect ratio. */
internal class OrionDecodedImage(val bitmap: Bitmap, val width: Int, val height: Int)

/** Pure: the size to draw a [srcW] x [srcH] picture inside [maxW] x [maxH] with the aspect ratio kept and no upscaling. */
internal fun orionFitSize(srcW: Int, srcH: Int, maxW: Float, maxH: Float): Pair<Float, Float> {
    if (srcW <= 0 || srcH <= 0 || maxW <= 0f || maxH <= 0f) return maxW to maxH
    val scale = minOf(maxW / srcW, maxH / srcH, 1f)
    return (srcW * scale) to (srcH * scale)
}

/** Pure: the power-of-two sample size that keeps the longest edge at or under [maxEdge]. */
internal fun orionSampleFor(width: Int, height: Int, maxEdge: Int): Int {
    var sample = 1
    val longest = maxOf(width, height)
    while (longest / sample > maxEdge && sample < 64) sample *= 2
    return sample
}

/** A web picture is fetched once into the app cache so the same decoder serves it; local URIs pass through. */
internal fun orionLocalize(context: Context, uri: Uri): Uri {
    val scheme = uri.scheme?.lowercase()
    if (scheme != "http" && scheme != "https") return uri
    return runCatching {
        val dir = java.io.File(context.cacheDir, "orion-remote-images").apply { mkdirs() }
        val file = java.io.File(dir, Integer.toHexString(uri.toString().hashCode()) + "-" + uri.toString().length)
        if (!file.exists() || file.length() == 0L) {
            val conn = java.net.URL(uri.toString()).openConnection() as java.net.HttpURLConnection
            conn.connectTimeout = 8_000; conn.readTimeout = 12_000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) OrionChat")
            conn.inputStream.use { input ->
                val tmp = java.io.File(dir, file.name + ".part")
                tmp.outputStream().use { out ->
                    val buf = ByteArray(16 * 1024); var total = 0L
                    while (true) { val n = input.read(buf); if (n < 0) break; total += n; if (total > 12L * 1024 * 1024) throw java.io.IOException("too large"); out.write(buf, 0, n) }
                }
                tmp.renameTo(file)
            }
        }
        Uri.fromFile(file)
    }.getOrDefault(uri)
}

internal fun orionDecode(context: Context, rawUri: Uri, maxEdge: Int): OrionDecodedImage? = try {
    val uri = orionLocalize(context, rawUri)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null
    else {
        val options = BitmapFactory.Options().apply { inSampleSize = orionSampleFor(bounds.outWidth, bounds.outHeight, maxEdge) }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
            ?.let { OrionDecodedImage(it, bounds.outWidth, bounds.outHeight) }
    }
} catch (_: Exception) { null }

/**
 * A picture in the chat, input or output: true aspect ratio (a tall screenshot is not cropped to a square), a soft
 * loading shimmer instead of an icon, a clear message if it cannot be read, and a tap that opens the full viewer.
 */
@Composable
internal fun OrionImageCard(
    uri: Uri,
    modifier: Modifier = Modifier,
    maxWidth: Dp = 240.dp,
    maxHeight: Dp = 320.dp,
    onClick: (() -> Unit)? = null
) {
    val context = LocalContext.current
    val state by produceState(initialValue = false to (null as OrionDecodedImage?), uri) {
        value = true to withContext(Dispatchers.IO) { orionDecode(context, uri, 1400) }
    }
    val done = state.first
    val img = state.second
    val (w, h) = if (img != null) orionFitSize(img.width, img.height, maxWidth.value, maxHeight.value)
    else (maxWidth.value * 0.8f) to (maxWidth.value * 0.6f)
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier.size(w.dp, h.dp).clip(shape).background(OrionUiPalette.border.copy(alpha = .25f))
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClickLabel = "Open image") { onClick() } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        when {
            img != null -> Image(img.bitmap.asImageBitmap(), contentDescription = "Picture in the conversation", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
            !done -> {
                val t = rememberInfiniteTransition(label = "image-shimmer")
                val a by t.animateFloat(0.25f, 0.6f, infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "image-shimmer-alpha")
                Box(Modifier.fillMaxSize().background(OrionUiPalette.border.copy(alpha = a)))
            }
            else -> Text("Picture unavailable", color = OrionUiPalette.muted, fontSize = 11.sp)
        }
    }
}

/** Full-screen viewer: pinch to zoom, double-tap to zoom in or reset, Close at the top. */
@Composable
internal fun OrionImageViewer(uri: Uri, onDismiss: () -> Unit, onOpenExternal: (() -> Unit)? = null) {
    val context = LocalContext.current
    val img by produceState<OrionDecodedImage?>(null, uri) { value = withContext(Dispatchers.IO) { orionDecode(context, uri, 2400) } }
    var scale by remember { mutableStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val smooth by androidx.compose.animation.core.animateFloatAsState(scale, tween(180), label = "zoom")
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            img?.let { d ->
                Image(
                    d.bitmap.asImageBitmap(), contentDescription = "Full size picture",
                    modifier = Modifier.fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(1f, 6f)
                                offset = if (scale <= 1f) Offset.Zero else offset + pan
                            }
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(onDoubleTap = { if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f })
                        }
                        .graphicsLayer { scaleX = smooth; scaleY = smooth; translationX = offset.x; translationY = offset.y },
                    contentScale = ContentScale.Fit
                )
            }
            Text(
                "Close", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.TopEnd).padding(16.dp)
                    .clip(RoundedCornerShape(18.dp)).background(Color(0x66000000))
                    .clickable(role = Role.Button, onClickLabel = "Close picture") { onDismiss() }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            )
            if (onOpenExternal != null) Text(
                "Open in another app", color = Color.White, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(20.dp)
                    .clip(RoundedCornerShape(18.dp)).background(Color(0x66000000))
                    .clickable(role = Role.Button) { onOpenExternal() }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    }
}

/** One square-cropped picture in a grid; tap opens it full screen. */
@Composable
internal fun OrionImageTile(uri: Uri, width: Dp, height: Dp, onClick: () -> Unit) {
    val context = LocalContext.current
    val img by produceState<OrionDecodedImage?>(null, uri) { value = withContext(Dispatchers.IO) { orionDecode(context, uri, 900) } }
    val shape = RoundedCornerShape(14.dp)
    Box(
        Modifier.size(width, height).orionGlass(shape)
            .clickable(role = Role.Button, onClickLabel = "Open image") { onClick() },
        contentAlignment = Alignment.Center
    ) {
        val d = img
        if (d != null) Image(d.bitmap.asImageBitmap(), contentDescription = "Picture in the conversation", modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Box(Modifier.fillMaxSize().background(OrionUiPalette.border.copy(alpha = .4f)))
    }
}

/** Pictures you sent, laid out like a photo message: one at its own shape, two side by side, more as a wide lead plus pairs. */
@Composable
internal fun OrionImageGrid(uris: List<Uri>, modifier: Modifier = Modifier, onOpen: (Uri) -> Unit) {
    if (uris.isEmpty()) return
    val gap = 6.dp
    Column(modifier.widthIn(max = 300.dp), verticalArrangement = Arrangement.spacedBy(gap), horizontalAlignment = Alignment.End) {
        when {
            uris.size == 1 -> OrionImageCard(uris[0], maxWidth = 280.dp, maxHeight = 380.dp, onClick = { onOpen(uris[0]) })
            uris.size == 2 -> Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                uris.forEach { OrionImageTile(it, 147.dp, 200.dp) { onOpen(it) } }
            }
            else -> {
                OrionImageTile(uris[0], 300.dp, 170.dp) { onOpen(uris[0]) }
                uris.drop(1).chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                        pair.forEach { OrionImageTile(it, if (pair.size == 1) 300.dp else 147.dp, 147.dp) { onOpen(it) } }
                    }
                }
            }
        }
    }
}

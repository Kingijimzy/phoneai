package com.phoneai.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.animation.animateContentSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlin.math.roundToInt

/** One floating window for everything Orion shows: previews, sites, pages, files and code. */
internal object OrionPopup {
    data class Content(val title: String, val url: String? = null, val html: String? = null, val text: String? = null, val fullOpen: (() -> Unit)? = null)

    @Volatile var enabled = false
    var content: Content? by mutableStateOf<Content?>(null)

    fun show(c: Content) { content = c }
    fun close() { content = null }

    /** Loads a workspace or project file for the popup; HTML renders, anything else reads as text. Null when it cannot be read. */
    fun forFile(context: android.content.Context, rel: String): Content? {
        val roots = listOfNotNull(runCatching { OrionProjectContext.root(context) }.getOrNull(), runCatching { ShellRunner.workspace(context) }.getOrNull())
        val file = roots.mapNotNull { runCatching { CodeSpaceModel.resolve(it, rel) }.getOrNull() }.firstOrNull { it.isFile && it.length() <= 400_000 } ?: return null
        val body = runCatching { file.readText() }.getOrNull() ?: return null
        val name = file.name
        return if (name.endsWith(".html", true) || name.endsWith(".htm", true)) Content(name, html = body) else Content(name, text = body)
    }
}

@Composable
internal fun OrionPopupWindow(onOpenFull: (String) -> Unit, modifier: Modifier = Modifier) {
    val content = OrionPopup.content ?: return
    var offset by remember { mutableStateOf(Offset.Zero) }
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.padding(horizontal = 10.dp, vertical = 12.dp).offset { IntOffset(offset.x.roundToInt(), offset.y.roundToInt()) }
            .fillMaxWidth().fillMaxHeight(.7f).clip(shape).background(OrionUiPalette.panel).border(1.dp, OrionUiPalette.borderStrong, shape)
            .animateContentSize().padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            Modifier.fillMaxWidth().pointerInput(Unit) { detectDragGestures { change, drag -> change.consume(); offset += drag } },
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("Orion · " + content.title, color = OrionUiPalette.text, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            val full = content.fullOpen ?: content.url?.let { u -> { onOpenFull(u) } }
            if (full != null) Text("↗", color = OrionUiPalette.muted, fontSize = 16.sp, modifier = Modifier.clickable { OrionPopup.close(); full() }.padding(horizontal = 8.dp, vertical = 4.dp))
            Text("✕", color = OrionUiPalette.muted, fontSize = 15.sp, modifier = Modifier.clickable { OrionPopup.close() }.padding(horizontal = 8.dp, vertical = 4.dp))
        }
        Box(Modifier.fillMaxWidth().weight(1f).clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.background)) {
            when {
                content.url != null -> AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { c ->
                        android.webkit.WebView(c).apply {
                            settings.javaScriptEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.domStorageEnabled = true
                            settings.setSupportMultipleWindows(false)
                            webViewClient = android.webkit.WebViewClient()
                            setBackgroundColor(0xFF000000.toInt())
                        }
                    },
                    update = { w -> if (w.tag != content.url) { w.tag = content.url; w.loadUrl(content.url) } }
                )
                content.html != null -> AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { c ->
                        android.webkit.WebView(c).apply {
                            settings.javaScriptEnabled = true
                            settings.useWideViewPort = true
                            settings.loadWithOverviewMode = true
                            settings.allowFileAccess = false
                            setBackgroundColor(0xFF000000.toInt())
                        }
                    },
                    update = { w -> if (w.tag != content.html) { w.tag = content.html; w.loadDataWithBaseURL("https://preview.local/", content.html, "text/html", "utf-8", null) } }
                )
                else -> Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(10.dp)) {
                    Text(content.text.orEmpty(), color = OrionUiPalette.text.copy(alpha = .9f), fontSize = 11.sp, lineHeight = 16.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }
    }
}

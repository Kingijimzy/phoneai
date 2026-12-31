package com.phoneai.app

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Every design side by side. Tap one to view, edit and continue it; ask for a new one at the bottom. */
class OrionCanvasActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(OrionCompact.wrap(newBase))

    private val visits = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        OrionUiPalette.apply(OrionThemeStore.load(this))
        setContent { OrionType { Screen() } }
    }

    override fun onResume() {
        super.onResume()
        visits.intValue++
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun preview(file: File): WebView = WebView(this).apply {
        settings.javaScriptEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        isVerticalScrollBarEnabled = false
        webViewClient = WebViewClient()
        val folder = file.parentFile ?: return@apply
        runCatching { loadUrl(OrionSiteServer.pageUrl(OrionSiteServer.urlFor(folder), file.name)) }
    }

    @Composable
    private fun Screen() {
        var designs by remember { mutableStateOf<List<File>>(emptyList()) }
        var idea by remember { mutableStateOf("") }
        LaunchedEffect(visits.intValue) {
            designs = withContext(Dispatchers.IO) { runCatching { OrionCanvasScan.designs(ShellRunner.workspace(this@OrionCanvasActivity)) }.getOrDefault(emptyList()) }
        }
        Column(Modifier.fillMaxSize().background(OrionUiPalette.background).orionAmbient(orionMoodLight(OrbView.Mode.IDLE, false)).systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp).orionGlass(RoundedCornerShape(28.dp), 2).padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Back", color = OrionUiPalette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.pressScale(0.9f).orionGlass(RoundedCornerShape(50)).clickable { finish() }.padding(horizontal = 14.dp, vertical = 11.dp))
                Text("Design canvas", color = OrionUiPalette.text, fontSize = 19.sp, fontFamily = FontFamily.Serif, modifier = Modifier.weight(1f).padding(start = 12.dp))
                Text(designs.size.toString(), color = OrionUiPalette.accent, fontSize = 13.sp, modifier = Modifier.padding(end = 10.dp))
            }
            if (designs.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("No designs yet. Describe a screen below and Orion will draw it.", color = OrionUiPalette.muted, fontSize = 14.sp, modifier = Modifier.padding(32.dp))
            } else LazyVerticalGrid(
                columns = GridCells.Adaptive(156.dp), modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(designs, key = { it.path }) { file ->
                    Column(Modifier.orionEnter(24f, "canvas:" + file.path).pressScale(0.96f).orionGlass(RoundedCornerShape(22.dp)).padding(8.dp)) {
                        Box(Modifier.fillMaxWidth().height(260.dp).clip(RoundedCornerShape(16.dp))) {
                            // Redrawn when the file changes, so an edit shows on return.
                            key(file.lastModified()) { AndroidView(factory = { preview(file) }, modifier = Modifier.fillMaxSize(), onRelease = { it.destroy() }) }
                            // The preview is a picture here: the tap belongs to the card.
                            Box(Modifier.fillMaxSize().clickable { startActivity(Intent(this@OrionCanvasActivity, OrionDesignActivity::class.java).putExtra(OrionDesignActivity.EXTRA_FILE, file.path)) })
                        }
                        Text(OrionCanvasScan.label(file), color = OrionUiPalette.text, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp, top = 8.dp))
                    }
                }
            }
            Row(Modifier.fillMaxWidth().padding(8.dp).orionGlass(RoundedCornerShape(28.dp), 2).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicTextField(
                    value = idea, onValueChange = { idea = it }, maxLines = 4,
                    textStyle = TextStyle(color = OrionUiPalette.text, fontSize = 15.sp), cursorBrush = SolidColor(OrionUiPalette.accent),
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp, vertical = 8.dp),
                    decorationBox = { inner -> if (idea.isEmpty()) Text("Describe a screen…", color = OrionUiPalette.muted, fontSize = 15.sp); inner() }
                )
                if (idea.isNotBlank()) Text("Design", color = OrionUiPalette.background, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.pressScale(0.9f).background(OrionUiPalette.accent, RoundedCornerShape(50)).clickable {
                        startActivity(Intent(this@OrionCanvasActivity, MainChatActivity::class.java)
                            .putExtra(MainChatActivity.EXTRA_INITIAL_PROMPT, "Design this, one responsive, interactive HTML file per screen under /workspace/designs/: ${idea.trim()}")
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
                        idea = ""
                    }.padding(horizontal = 16.dp, vertical = 11.dp))
            }
        }
    }
}

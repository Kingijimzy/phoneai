package com.phoneai.app

import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.layout.Box
import android.annotation.SuppressLint
import android.content.Intent
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import java.io.File
import org.json.JSONArray
import org.json.JSONTokener

/** One design, full screen: look at it, retype its words, ask for a change, or carry on building it. */
class OrionDesignActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(OrionCompact.wrap(newBase))

    companion object { const val EXTRA_FILE = "com.phoneai.app.DESIGN_FILE" }

    private lateinit var web: WebView
    private lateinit var file: File
    private var url = ""
    private var editing = mutableStateOf(false)

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        file = File(intent.getStringExtra(EXTRA_FILE).orEmpty())
        val folder = file.parentFile
        val base = folder?.let { runCatching { OrionSiteServer.urlFor(it) }.getOrNull() }
        if (!file.isFile || base == null) { Toast.makeText(this, "That design is no longer there.", Toast.LENGTH_LONG).show(); finish(); return }
        url = OrionSiteServer.pageUrl(base, file.name)
        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            settings.useWideViewPort = true
            settings.loadWithOverviewMode = true
            settings.builtInZoomControls = true
            settings.displayZoomControls = false
            webViewClient = WebViewClient()
            loadUrl(this@OrionDesignActivity.url)
        }
        setContent { OrionType { Screen() } }
    }

    override fun onDestroy() {
        if (::web.isInitialized) web.destroy()
        super.onDestroy()
    }

    private fun startEditing() {
        web.evaluateJavascript(
            "(function(){var w=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT),n,a=[];while(n=w.nextNode()){var p=n.parentNode.nodeName;" +
                "if(p!='SCRIPT'&&p!='STYLE'&&n.nodeValue.trim())a.push([n,n.nodeValue])}window.__orionText=a;document.body.contentEditable='true';return a.length})()"
        ) { editing.value = true }
    }

    private fun saveEdits() {
        web.evaluateJavascript(
            "(function(){document.body.contentEditable='false';return JSON.stringify((window.__orionText||[]).filter(function(x){return x[0].nodeValue!==x[1]})" +
                ".map(function(x){return [x[1],x[0].nodeValue]}))})()"
        ) { raw ->
            editing.value = false
            val pairs = runCatching {
                val a = JSONArray(JSONTokener(raw).nextValue() as String)
                (0 until a.length()).map { a.getJSONArray(it).getString(0) to a.getJSONArray(it).getString(1) }
            }.getOrDefault(emptyList())
            if (pairs.isEmpty()) return@evaluateJavascript
            val message = runCatching {
                val source = file.readText()
                val result = OrionDesignEdits.apply(source, pairs)
                if (result.applied > 0) { File(file.path + ".bak").writeText(source); file.writeText(result.source) }
                "Saved ${result.applied} change" + (if (result.applied == 1) "" else "s") + if (result.skipped > 0) ". ${result.skipped} could not be placed: ask Orion for those." else "."
            }.getOrDefault("Could not save the file.")
            Toast.makeText(this, message, Toast.LENGTH_LONG).show()
            web.reload()
        }
    }

    /** The code screen takes a workspace-relative path; a page from anywhere else opens as a copy of its text. */
    private fun openCode(target: File) {
        if (target.extension.lowercase() in listOf("png", "jpg", "jpeg", "webp", "gif", "pdf", "mp3", "mp4", "zip", "apk")) {
            OrionFileActivity.open(this, target.path, target.name); return
        }
        val root = ShellRunner.workspace(this).canonicalPath + File.separator
        val path = target.canonicalPath
        val next = Intent(this, CodeSpaceActivity::class.java)
        if (path.startsWith(root)) next.putExtra("file", path.removePrefix(root))
        else next.putExtra("snippet", runCatching { target.readText().take(60_000) }.getOrDefault("")).putExtra("lang", target.extension.ifBlank { "html" })
        startActivity(next)
    }

    private fun tellOrion(request: String) {
        startActivity(Intent(this, MainChatActivity::class.java)
            .putExtra(MainChatActivity.EXTRA_INITIAL_PROMPT, request)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP))
        finish()
    }

    @Composable
    private fun Pill(label: String, strong: Boolean = false, onClick: () -> Unit) {
        Text(
            label, color = if (strong) OrionUiPalette.background else OrionUiPalette.text, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            modifier = (if (strong) Modifier.pressScale(0.94f).background(OrionUiPalette.accent, RoundedCornerShape(50)) else Modifier.pressScale(0.94f).orionGlass(RoundedCornerShape(50)))
                .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 11.dp)
        )
    }

    @Composable
    private fun FolderList(dir: File, onPick: (File) -> Unit) {
        val entries = remember(dir) {
            dir.listFiles().orEmpty().filter { !it.name.startsWith(".") && !it.name.endsWith(".bak") }
                .sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name.lowercase() })
        }
        LazyColumn(Modifier.fillMaxSize().background(OrionUiPalette.background).padding(horizontal = 8.dp)) {
            if (entries.isEmpty()) item { Text("This folder is empty.", color = OrionUiPalette.muted, fontSize = 14.sp, modifier = Modifier.padding(14.dp)) }
            items(entries, key = { it.path }) { entry ->
                Row(Modifier.fillMaxWidth().pressScale(0.97f).clickable { onPick(entry) }.padding(vertical = 14.dp, horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(if (entry.isDirectory) "▸" else "·", color = OrionAuroraCyan, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Text(entry.name, color = OrionUiPalette.text, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text(if (entry.isDirectory) "folder" else if (entry.length() < 1024) "${entry.length()} B" else "${entry.length() / 1024} KB", color = OrionUiPalette.muted, fontSize = 11.sp)
                }
            }
        }
    }

    @Composable
    private fun Screen() {
        var change by remember { mutableStateOf("") }
        val name = if (file.name.startsWith("index.")) file.parentFile?.name.orEmpty() else file.name
        val home = remember { file.absoluteFile.parentFile }
        var folder by remember { mutableStateOf<File?>(null) }
        fun up() { folder = folder?.takeIf { it != home }?.parentFile }
        androidx.activity.compose.BackHandler(folder != null) { up() }
        Column(Modifier.fillMaxSize().background(OrionUiPalette.background).orionAmbient(orionMoodLight(OrbView.Mode.IDLE, false)).systemBarsPadding().imePadding()) {
            Row(Modifier.fillMaxWidth().padding(8.dp).orionGlass(RoundedCornerShape(28.dp), 2).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pill("Back") { if (folder != null) up() else finish() }
                Text(folder?.name ?: name, color = OrionUiPalette.text, fontSize = 15.sp, fontFamily = FontFamily.Serif, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                Pill("Browser") { startActivity(Intent(this@OrionDesignActivity, BrowserActivity::class.java).putExtra(BrowserActivity.EXTRA_URL, url)) }
                Pill(if (folder == null) "Code" else "Page") { folder = if (folder == null) home else null }
            }
            // The folder lies over the page, so the page keeps its place underneath.
            Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp)) {
                AndroidView(factory = { web }, modifier = Modifier.fillMaxSize())
                folder?.let { FolderList(it) { picked -> if (picked.isDirectory) folder = picked else openCode(picked) } }
            }
            Column(Modifier.fillMaxWidth().padding(8.dp).orionGlass(RoundedCornerShape(28.dp), 2).padding(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BasicTextField(
                    value = change, onValueChange = { change = it }, maxLines = 4,
                    textStyle = TextStyle(color = OrionUiPalette.text, fontSize = 15.sp), cursorBrush = SolidColor(OrionUiPalette.accent),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                    decorationBox = { inner -> if (change.isEmpty()) Text("What should change?", color = OrionUiPalette.muted, fontSize = 15.sp); inner() }
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Pill(if (editing.value) "Save words" else "Edit words") { if (editing.value) saveEdits() else startEditing() }
                    Pill("Continue") { tellOrion("Continue the design in ${file.path}: read it first, then carry on from where it stands.") }
                    if (change.isNotBlank()) Pill("Send", strong = true) { tellOrion("Change the design in ${file.path}: ${change.trim()}") }
                }
            }
        }
    }
}

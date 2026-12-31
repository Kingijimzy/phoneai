package com.phoneai.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A file has its own page: the chat only shows its row. */
class OrionFileActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(OrionCompact.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val path = intent.getStringExtra(PATH).orEmpty()
        val name = intent.getStringExtra(NAME) ?: File(path).name
        window.statusBarColor = android.graphics.Color.BLACK
        setContent { OrionType { Page(path, name) } }
    }

    @Composable
    private fun Page(path: String, name: String) {
        val kind = remember { OrionFilePreviewKind.of(path) }
        val file = remember { File(path) }
        val text by produceState<String?>(null) {
            value = withContext(Dispatchers.IO) {
                runCatching {
                    if (kind == "picture" || !file.isFile) "" else file.bufferedReader().use { r ->
                        val chars = CharArray(LIMIT)
                        var n = 0
                        while (n < LIMIT) { val got = r.read(chars, n, LIMIT - n); if (got < 0) break; n += got }
                        String(chars, 0, n).let { if (it.indexOf('\u0000') >= 0) "" else it }
                    }
                }.getOrDefault("")
            }
        }
        val clipboard = LocalClipboardManager.current
        Column(Modifier.fillMaxSize().background(OrionUiPalette.background)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Action(Icons.Rounded.ArrowBack, "Back") { finish() }
                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                    Text(name, color = OrionUiPalette.text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (!file.isFile) "Not on this phone any more" else OrionSentFiles.size(file.length()), color = OrionUiPalette.muted, fontSize = 12.sp)
                }
                if (!text.isNullOrEmpty()) Action(Icons.Rounded.ContentCopy, "Copy") { clipboard.setText(AnnotatedString(text.orEmpty())) }
                if (file.isFile) Action(Icons.Rounded.Share, "Share") { share(file, text.orEmpty()) }
            }
            val body = text
            when {
                kind == "picture" && file.isFile -> BoxWithConstraints(Modifier.fillMaxSize().padding(16.dp)) {
                    var viewing by remember { mutableStateOf(false) }
                    OrionImageCard(Uri.fromFile(file), maxWidth = maxWidth, maxHeight = maxHeight, onClick = { viewing = true })
                    if (viewing) OrionImageViewer(Uri.fromFile(file), onDismiss = { viewing = false })
                }
                body == null -> Text("Opening…", color = OrionUiPalette.muted, fontSize = 13.sp, modifier = Modifier.padding(20.dp))
                body.isEmpty() -> Text("Nothing to show as text. Use share to open it in another app.", color = OrionUiPalette.muted, fontSize = 14.sp, modifier = Modifier.padding(20.dp))
                else -> {
                    val prose = path.endsWith(".md", true) || path.endsWith(".txt", true)
                    val lines = remember(body) { if (path.endsWith(".md", true)) body.split("\n\n") else body.split('\n') }
                    SelectionContainer {
                        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)) {
                            itemsIndexed(lines) { i, line ->
                                when {
                                    path.endsWith(".md", true) -> Column(Modifier.padding(bottom = 12.dp)) { OrionRichText(line, onOpenBrowser = {}, onTap = {}) }
                                    prose -> Text(line, color = OrionUiPalette.text, fontSize = 15.sp, lineHeight = 24.sp)
                                    else -> Row {
                                        Text("${i + 1}", color = OrionUiPalette.muted, fontSize = 11.sp, lineHeight = 18.sp, fontFamily = FontFamily.Monospace, modifier = Modifier.width(38.dp))
                                        Text(line, color = OrionUiPalette.text, fontSize = 12.sp, lineHeight = 18.sp, fontFamily = FontFamily.Monospace)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) {
        Icon(icon, label, tint = OrionUiPalette.text, modifier = Modifier.clip(CircleShape).clickable(onClick = onClick).padding(10.dp).size(20.dp))
    }

    private fun share(file: File, text: String) {
        runCatching {
            val send = Intent(Intent.ACTION_SEND)
            val uri = runCatching { androidx.core.content.FileProvider.getUriForFile(this, "$packageName.files", file) }.getOrNull()
            if (uri != null) {
                send.type = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase()) ?: "application/octet-stream"
                send.putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                send.type = "text/plain"
                send.putExtra(Intent.EXTRA_TEXT, text.take(100_000))
            }
            startActivity(Intent.createChooser(send, file.name))
        }
    }

    companion object {
        private const val PATH = "path"
        private const val NAME = "name"
        private const val LIMIT = 400_000

        fun open(c: Context, path: String, name: String? = null) {
            val file = File(path).takeIf { it.isAbsolute && it.isFile } ?: File(ShellRunner.workspace(c), path.removePrefix("/workspace/"))
            c.startActivity(Intent(c, OrionFileActivity::class.java).putExtra(PATH, file.absolutePath).putExtra(NAME, name ?: file.name)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }

        /** Pasted text becomes a file so it can have the same page. */
        fun openText(c: Context, title: String, text: String) {
            runCatching {
                val dir = File(c.cacheDir, "pastes").apply { mkdirs() }
                val file = File(dir, "paste-" + Integer.toHexString(text.hashCode()) + ".txt")
                file.writeText(text)
                open(c, file.absolutePath, title)
            }
        }
    }
}

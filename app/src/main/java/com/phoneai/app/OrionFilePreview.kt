package com.phoneai.app

import android.net.Uri
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal object OrionFilePreviewKind {
    private val PICTURES = setOf("png", "jpg", "jpeg", "webp", "gif", "bmp")
    private val TEXT = setOf("txt", "md", "json", "kt", "java", "py", "js", "ts", "css", "html", "xml", "csv", "log", "sh", "yml", "yaml", "toml", "c", "cpp", "h", "gradle")

    fun of(name: String): String = name.substringAfterLast('.', "").lowercase().let {
        when (it) { in PICTURES -> "picture"; in TEXT -> "text"; else -> "other" }
    }
}

/** What is inside a file, without leaving the chat: the picture itself, or its first lines. */
@Composable
internal fun OrionFilePreview(path: String) {
    val context = LocalContext.current.applicationContext
    val file = remember(path) { File(path).takeIf { it.isAbsolute && it.isFile } ?: File(ShellRunner.workspace(context), path.removePrefix("/workspace/")) }
    val kind = remember(path) { OrionFilePreviewKind.of(path) }
    if (kind == "picture" && file.isFile) {
        var viewing by remember { mutableStateOf(false) }
        OrionImageCard(Uri.fromFile(file), onClick = { viewing = true })
        if (viewing) OrionImageViewer(Uri.fromFile(file), onDismiss = { viewing = false })
        return
    }
    val lines by produceState(initialValue = "", path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (kind != "text" || !file.isFile) "" else file.bufferedReader().use { r -> generateSequence { r.readLine() }.take(10).joinToString("\n") { it.take(80) } }
            }.getOrDefault("")
        }
    }
    Column(Modifier.fillMaxWidth().padding(start = 4.dp)) {
        Text(if (lines.isNotBlank()) lines else path, color = OrionUiPalette.secondaryText, fontSize = 11.sp, lineHeight = 16.sp,
            fontFamily = FontFamily.Monospace, maxLines = 10, overflow = TextOverflow.Ellipsis)
    }
}

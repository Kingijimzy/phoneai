package com.phoneai.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Graphite glass with a hairline cyan edge: the Workstage look. */
internal object OrionStageStyle {
    val graphite = Color(0xE6121418)
    val cyan = Color(0xFF22D3EE)
    val keyword = Color(0xFF67E8F9)
    val string = Color(0xFF86EFAC)
    val comment = Color(0xFF6B7280)
    val number = Color(0xFFFBBF24)
    val error = Color(0xFFF87171)
    val text = Color(0xFFE5E7EB)
}

/** Light syntax colouring for streaming code: keywords, strings, comments, numbers. No editor dependency, cheap enough to run per frame. */
internal object OrionSyntax {
    private val KEYWORDS = setOf(
        "def", "class", "import", "from", "return", "if", "elif", "else", "for", "while", "in", "not", "and", "or", "try", "except",
        "finally", "with", "as", "lambda", "None", "True", "False", "pass", "raise", "yield", "async", "await",
        "function", "const", "let", "var", "new", "this", "export", "fun", "val", "when", "object", "null", "true", "false", "package"
    )
    private val TOKEN = Regex("(#.*|//.*)|(\"(?:[^\"\\\\]|\\\\.)*\"?|'(?:[^'\\\\]|\\\\.)*'?)|(\\b\\d+(?:\\.\\d+)?\\b)|([A-Za-z_][A-Za-z0-9_]*)")

    enum class Kind { COMMENT, STRING, NUMBER, KEYWORD }
    data class Span(val start: Int, val end: Int, val kind: Kind)

    /** Pure: where each coloured token sits in one line. */
    fun spans(line: String): List<Span> = TOKEN.findAll(line).mapNotNull { m ->
        val kind = when {
            m.groups[1] != null -> Kind.COMMENT
            m.groups[2] != null -> Kind.STRING
            m.groups[3] != null -> Kind.NUMBER
            m.value in KEYWORDS -> Kind.KEYWORD
            else -> null
        }
        kind?.let { Span(m.range.first, m.range.last + 1, it) }
    }.toList()

    fun highlight(line: String): AnnotatedString = buildAnnotatedString {
        var at = 0
        for (s in spans(line)) {
            if (s.start < at) continue
            append(line.substring(at, s.start))
            val color = when (s.kind) {
                Kind.COMMENT -> OrionStageStyle.comment
                Kind.STRING -> OrionStageStyle.string
                Kind.NUMBER -> OrionStageStyle.number
                Kind.KEYWORD -> OrionStageStyle.keyword
            }
            withStyle(SpanStyle(color = color)) { append(line.substring(s.start, s.end)) }
            at = s.end
        }
        append(line.substring(at))
    }
}

internal object OrionTerminalText {
    private val ERR = Regex("(?i)(error|traceback|exception|failed|denied|not found|no such|fatal|killed)")
    /** Pure: stderr is not separated in the stream, so error-looking lines are tinted. */
    fun isError(line: String) = ERR.containsMatchIn(line)
}

@Composable
internal fun OrionMiniCode(lines: List<String>, fontSize: Int = 10) {
    Column(Modifier.fillMaxWidth().background(Color(0xFF0B0D10), RoundedCornerShape(10.dp)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        (if (lines.isEmpty()) listOf("…") else lines).forEach {
            Text(OrionSyntax.highlight(it), color = OrionStageStyle.text, fontSize = fontSize.sp, lineHeight = (fontSize + 4).sp, fontFamily = FontFamily.Monospace, maxLines = 1)
        }
    }
}

@Composable
internal fun OrionMiniTerminal(command: String, lines: List<String>, running: Boolean, fontSize: Int = 10) {
    Column(Modifier.fillMaxWidth().background(Color(0xFF0B0D10), RoundedCornerShape(10.dp)).padding(8.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text("$ " + command.take(120), color = OrionStageStyle.cyan, fontSize = fontSize.sp, fontFamily = FontFamily.Monospace, maxLines = 1)
        lines.forEach {
            Text(it, color = if (OrionTerminalText.isError(it)) OrionStageStyle.error else OrionStageStyle.text.copy(alpha = .85f),
                fontSize = fontSize.sp, lineHeight = (fontSize + 4).sp, fontFamily = FontFamily.Monospace, maxLines = 1)
        }
        if (running) Text("▍", color = OrionStageStyle.cyan, fontSize = fontSize.sp, fontFamily = FontFamily.Monospace)
    }
}

/** Full-screen view of the run: [Code] what is being written, [Terminal] every command with its output, [Output] the latest result in full. */
@Composable
internal fun OrionWorkstage(onClose: () -> Unit) {
    var tab by remember { mutableStateOf(0) }
    val run = OrionRunLog.currentRun()
    val scroll = rememberScrollState()
    val last = run.lastOrNull()
    // The run log is Compose state, so this recomposes on every streamed line; keep the view pinned to the newest output.
    LaunchedEffect(last?.output?.length, last?.id, tab) { scroll.scrollTo(scroll.maxValue) }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(10.dp)
                .background(OrionStageStyle.graphite, RoundedCornerShape(20.dp))
                .border(1.dp, OrionStageStyle.cyan.copy(alpha = .55f), RoundedCornerShape(20.dp)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                Text("Workstage", color = OrionStageStyle.text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text("Close", color = OrionStageStyle.cyan, fontSize = 13.sp, modifier = Modifier.clickable(onClick = onClose).padding(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Code", "Terminal", "Output").forEachIndexed { i, label ->
                    Text(label, color = if (tab == i) Color.Black else OrionStageStyle.text, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                        modifier = Modifier.background(if (tab == i) OrionStageStyle.cyan else Color(0x33FFFFFF), RoundedCornerShape(10.dp))
                            .clickable { tab = i }.padding(horizontal = 14.dp, vertical = 7.dp))
                }
            }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                when (tab) {
                    0 -> {
                        val writing = run.asReversed().firstNotNullOfOrNull { s -> OrionLiveFloatPolicy.codePreview(s, lines = 4000)?.let { s to it } }
                        if (writing == null) Text("No file is being written right now.", color = OrionStageStyle.comment, fontSize = 12.sp)
                        else {
                            Text(writing.second.first, color = OrionStageStyle.cyan, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            writing.second.second.forEachIndexed { n, l ->
                                Text(OrionSyntax.highlight("%3d  %s".format(n + 1, l)), color = OrionStageStyle.text, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            }
                        }
                    }
                    1 -> {
                        val cmds = run.filter { OrionLiveScene.of(it).kind == OrionLiveScene.Kind.SHELL }
                        if (cmds.isEmpty()) Text("No commands in this run yet.", color = OrionStageStyle.comment, fontSize = 12.sp)
                        cmds.forEach { s ->
                            Text("$ " + s.detail.ifBlank { s.title }.take(300), color = OrionStageStyle.cyan, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                            s.output.lines().forEach { l ->
                                Text(l, color = if (OrionTerminalText.isError(l)) OrionStageStyle.error else OrionStageStyle.text.copy(alpha = .85f), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                OrionLogExplain.explain(l)?.let { why ->
                                    Text("   ↳ " + why, color = OrionStageStyle.cyan.copy(alpha = .8f), fontSize = 10.sp)
                                }
                            }
                        }
                    }
                    else -> {
                        if (last == null) Text("Nothing has run yet.", color = OrionStageStyle.comment, fontSize = 12.sp)
                        else {
                            Text(last.title + " · " + last.status.name.lowercase(), color = OrionStageStyle.cyan, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                            Text(last.output.ifBlank { "(no output yet)" }, color = OrionStageStyle.text, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                        }
                    }
                }
            }
        }
    }
}

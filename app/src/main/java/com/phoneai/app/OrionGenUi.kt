package com.phoneai.app

import android.graphics.BitmapFactory
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Generative UI: Orion describes an interface as JSON blocks (cards, tables, steps, charts, code, images, pages,
 * live sites, tabs, collapsibles ...) and the app draws it natively in the chat. The set is open: [register] adds a
 * new kind of block without touching the engine, and a kind nobody knows is still shown (its fields as rows), so
 * Orion can always show anything.
 */
internal object OrionGenUi {
    data class Node(val type: String, val props: JSONObject, val children: List<Node>)

    const val MAX_NODES = 90
    const val MAX_DEPTH = 5
    const val MAX_JSON = 60_000
    private val extra = LinkedHashMap<String, @Composable (Node, Float) -> Unit>()

    /** Adds (or replaces) a renderer for a block type, e.g. register("gauge") { node, scale -> ... }. */
    fun register(type: String, render: @Composable (Node, Float) -> Unit) { extra[type.lowercase()] = render }
    internal fun custom(type: String): (@Composable (Node, Float) -> Unit)? = extra[type.lowercase()]

    val builtIn = listOf(
        "card", "row", "column", "heading", "text", "kv", "table", "list", "steps", "progress", "stat", "badge", "chart",
        "code", "image", "html", "site", "tabs", "expand", "divider", "json",
        "callout", "grid", "gauge", "timeline", "compare", "diff", "svg", "capture"
    )

    /** Reads one block (and its children). Returns null for something that is not an object with a type. */
    fun node(json: Any?, depth: Int = 0, budget: IntArray = intArrayOf(MAX_NODES)): Node? {
        val o = json as? JSONObject ?: return null
        val type = o.optString("type").trim().lowercase().takeIf { it.matches(Regex("[a-z][a-z0-9_]{0,23}")) } ?: return null
        if (depth > MAX_DEPTH || budget[0] <= 0) return null
        budget[0]--
        val kids = ArrayList<Node>()
        o.optJSONArray("children")?.let { arr ->
            for (i in 0 until arr.length()) node(arr.opt(i), depth + 1, budget)?.let { kids.add(it) }
        }
        return Node(type, o, kids)
    }

    fun nodes(blocks: JSONArray?): List<Node> {
        val budget = intArrayOf(MAX_NODES)
        val out = ArrayList<Node>()
        if (blocks != null) for (i in 0 until blocks.length()) node(blocks.opt(i), 0, budget)?.let { out.add(it) }
        return out
    }

    /** The payload the chat shows ("[UI]\n" + this), or an "error: ..." line the model can act on. */
    fun payload(args: JSONObject): String {
        val blocks = args.optJSONArray("blocks") ?: return "error: render_ui needs blocks: [{type, ...}]"
        if (blocks.length() == 0) return "error: render_ui blocks is empty"
        val parsed = nodes(blocks)
        if (parsed.isEmpty()) return "error: render_ui found no valid block; each needs a type such as ${builtIn.take(8).joinToString(", ")}"
        val out = JSONObject().put("title", args.optString("title").trim().take(80)).put("blocks", blocks)
        val text = out.toString()
        if (text.length > MAX_JSON) return "error: render_ui spec is ${text.length} chars; keep it under $MAX_JSON (split it, or save the page as a file and show_file it)"
        return text
    }

    fun parseSpec(spec: String): Pair<String, List<Node>> = runCatching {
        val o = JSONObject(spec)
        o.optString("title") to nodes(o.optJSONArray("blocks"))
    }.getOrDefault("" to emptyList())

    /** Pure: a table cell or list item from any JSON value. */
    fun cell(v: Any?): String = when (v) {
        null, JSONObject.NULL -> ""
        is JSONArray, is JSONObject -> v.toString().take(120)
        else -> v.toString().take(160)
    }

    fun tone(name: String, fallback: Color): Color = when (name.lowercase()) {
        "ok", "good", "success", "green" -> OrionUiPalette.success
        "warn", "warning", "yellow", "amber" -> OrionUiPalette.warning
        "bad", "error", "danger", "red" -> OrionUiPalette.danger
        "info", "accent", "" -> fallback
        else -> runCatching { Color(android.graphics.Color.parseColor(name)) }.getOrDefault(fallback)
    }

    /** Only web addresses open in a live site block. */
    fun safeUrl(url: String): String? = url.trim().takeIf { Regex("(?i)^https?://[^\\s]{3,500}$").matches(it) }
}

@Composable
internal fun OrionGenUiView(spec: String, modifier: Modifier = Modifier) {
    val (title, nodes) = remember(spec) { OrionGenUi.parseSpec(spec) }
    var big by remember(spec) { mutableStateOf(false) }
    val scale = if (big) 1.8f else 1f
    Column(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(OrionUiPalette.panel)
            .border(1.dp, OrionUiPalette.border, RoundedCornerShape(16.dp)).animateContentSize(tween(220)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(title.ifBlank { "Orion" }.uppercase(), color = OrionUiPalette.secondaryText, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp, modifier = Modifier.weight(1f))
            Text(if (big) "⤡" else "⤢", color = OrionUiPalette.muted, fontSize = 15.sp, modifier = Modifier.clickable { big = !big }.padding(horizontal = 6.dp))
        }
        if (nodes.isEmpty()) Text("Nothing to show.", color = OrionUiPalette.muted, fontSize = 12.sp)
        nodes.forEach { OrionGenNode(it, scale) }
    }
}

@Composable
internal fun OrionGenNode(node: OrionGenUi.Node, scale: Float = 1f) {
    val p = node.props
    OrionGenUi.custom(node.type)?.let { it(node, scale); return }
    val accent = OrionGenUi.tone(p.optString("color"), OrionUiPalette.accent)
    when (node.type) {
        "card" -> Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(OrionUiPalette.background)
                .border(1.dp, accent.copy(alpha = 0.45f), RoundedCornerShape(12.dp)).padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            if (p.optString("title").isNotBlank()) Text(p.optString("title"), color = OrionUiPalette.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            if (p.optString("subtitle").isNotBlank()) Text(p.optString("subtitle"), color = OrionUiPalette.muted, fontSize = 11.sp)
            if (p.optString("text").isNotBlank()) Text(p.optString("text"), color = OrionUiPalette.secondaryText, fontSize = 12.sp, lineHeight = 17.sp)
            node.children.forEach { OrionGenNode(it, scale) }
        }
        "column" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) { node.children.forEach { OrionGenNode(it, scale) } }
        "row" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            node.children.forEach { c -> Box(Modifier.weight(1f)) { OrionGenNode(c, scale) } }
        }
        "heading" -> Text(p.optString("text"), color = OrionUiPalette.text, fontSize = if (p.optInt("level", 2) <= 1) 20.sp else 15.sp, fontWeight = FontWeight.Bold)
        "text" -> Text(p.optString("text"), color = if (p.optString("tone") == "muted") OrionUiPalette.muted else OrionUiPalette.secondaryText, fontSize = 12.sp, lineHeight = 18.sp)
        "divider" -> Box(Modifier.fillMaxWidth().height(1.dp).background(OrionUiPalette.border))
        "badge" -> Text(p.optString("text"), color = accent, fontSize = 10.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(accent.copy(alpha = 0.14f)).padding(horizontal = 9.dp, vertical = 3.dp))
        "stat" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(p.optString("label").uppercase(), color = OrionUiPalette.muted, fontSize = 9.sp, letterSpacing = 1.sp)
            Text(OrionGenUi.cell(p.opt("value")), color = OrionUiPalette.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            val delta = p.optString("delta")
            if (delta.isNotBlank()) Text(delta, fontSize = 11.sp, color = if (delta.trim().startsWith("-")) OrionUiPalette.danger else OrionUiPalette.success)
        }
        "kv" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val items = p.optJSONArray("items")
            if (items != null) for (i in 0 until minOf(items.length(), 30)) {
                val entry = items.optJSONObject(i) ?: continue
                val k = entry.optString("label").ifBlank { entry.optString("key").ifBlank { entry.optString("k") } }
                val v = OrionGenUi.cell(entry.opt("value") ?: entry.opt("v"))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(k, color = OrionUiPalette.muted, fontSize = 12.sp, modifier = Modifier.width(110.dp))
                    Text(v, color = OrionUiPalette.text, fontSize = 12.sp, modifier = Modifier.weight(1f))
                }
            }
        }
        "list" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            val items = p.optJSONArray("items")
            val ordered = p.optBoolean("ordered", false)
            if (items != null) for (i in 0 until minOf(items.length(), 40)) {
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(if (ordered) "${i + 1}." else "•", color = accent, fontSize = 12.sp)
                    Text(OrionGenUi.cell(items.opt(i)), color = OrionUiPalette.secondaryText, fontSize = 12.sp, lineHeight = 17.sp, modifier = Modifier.weight(1f))
                }
            }
        }
        "steps" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val items = p.optJSONArray("items")
            if (items != null) for (i in 0 until minOf(items.length(), 30)) {
                val s = items.optJSONObject(i) ?: JSONObject().put("title", items.optString(i))
                val status = s.optString("status", "todo").lowercase()
                val dot = when (status) { "done", "ok" -> OrionUiPalette.success; "active", "running" -> OrionUiPalette.accent; "failed", "error" -> OrionUiPalette.danger; else -> OrionUiPalette.muted }
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(top = 4.dp).size(9.dp).clip(CircleShape).background(dot))
                    Column(Modifier.weight(1f)) {
                        Text(s.optString("title"), color = OrionUiPalette.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        if (s.optString("detail").isNotBlank()) Text(s.optString("detail"), color = OrionUiPalette.muted, fontSize = 11.sp)
                    }
                }
            }
        }
        "progress" -> {
            val target = p.optDouble("value", 0.0).let { if (it.isFinite()) it else 0.0 }.let { if (it > 1.0) it / 100.0 else it }.coerceIn(0.0, 1.0).toFloat()
            val shown by animateFloatAsState(target, tween(600), label = "genui-progress")
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(Modifier.fillMaxWidth()) {
                    Text(p.optString("label"), color = OrionUiPalette.secondaryText, fontSize = 11.sp, modifier = Modifier.weight(1f))
                    Text("${(target * 100).toInt()}%", color = OrionUiPalette.muted, fontSize = 11.sp)
                }
                Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(50)).background(OrionUiPalette.border)) {
                    Box(Modifier.fillMaxWidth(shown).height(6.dp).clip(RoundedCornerShape(50)).background(accent))
                }
            }
        }
        "table" -> {
            val cols = p.optJSONArray("columns")
            val rows = p.optJSONArray("rows")
            val n = minOf(cols?.length() ?: (rows?.optJSONArray(0)?.length() ?: 0), 8)
            Column(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (cols != null) Row { for (c in 0 until n) Text(OrionGenUi.cell(cols.opt(c)).uppercase(), color = OrionUiPalette.muted, fontSize = 9.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp, modifier = Modifier.width(96.dp).padding(vertical = 3.dp)) }
                if (rows != null) for (r in 0 until minOf(rows.length(), 30)) {
                    val row = rows.optJSONArray(r) ?: continue
                    Row(Modifier.background(if (r % 2 == 0) Color.Transparent else OrionUiPalette.background)) {
                        for (c in 0 until n) Text(OrionGenUi.cell(row.opt(c)), color = OrionUiPalette.text, fontSize = 11.sp, maxLines = 2, modifier = Modifier.width(96.dp).padding(vertical = 3.dp))
                    }
                }
            }
        }
        "chart" -> {
            val labels = p.optJSONArray("labels"); val values = p.optJSONArray("values")
            val vs = ArrayList<Double>(); val ls = ArrayList<String>()
            if (values != null) for (i in 0 until minOf(values.length(), 24)) { vs.add(values.optDouble(i, 0.0).let { if (it.isFinite()) it else 0.0 }); ls.add(labels?.optString(i).orEmpty().take(16)) }
            if (vs.size >= 2) OrionChartCard(OrionMessageBlock.Chart(p.optString("title"), if (p.optString("kind") == "line") "line" else "bar", ls, vs, p.optString("unit")))
            else Text("chart needs at least 2 values", color = OrionUiPalette.muted, fontSize = 11.sp)
        }
        "code" -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.background).padding(9.dp)) {
            if (p.optString("language").isNotBlank()) Text(p.optString("language").uppercase(), color = OrionUiPalette.muted, fontSize = 9.sp, letterSpacing = 1.sp)
            Text(p.optString("source").take(4000), color = OrionUiPalette.text.copy(alpha = 0.9f), fontSize = 11.sp, lineHeight = 15.sp, fontFamily = FontFamily.Monospace,
                modifier = Modifier.horizontalScroll(rememberScrollState()))
        }
        "image" -> OrionGenImage(p.optString("path").ifBlank { p.optString("src") }, p.optString("caption"))
        "html" -> {
            val h = (p.optInt("height", 240).coerceIn(80, 520) * scale).dp
            OrionGenWeb(html = p.optString("html").take(200_000), url = null, modifier = Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(10.dp)))
        }
        "site" -> {
            val url = OrionGenUi.safeUrl(p.optString("url"))
            if (url == null) Text("site needs an http(s) url", color = OrionUiPalette.muted, fontSize = 11.sp)
            else {
                val h = (p.optInt("height", 320).coerceIn(120, 560) * scale).dp
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    OrionGenWeb(html = null, url = url, modifier = Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(10.dp)))
                    Text(url.take(80), color = OrionUiPalette.muted, fontSize = 10.sp, maxLines = 1)
                }
            }
        }
        "tabs" -> {
            var sel by remember(node) { mutableStateOf(0) }
            val idx = sel.coerceIn(0, maxOf(node.children.size - 1, 0))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    node.children.forEachIndexed { i, c ->
                        Text(c.props.optString("title").ifBlank { "Tab ${i + 1}" }, fontSize = 11.sp, fontWeight = FontWeight.Medium,
                            color = if (i == idx) OrionUiPalette.background else OrionUiPalette.secondaryText,
                            modifier = Modifier.clip(RoundedCornerShape(50)).background(if (i == idx) accent else OrionUiPalette.background)
                                .clickable { sel = i }.padding(horizontal = 11.dp, vertical = 5.dp))
                    }
                }
                node.children.getOrNull(idx)?.let { OrionGenNode(it, scale) }
            }
        }
        "expand" -> {
            var open by remember(node) { mutableStateOf(p.optBoolean("open", false)) }
            Column(Modifier.fillMaxWidth().animateContentSize(tween(200)), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth().clickable { open = !open }.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(p.optString("title"), color = OrionUiPalette.text, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text(if (open) "−" else "+", color = accent, fontSize = 16.sp)
                }
                if (open) node.children.forEach { OrionGenNode(it, scale) }
            }
        }
        "callout" -> Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(accent.copy(alpha = 0.12f))
                .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(10.dp)).padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (p.optString("title").isNotBlank()) Text(p.optString("title"), color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            if (p.optString("text").isNotBlank()) Text(p.optString("text"), color = OrionUiPalette.secondaryText, fontSize = 12.sp, lineHeight = 17.sp)
            node.children.forEach { OrionGenNode(it, scale) }
        }
        "grid" -> {
            val cols = p.optInt("columns", 2).coerceIn(1, 4)
            Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                node.children.chunked(cols).forEach { line ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        line.forEach { c -> Box(Modifier.weight(1f)) { OrionGenNode(c, scale) } }
                        repeat(cols - line.size) { Box(Modifier.weight(1f)) {} }
                    }
                }
            }
        }
        "gauge" -> {
            val target = p.optDouble("value", 0.0).let { if (it.isFinite()) it else 0.0 }.let { if (it > 1.0) it / 100.0 else it }.coerceIn(0.0, 1.0).toFloat()
            val shown by animateFloatAsState(target, tween(700), label = "genui-gauge")
            val track = OrionUiPalette.border
            Box(Modifier.fillMaxWidth().height((110 * scale).dp), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size((104 * scale).dp)) {
                    val w = 10.dp.toPx()
                    val box = Size(size.width - w, size.height - w)
                    val tl = Offset(w / 2f, w / 2f)
                    drawArc(track, 150f, 240f, false, tl, box, style = Stroke(w, cap = StrokeCap.Round))
                    drawArc(accent, 150f, 240f * shown, false, tl, box, style = Stroke(w, cap = StrokeCap.Round))
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("${(target * 100).toInt()}%", color = OrionUiPalette.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    if (p.optString("label").isNotBlank()) Text(p.optString("label"), color = OrionUiPalette.muted, fontSize = 10.sp)
                }
            }
        }
        "timeline" -> Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val items = p.optJSONArray("items")
            if (items != null) for (i in 0 until minOf(items.length(), 30)) {
                val e = items.optJSONObject(i) ?: JSONObject().put("title", items.optString(i))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(accent))
                        if (i < items.length() - 1) Box(Modifier.width(1.dp).height(26.dp).background(OrionUiPalette.border))
                    }
                    Column(Modifier.weight(1f)) {
                        if (e.optString("time").isNotBlank()) Text(e.optString("time"), color = OrionUiPalette.muted, fontSize = 10.sp)
                        Text(e.optString("title"), color = OrionUiPalette.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        if (e.optString("detail").isNotBlank()) Text(e.optString("detail"), color = OrionUiPalette.secondaryText, fontSize = 11.sp)
                    }
                }
            }
        }
        "compare" -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("left", "right").forEachIndexed { side, key ->
                val o = p.optJSONObject(key) ?: JSONObject()
                val tint = if (side == 0) OrionUiPalette.danger else OrionUiPalette.success
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.background)
                        .border(1.dp, tint.copy(alpha = 0.4f), RoundedCornerShape(10.dp)).padding(9.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(o.optString("title", if (side == 0) "Before" else "After"), color = tint, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    val items = o.optJSONArray("items")
                    if (items != null) for (i in 0 until minOf(items.length(), 20)) Text("• " + OrionGenUi.cell(items.opt(i)), color = OrionUiPalette.secondaryText, fontSize = 11.sp, lineHeight = 15.sp)
                }
            }
        }
        "diff" -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.background).padding(9.dp).horizontalScroll(rememberScrollState())) {
            p.optString("source").take(6000).lines().take(120).forEach { line ->
                val c = when { line.startsWith("+") -> OrionUiPalette.success; line.startsWith("-") -> OrionUiPalette.danger; else -> OrionUiPalette.muted }
                Text(line, color = c, fontSize = 11.sp, fontFamily = FontFamily.Monospace, lineHeight = 15.sp)
            }
        }
        "svg" -> {
            val h = (p.optInt("height", 220).coerceIn(80, 520) * scale).dp
            val page = "<html><body style=\"margin:0;background:#0b0b0b;display:flex;justify-content:center\">" + p.optString("svg").take(150_000) + "</body></html>"
            OrionGenWeb(html = page, url = null, modifier = Modifier.fillMaxWidth().height(h).clip(RoundedCornerShape(10.dp)))
        }
        "capture" -> {
            val ctx = LocalContext.current
            val url = OrionGenUi.safeUrl(p.optString("url")).orEmpty()
            val html = p.optString("html").take(200_000)
            val shotPath by produceState<String?>(null, url, html) {
                value = withContext(Dispatchers.IO) {
                    runCatching {
                        Regex("images/(page-[0-9]+\\.png)").find(OrionPageCapture.capture(ctx, url, html, 390, 844, true, 15_000L))?.let { "images/" + it.groupValues[1] }
                    }.getOrNull()
                }
            }
            val ready = shotPath
            if (url.isBlank() && html.isBlank()) Text("capture needs a url or html", color = OrionUiPalette.muted, fontSize = 11.sp)
            else if (ready == null) Text("capturing page…", color = OrionUiPalette.muted, fontSize = 11.sp)
            else OrionGenImage(ready, p.optString("caption").ifBlank { url.take(80) })
        }
        "json" -> Text(OrionGenUi.cell(p.opt("data")).ifBlank { p.toString().take(600) }, color = OrionUiPalette.secondaryText, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        // A kind nobody registered still shows everything it was given, so nothing Orion wants to show is dropped.
        else -> Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(OrionUiPalette.background).padding(9.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(node.type.uppercase(), color = OrionUiPalette.muted, fontSize = 9.sp, letterSpacing = 1.sp)
            p.keys().asSequence().filter { it != "type" && it != "children" }.take(12).forEach { k ->
                Text("$k: " + OrionGenUi.cell(p.opt(k)), color = OrionUiPalette.secondaryText, fontSize = 11.sp)
            }
            node.children.forEach { OrionGenNode(it, scale) }
        }
    }
}

@Composable
private fun OrionGenImage(path: String, caption: String) {
    val ctx = LocalContext.current
    val bitmap by produceState<androidx.compose.ui.graphics.ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val clean = path.trim()
                val file = listOf(java.io.File(ctx.filesDir, "orion-python/workspace/" + clean.removePrefix("/workspace/").removePrefix("/")), java.io.File(clean))
                    .firstOrNull { it.isFile && it.canRead() && it.length() <= 12_000_000 }
                file?.let {
                    val opts = BitmapFactory.Options().apply { inSampleSize = if (it.length() > 3_000_000) 2 else 1 }
                    BitmapFactory.decodeFile(it.absolutePath, opts)?.asImageBitmap()
                }
            }.getOrNull()
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        val b = bitmap
        if (b == null) Text("image unavailable: ${path.substringAfterLast('/').take(40)}", color = OrionUiPalette.muted, fontSize = 11.sp)
        else Image(b, contentDescription = caption.ifBlank { null }, contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)))
        if (caption.isNotBlank()) Text(caption, color = OrionUiPalette.muted, fontSize = 10.sp)
    }
}

/** A page Orion wrote (no network, no files) or a live site; both without any way into the app's own data. */
@Composable
private fun OrionGenWeb(html: String?, url: String?, modifier: Modifier) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.useWideViewPort = true
                settings.loadWithOverviewMode = true
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                if (html != null) settings.blockNetworkLoads = true
                webViewClient = WebViewClient()
                setBackgroundColor(0xFF000000.toInt())
                if (html != null) loadDataWithBaseURL(null, html, "text/html", "utf-8", null)
                else if (url != null) loadUrl(url)
            }
        }
    )
}

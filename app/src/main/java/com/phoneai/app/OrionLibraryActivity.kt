package com.phoneai.app

import android.app.Activity
import android.app.Dialog
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import java.io.File
import java.text.DateFormat
import java.util.Date
import kotlin.concurrent.thread

/**
 * One place for everything Orion has built or installed: pictures, projects, documents, skills, extensions, plugins,
 * connected servers, tools and what he remembers. Every number is read live from where the thing is stored.
 */
class OrionLibraryActivity : Activity() {
    private lateinit var root: LinearLayout
    private var tab = 0
    private val tabNames = listOf("Artifacts", "Projects", "Pictures", "System")

    private class Data(
        val pictures: List<OrionLibraryScan.Item>, val documents: List<OrionLibraryScan.Item>, val projects: List<OrionLibraryScan.Project>,
        val skills: List<OrionInstalledSkills.Entry>, val extensions: List<GeneratedExtension>, val plugins: List<Pair<OrionPlugins.Plugin, Boolean>>,
        val mcp: String, val tools: List<ToolDefinition>, val memories: List<Memory>, val facts: Int
    )
    private var data: Data? = null
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Theme.BG
        window.navigationBarColor = Theme.BG
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(24), dp(18), dp(32)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Theme.BG); addView(root) })
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun label(s: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(2), 0, dp(2)); setLineSpacing(dp(2).toFloat(), 1f)
    }

    private fun section(title: String, count: String, body: LinearLayout.() -> Unit) {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(13), dp(15), dp(14))
            background = GradientDrawable().apply { setColor(Theme.PANEL); cornerRadius = dp(16).toFloat(); setStroke(dp(1), Theme.LINE) }
        }
        val head = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(label(title.uppercase(), 11f, Theme.SILVER, true), LinearLayout.LayoutParams(0, -2, 1f))
        head.addView(label(count, 12f, Theme.MUTED))
        box.addView(head)
        box.body()
        root.addView(box, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
    }

    private fun row(parent: LinearLayout, title: String, detail: String, onTap: (() -> Unit)? = null) {
        val r = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; minimumHeight = dp(48); setPadding(0, dp(7), 0, dp(7))
            if (onTap != null) { isClickable = true; isFocusable = true; setOnClickListener { onTap() } }
        }
        r.addView(label(title, 14f, Theme.TEXT, true))
        if (detail.isNotBlank()) r.addView(label(detail, 11f, Theme.MUTED))
        parent.addView(r)
    }

    private fun empty(parent: LinearLayout, s: String) = parent.addView(label(s, 12f, Theme.MUTED).apply { setPadding(0, dp(8), 0, dp(4)) })

    private fun human(b: Long): String = when {
        b >= 1L shl 30 -> "%.1f GB".format(b / (1L shl 30).toDouble())
        b >= 1L shl 20 -> "%.1f MB".format(b / (1L shl 20).toDouble())
        b >= 1L shl 10 -> "%.0f KB".format(b / 1024.0)
        else -> "$b B"
    }

    private fun day(ms: Long) = DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))

    private fun openStudio() = startActivity(Intent(this, CodeSpaceActivity::class.java).putExtra("page", "editor"))

    private fun showPicture(file: File) {
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val view = ImageView(this).apply { setBackgroundColor(0xFF000000.toInt()); scaleType = ImageView.ScaleType.FIT_CENTER; setOnClickListener { dialog.dismiss() } }
        dialog.setContentView(view)
        dialog.show()
        thread {
            val d = orionDecode(applicationContext, Uri.fromFile(file), 2200)
            runOnUiThread { if (d != null) view.setImageBitmap(d.bitmap) }
        }
    }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable().apply { setColor(Theme.PANEL); cornerRadius = dp(22).toFloat(); setStroke(dp(1), Theme.LINE) }
        setPadding(dp(10), dp(10), dp(10), dp(14))
    }

    private fun titleOf(item: OrionLibraryScan.Item): String {
        val head = runCatching { item.file.bufferedReader().use { r -> val b = CharArray(6000); val n = r.read(b); if (n > 0) String(b, 0, n) else "" } }.getOrDefault("")
        val t = Regex("<title[^>]*>([^<]{2,80})</title>", RegexOption.IGNORE_CASE).find(head)?.groupValues?.get(1)?.trim()
        return t?.takeIf { it.isNotBlank() } ?: item.file.nameWithoutExtension.replace('_', ' ').replace('-', ' ').replaceFirstChar { it.uppercase() }
    }

    private fun preview(item: OrionLibraryScan.Item, live: Boolean): android.view.View {
        val frame = FrameLayout(this).apply {
            background = GradientDrawable().apply { setColor(Theme.PANEL2); cornerRadius = dp(14).toFloat() }
            clipToOutline = true
        }
        val isPage = item.file.extension.lowercase() in setOf("html", "htm")
        if (isPage && live) {
            val web = WebView(this).apply {
                settings.javaScriptEnabled = false
                settings.allowFileAccessFromFileURLs = false
                settings.allowUniversalAccessFromFileURLs = false
                setBackgroundColor(0xFF000000.toInt())
                setInitialScale(38)
                isVerticalScrollBarEnabled = false; isHorizontalScrollBarEnabled = false
                setOnTouchListener { _, _ -> true }
                loadUrl(Uri.fromFile(item.file).toString())
            }
            frame.addView(web, FrameLayout.LayoutParams(-1, -1))
        } else {
            val ext = item.file.extension.uppercase().ifBlank { "FILE" }
            frame.addView(label(ext, 22f, Theme.MUTED, true).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(-1, -1))
        }
        return frame
    }

    private fun showPage(file: File) {
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.allowFileAccessFromFileURLs = false
            settings.allowUniversalAccessFromFileURLs = false
            setBackgroundColor(0xFF000000.toInt())
            loadUrl(Uri.fromFile(file).toString())
        }
        val box = FrameLayout(this)
        box.addView(web, FrameLayout.LayoutParams(-1, -1))
        box.addView(label("Close", 14f, Theme.TEXT, true).apply {
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply { setColor(0xCC202020.toInt()); cornerRadius = dp(20).toFloat() }
            setOnClickListener { dialog.dismiss() }
        }, FrameLayout.LayoutParams(-2, -2, Gravity.TOP or Gravity.END).apply { setMargins(dp(12), dp(36), dp(12), 0) })
        dialog.setContentView(box)
        dialog.show()
    }

    private fun tabRow() {
        val strip = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        tabNames.forEachIndexed { i, name ->
            val on = i == tab
            strip.addView(label(name, 13f, if (on) Theme.BG else Theme.SILVER, true).apply {
                setPadding(dp(16), dp(9), dp(16), dp(9))
                background = GradientDrawable().apply { setColor(if (on) Theme.SILVER else Theme.PANEL); cornerRadius = dp(20).toFloat(); if (!on) setStroke(dp(1), Theme.LINE) }
                isClickable = true
                setOnClickListener { if (tab != i) { tab = i; render(false) } }
            }, LinearLayout.LayoutParams(-2, -2).apply { rightMargin = dp(8) })
        }
        root.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(strip) }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10); bottomMargin = dp(4) })
    }

    private fun progressBar(done: Int, total: Int): android.view.View {
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply { setColor(Theme.PANEL2); cornerRadius = dp(4).toFloat() }
            clipToOutline = true
        }
        if (done > 0) bar.addView(android.view.View(this).apply { background = GradientDrawable().apply { setColor(Theme.SILVER) } }, LinearLayout.LayoutParams(0, -1, done.toFloat()))
        if (total - done > 0) bar.addView(android.view.View(this), LinearLayout.LayoutParams(0, -1, (total - done).toFloat()))
        return bar.also { it.layoutParams = LinearLayout.LayoutParams(-1, dp(6)) }
    }

    private fun stageLines(parent: LinearLayout, s: OrionProjectSpine.Spine) {
        val next = s.stages.firstOrNull { !it.done }
        s.stages.forEach { st ->
            val mark = if (st.done) "✓" else if (st === next) "●" else "○"
            val color = if (st.done) Theme.SILVER else if (st === next) Theme.TEXT else Theme.MUTED
            parent.addView(label("$mark  " + st.name + if (st.done && st.check.isNotBlank()) "  ·  " + st.check else if (st === next) "  ·  in progress" else "", 13f, color, st === next).apply { setPadding(0, dp(4), 0, 0) })
        }
    }

    private fun spineCard(s: OrionProjectSpine.Spine, dirs: List<OrionLibraryScan.Project>, live: Boolean): android.view.View {
        val done = s.stages.count { it.done }
        val c = card().apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }
        c.addView(label(if (live) "CURRENT PROJECT" else "EARLIER PROJECT", 10f, Theme.MUTED, true))
        c.addView(label(s.title, 20f, Theme.TEXT, true).apply { setPadding(0, dp(4), 0, dp(8)) })
        c.addView(progressBar(done, s.stages.size))
        c.addView(label("$done of ${s.stages.size} stages checked · " + (100 * done / s.stages.size.coerceAtLeast(1)) + "%", 12f, Theme.MUTED).apply { setPadding(0, dp(6), 0, dp(4)) })
        stageLines(c, s)
        val dir = OrionProjectSpine.matchDir(s.title, dirs.map { it.dir.name }, s.folder)?.let { n -> dirs.first { it.dir.name == n } }
        if (dir != null) {
            c.addView(label("Open files in " + dir.dir.name + "  ›", 13f, Theme.SILVER, true).apply { setPadding(0, dp(12), 0, 0) })
            c.isClickable = true
            c.setOnClickListener { showProject(dir.dir, s) }
        }
        return c
    }

    /** The workspace page for one project: where it stands, then its real files, each opened from here. */
    private fun showProject(dir: File, spine: OrionProjectSpine.Spine?) {
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(40), dp(18), dp(24)); setBackgroundColor(Theme.BG) }
        col.addView(label("PROJECT", 10f, Theme.MUTED, true))
        col.addView(label(dir.name, 26f, Theme.TEXT, true).apply { setPadding(0, dp(2), 0, dp(10)) })
        if (spine != null) {
            col.addView(progressBar(spine.stages.count { it.done }, spine.stages.size))
            stageLines(col, spine)
        }
        col.addView(label("FILES", 10f, Theme.MUTED, true).apply { setPadding(0, dp(18), 0, dp(6)) })
        val files = dir.walkTopDown().filter { it.isFile && !it.path.contains("/.git/") && !it.path.contains("/build/") }.sortedByDescending { it.lastModified() }.take(120).toList()
        if (files.isEmpty()) col.addView(label("No files yet.", 13f, Theme.MUTED))
        files.forEach { f ->
            col.addView(label(f.relativeTo(dir).path, 13f, Theme.TEXT).apply {
                setPadding(0, dp(7), 0, dp(1)); isClickable = true
                setOnClickListener { if (f.extension.lowercase() in setOf("html", "htm")) showPage(f) else openStudio() }
            })
            col.addView(label(human(f.length()) + " · " + day(f.lastModified()), 11f, Theme.MUTED))
        }
        col.addView(label("Close", 14f, Theme.BG, true).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(12))
            background = GradientDrawable().apply { setColor(Theme.SILVER); cornerRadius = dp(22).toFloat() }
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(22) })
        dialog.setContentView(android.widget.ScrollView(this).apply { addView(col) })
        dialog.show()
    }

    private fun render(reload: Boolean = true) {
        root.removeAllViews()
        root.addView(label("ORION / LIBRARY", 10f, Theme.MUTED, true))
        root.addView(label("Library", 28f, Theme.TEXT, true))
        tabRow()
        val cached = data
        if (!reload && cached != null) { draw(cached); return }
        val loading = label("Reading…", 12f, Theme.MUTED)
        root.addView(loading)
        thread {
            val workspace = File(filesDir, "orion-python/workspace")
            val roots = listOf(workspace, File(filesDir, "chat-attachments"), File(filesDir, "generated"))
            val d = Data(
                runCatching { OrionLibraryScan.pictures(roots) }.getOrDefault(emptyList()),
                runCatching { OrionLibraryScan.documents(listOf(workspace)) }.getOrDefault(emptyList()),
                runCatching { OrionLibraryScan.projects(workspace) }.getOrDefault(emptyList()),
                runCatching { OrionInstalledSkills.list(applicationContext) }.getOrDefault(emptyList()),
                runCatching { SelfExtendingExtensionStore(applicationContext).all() }.getOrDefault(emptyList()),
                runCatching { OrionPlugins.installed(applicationContext) }.getOrDefault(emptyList()),
                runCatching { McpConnector.endpoint(applicationContext) }.getOrDefault(""),
                runCatching { ToolRegistry.all }.getOrDefault(emptyList()),
                runCatching { MemoryStore.all(applicationContext) }.getOrDefault(emptyList()),
                runCatching { KnowledgeGraph.all(applicationContext).size }.getOrDefault(0)
            )
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                data = d
                root.removeView(loading)
                draw(d)
            }
        }
    }

    private fun draw(d: Data) {
        when (tab) {
            0 -> {
                val pages = d.documents
                if (pages.isEmpty()) root.addView(label("Nothing built yet. Pages, documents and designs Orion makes show up here as cards.", 13f, Theme.MUTED).apply { setPadding(0, dp(16), 0, 0) })
                pages.take(40).forEachIndexed { i, item ->
                    val c = card()
                    c.addView(preview(item, live = i < 6), LinearLayout.LayoutParams(-1, dp(190)))
                    c.addView(label(titleOf(item), 17f, Theme.TEXT, true).apply { setPadding(dp(6), dp(12), dp(6), 0) })
                    val home = d.projects.firstOrNull { item.file.path.startsWith(it.dir.path + "/") }
                    c.addView(label(day(item.modified) + " · " + human(item.bytes) + (home?.let { " · in " + it.dir.name } ?: ""), 12f, Theme.MUTED).apply { setPadding(dp(6), 0, dp(6), 0) })
                    if (home != null) c.addView(label("Open project  ›", 12f, Theme.SILVER, true).apply {
                        setPadding(dp(6), dp(8), dp(6), 0); isClickable = true
                        setOnClickListener { showProject(home.dir, OrionProjectSpine.all(this@OrionLibraryActivity).firstOrNull { OrionProjectSpine.matchDir(it.title, listOf(home.dir.name), it.folder) != null }) }
                    })
                    c.isClickable = true
                    c.setOnClickListener { if (item.file.extension.lowercase() in setOf("html", "htm")) showPage(item.file) else openStudio() }
                    root.addView(c, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) })
                }
            }
            1 -> {
                val spines = OrionProjectSpine.all(this)
                spines.forEachIndexed { i, sp -> root.addView(spineCard(sp, d.projects, i == 0), LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(12) }) }
                if (spines.isEmpty()) root.addView(label("Where we are on a big job shows here: stages done, the one in progress, and what is left. It appears when Orion starts a project.", 13f, Theme.MUTED).apply { setPadding(0, dp(16), 0, 0) })
                if (d.projects.isEmpty()) root.addView(label("No projects yet. A folder Orion creates in his workspace is a project.", 13f, Theme.MUTED).apply { setPadding(0, dp(16), 0, 0) })
                d.projects.take(40).forEach { p ->
                    val c = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                        background = GradientDrawable().apply { setColor(Theme.PANEL); cornerRadius = dp(20).toFloat(); setStroke(dp(1), Theme.LINE) }
                        setPadding(dp(14), dp(14), dp(14), dp(14)); isClickable = true
                        setOnClickListener { showProject(p.dir, spines.firstOrNull { OrionProjectSpine.matchDir(it.title, listOf(p.dir.name), it.folder) != null }) }
                    }
                    c.addView(label(p.dir.name.take(2).uppercase(), 16f, Theme.BG, true).apply {
                        gravity = Gravity.CENTER
                        background = GradientDrawable().apply { setColor(Theme.SILVER); cornerRadius = dp(14).toFloat() }
                    }, LinearLayout.LayoutParams(dp(48), dp(48)).apply { rightMargin = dp(14) })
                    val col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
                    col.addView(label(p.dir.name, 16f, Theme.TEXT, true))
                    col.addView(label("${p.files} files · ${human(p.bytes)} · changed ${day(p.modified)}", 12f, Theme.MUTED))
                    c.addView(col, LinearLayout.LayoutParams(0, -2, 1f))
                    root.addView(c, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(10) })
                }
            }
            2 -> {
                if (d.pictures.isEmpty()) root.addView(label("No pictures yet. Pictures you send and pictures Orion makes appear here.", 13f, Theme.MUTED).apply { setPadding(0, dp(16), 0, 0) })
                d.pictures.take(60).chunked(3).forEach { rowItems ->
                    val line = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                    rowItems.forEach { item ->
                        val iv = ImageView(this).apply {
                            scaleType = ImageView.ScaleType.CENTER_CROP
                            background = GradientDrawable().apply { setColor(Theme.PANEL2); cornerRadius = dp(12).toFloat() }
                            clipToOutline = true
                            contentDescription = "Picture " + item.name
                            setOnClickListener { showPicture(item.file) }
                        }
                        line.addView(iv, LinearLayout.LayoutParams(0, dp(116), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
                        thread { orionDecode(applicationContext, Uri.fromFile(item.file), 360)?.let { bm -> runOnUiThread { iv.setImageBitmap(bm.bitmap) } } }
                    }
                    repeat(3 - rowItems.size) { line.addView(android.view.View(this), LinearLayout.LayoutParams(0, dp(116), 1f)) }
                    root.addView(line, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
                }
            }
            else -> {
                section("Skills", d.skills.size.toString()) {
                    if (d.skills.isEmpty()) empty(this, "No skills installed.")
                    d.skills.forEach { s -> row(this, s.name + if (s.enabled) "" else "  · off", s.source + if (s.description.isNotBlank()) " · " + s.description else "") }
                    addView(label("Manage skills and extensions", 12f, Theme.SILVER, true).apply {
                        setPadding(0, dp(10), 0, dp(6)); isClickable = true
                        setOnClickListener { startActivity(Intent(this@OrionLibraryActivity, SelfExtensionLabActivity::class.java)) }
                    })
                }
                val live = d.extensions.count { it.enabled && it.verified }
                section("Extensions Orion built", "$live live · ${d.extensions.size} saved") {
                    if (d.extensions.isEmpty()) empty(this, "None yet.")
                    d.extensions.sortedByDescending { it.enabled && it.verified }.distinctBy { it.sourceSha256 }.take(12).forEach { e ->
                        row(this, e.displayName, e.id + " · " + e.runtime + " · " + if (e.enabled && e.verified) "live" else "draft")
                    }
                }
                section("Plugins and servers", (d.plugins.size + if (d.mcp.isNotBlank()) 1 else 0).toString()) {
                    if (d.plugins.isEmpty() && d.mcp.isBlank()) empty(this, "No plugins installed and no MCP server connected.")
                    d.plugins.forEach { (p, on) -> row(this, p.id + " " + p.version, (if (on) "on" else "off") + " · " + p.tools.size + " tools · " + p.description) }
                    if (d.mcp.isNotBlank()) row(this, "MCP server", d.mcp.substringAfter("://").substringBefore('/'))
                }
                val families = d.tools.groupBy { AgentPolicy.packForTool(it.name) ?: "other" }.mapValues { it.value.size }.entries.sortedByDescending { it.value }
                section("Tools", d.tools.size.toString()) { families.forEach { (family, n) -> row(this, family.replace('_', ' '), "$n tools") } }
                val approved = d.memories.count { it.reviewStatus == "approved" }
                section("What he knows", "${d.memories.size} memories") {
                    row(this, "$approved approved memories", "${d.memories.size - approved} waiting; ordinary notes are approved on their own") { startActivity(Intent(this@OrionLibraryActivity, MemoryActivity::class.java)) }
                    row(this, "${d.facts} relationships in the knowledge graph", "People, projects and preferences linked together") { startActivity(Intent(this@OrionLibraryActivity, KnowledgeGraphActivity::class.java)) }
                }
            }
        }
    }
}

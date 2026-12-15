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

    private fun render() {
        root.removeAllViews()
        root.addView(label("ORION / LIBRARY", 10f, Theme.MUTED, true))
        root.addView(label("Library", 28f, Theme.TEXT, true))
        root.addView(label("Everything Orion has made or installed, read live from where it is kept.", 13f, Theme.MUTED).apply { setPadding(0, 0, 0, dp(4)) })
        val loading = label("Reading…", 12f, Theme.MUTED)
        root.addView(loading)
        thread {
            val workspace = File(filesDir, "orion-python/workspace")
            val roots = listOf(workspace, File(filesDir, "chat-attachments"), File(filesDir, "generated"))
            val pictures = runCatching { OrionLibraryScan.pictures(roots) }.getOrDefault(emptyList())
            val documents = runCatching { OrionLibraryScan.documents(listOf(workspace)) }.getOrDefault(emptyList())
            val projects = runCatching { OrionLibraryScan.projects(workspace) }.getOrDefault(emptyList())
            val skills = runCatching { OrionInstalledSkills.list(applicationContext) }.getOrDefault(emptyList())
            val extensions = runCatching { SelfExtendingExtensionStore(applicationContext).all() }.getOrDefault(emptyList())
            val plugins = runCatching { OrionPlugins.installed(applicationContext) }.getOrDefault(emptyList())
            val mcp = runCatching { McpConnector.endpoint(applicationContext) }.getOrDefault("")
            val tools = runCatching { ToolRegistry.all }.getOrDefault(emptyList())
            val memories = runCatching { MemoryStore.all(applicationContext) }.getOrDefault(emptyList())
            val facts = runCatching { KnowledgeGraph.all(applicationContext).size }.getOrDefault(0)
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                root.removeView(loading)

                section("Pictures", pictures.size.toString()) {
                    if (pictures.isEmpty()) empty(this, "No pictures yet. Pictures you send and pictures Orion makes appear here.")
                    pictures.take(24).chunked(3).forEach { rowItems ->
                        val line = LinearLayout(this@OrionLibraryActivity).apply { orientation = LinearLayout.HORIZONTAL }
                        rowItems.forEach { item ->
                            val iv = ImageView(this@OrionLibraryActivity).apply {
                                scaleType = ImageView.ScaleType.CENTER_CROP
                                background = GradientDrawable().apply { setColor(Theme.PANEL2); cornerRadius = dp(10).toFloat() }
                                clipToOutline = true
                                contentDescription = "Picture " + item.name
                                setOnClickListener { showPicture(item.file) }
                            }
                            line.addView(iv, LinearLayout.LayoutParams(0, dp(104), 1f).apply { setMargins(dp(3), dp(3), dp(3), dp(3)) })
                            thread { orionDecode(applicationContext, Uri.fromFile(item.file), 360)?.let { d -> runOnUiThread { iv.setImageBitmap(d.bitmap) } } }
                        }
                        repeat(3 - rowItems.size) { line.addView(android.view.View(this@OrionLibraryActivity), LinearLayout.LayoutParams(0, dp(104), 1f)) }
                        addView(line, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(4) })
                    }
                    if (pictures.size > 24) addView(label("Showing the newest 24 of ${pictures.size}.", 11f, Theme.MUTED))
                }

                section("Projects", projects.size.toString()) {
                    if (projects.isEmpty()) empty(this, "No projects yet. A folder Orion creates in his workspace is a project.")
                    projects.take(30).forEach { p -> row(this, p.dir.name, "${p.files} files · ${human(p.bytes)} · changed ${day(p.modified)}") { openStudio() } }
                }

                section("Pages and documents", documents.size.toString()) {
                    if (documents.isEmpty()) empty(this, "Nothing built yet.")
                    documents.take(20).forEach { d -> row(this, d.name, "${human(d.bytes)} · ${day(d.modified)} · ${d.file.parentFile?.name.orEmpty()}") { openStudio() } }
                }

                section("Skills", skills.size.toString()) {
                    if (skills.isEmpty()) empty(this, "No skills installed.")
                    skills.forEach { s -> row(this, s.name + if (s.enabled) "" else "  · off", s.source + if (s.description.isNotBlank()) " · " + s.description else "") }
                    addView(label("Manage skills and extensions", 12f, Theme.SILVER, true).apply {
                        setPadding(0, dp(10), 0, dp(6)); isClickable = true
                        setOnClickListener { startActivity(Intent(this@OrionLibraryActivity, SelfExtensionLabActivity::class.java)) }
                    })
                }

                val live = extensions.count { it.enabled && it.verified }
                section("Extensions Orion built", "$live live · ${extensions.size} saved") {
                    if (extensions.isEmpty()) empty(this, "None yet.")
                    extensions.sortedByDescending { it.enabled && it.verified }.distinctBy { it.sourceSha256 }.take(12).forEach { e ->
                        row(this, e.displayName, e.id + " · " + e.runtime + " · " + if (e.enabled && e.verified) "live" else "draft")
                    }
                }

                section("Plugins and servers", (plugins.size + if (mcp.isNotBlank()) 1 else 0).toString()) {
                    if (plugins.isEmpty() && mcp.isBlank()) empty(this, "No plugins installed and no MCP server connected.")
                    plugins.forEach { (p, on) -> row(this, p.id + " " + p.version, (if (on) "on" else "off") + " · " + p.tools.size + " tools · " + p.description) }
                    if (mcp.isNotBlank()) row(this, "MCP server", mcp.substringAfter("://").substringBefore('/'))
                }

                val families = tools.groupBy { AgentPolicy.packForTool(it.name) ?: "other" }.mapValues { it.value.size }.entries.sortedByDescending { it.value }
                section("Tools", tools.size.toString()) {
                    families.forEach { (family, n) -> row(this, family.replace('_', ' '), "$n tools") }
                }

                val approved = memories.count { it.reviewStatus == "approved" }
                section("What he knows", "${memories.size} memories") {
                    row(this, "$approved approved memories", "${memories.size - approved} waiting; ordinary notes are approved on their own") { startActivity(Intent(this@OrionLibraryActivity, MemoryActivity::class.java)) }
                    row(this, "$facts relationships in the knowledge graph", "People, projects and preferences linked together") { startActivity(Intent(this@OrionLibraryActivity, KnowledgeGraphActivity::class.java)) }
                }
            }
        }
    }
}

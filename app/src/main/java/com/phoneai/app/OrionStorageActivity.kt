package com.phoneai.app

import android.app.Activity
import android.graphics.Typeface
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.io.File
import kotlin.concurrent.thread

/**
 * Where Orion's space goes, and the update path: every folder the app owns with its real size, one tap to clear
 * cache or any folder you choose, plus a download of the newest workflow-built APK straight from GitHub.
 */
class OrionStorageActivity : Activity() {
    override fun attachBaseContext(newBase: android.content.Context) = super.attachBaseContext(OrionCompact.wrap(newBase))

    private lateinit var root: LinearLayout
    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** Folders that hold live state; they can be listed but never cleared from here. */
    private val keep = setOf("databases", "shared_prefs", "datastore")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = Theme.BG
        window.navigationBarColor = Theme.BG
        root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(18), dp(24), dp(18), dp(32)) }
        setContentView(ScrollView(this).apply { setBackgroundColor(Theme.BG); addView(root) })
        render()
    }

    private fun text(s: String, size: Float, color: Int, bold: Boolean = false, top: Int = 4): TextView =
        TextView(this).apply {
            text = s; textSize = size; setTextColor(color); if (bold) typeface = Typeface.DEFAULT_BOLD
            setPadding(0, dp(top), 0, dp(2)); setLineSpacing(dp(2).toFloat(), 1f)
        }.also { root.addView(it) }

    private fun button(s: String, action: () -> Unit): Button =
        Button(this).apply {
            text = s; isAllCaps = false; setTextColor(Theme.TEXT)
            backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF262626.toInt())
            setOnClickListener { action() }
        }.also { root.addView(it, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }) }

    private fun render() {
        root.removeAllViews()
        text("Storage and updates", 22f, Theme.TEXT, true)
        text("UPDATE", 10f, Theme.MUTED, true, 20)
        val status = text("Newest build from the workflow, downloaded straight from GitHub.", 13f, Theme.MUTED)
        button("Download newest workflow APK") {
            status.text = "Downloading…"
            thread { val r = runCatching { OrionAppUpdater.installLatestBuild(applicationContext) }.getOrElse { "failed: " + it.message }; runOnUiThread { status.text = r } }
        }
        button("Update from latest release") {
            status.text = "Checking…"
            thread { val r = runCatching { OrionAppUpdater.install(applicationContext) }.getOrElse { "failed: " + it.message }; runOnUiThread { status.text = r } }
        }
        text("WHAT IS TAKING SPACE", 10f, Theme.MUTED, true, 22)
        val list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(list)
        val total = text("Measuring…", 13f, Theme.MUTED)
        thread {
            val rows = ArrayList<Triple<String, File, Long>>()
            val bases = listOfNotNull(
                "files" to filesDir, "cache" to cacheDir, "code_cache" to codeCacheDir,
                getExternalFilesDir(null)?.let { "external files" to it }, externalCacheDir?.let { "external cache" to it }
            )
            for ((label, base) in bases) {
                val kids = base.listFiles().orEmpty()
                for (k in kids) rows += Triple("$label/${k.name}", k, size(k))
                val loose = kids.filter { it.isFile }.sumOf { it.length() }
                if (kids.isEmpty()) rows += Triple(label, base, 0L)
                @Suppress("UNUSED_VARIABLE") val unused = loose
            }
            // The app's own databases and prefs live beside files/.
            File(filesDir.parentFile, "databases").takeIf { it.exists() }?.let { rows += Triple("databases", it, size(it)) }
            File(filesDir.parentFile, "shared_prefs").takeIf { it.exists() }?.let { rows += Triple("shared_prefs", it, size(it)) }
            val sorted = rows.filter { it.third > 0 }.sortedByDescending { it.third }
            val sum = sorted.sumOf { it.third }
            runOnUiThread {
                total.text = "Total used by Orion: " + human(sum)
                list.removeAllViews()
                sorted.take(40).forEach { (name, file, bytes) ->
                    val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = android.view.Gravity.CENTER_VERTICAL; setPadding(0, dp(6), 0, dp(6)) }
                    row.addView(TextView(this).apply { text = name; textSize = 13f; setTextColor(Theme.TEXT) }, LinearLayout.LayoutParams(0, -2, 1f))
                    row.addView(TextView(this).apply { text = human(bytes); textSize = 13f; setTextColor(Theme.MUTED); setPadding(dp(8), 0, dp(8), 0) })
                    val clearable = name.substringAfter('/').substringBefore('/') !in keep && name !in keep
                    if (clearable) row.addView(Button(this).apply {
                        text = "Clear"; isAllCaps = false; setTextColor(Theme.TEXT); textSize = 12f; minWidth = 0; minimumWidth = 0
                        backgroundTintList = android.content.res.ColorStateList.valueOf(0xFF262626.toInt())
                        setOnClickListener { confirmClear(name, file) }
                    })
                    list.addView(row)
                }
            }
        }
        button("Clear all cache") {
            val freed = listOfNotNull(cacheDir, codeCacheDir, externalCacheDir).sumOf { d -> size(d).also { d.listFiles()?.forEach { f -> f.deleteRecursively() } } }
            status.text = "Cleared cache: freed " + human(freed)
            render()
        }
    }

    private fun confirmClear(name: String, file: File) {
        android.app.AlertDialog.Builder(this)
            .setTitle("Clear $name?")
            .setMessage("This permanently deletes ${human(size(file))} of Orion's own data in this folder.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Clear") { _, _ ->
                if (file.isDirectory) file.listFiles()?.forEach { it.deleteRecursively() } else file.delete()
                render()
            }.show()
    }

    private fun size(f: File): Long = if (f.isFile) f.length() else f.listFiles().orEmpty().sumOf { size(it) }

    private fun human(b: Long): String = when {
        b >= 1L shl 30 -> "%.2f GB".format(b / (1L shl 30).toDouble())
        b >= 1L shl 20 -> "%.1f MB".format(b / (1L shl 20).toDouble())
        b >= 1L shl 10 -> "%d KB".format(b shr 10)
        else -> "$b B"
    }
}

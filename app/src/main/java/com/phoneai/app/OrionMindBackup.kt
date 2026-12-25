package com.phoneai.app

import android.content.Context
import java.io.File

/**
 * His mind, copied out of the app's private storage so a reinstall, a cleared cache or a lost data folder does not wipe it: beliefs,
 * story, journal, predictions, open loops, intents, objective and mind state. Only his own stores go in, never keys or settings.
 * The folder is rotated (current + previous), and a fresh install with an empty mind restores from it before anything reads it.
 */
internal object OrionMindBackup {
    private val PREF_FILES = setOf("orion_self_state", "orion_intents_v1", "orion_mind_state", "orion_objective", "orion_fixes")
    private const val EVERY_MS = 6L * 3_600_000L
    private val SECRET = listOf("key", "token", "secret", "password", "seed", "mnemonic")

    fun wanted(fileName: String, inPrefsDir: Boolean): Boolean {
        if (SECRET.any { fileName.lowercase().contains(it) }) return false
        return if (inPrefsDir) fileName.removeSuffix(".xml") in PREF_FILES && fileName.endsWith(".xml")
        else fileName.startsWith("orion_") && fileName.endsWith(".json")
    }

    /** A mind that has nothing of its own yet and a backup that has something: restore. */
    fun shouldRestore(hasBeliefsOrJournal: Boolean, backupHasMind: Boolean) = !hasBeliefsOrJournal && backupHasMind

    fun backup(filesDir: File, prefsDir: File, dest: File): Int {
        val next = File(dest.parentFile, dest.name + "-next").apply { deleteRecursively(); mkdirs() }
        var n = 0
        File(next, "files").mkdirs(); File(next, "prefs").mkdirs()
        filesDir.listFiles()?.filter { it.isFile && wanted(it.name, false) }?.forEach { it.copyTo(File(next, "files/" + it.name), true); n++ }
        prefsDir.listFiles()?.filter { it.isFile && wanted(it.name, true) }?.forEach { it.copyTo(File(next, "prefs/" + it.name), true); n++ }
        if (n == 0) { next.deleteRecursively(); return 0 }
        val prev = File(dest.parentFile, dest.name + "-prev")
        prev.deleteRecursively()
        if (dest.exists()) dest.renameTo(prev)
        next.renameTo(dest)
        return n
    }

    fun restore(from: File, filesDir: File, prefsDir: File): Int {
        var n = 0
        filesDir.mkdirs(); prefsDir.mkdirs()
        File(from, "files").listFiles()?.filter { it.isFile && wanted(it.name, false) }?.forEach { it.copyTo(File(filesDir, it.name), true); n++ }
        File(from, "prefs").listFiles()?.filter { it.isFile && wanted(it.name, true) }?.forEach { it.copyTo(File(prefsDir, it.name), true); n++ }
        return n
    }

    private fun roots(c: Context): List<File> = listOfNotNull(
        File("/sdcard/Orion/mind").takeIf { runCatching { File("/sdcard/Orion").let { d -> d.mkdirs(); d.canWrite() } }.getOrDefault(false) },
        c.getExternalFilesDir("mind")
    )

    private fun hasMind(filesDir: File) = File(filesDir, "orion_beliefs.json").exists() || File(filesDir, "orion_journal.json").exists()
    private fun backupHasMind(d: File) = File(d, "files/orion_beliefs.json").exists() || File(d, "files/orion_journal.json").exists()

    /** Runs first thing at app start, before any store is read. */
    fun restoreIfEmpty(c: Context): Int {
        val filesDir = c.filesDir
        if (hasMind(filesDir)) return 0
        val prefsDir = File(c.applicationInfo.dataDir, "shared_prefs")
        val src = roots(c).flatMap { listOf(it, File(it.parentFile, it.name + "-prev")) }.firstOrNull { backupHasMind(it) } ?: return 0
        return restore(src, filesDir, prefsDir)
    }

    fun backupIfDue(c: Context, now: Long = System.currentTimeMillis()): Int {
        val p = c.getSharedPreferences("orion_mind_state", Context.MODE_PRIVATE)
        if (now - p.getLong("backup_at", 0L) < EVERY_MS) return 0
        val prefsDir = File(c.applicationInfo.dataDir, "shared_prefs")
        var total = 0
        roots(c).forEach { total += runCatching { backup(c.filesDir, prefsDir, it) }.getOrDefault(0) }
        if (total > 0) p.edit().putLong("backup_at", now).apply()
        return total
    }
}

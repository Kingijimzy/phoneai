package com.phoneai.app

import android.content.Context
import java.io.File

/** Every skill Orion has locally: the registered skills and the skill folders he installed in his workspace. */
internal object OrionInstalledSkills {
    data class Entry(val name: String, val description: String, val source: String, val enabled: Boolean)

    fun list(context: Context): List<Entry> {
        val out = ArrayList<Entry>()
        runCatching {
            SkillRegistry.list(context).forEach { out += Entry(it.id, it.description.take(140), "registered skill v" + it.version, it.enabled) }
        }
        runCatching {
            File(context.filesDir, "orion-python/workspace/skills").listFiles().orEmpty()
                .filter { it.isDirectory && File(it, "SKILL.md").isFile }
                .sortedBy { it.name }
                .forEach { dir ->
                    if (out.none { it.name == dir.name }) out += Entry(dir.name, describe(File(dir, "SKILL.md")), "installed in your workspace", true)
                }
        }
        return out
    }

    /** The description line of a SKILL.md, from its front matter or its first sentence. */
    internal fun describe(file: File): String {
        val text = runCatching { file.readText().take(4000) }.getOrDefault("")
        Regex("(?m)^description:\\s*(.+)$").find(text)?.let { return it.groupValues[1].trim().trim('"').take(140) }
        return text.lineSequence().map { it.trim() }.firstOrNull { it.isNotEmpty() && !it.startsWith("#") && !it.startsWith("---") }.orEmpty().take(140)
    }
}

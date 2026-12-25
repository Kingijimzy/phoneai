package com.phoneai.app

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class OrionMindBackupTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun app(name: String): Pair<File, File> {
        val root = tmp.newFolder(name)
        return File(root, "files").apply { mkdirs() } to File(root, "shared_prefs").apply { mkdirs() }
    }

    @Test fun onlyHisOwnStoresAreEverCopiedAndNeverSecrets() {
        assertTrue(OrionMindBackup.wanted("orion_beliefs.json", false))
        assertTrue(OrionMindBackup.wanted("orion_objective.xml", true))
        assertFalse(OrionMindBackup.wanted("phoneai.xml", true))
        assertFalse(OrionMindBackup.wanted("settings.json", false))
        assertFalse(OrionMindBackup.wanted("orion_api_key.json", false))
    }

    @Test fun aLostMindComesBackFromItsBackup() {
        val (files, prefs) = app("a")
        File(files, "orion_beliefs.json").writeText("""{"b":1}""")
        File(files, "orion_journal.json").writeText("[1]")
        File(files, "other.json").writeText("x")
        File(prefs, "orion_objective.xml").writeText("<map/>")
        File(prefs, "phoneai.xml").writeText("<map><string name=\"api\">secret</string></map>")
        val dest = File(tmp.newFolder("backup"), "mind")
        assertEquals(3, OrionMindBackup.backup(files, prefs, dest))

        val (files2, prefs2) = app("fresh")
        assertEquals(3, OrionMindBackup.restore(dest, files2, prefs2))
        assertEquals("""{"b":1}""", File(files2, "orion_beliefs.json").readText())
        assertTrue(File(prefs2, "orion_objective.xml").exists())
        assertFalse(File(prefs2, "phoneai.xml").exists())
        assertFalse(File(files2, "other.json").exists())
    }

    @Test fun theBackupRotatesAndKeepsThePreviousOne() {
        val (files, prefs) = app("r")
        File(files, "orion_journal.json").writeText("v1")
        val dest = File(tmp.newFolder("rot"), "mind")
        OrionMindBackup.backup(files, prefs, dest)
        File(files, "orion_journal.json").writeText("v2")
        OrionMindBackup.backup(files, prefs, dest)
        assertEquals("v2", File(dest, "files/orion_journal.json").readText())
        assertEquals("v1", File(dest.parentFile, "mind-prev/files/orion_journal.json").readText())
    }

    @Test fun nothingToSaveLeavesTheOldBackupAlone() {
        val (files, prefs) = app("e")
        val dest = File(tmp.newFolder("keep"), "mind").apply { mkdirs() }
        File(dest, "marker").writeText("old")
        assertEquals(0, OrionMindBackup.backup(files, prefs, dest))
        assertEquals("old", File(dest, "marker").readText())
    }

    @Test fun restoreOnlyHappensForAnEmptyMindWithABackup() {
        assertTrue(OrionMindBackup.shouldRestore(false, true))
        assertFalse(OrionMindBackup.shouldRestore(true, true))
        assertFalse(OrionMindBackup.shouldRestore(false, false))
    }
}

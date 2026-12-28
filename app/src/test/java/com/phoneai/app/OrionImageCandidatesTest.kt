package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Chat image payloads can arrive as an absolute path, a workspace-relative path, or a bare file
 * name. The resolver must try all of them so an in-chat picture never shows "unavailable" while the
 * file is actually on disk.
 */
class OrionImageCandidatesTest {
    private val files = File("/data/data/com.phoneai.app/files")

    @Test fun resolvesAbsolutePathFirst() {
        assertEquals(File("/sdcard/x/pic.png"), orionImageCandidates(files, "/sdcard/x/pic.png").first())
    }

    @Test fun resolvesWorkspaceRelativePath() {
        val candidates = orionImageCandidates(files, "images/page-1.png")
        assertTrue(candidates.contains(File(files, "images/page-1.png")))
        assertTrue(candidates.contains(File(files, "orion-python/workspace/images/page-1.png")))
    }

    @Test fun stripsWorkspacePrefix() {
        val candidates = orionImageCandidates(files, "/workspace/images/a.png")
        assertTrue(candidates.contains(File(files, "orion-python/workspace/images/a.png")))
    }

    @Test fun usesBareNameInTheImagesFolderAsALastResort() {
        val candidates = orionImageCandidates(files, "some/sub/page-9.png")
        assertTrue(candidates.contains(File(files, "orion-python/workspace/images/page-9.png")))
    }

    @Test fun blankInputYieldsNothing() {
        assertTrue(orionImageCandidates(files, "   ").isEmpty())
    }

    @Test fun everyExpectedFormIsTried() {
        val candidates = orionImageCandidates(files, "images/page-2.png")
        assertTrue(candidates.contains(File("images/page-2.png")))
        assertTrue(candidates.contains(File(files, "images/page-2.png")))
    }
}

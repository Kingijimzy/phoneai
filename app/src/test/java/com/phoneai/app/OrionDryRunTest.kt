package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionDryRunTest {
    private val everything = { _: String -> true }
    private val nothing = { _: String -> false }
    private val closed = { _: Int -> false }
    private fun p(cmd: String, exists: (String) -> Boolean = everything, open: (Int) -> Boolean = closed) = OrionDryRun.predict(cmd, exists, open)

    @Test fun anOrdinaryCommandHasNoWarnings() = assertEquals(emptyList<String>(), p("ls -la && echo done"))

    @Test fun aMissingScriptIsPredicted() {
        val w = p("python3 build/app.py --fast", nothing)
        assertTrue(w.toString(), w.single().contains("no file named build/app.py"))
    }

    @Test fun anExistingScriptIsFine() = assertEquals(emptyList<String>(), p("node server.js", everything))

    @Test fun cdMeansWeCannotJudgeThePath() = assertEquals(emptyList<String>(), p("cd site && python3 app.py", nothing))

    @Test fun aForegroundServerIsPredictedToBlock() =
        assertTrue(p("python3 -m http.server 8080").single().contains("bg_job"))

    @Test fun aBackgroundedServerIsNotFlagged() {
        assertEquals(emptyList<String>(), p("nohup python3 -m http.server 8080 &"))
        assertEquals(emptyList<String>(), p("python3 -m http.server 8080 &"))
    }

    @Test fun aTakenPortIsNamed() {
        val w = p("npm run dev -- --port 3000 &", open = { it == 3000 })
        assertTrue(w.toString(), w.single().contains("port 3000 already answers"))
    }

    @Test fun hangingPromptsAreCaught() {
        assertTrue(p("apt install -y curl").isEmpty())
        assertTrue(p("apt-get install nodejs").single().contains("-y"))
        assertTrue(p("git commit").single().contains("editor"))
        assertTrue(p("git commit -m 'x'").isEmpty())
        assertTrue(p("npm init").single().contains("-y"))
        assertTrue(p("nano notes.txt").single().contains("interactive"))
    }

    @Test fun noteIsBoundedAndEmptyWhenClean() {
        assertEquals("", OrionDryRun.note(emptyList()))
        assertTrue(OrionDryRun.note(listOf("a", "b", "c", "d")).contains("c") && !OrionDryRun.note(listOf("a", "b", "c", "d")).contains("d."))
    }

    @Test fun workspaceSearchFindsAFileByNameBelowTheRoot() {
        val ws = java.nio.file.Files.createTempDirectory("ws").toFile()
        java.io.File(ws, "proj/src").mkdirs(); java.io.File(ws, "proj/src/app.py").writeText("x")
        assertTrue(OrionDryRun.workspaceHas(ws, "app.py"))
        assertTrue(!OrionDryRun.workspaceHas(ws, "ghost.py"))
        ws.deleteRecursively()
    }
}

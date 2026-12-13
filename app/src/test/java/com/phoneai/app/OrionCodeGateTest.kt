package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionCodeGateTest {
    private fun has(issues: List<String>, part: String) = issues.any { it.contains(part) }

    @Test fun soundPythonIsQuiet() =
        assertEquals(emptyList<String>(), OrionCodeGate.check("a.py", "def f(x):\n    return [x, (x + 1)]\n\nprint(f(2))\n"))

    @Test fun aCutOffPythonFileIsCaught() {
        val issues = OrionCodeGate.check("a.py", "def f(x):\n    return compute(x,\n        other(")
        assertTrue(issues.toString(), has(issues, "unclosed '('"))
    }

    @Test fun bracketsInsideStringsAndCommentsAreIgnored() {
        val js = "const s = \"{ not a block\";\n// ( also not\nconst r = [1, 2];\nfunction f() { return s; }\n"
        assertEquals(emptyList<String>(), OrionCodeGate.check("a.js", js))
    }

    @Test fun aCutOffJsFileNamesTheMissingBrace() {
        val issues = OrionCodeGate.check("a.js", "function f() {\n  if (x) {\n    run(),\n")
        assertTrue(issues.toString(), has(issues, "unclosed '{'"))
        assertTrue(has(issues, "mid-statement"))
    }

    @Test fun jsonTrailingCommaIsCaught() =
        assertTrue(has(OrionCodeGate.check("a.json", "{\"a\": 1,}"), "trailing comma"))

    @Test fun stubsAreCaught() =
        assertTrue(has(OrionCodeGate.check("a.py", "def a():\n    # TODO\n    pass\ndef b():\n    raise NotImplementedError\n"), "placeholder"))

    @Test fun mixedIndentationIsCaught() =
        assertTrue(has(OrionCodeGate.check("a.py", "if x:\n\ty = 1\n\tz = 2\nif y:\n    a = 1\n    b = 2\n"), "tabs and spaces"))

    private val bare = "<html><body>" + "<div><p>Hello there, this is a page with enough words to pass the size gate for linting.</p></div>".repeat(3) + "<button>Go</button></body></html>"

    @Test fun aBarePageGetsRealDesignFindings() {
        val issues = OrionCodeGate.check("index.html", bare)
        assertTrue(issues.toString(), has(issues, "viewport"))
        assertTrue(has(issues, "<title>"))
        assertTrue(has(issues, "font"))
        assertTrue(has(issues, "responsive"))
        assertTrue(has(issues, "hover"))
    }

    @Test fun aWellFormedPageIsQuiet() {
        val page = "<!doctype html><html><head><meta name=\"viewport\" content=\"width=device-width\"><title>Shop</title>" +
            "<style>body{font-family:Inter,sans-serif;max-width:60ch;margin:auto} a:hover{opacity:.8} @media (max-width:600px){body{padding:16px}}</style></head>" +
            "<body><div><h1>Welcome to the shop</h1><p>Handmade goods shipped worldwide from our small studio.</p><a href=\"#\">Browse</a></div></body></html>"
        assertEquals(emptyList<String>(), OrionCodeGate.check("index.html", page))
    }

    @Test fun unclosedDivAndTinyTextAreCaught() {
        val page = bare.replace("</div>", "") + "<style>p{font-size:9px}</style>"
        val issues = OrionCodeGate.check("index.html", page)
        assertTrue(issues.toString(), has(issues, "unclosed <div>"))
        assertTrue(has(issues, "under 12px"))
    }

    @Test fun unknownFileTypesAreNotJudged() = assertEquals(emptyList<String>(), OrionCodeGate.check("notes.txt", "function ( {{{"))

    @Test fun noteIsEmptyForFailedWritesAndOtherTools() {
        val args = org.json.JSONObject().put("path", "a.py").put("content", "def f(:\n  g(((")
        assertEquals("", OrionCodeGate.note("workspace_write", args, true))
        assertEquals("", OrionCodeGate.note("shell", args, false))
        assertFalse(OrionCodeGate.note("workspace_write", args, false).isEmpty())
    }
}

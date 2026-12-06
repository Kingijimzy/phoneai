package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionFullPythonMatchTest {
    private val result = JSONObject("""{"verdict":"PASS","exit":0}""")

    @Test fun exactStillMatches() = assertTrue(extensionResultMatches(JSONObject("""{"verdict":"PASS"}"""), JSONObject("""{"verdict":"PASS"}""")))
    @Test fun aSubsetOfFieldsMatches() = assertTrue(extensionResultMatches(result, JSONObject("""{"verdict":"PASS"}""")))
    @Test fun aSingleValueAmongFieldsMatches() = assertTrue(extensionResultMatches(result, "PASS"))
    @Test fun aWrongValueStillFails() = assertFalse(extensionResultMatches(result, "FAIL"))
    @Test fun aWrongFieldStillFails() = assertFalse(extensionResultMatches(result, JSONObject("""{"verdict":"FAIL"}""")))
}

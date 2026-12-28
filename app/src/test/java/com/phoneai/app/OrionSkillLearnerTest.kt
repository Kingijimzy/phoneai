package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionSkillLearnerTest {
    private fun s(tool: String, vararg kv: Pair<String, Any>) = OrionSkillLearner.Step(tool, JSONObject().also { o -> kv.forEach { o.put(it.first, it.second) } })

    @Test fun secondIdenticalCleanRunPromotes() {
        val run = listOf(s("open_app", "app" to "settings"), s("set_brightness", "level" to 40))
        val first = OrionSkillLearner.judge(null, 0, run)!!
        assertFalse(first.promote)
        val second = OrionSkillLearner.judge(first.signature, first.count, run)!!
        assertTrue(second.promote)
    }

    @Test fun differentSequenceStartsOver() {
        val a = listOf(s("open_app"), s("tap"))
        val b = listOf(s("open_app"), s("scroll"))
        val v = OrionSkillLearner.judge(OrionSkillLearner.signature(a), 1, b)!!
        assertEquals(1, v.count); assertFalse(v.promote)
    }

    @Test fun tooShortOrTooLongIsIgnored() {
        assertNull(OrionSkillLearner.judge(null, 0, listOf(s("open_app"))))
        assertNull(OrionSkillLearner.judge(null, 0, (1..11).map { s("tap") }))
    }

    @Test fun riskyToolsAndSecretsAreNeverReplayed() {
        assertFalse(OrionSkillLearner.usable("send_sms")); assertFalse(OrionSkillLearner.usable("vault_send"))
        assertFalse(OrionSkillLearner.usable("delete_file")); assertTrue(OrionSkillLearner.usable("open_app"))
        assertFalse(OrionSkillLearner.safeArgs(JSONObject().put("api_key", "x")))
        assertFalse(OrionSkillLearner.safeArgs(JSONObject().put("v", "abcdefghijklmnopqrstuvwxyz0123456789")))
        assertTrue(OrionSkillLearner.safeArgs(JSONObject().put("app", "settings")))
    }

    @Test fun macroFormatChainsSteps() {
        val m = OrionSkillLearner.toMacro(listOf(s("open_app", "app" to "x"), s("tap", "id" to "y")))
        assertEquals(2, m.length())
        assertEquals(1, m.getJSONObject(1).getInt("dependsOn")); assertNotNull(m.getJSONObject(0).getJSONObject("arguments"))
        assertFalse(m.getJSONObject(0).has("dependsOn"))
    }
}

class OrionSkillPatternTest {
    private fun st(tool: String, k: String, v: String) = OrionSkillLearner.Step(tool, org.json.JSONObject().put(k, v))

    @Test fun sameToolsDifferentArgsBecomeOnePatternWithSlots() {
        val first = OrionSkillLearner.evolve(null, listOf(st("web_search", "query", "a"), st("fetch_url", "url", "x")))!!
        assertEquals(1, first.n)
        val second = OrionSkillLearner.evolve(first, listOf(st("web_search", "query", "b"), st("fetch_url", "url", "x")))!!
        assertEquals(2, second.n)
        assertEquals(setOf("1:query"), second.slots)
        assertTrue(second.learned)
    }

    @Test fun differentToolOrderStartsOver() {
        val first = OrionSkillLearner.evolve(null, listOf(st("a", "k", "1"), st("b", "k", "1")))!!
        val other = OrionSkillLearner.evolve(first, listOf(st("b", "k", "1"), st("a", "k", "1")))!!
        assertEquals(1, other.n)
    }

    @Test fun tooShortRunsAreIgnored() {
        assertEquals(null, OrionSkillLearner.evolve(null, listOf(st("a", "k", "1"))))
    }
}

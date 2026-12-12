package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionLoopInsightTest {

    private fun fold(vararg steps: Triple<String, Boolean, Boolean?>): OrionLoopInsight.Verdict {
        var v = OrionLoopInsight.EMPTY
        var last = ""
        for ((key, failed, changed) in steps) {
            v = OrionLoopInsight.observe(v, last, key, failed, changed)
            last = key
        }
        return v
    }

    @Test
    fun oneCallIsNotALoop() {
        val v = fold(Triple("click|a", false, true))
        assertEquals(OrionLoopInsight.Shape.CLEAR, v.shape)
        assertEquals("", OrionLoopInsight.render(v, "", emptyList()))
    }

    @Test
    fun identicalArgumentsTwiceIsCircling() {
        val v = fold(Triple("click|a", true, false), Triple("click|a", true, false))
        assertEquals(OrionLoopInsight.Shape.CIRCLING, v.shape)
        assertEquals(2, v.repeats)
    }

    @Test
    fun threeIdenticalCallsIsStuck() {
        val v = fold(
            Triple("click|a", true, false),
            Triple("click|a", true, false),
            Triple("click|a", true, false)
        )
        assertEquals(OrionLoopInsight.Shape.STUCK, v.shape)
    }

    @Test
    fun differentArgumentsAreProgressEvenWhenTheyFail() {
        val v = fold(
            Triple("click|a", true, false),
            Triple("click|b", true, false),
            Triple("click|c", true, false)
        )
        assertEquals(OrionLoopInsight.Shape.CLEAR, v.shape)
    }

    @Test
    fun aRunOfNoChangeIsStuckEvenWithDifferentCalls() {
        val v = fold(
            Triple("click|a", false, false),
            Triple("click|b", false, false),
            Triple("click|c", false, false),
            Triple("click|d", false, false)
        )
        assertEquals(OrionLoopInsight.Shape.STUCK, v.shape)
    }

    @Test
    fun aChangeResetsTheNoProgressCount() {
        val v = fold(
            Triple("click|a", false, false),
            Triple("click|b", false, false),
            Triple("click|c", false, true),
            Triple("click|d", false, false)
        )
        assertEquals(1, v.noProgress)
    }

    @Test
    fun theStuckMessageNamesTheWallAndTheUntriedDoors() {
        var v = OrionLoopInsight.EMPTY
        var last = ""
        repeat(3) {
            v = OrionLoopInsight.observe(v, last, "tap|1,2", true, false)
            last = "tap|1,2"
        }
        val line = OrionLoopInsight.render(v, "no accessibility node at 1,2", listOf("shell", "dev_write", "recall"))
        assertTrue(line.contains("STUCK"))
        assertTrue(line.contains("no accessibility node at 1,2"))
        assertTrue(line.contains("shell, dev_write, recall"))
        assertTrue(line.contains("different route"))
    }

    @Test
    fun theSampleOfDoorsIsBounded() {
        val v = OrionLoopInsight.Verdict(OrionLoopInsight.Shape.CIRCLING, repeats = 2, noProgress = 2)
        val many = (1..20).map { "tool$it" }
        val line = OrionLoopInsight.render(v, "", many)
        assertTrue(line.contains("+12 more"))
    }
}

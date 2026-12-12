package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionSovereignIntentTest {

    private fun intent(
        goal: String = "map what the phone can actually do",
        steps: List<String> = listOf("list packages", "probe shell", "try accessibility"),
        done: List<String> = emptyList(),
        spent: Int = 0,
        budget: Int = 6
    ) = OrionSovereignIntent.Intent(goal, "he keeps guessing at limits instead of measuring them", steps, done, spent, budget)

    @Test
    fun aFreshIntentionNamesItsNextStep() {
        val i = intent()
        assertEquals(OrionSovereignIntent.Outcome.CONTINUE, OrionSovereignIntent.state(i))
        assertEquals("list packages", i.next)
    }

    @Test
    fun takingStepsAdvancesAndSpends() {
        val i = OrionSovereignIntent.advance(intent(), "list packages")
        assertEquals(listOf("list packages"), i.done)
        assertEquals(1, i.spent)
        assertEquals("probe shell", i.next)
    }

    @Test
    fun anUnknownStepSpendsButDoesNotFakeProgress() {
        val i = OrionSovereignIntent.advance(intent(), "something else entirely")
        assertTrue(i.done.isEmpty())
        assertEquals(1, i.spent)
    }

    @Test
    fun finishingThePlanIsDone() {
        var i = intent()
        for (s in listOf("list packages", "probe shell", "try accessibility")) i = OrionSovereignIntent.advance(i, s)
        assertEquals(OrionSovereignIntent.Outcome.DONE, OrionSovereignIntent.state(i))
    }

    @Test
    fun runningOutOfBudgetIsAlsoAnEnding() {
        val i = intent(spent = 6, budget = 6, done = listOf("list packages"))
        assertEquals(OrionSovereignIntent.Outcome.ABANDONED, OrionSovereignIntent.state(i))
    }

    @Test
    fun theRenderedBlockTellsHimWhenToStop() {
        val abandoned = OrionSovereignIntent.render(intent(spent = 6, budget = 6))
        assertTrue(abandoned, abandoned.contains("Do not extend your own budget"))
        val done = OrionSovereignIntent.render(
            intent(done = listOf("list packages", "probe shell", "try accessibility"))
        )
        assertTrue(done, done.contains("This is complete"))
    }

    @Test
    fun theBlockMarksProgressAndShowsTheNextStep() {
        val text = OrionSovereignIntent.render(OrionSovereignIntent.advance(intent(), "list packages"))
        assertTrue(text, text.contains("[x] list packages"))
        assertTrue(text, text.contains("[ ] probe shell"))
        assertTrue(text, text.contains("Next step: probe shell"))
        assertTrue(text, text.contains("1 of 6 steps used"))
    }

    @Test
    fun anEmptyGoalProducesNoNoise() {
        assertEquals("", OrionSovereignIntent.render(OrionSovereignIntent.Intent("", "", emptyList())))
    }

    @Test
    fun onlyIrreversibleWorkNeedsTheOwner() {
        assertFalse(OrionSovereignIntent.heldBy(OrionSovereignGuard.judgeShell("git status")))
        assertTrue(OrionSovereignIntent.heldBy(OrionSovereignGuard.judgeShell("gh pr merge 486")))
    }
}

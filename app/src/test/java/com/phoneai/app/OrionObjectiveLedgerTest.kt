package com.phoneai.app

import com.phoneai.app.OrionObjectiveLedger.Ledger
import com.phoneai.app.OrionOwnerRead.Kind
import com.phoneai.app.OrionOwnerRead.Read
import com.phoneai.app.OrionProjectScope.Scope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionObjectiveLedgerTest {
    private fun task() = Read(Kind.TASK, 0.0, false)
    private val ask = "create our own Witcher 3 apk port with its own launcher, settings and drivers inside"

    @Test fun aNewTaskBecomesTheObjectiveInHisOwnWords() {
        val l = OrionObjectiveLedger.update(OrionObjectiveLedger.EMPTY, ask, task(), Scope.NEW, 10L)
        assertEquals(ask, l.objective)
        assertTrue(OrionObjectiveLedger.block(l).contains(ask))
    }

    @Test fun correctionsAreKeptBesideItAndFollowUpsDoNotReplaceIt() {
        var l = OrionObjectiveLedger.update(OrionObjectiveLedger.EMPTY, ask, task(), Scope.NEW, 10L)
        l = OrionObjectiveLedger.update(l, "I said create our own, not a connector", Read(Kind.CORRECTION, 0.4, false), Scope.CONTINUE, 20L)
        l = OrionObjectiveLedger.update(l, "continue", Read(Kind.CHAT, 0.0, false), Scope.CONTINUE, 30L)
        assertEquals(ask, l.objective)
        assertEquals(1, l.corrections.size)
        assertTrue(OrionObjectiveLedger.block(l).contains("not a connector"))
    }

    @Test fun aGenuinelyNewJobReplacesItAndClearsOldCorrections() {
        var l = Ledger(ask, listOf("not a connector"), 10L)
        l = OrionObjectiveLedger.update(l, "build a weather dashboard", task(), Scope.NEW, 20L)
        assertEquals("build a weather dashboard", l.objective)
        assertTrue(l.corrections.isEmpty())
    }

    @Test fun automaticMessagesNeverTouchTheObjective() {
        val l = Ledger(ask, emptyList(), 10L)
        assertEquals(l, OrionObjectiveLedger.update(l, "[ORION INITIATIVE] do something", task(), Scope.NEW, 20L))
    }

    @Test fun correctionsAreCappedAtFive() {
        var l = Ledger(ask, emptyList(), 1L)
        repeat(8) { l = OrionObjectiveLedger.update(l, "I said no $it", Read(Kind.CORRECTION, 0.2, false), Scope.CONTINUE, 2L + it) }
        assertEquals(5, l.corrections.size)
        assertEquals("I said no 7", l.corrections.last())
    }

    @Test fun theLedgerSurvivesJson() {
        val l = Ledger(ask, listOf("a", "b"), 99L)
        assertEquals(l, OrionObjectiveLedger.fromJson(OrionObjectiveLedger.toJson(l)))
    }

    @Test fun anEmptyLedgerSaysNothing() = assertEquals("", OrionObjectiveLedger.block(OrionObjectiveLedger.EMPTY))
}

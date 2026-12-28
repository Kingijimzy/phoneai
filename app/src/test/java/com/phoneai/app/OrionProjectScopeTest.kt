package com.phoneai.app

import com.phoneai.app.OrionProjectScope.Scope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionProjectScopeTest {
    private val tok: (String) -> Set<String> = { s -> s.lowercase().split(Regex("[^a-z0-9]+")).filter { it.length > 3 }.toSet() }
    private val open = listOf("Witcher game upgrade: finish combat and inventory screens")

    @Test fun aNewBuildWithAnArticleIsANewProjectEvenWithAnOldOneOpen() =
        assertEquals(Scope.NEW, OrionProjectScope.decide("build a weather dashboard for my phone", open, tok))

    @Test fun fromScratchIsAlwaysNew() =
        assertEquals(Scope.NEW, OrionProjectScope.decide("start from scratch, not the old one", open, tok))

    @Test fun upgradingTheNamedProjectContinues() =
        assertEquals(Scope.CONTINUE, OrionProjectScope.decide("upgrade the witcher game combat", open, tok))

    @Test fun continueMeansContinue() =
        assertEquals(Scope.CONTINUE, OrionProjectScope.decide("continue", open, tok))

    @Test fun askingWhatHappenedIsAnAnswerNotAJob() =
        assertEquals(Scope.ANSWER, OrionProjectScope.decide("what did you just do", open, tok))

    @Test fun anAmbiguousLineWithOpenWorkIsUnclearAndWithoutOpenWorkIsNone() {
        assertEquals(Scope.UNCLEAR, OrionProjectScope.decide("how about the colours", open, tok))
        assertEquals(Scope.NONE, OrionProjectScope.decide("how about the colours", emptyList(), tok))
    }

    @Test fun newScopeWithholdsTheOldProjectAndSaysSo() {
        assertTrue(OrionProjectScope.hidesOldProject(Scope.NEW))
        assertTrue(OrionProjectScope.block(Scope.NEW, open).contains("NEW project"))
        assertTrue(OrionProjectScope.block(Scope.CONTINUE, open).contains("Witcher"))
    }
}

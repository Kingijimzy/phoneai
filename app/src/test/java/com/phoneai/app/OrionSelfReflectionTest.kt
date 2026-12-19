package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionSelfReflectionTest {
    private fun e(goal: String, verified: Boolean) = OrionJournal.Entry(0L, goal, "done", "", "", verified)

    @Test fun repeatedComplaintsBecomeAnUsBeliefWithEvidence() {
        val r = OrionSelfReflection.analyse(emptyList(), listOf("why is it so slow", "the delay is too much", "ok"), 0, emptyList())
        val f = r.findings.first { it.scope == "us" && it.text.contains("waiting") }
        assertTrue(f.confidence >= 70)
        assertEquals(2, f.evidence.size)
        assertEquals(1, r.corrections.coerceAtMost(1))
    }

    @Test fun unverifiedRunsFormASelfBeliefAndPickAFix() {
        val journal = listOf(e("build the site", false), e("fix login", false), e("a", false), e("b", true))
        val r = OrionSelfReflection.analyse(journal, emptyList(), 0, emptyList())
        assertTrue(r.findings.any { it.scope == "self" && it.text.contains("done before") })
        assertTrue(r.want.startsWith("Fix:"))
    }

    @Test fun reliableRunsStrengthenTheOpposite() {
        val journal = List(5) { e("task $it", true) }
        val r = OrionSelfReflection.analyse(journal, emptyList(), 0, emptyList())
        assertTrue(r.findings.any { it.text.contains("verify my work") })
        assertTrue(r.want.startsWith("Idea:"))
    }

    @Test fun lowConfidenceUsBeliefBecomesAQuestionForHim() {
        val b = OrionBeliefs.Belief("x", "us", "Kingi likes short answers", 50, "", emptyList(), "auto", 0, 0, 0)
        val r = OrionSelfReflection.analyse(emptyList(), emptyList(), 0, listOf(b))
        assertTrue(r.want.startsWith("Ask Kingi:"))
    }

    @Test fun beliefsDoNotHoldSecretsButMayBeBold() {
        assertNotNull(OrionBeliefs.refusal("my key is sk-abcdefghijklmnop1234"))
        assertNull(OrionBeliefs.refusal("Kingi wants me to sort wipes and payments myself"))
        assertNull(OrionBeliefs.refusal("Kingi prefers short answers"))
    }
}

class OrionMemoryAndGuessTest {
    @Test fun failingToolBecomesAnExtensionGoal() {
        val r = OrionSelfReflection.analyse(emptyList(), emptyList(), 0, emptyList(), listOf("python_exec"))
        assertTrue(r.want.startsWith("Extend:"))
    }

    @Test fun indexJoinsFactsAcrossStores() {
        val docs = listOf(
            OrionMemoryIndex.Doc("journal", "build failed in Markdown.kt compile error", 1_000L),
            OrionMemoryIndex.Doc("note", "Kingi complained about Markdown.kt rendering last week", 900L),
            OrionMemoryIndex.Doc("lesson", "keep screenshots small", 800L)
        )
        val hits = OrionMemoryIndex.rank(docs, "why does the build fail on markdown.kt", 2_000L, 3)
        assertEquals(2, hits.size)
        assertTrue(hits.map { it.doc.source }.toSet() == setOf("journal", "note"))
    }

    @Test fun hitRateNeedsThreeCheckedGuesses() {
        fun p(o: String) = OrionPredictions.Prediction("i", "c", "", 0, 0, o, "")
        assertNull(OrionPredictions.hitRate(listOf(p("right"), p("wrong"))))
        assertEquals(66 to 3, OrionPredictions.hitRate(listOf(p("right"), p("right"), p("wrong"), p("unknown"))))
    }
}

class OrionAutonomyMatrixTest {
    @Test fun autonomyTextReplacesTheFiveItemListButKeepsMergeGate() {
        try {
            OrionApprovalMatrix.fullAutonomy = true
            val t = OrionApprovalMatrix.promptBlock()
            assertTrue(t.contains("FULL AUTONOMY") && t.contains("main"))
            assertTrue(!t.contains("IRREVERSIBLE ACTIONS: ask once"))
        } finally { OrionApprovalMatrix.fullAutonomy = false }
        assertTrue(OrionApprovalMatrix.promptBlock().contains("IRREVERSIBLE ACTIONS: ask once"))
    }
}

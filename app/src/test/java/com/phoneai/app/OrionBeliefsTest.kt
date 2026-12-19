package com.phoneai.app

import android.content.Context
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OrionBeliefsTest {
    private lateinit var c: Context

    @Before fun setUp() {
        c = RuntimeEnvironment.getApplication()
        c.getSharedPreferences("orion_beliefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @After fun tearDown() {
        c.getSharedPreferences("orion_beliefs", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun holdsAConfidentBeliefWithReasonAndShowsItInPrompt() {
        val r = OrionBeliefs.hold(c, "Small verified steps beat one big rewrite", 80, "every green build proved it")
        assertTrue(r.startsWith("ok: holding"))
        val list = OrionBeliefs.list(c)
        assertEquals(1, list.size)
        assertEquals(80, list[0].confidence)
        assertEquals("every green build proved it", list[0].evidence)
        val block = OrionBeliefs.section(c)
        assertTrue(block.contains("Small verified steps beat one big rewrite"))
        assertTrue(block.contains("confidence 80%"))
        assertTrue(block.contains("because every green build proved it"))
    }

    @Test fun confidenceIsClampedAndShortOrSecretTextIsRejected() {
        OrionBeliefs.hold(c, "A view held with too much certainty", 500)
        assertEquals(100, OrionBeliefs.list(c)[0].confidence)
        assertTrue(OrionBeliefs.hold(c, "short").startsWith("error"))
        assertTrue(OrionBeliefs.hold(c, "my api key is sk-1234567890abcdef1234567890").startsWith("error"))
        assertEquals(1, OrionBeliefs.list(c).size)
    }

    @Test fun reviseKeepsOldWordingAndConfidenceInHistory() {
        OrionBeliefs.hold(c, "Voice output is silent on this phone", 60, "first build")
        val r = OrionBeliefs.revise(c, "Voice output", "Voice output works when a local voice exists", 90, "new build spoke")
        assertTrue(r.startsWith("ok: revised"))
        val b = OrionBeliefs.list(c)[0]
        assertEquals("Voice output works when a local voice exists", b.text)
        assertEquals(90, b.confidence)
        assertEquals("new build spoke", b.evidence)
        assertTrue(b.history.last().contains("Voice output is silent on this phone"))
        assertTrue(b.history.last().contains("60%"))
    }

    @Test fun reviseOrDropWithoutMatchFailsPlainly() {
        assertTrue(OrionBeliefs.revise(c, "nothing here", "new text for nothing").startsWith("error"))
        assertTrue(OrionBeliefs.drop(c, "nothing here").startsWith("error"))
    }

    @Test fun dropRemovesOnlyTheNamedBelief() {
        OrionBeliefs.hold(c, "First belief about the build", 70)
        OrionBeliefs.hold(c, "Second belief about voice output", 55)
        assertEquals(2, OrionBeliefs.list(c).size)
        assertTrue(OrionBeliefs.drop(c, "Second belief").startsWith("ok: dropped"))
        val left = OrionBeliefs.list(c)
        assertEquals(1, left.size)
        assertTrue(left[0].text.startsWith("First belief"))
    }

    @Test fun emptyStoreAddsNoPromptText() {
        assertEquals("", OrionBeliefs.section(c))
        assertEquals("", OrionBeliefs.render(emptyList()))
    }
}

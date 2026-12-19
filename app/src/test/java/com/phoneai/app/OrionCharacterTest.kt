package com.phoneai.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionCharacterTest {
    @Test fun wordsDecideTheReaction() {
        assertEquals("laugh", OrionCharacterMind.read("haha okay that is funny").motion)
        assertEquals("celebrate", OrionCharacterMind.read("Build passed! Everything works now!!").motion)
        assertEquals("shrug", OrionCharacterMind.read("The upload failed because access was denied").motion)
        assertEquals("wave", OrionCharacterMind.read("Hello Kingi").motion)
        assertEquals("think", OrionCharacterMind.read("hmm, maybe the second route").motion)
        assertNull(OrionCharacterMind.read("The file is in the downloads folder.").motion)
    }

    @Test fun directionPointsTowardTheTargetAndNormalises() {
        val (x, y) = OrionAppearance.direction(-300f, -300f)
        assertEquals(-1f, x, 0.001f); assertEquals(1f, y, 0.001f)
        val (x2, y2) = OrionAppearance.direction(200f, 0f)
        assertEquals(1f, x2, 0.001f); assertEquals(0f, y2, 0.001f)
        assertEquals(0.35f, OrionAppearance.direction(0f, 0f).second, 0.001f)
    }

    @Test fun sizeAndPlaceStayOnScreen() {
        assertEquals(48, OrionAppearance.clampWidth(10)); assertEquals(800, OrionAppearance.clampWidth(9000))
        assertEquals(0.05f, OrionAppearance.clampFraction(-2f), 0.0001f)
    }

    @Test fun authoredMotionsAreValidated() {
        val ok = JSONObject("""{"duration":2,"tracks":{"head":[[0,0,0,0],[1,10,0,0]]}}""")
        assertNull(OrionCharacterBus.clipError("tiny_nod", ok))
        assertNotNull(OrionCharacterBus.clipError("dance", ok))
        assertNotNull(OrionCharacterBus.clipError("Bad Name", ok))
        assertNotNull(OrionCharacterBus.clipError("slow", JSONObject("""{"duration":900,"tracks":{"head":[[0,0,0,0]]}}""")))
        assertNotNull(OrionCharacterBus.clipError("badkey", JSONObject("""{"duration":2,"tracks":{"head":[[0,1]]}}""")))
    }

    @Test fun shapesBecomeStrokesAndBadInputIsRefused() {
        val c = OrionSketch.circle(0.5f, 0.5f, 0.1f)
        assertEquals(c.first().first, c.last().first, 0.001f)
        assertEquals(5, OrionSketch.arrow(0.1f, 0.1f, 0.5f, 0.5f).size)
        assertNotNull(OrionSketch.draw(JSONArray(), 5000L))
        assertNotNull(OrionSketch.draw(JSONArray("""[{"type":"blob"}]"""), 5000L))
    }

    @Test fun revealRunsStrokeByStrokeThenFades() {
        val s = OrionSketch.Stroke(listOf(0f to 0f, 1f to 1f), 0xFFFFFFFF, 4f)
        val r = OrionSketch.Result(listOf(s, s), emptyList(), 1000L, 3000L)
        assertEquals(0f, OrionSketch.reveal(r, 0, 1000L), 0.001f)
        assertEquals(1f, OrionSketch.reveal(r, 0, 2500L), 0.001f)
        assertTrue(OrionSketch.reveal(r, 1, 1700L) < 1f)
        assertEquals(1f, OrionSketch.alpha(r, 2000L), 0.001f)
        assertEquals(0f, OrionSketch.alpha(r, 90_000L), 0.001f)
    }

    @Test fun modelFileChecks() {
        val glb = "glTF".toByteArray(Charsets.ISO_8859_1) + ByteArray(8)
        assertEquals(null, OrionAppearance.modelError(glb, 5_000_000L))
        assertTrue(OrionAppearance.modelError(glb, 100L)!!.contains("too small"))
        assertTrue(OrionAppearance.modelError(glb, 80L * 1024 * 1024)!!.contains("60 MB"))
        assertTrue(OrionAppearance.modelError("PK\u0003\u0004".toByteArray(Charsets.ISO_8859_1) + ByteArray(8), 5_000_000L)!!.contains("not a .vrm"))
    }

    @Test fun systemOverlayShowsOnlyWhenOrionIsClosed() {
        assertTrue(OrionSystemOverlay.shouldShow(true, true, false))
        assertTrue(!OrionSystemOverlay.shouldShow(true, true, true))
        assertTrue(!OrionSystemOverlay.shouldShow(false, true, false))
        assertTrue(!OrionSystemOverlay.shouldShow(true, false, false))
    }

    @Test fun overlayWindowStaysOnScreen() {
        assertEquals(0 to 0, OrionSystemOverlay.topLeft(0.05f, 0.05f, 400, 500, 1080, 2400))
        assertEquals(680 to 1900, OrionSystemOverlay.topLeft(0.95f, 0.95f, 400, 500, 1080, 2400))
        assertEquals(340 to 950, OrionSystemOverlay.topLeft(0.5f, 0.5f, 400, 500, 1080, 2400))
    }

    @Test fun sizeAndFramingNeverCropHerAndCapAtTheScreen() {
        assertEquals(1080, OrionAppearance.widthPx(800, 2.75f, 1080))
        assertEquals(132, OrionAppearance.widthPx(48, 2.75f, 1080))
        assertTrue(OrionAppearance.aspect("full") > OrionAppearance.aspect("bust"))
        assertEquals(1.0f, OrionAppearance.aspect("face"), 0.001f)
    }

    @Test fun directorKeepsOnlyKnownMotionsAndMoods() {
        val p = OrionCharacterDirector.parse("sure! {\"mood\":\"Joyful\",\"steps\":[{\"play\":\"laugh\",\"seconds\":9},{\"play\":\"moonwalk\",\"seconds\":2},{\"play\":\"nod\"}]} done")!!
        assertEquals("joyful", p.getString("mood"))
        val steps = p.getJSONArray("steps")
        assertEquals(2, steps.length())
        assertEquals(5.0, steps.getJSONObject(0).getDouble("seconds"), 0.001)
        assertEquals("nod", steps.getJSONObject(1).getString("play"))
        assertEquals(null, OrionCharacterDirector.parse("no json here"))
        assertEquals(null, OrionCharacterDirector.parse("{\"mood\":\"happy\",\"steps\":[{\"play\":\"moonwalk\"}]}"))
        assertEquals("neutral", OrionCharacterDirector.parse("{\"mood\":\"furious\",\"steps\":[{\"play\":\"sway\"}]}")!!.getString("mood"))
    }
}

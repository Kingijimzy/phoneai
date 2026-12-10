package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionTokenIntakeTest {
    private val hf = "hf_" + "A".repeat(34)

    @Test fun findsAndRedactsHuggingFaceKey() {
        val text = "use this token $hf please"
        val found = OrionTokenIntake.find(text)
        assertEquals(1, found.size)
        assertEquals("huggingface", found[0].providerId)
        val clean = OrionTokenIntake.redact(text, found)
        assertFalse(clean.contains(hf))
        assertTrue(clean.contains("Hugging Face key saved to vault"))
    }

    @Test fun ordinaryTextIsUntouched() {
        assertTrue(OrionTokenIntake.find("my hf_ model is fine and gsk_short").isEmpty())
    }

    @Test fun hfImageReplyLocation() {
        assertEquals("https://x/y.png", OrionHfImage.locate("""{"images":[{"url":"https://x/y.png"}]}"""))
        assertEquals("base64:QUJD", OrionHfImage.locate("""{"data":[{"b64_json":"QUJD"}]}"""))
        assertEquals("base64:QUJD", OrionHfImage.locate("""{"artifacts":[{"base64":"QUJD","finishReason":"SUCCESS"}]}"""))
        assertNull(OrionHfImage.locate("""{"error":"x"}"""))
        assertNull(OrionHfImage.locate("not json"))
    }

    @Test fun dimsAreMultiplesOfEight() {
        assertEquals(1024 to 1024, OrionHfImage.dims("1024x1024"))
        assertEquals(1536 to 256, OrionHfImage.dims("9000x10"))
        assertEquals(1024 to 1024, OrionHfImage.dims("bad"))
    }
}

package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Test

class OrionLinkFormatTest {
    private fun urls(s: String): List<String> {
        val f = formatOrionMarkdown(s)
        return f.getStringAnnotations("URL", 0, f.length).map { it.item }
    }

    @Test fun bareUrlIsTappableAndKeepsTrailingPeriodOutOfTheLink() {
        val f = formatOrionMarkdown("Open https://example.com/a.")
        assertEquals(listOf("https://example.com/a"), f.getStringAnnotations("URL", 0, f.length).map { it.item })
        assertEquals("Open https://example.com/a.", f.text)
    }

    @Test fun loopbackWithoutSchemeBecomesAnHttpLink() {
        assertEquals(listOf("http://127.0.0.1:8080/"), urls("Preview at 127.0.0.1:8080/ now"))
        assertEquals(listOf("http://localhost:3000"), urls("try localhost:3000"))
    }

    @Test fun markdownLinkStillWorks() =
        assertEquals(listOf("https://a.dev/x"), urls("[docs](https://a.dev/x)"))

    @Test fun plainTextHasNoLinks() = assertEquals(emptyList<String>(), urls("ratio 1:2 and v1.2.3"))
}

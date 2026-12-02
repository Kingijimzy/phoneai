package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionLookTest {
    private val loaders = linkedMapOf<String, () -> String>(
        "world" to { "battery 80" }, "watcher" to { "last tick 2m ago" }, "failures" to { error("boom") }, "team" to { "" }
    )

    @Test fun allRendersEveryPart() {
        val t = OrionLook.render("all", loaders)
        assertTrue(t.contains("## world") && t.contains("battery 80") && t.contains("## team"))
    }

    @Test fun picksNamedPartsOnly() {
        val t = OrionLook.render("watcher, world", loaders)
        assertTrue(t.contains("## watcher") && t.contains("## world"))
        assertFalse(t.contains("## team"))
    }

    @Test fun aFailingPartDoesNotSinkTheView() {
        val t = OrionLook.render("all", loaders)
        assertTrue(t.contains("IllegalStateException while reading failures"))
        assertTrue(t.contains("(nothing recorded)"))
    }

    @Test fun unknownNameShowsTheMenu() =
        assertTrue(OrionLook.render("zzz", loaders).startsWith("orion_look parts: world"))

    @Test fun toolIsRegisteredAndRouted() {
        assertTrue(ToolRegistry.find("orion_look") != null)
        assertTrue(OrionCapabilityAdapters.route("orion_look") != null)
    }
}

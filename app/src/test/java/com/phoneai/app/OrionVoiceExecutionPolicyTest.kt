package com.phoneai.app

import org.junit.Assert.*
import org.junit.Test

class OrionVoiceExecutionPolicyTest {
    @Test fun actionableVoiceRequestsUseTheSharedCommandPath() {
        assertTrue(OrionVoiceExecutionPolicy.shouldRouteToCommand("Open WhatsApp", emptyList(), ""))
        assertTrue(OrionVoiceExecutionPolicy.shouldRouteToCommand("Research the latest EURUSD news", emptyList(), ""))
        assertTrue(OrionVoiceExecutionPolicy.shouldRouteToCommand("Remember this decision: use the central task lifecycle", emptyList(), ""))
    }

    @Test fun ordinaryVoiceConversationStaysOnTheLowCostConversationPath() {
        assertFalse(OrionVoiceExecutionPolicy.shouldRouteToCommand("What makes a good conversation?", emptyList(), ""))
        assertFalse(OrionVoiceExecutionPolicy.shouldRouteToCommand("Tell me a short story", emptyList(), ""))
    }

    @Test fun whenToolsAreReachableEverySpokenTurnGoesToTheOneBrain() {
        assertTrue(OrionVoiceExecutionPolicy.shouldRouteToCommand("could you sort out my afternoon", emptyList(), "", toolsAvailable = true))
        assertTrue(OrionVoiceExecutionPolicy.shouldRouteToCommand("how are you", emptyList(), "", toolsAvailable = true))
    }

    @Test fun contextualVoiceFollowUpsContinueTheExistingObjective() {
        val turns = listOf(
            "user" to "Investigate the PhoneAI integration and repair the central task lifecycle",
            "assistant" to "I found the integration gaps."
        )
        assertTrue(OrionVoiceExecutionPolicy.shouldRouteToCommand("Continue", turns, ""))
        assertTrue(OrionVoiceExecutionPolicy.shouldRouteToCommand("Fix that", turns, ""))
    }

    @Test fun voiceRoutingDoesNotGrantPermissionOrBypassTheDispatchPolicy() {
        // Voice routes through the same dispatcher and inherits exact-operation owner approval.
        assertTrue(OrionVoiceExecutionPolicy.shouldRouteToCommand("Send this message to Amma", emptyList(), ""))
        assertEquals(ToolAccess.WRITE, ToolRegistry.access("telegram_send"))
        assertEquals("messaging", AgentPolicy.packForTool("telegram_send"))
        assertTrue(AgentHooks.requiresConfirmation("delete_file", org.json.JSONObject().put("path", "/sdcard/a.txt")))
    }

}

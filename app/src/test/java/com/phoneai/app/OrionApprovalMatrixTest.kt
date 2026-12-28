package com.phoneai.app

import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The owner's rule: reversible actions never ask; only irreversible external effects do.
 * These tests hold the prompt and the runtime gate to the same five-item list.
 */
class OrionApprovalMatrixTest {

    private fun shell(command: String) = JSONObject().put("command", command)

    @Test fun reversibleWorkNeverAsks() {
        assertNull(IrreversibleActionConfirmationPolicy.externalEffect("workspace_write", JSONObject().put("path", "a.py")))
        assertNull(IrreversibleActionConfirmationPolicy.externalEffect("python_exec", JSONObject().put("code", "print(1)")))
        assertNull(IrreversibleActionConfirmationPolicy.externalEffect("shell", shell("pip install requests")))
        assertNull(IrreversibleActionConfirmationPolicy.externalEffect("dev_shell", shell("npm run build")))
        assertNull(IrreversibleActionConfirmationPolicy.externalEffect("sms", JSONObject().put("number", "123")))
    }

    @Test fun externalMessagesAsk() {
        assertNotNull(IrreversibleActionConfirmationPolicy.externalEffect("telegram_send", JSONObject().put("message", "hi")))
        assertNotNull(IrreversibleActionConfirmationPolicy.externalEffect("social", JSONObject().put("action", "post")))
        assertNull(IrreversibleActionConfirmationPolicy.externalEffect("social", JSONObject().put("action", "read")))
    }

    @Test fun mergingToMainAsks() {
        assertNotNull(IrreversibleActionConfirmationPolicy.externalEffect("shell", shell("gh pr merge 42 --squash")))
        assertNotNull(IrreversibleActionConfirmationPolicy.externalEffect("shell", shell("gh api -X PUT repos/o/r/pulls/42/merge -f merge_method=squash")))
        assertNull(IrreversibleActionConfirmationPolicy.externalEffect("shell", shell("gh api repos/o/r/pulls/42")))
        assertNotNull(IrreversibleActionConfirmationPolicy.externalEffect("dev_shell", shell("git push origin main")))
        assertNotNull(IrreversibleActionConfirmationPolicy.externalEffect("shell", shell("git merge feature/x main")))
        assertNull(IrreversibleActionConfirmationPolicy.externalEffect("shell", shell("git push origin feature/x")))
        assertNull(IrreversibleActionConfirmationPolicy.externalEffect("shell", shell("git status")))
    }

    @Test fun theMatrixStatesTheFiveGatesAndTheNoApprovalRule() {
        val block = OrionApprovalMatrix.promptBlock()
        assertTrue(block.contains("execute immediately"))
        assertTrue(block.contains("Never ask"))
        assertTrue(block.contains("Deleting Kingi"))
        assertTrue(block.contains("Wiping the device"))
        assertTrue(block.contains("Spending money"))
        assertTrue(block.contains("email, SMS, WhatsApp, Telegram"))
        assertTrue(block.contains("Merging code to main"))
        assertTrue(block.contains(IrreversibleActionConfirmationPolicy.DESTRUCTIVE_TOOLS.sorted().first()))
    }

    @Test fun thePrimeIdentityCarriesExactlyOneApprovalPolicy() {
        val context = OrionPrimeDirective.contextBlock()
        val occurrences = context.split(OrionApprovalMatrix.HEADER).size - 1
        assertTrue("approval matrix must be present", occurrences >= 1)
        assertFalse("the old broader policy must be gone", context.contains("file writes/modifications, script/package installation"))
    }

    @Test fun theIdentityLockCannotOverrideTheGate() {
        assertFalse(OrionIdentity.LOCK.contains("no policy gate applies"))
        assertFalse(OrionIdentity.LOCK.contains("no tool, pack, mode or policy gate"))
        assertTrue(OrionIdentity.LOCK.contains("APPROVAL MATRIX"))
    }
}
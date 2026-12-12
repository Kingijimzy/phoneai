package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionSovereignGuardTest {

    @Test
    fun ordinaryWorkIsNeverHeld() {
        val allowed = listOf(
            "ls -la /sdcard",
            "git status",
            "git push origin p3/sovereignty",
            "git commit -m 'upgrade'",
            "cat /proc/cpuinfo",
            "pm list packages",
            "python3 -c 'print(1)'",
            "gh pr create --fill",
            "git push --force-with-lease origin p3/sovereignty",
            // Syncing a feature branch from main is local and reversible: it is not a merge *to* main.
            "git merge main",
            "git merge origin/main --no-edit"
        )
        for (c in allowed) {
            assertTrue("should be allowed: $c", OrionSovereignGuard.judgeShell(c).allowed)
        }
    }

    @Test
    fun puttingCommitsOnMainIsHeld() {
        assertEquals(
            OrionSovereignGuard.Irreversible.MERGE_TO_MAIN,
            OrionSovereignGuard.judgeShell("gh pr merge 483 --squash").reason
        )
        assertEquals(
            OrionSovereignGuard.Irreversible.MERGE_TO_MAIN,
            OrionSovereignGuard.judgeShell("curl -X PUT https://api.github.com/repos/a/b/pulls/1/merge").reason
        )
        assertEquals(
            OrionSovereignGuard.Irreversible.MERGE_TO_MAIN,
            OrionSovereignGuard.judgeShell("git push origin main").reason
        )
        assertEquals(
            OrionSovereignGuard.Irreversible.MERGE_TO_MAIN,
            OrionSovereignGuard.judgeShell("git push -u origin HEAD:main").reason
        )
        // A branch whose name merely starts with "main" is not main.
        assertTrue(OrionSovereignGuard.judgeShell("git push origin main-feature").allowed)
    }

    @Test
    fun rewritingProtectedHistoryIsHeld() {
        assertEquals(
            OrionSovereignGuard.Irreversible.DESTRUCTIVE_GIT,
            OrionSovereignGuard.judgeShell("git push --force origin main").reason
        )
        assertEquals(
            OrionSovereignGuard.Irreversible.DESTRUCTIVE_GIT,
            OrionSovereignGuard.judgeShell("gh repo delete Kingijimzy/phoneai --yes").reason
        )
    }

    @Test
    fun deviceWipeIsHeld() {
        assertEquals(
            OrionSovereignGuard.Irreversible.WIPE_DEVICE,
            OrionSovereignGuard.judgeShell("pm clear com.phoneai.app").reason
        )
        assertEquals(
            OrionSovereignGuard.Irreversible.WIPE_DEVICE,
            OrionSovereignGuard.judgeShell("rm -rf /").reason
        )
        assertTrue("a normal rm is reversible enough to just run", OrionSovereignGuard.judgeShell("rm -rf build/").allowed)
    }

    @Test
    fun moneyAndOutboundMessagesAreHeld() {
        assertEquals(
            OrionSovereignGuard.Irreversible.SPEND_MONEY,
            OrionSovereignGuard.judgeShell("curl -d '{}' https://api.bybit.com/v5/order/place_order").reason
        )
        assertEquals(
            OrionSovereignGuard.Irreversible.MESSAGE_A_HUMAN,
            OrionSovereignGuard.judgeShell("am start -a android.intent.action.SEND -t text/plain").reason
        )
    }

    @Test
    fun wordingCannotTriggerOrEvadeIt() {
        // The gate must read the operation, never the request. A message that merely talks about merging is not
        // a merge, and a merge hidden behind aliases is still a merge.
        assertTrue(OrionSovereignGuard.judgeShell("echo 'remember: never gh pr merge to main'").allowed)
        assertFalse(OrionSovereignGuard.judgeShell("cd /root/pa && gh pr merge 486").allowed)
    }

    @Test
    fun quotedPayloadsAreStillJudged() {
        // sh -c actually runs its argument, so quoting must not hide the operation.
        assertFalse(OrionSovereignGuard.judgeShell("sh -c \"gh pr merge 486 --squash\"").allowed)
        assertFalse(OrionSovereignGuard.judgeShell("bash -lc 'git push --force origin main'").allowed)
        // But a harmless quoted string stays harmless.
        assertTrue(OrionSovereignGuard.judgeShell("sh -c \"echo hello\"").allowed)
    }

    @Test
    fun strippingQuotesLeavesTheCommandIntact() {
        assertEquals("echo  ", OrionSovereignGuard.stripQuoted("echo 'a b c' "))
        assertEquals("", OrionSovereignGuard.stripQuoted("''"))
        assertEquals("git status", OrionSovereignGuard.stripQuoted("git status"))
    }

    @Test
    fun deletionsInsideTheWorkspaceAreFree() {
        assertTrue(OrionSovereignGuard.judgeDelete("/root/pa/build/tmp", recursive = true).allowed)
        assertTrue(OrionSovereignGuard.judgeDelete("/data/local/tmp/x", recursive = false).allowed)
        assertEquals(
            OrionSovereignGuard.Irreversible.DELETE_OUTSIDE_WORKSPACE,
            OrionSovereignGuard.judgeDelete("/data/data", recursive = true).reason
        )
    }

    @Test
    fun explainNamesTheUndoThatDoesNotExist() {
        val d = OrionSovereignGuard.judgeShell("gh pr merge 1")
        val text = OrionSovereignGuard.explain(d)
        assertTrue(text.contains("merging to main"))
        assertTrue(text.contains("everything else he does on his own"))
    }
}

package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The guard exists to hold the handful of steps that cannot be undone. It must never be the thing that stops Orion
 * growing: building, installing, editing itself, pushing branches, opening PRs. That was the owner's specific worry,
 * so it is asserted here as a list rather than argued in a comment.
 *
 * A hold asks the owner and runs on a yes, so including one step too many costs a single prompt. Excluding one too few
 * costs an irreversible act. That asymmetry is why this file is generous about what may pass and why the held list is
 * short and explicit.
 */
class OrionSelfExpansionTest {

    @Test
    fun editingAndBuildingItselfIsNeverHeld() {
        val growing = listOf(
            "gradle assembleDebug",
            "./gradlew :app:testDebugUnitTest --no-daemon",
            "./gradlew clean assembleRelease",
            "kotlinc -d out src/Main.kt",
            "sed -i 's/old/new/' app/src/main/java/com/phoneai/app/OrionSelfEdit.kt",
            "cp -r app/src/main app/src/main.bak",
            "rm -rf build/",
            "rm -f app/build/outputs/apk/debug/app-debug.apk",
            "mkdir -p app/src/main/java/com/phoneai/app/newpkg",
            "chmod +x scripts/verify.sh",
            "git checkout -b p3/growth",
            "git add -A",
            "git commit -m 'expand myself'",
            "git fetch upstream",
            "git merge main",
            "git rebase origin/main",
            "git stash pop",
            "git diff HEAD~1 --stat"
        )
        for (c in growing) assertTrue("self-edit must not be held: $c", OrionSovereignGuard.judgeShell(c).allowed)
    }

    @Test
    fun shippingItsOwnWorkIsNeverHeld() {
        val shipping = listOf(
            "git push origin p3/growth",
            "git push -u origin p3/growth",
            "git push --force-with-lease origin p3/growth",
            "git push origin HEAD:p3/growth",
            "gh pr create --fill --base main",
            "gh pr create --title 'x' --body 'y' --base main",
            "gh pr view 487",
            "gh pr checks 487",
            "gh api repos/Kingijimzy/phoneai/pulls/487",
            "git tag v1.2.3",
            "git push origin p3/growth --tags"
        )
        for (c in shipping) assertTrue("shipping a branch must not be held: $c", OrionSovereignGuard.judgeShell(c).allowed)
    }

    @Test
    fun installingToolsToGrowWithIsNeverHeld() {
        val installing = listOf(
            "apt-get install -y shellcheck",
            "apk add --no-cache git curl",
            "pip install --user requests",
            "npm install -g typescript",
            "cargo build --release",
            "go build ./...",
            "curl -sL https://example.com/tool.tar.gz -o /data/local/tmp/tool.tar.gz",
            "git clone https://github.com/Kingijimzy/phoneai.git /data/local/tmp/pa",
            "python3 /data/local/tmp/mytool.py",
            "python3 -c 'import json; print(json.dumps({}))'",
            "tar xzf /data/local/tmp/tool.tar.gz -C /data/local/tmp"
        )
        for (c in installing) assertTrue("installing a tool must not be held: $c", OrionSovereignGuard.judgeShell(c).allowed)
    }

    @Test
    fun readingAndProbingThePhoneIsNeverHeld() {
        val probing = listOf(
            "pm list packages",
            "dumpsys battery",
            "dumpsys activity activities",
            "getprop ro.build.version.sdk",
            "ls -la /data/data/com.phoneai.app/files",
            "cat /proc/cpuinfo",
            "settings put global window_animation_scale 0",
            "am force-stop com.phoneai.app",
            "am start -n com.phoneai.app/.MainActivity",
            "svc power stayon true",
            "input keyevent 26",
            "su -c 'ls /data/data'",
            "su -c 'getprop ro.product.model'",
            "kill -9 12345",
            "pkill -f orion_worker"
        )
        for (c in probing) assertTrue("probing must not be held: $c", OrionSovereignGuard.judgeShell(c).allowed)
    }

    @Test
    fun theOnlyHeldStepsAreTheOnesWithNoUndo() {
        val held = listOf(
            "gh pr merge 487 --squash" to OrionSovereignGuard.Irreversible.MERGE_TO_MAIN,
            "git push origin main" to OrionSovereignGuard.Irreversible.MERGE_TO_MAIN,
            "git push origin HEAD:main" to OrionSovereignGuard.Irreversible.MERGE_TO_MAIN,
            "git push --force origin main" to OrionSovereignGuard.Irreversible.DESTRUCTIVE_GIT,
            "git branch -D main" to OrionSovereignGuard.Irreversible.DESTRUCTIVE_GIT,
            "gh repo delete Kingijimzy/phoneai --yes" to OrionSovereignGuard.Irreversible.DESTRUCTIVE_GIT,
            "git push --mirror origin" to OrionSovereignGuard.Irreversible.DESTRUCTIVE_GIT,
            // --all lands main without naming it, and su -c is a way to run a held command from inside a shell string.
            "git push --all origin" to OrionSovereignGuard.Irreversible.MERGE_TO_MAIN,
            "su -c 'git push origin main'" to OrionSovereignGuard.Irreversible.MERGE_TO_MAIN,
            "eval 'gh pr merge 487'" to OrionSovereignGuard.Irreversible.MERGE_TO_MAIN,
            "pm clear com.phoneai.app" to OrionSovereignGuard.Irreversible.WIPE_DEVICE,
            "rm -rf /" to OrionSovereignGuard.Irreversible.WIPE_DEVICE,
            "curl -d '{}' https://api.bybit.com/v5/order/place_order" to OrionSovereignGuard.Irreversible.SPEND_MONEY,
            "am start -a android.intent.action.SEND -t text/plain" to OrionSovereignGuard.Irreversible.MESSAGE_A_HUMAN
        )
        for ((c, why) in held) {
            val d = OrionSovereignGuard.judgeShell(c)
            assertTrue("must be held: $c", !d.allowed)
            assertEquals("wrong reason for: $c", why, d.reason)
        }
        // Every held step is askable, which is what keeps a hold from being a wall.
        assertEquals(6, OrionSovereignGuard.Irreversible.values().size)
    }

    @Test
    fun howTheCommandIsWrittenDoesNotChangeTheVerdict() {
        // Judging lowercases the command, so every pattern must be lowercase too. That mistake has now been made twice
        // (SEND, then branch -D), each time leaving a held step silently free, so it is pinned as an invariant.
        assertEquals(
            OrionSovereignGuard.Irreversible.MERGE_TO_MAIN,
            OrionSovereignGuard.judgeShell("GIT PUSH ORIGIN MAIN").reason
        )
        assertEquals(
            OrionSovereignGuard.Irreversible.MERGE_TO_MAIN,
            OrionSovereignGuard.judgeShell("Gh Pr Merge 487").reason
        )
        assertEquals(
            OrionSovereignGuard.Irreversible.DESTRUCTIVE_GIT,
            OrionSovereignGuard.judgeShell("git BRANCH -D main").reason
        )
        assertEquals(
            OrionSovereignGuard.Irreversible.DESTRUCTIVE_GIT,
            OrionSovereignGuard.judgeShell("git branch --DELETE main").reason
        )
        assertEquals(
            OrionSovereignGuard.Irreversible.WIPE_DEVICE,
            OrionSovereignGuard.judgeShell("PM CLEAR com.phoneai.app").reason
        )
        assertEquals(
            OrionSovereignGuard.Irreversible.MESSAGE_A_HUMAN,
            OrionSovereignGuard.judgeShell("AM START -a android.intent.action.SEND").reason
        )
        // And the inverse: shouting a harmless command must not trip anything.
        assertTrue(OrionSovereignGuard.judgeShell("GIT PUSH ORIGIN P3/GROWTH").allowed)
        assertTrue(OrionSovereignGuard.judgeShell("GIT MERGE MAIN").allowed)
    }

    @Test
    fun aHoldCanAlwaysBeApprovedByTheOwner() {
        // The guard only ever classifies; the caller decides. Nothing here is a dead end.
        val d = OrionSovereignGuard.judgeShell("gh pr merge 487")
        assertTrue(d.verdict == OrionSovereignGuard.Verdict.HOLD)
        assertTrue(OrionSovereignGuard.explain(d).isNotBlank())
        assertTrue(OrionSovereignGuard.holds(d))
    }
}

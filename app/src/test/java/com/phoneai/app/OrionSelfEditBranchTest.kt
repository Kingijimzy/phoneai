package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GitHub answers 404 both for a missing ref and for a repository the token cannot see. Collapsing those
 * into one "branch missing" path is what made the self-edit loop retry forever against an unreadable repo.
 */
class OrionSelfEditBranchTest {

    @Test
    fun aRepositoryTheTokenCannotSeeIsDistinguishedFromAMissingBranch() {
        // The wording is the contract the model reads: it has to say this is terminal, not a race.
        val err = OrionSelfEdit.explainUnreachable(repo = "Kingijimzy/phoneai", code = 404, message = "Not Found")
        assertTrue(err!!.contains("not visible"))
        assertTrue("must forbid the retry that caused the loop", err.contains("do not retry"))
        assertTrue("must not be described as a missing branch", !err.contains("branch 'orion/self-edit'"))
    }

    @Test
    fun aRejectedTokenSaysNoRetryCanSucceed() {
        val err = OrionSelfEdit.explainUnreachable(repo = "Kingijimzy/phoneai", code = 401, message = "Bad credentials")
        assertTrue(err!!.contains("rejected the saved token"))
        assertTrue(err.contains("cannot succeed"))
    }

    @Test
    fun aVisibleRepositoryProducesNoError() {
        assertTrue(OrionSelfEdit.explainUnreachable("Kingijimzy/phoneai", 200, "{}") == null)
    }

    @Test
    fun aMissingBaseBranchIsReportedAsAWrongNameNotAsAccess() {
        val err = OrionSelfEdit.explainMissingBase("Kingijimzy/phoneai", "main")
        assertTrue(err.contains("does not exist"))
        assertTrue("the repo is readable, so the blame belongs on the name", err.contains("base branch name is wrong"))
        assertFalse(err.contains("not visible"))
    }
}

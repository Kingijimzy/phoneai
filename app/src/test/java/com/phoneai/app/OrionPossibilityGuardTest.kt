package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionPossibilityGuardTest {
    @Test fun impossibleWithoutTryingIsCaught() {
        assertTrue(OrionPossibilityGuard.claimsImpossibleWithoutTrying("Sorry, that is not possible on this phone.", 0))
        assertTrue(OrionPossibilityGuard.claimsImpossibleWithoutTrying("That project is too big for me.", 0))
    }
    @Test fun impossibleAfterTryingIsAllowed() {
        assertFalse(OrionPossibilityGuard.claimsImpossibleWithoutTrying("Tried three routes; it is not possible without root.", 3))
    }
    @Test fun permissionAskIsCaught() {
        assertTrue(OrionPossibilityGuard.asksUnneededPermission("The page is drafted. Would you like me to add the footer?"))
    }
    @Test fun irreversibleAskIsKept() {
        assertFalse(OrionPossibilityGuard.asksUnneededPermission("Want me to delete the old photos?"))
        assertFalse(OrionPossibilityGuard.asksUnneededPermission("Shall I send a message to Dana?"))
    }
    @Test fun plainStatementsPass() {
        assertFalse(OrionPossibilityGuard.asksUnneededPermission("Done. The footer is added."))
        assertFalse(OrionPossibilityGuard.claimsImpossibleWithoutTrying("Done, all built.", 0))
    }
}

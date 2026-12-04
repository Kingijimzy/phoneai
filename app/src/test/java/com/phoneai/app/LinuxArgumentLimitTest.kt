package com.phoneai.app

import org.junit.Assert.assertTrue
import org.junit.Test

class LinuxArgumentLimitTest {
    @Test fun everyCommandTheShellAcceptsFitsInOneGuestArgument() {
        // A command the shell tool accepts must not then be refused as "Invalid guest command argument".
        assertTrue(LinuxRuntimePolicy.MAX_COMMAND <= LinuxCommandSession.MAX_ARGUMENT_BYTES)
        // The kernel limit for one argument is 131072 bytes including the terminator.
        assertTrue(LinuxCommandSession.MAX_ARGUMENT_BYTES < 131_072)
    }
}

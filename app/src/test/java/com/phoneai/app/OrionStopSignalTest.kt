package com.phoneai.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionStopSignalTest {
    @Test fun stopAfterStartIsSeenByARunningProcess() {
        val started = OrionStopSignal.current()
        assertFalse(OrionStopSignal.stoppedSince(started))
        OrionStopSignal.request()
        assertTrue(OrionStopSignal.stoppedSince(started))
    }

    @Test fun aProcessStartedAfterTheStopIsNotAffected() {
        OrionStopSignal.request()
        val started = OrionStopSignal.current()
        assertFalse(OrionStopSignal.stoppedSince(started))
    }
}

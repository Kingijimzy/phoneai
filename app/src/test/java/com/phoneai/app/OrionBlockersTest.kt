package com.phoneai.app

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionBlockersTest {
    private fun m(r: String) = OrionBlockers.move("shell", r)

    @Test fun killedGuestGetsBackgroundAdvice() {
        assertTrue(m("Linux command cancelled; the guest process was terminated.")!!.contains("nohup"))
    }
    @Test fun missingToolsGetInstallAdvice() {
        assertTrue(m("bash: ffmpeg: command not found")!!.contains("apt-get"))
        assertTrue(m("ModuleNotFoundError: No module named 'requests'")!!.contains("pip install"))
    }
    @Test fun networkAndPortAndSpace() {
        assertTrue(m("curl: (6) Could not resolve host: example.com")!!.contains("allowlist"))
        assertTrue(m("Error: listen EADDRINUSE: address already in use :::3000")!!.contains("port"))
        assertTrue(m("write failed: No space left on device")!!.contains("Delete caches"))
    }
    @Test fun ordinaryTextHasNoHint() {
        assertNull(m("Done. 3 files written."))
        assertNull(m("room zoom 8413 ok"))
    }
}

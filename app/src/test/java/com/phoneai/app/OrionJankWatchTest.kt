package com.phoneai.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OrionJankWatchTest {
    @Test fun theCulpritIsTheAppsOwnFrameNearestTheTop() {
        val frames = listOf("android.os.BinderProxy.transact(BinderProxy.java:1)", "android.security.keystore.Cipher.doFinal(Cipher.java:9)",
            "com.phoneai.app.ApiKeyVault.read(ApiKeyVault.kt:40)", "com.phoneai.app.OrionComposeChat.draw(OrionComposeChat.kt:760)")
        assertEquals("com.phoneai.app.ApiKeyVault.read(ApiKeyVault.kt:40)", OrionJankWatch.culprit(frames))
    }

    @Test fun withNoAppFrameTheTopFrameIsNamed() =
        assertEquals("a.B.c(B.java:1)", OrionJankWatch.culprit(listOf("a.B.c(B.java:1)", "x.Y.z(Y.java:2)")))

    @Test fun aStallSurvivesTheLogLine() {
        val s = OrionJankWatch.Stall(1000L, 2400L, "com.phoneai.app.X.y(X.kt:1)", listOf("a.A.a(A.java:1)", "com.phoneai.app.X.y(X.kt:1)"))
        val back = OrionJankWatch.parse(OrionJankWatch.line(s))
        assertNotNull(back)
        assertEquals(2400L, back!!.lateMs); assertEquals(s.top, back.top); assertTrue(back.frames.size == 2)
    }

    @Test fun garbageLinesAreIgnored() = assertEquals(null, OrionJankWatch.parse("not a stall"))
}

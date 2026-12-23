package com.phoneai.app

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Runs the real app on an emulator. First rung: it starts, stays up, and the chat screen opens and shows its input. */
@RunWith(AndroidJUnit4::class)
class OrionSmokeTest {
    private val device: UiDevice = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
    private val ctx: Context = ApplicationProvider.getApplicationContext()
    private val pkg = "com.phoneai.app"

    private fun launch(cls: String? = null) {
        val i = if (cls == null) ctx.packageManager.getLaunchIntentForPackage(pkg)!! else Intent().setClassName(pkg, "$pkg.$cls")
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        ctx.startActivity(i)
    }

    @Test fun theAppStartsAndStaysUp() {
        device.pressHome()
        launch()
        assertTrue("the app never came to the front", device.wait(Until.hasObject(By.pkg(pkg).depth(0)), 20_000))
        Thread.sleep(8_000)
        assertEquals("the app was not in front after 8s: it likely crashed", pkg, device.currentPackageName)
    }

    @Test fun theChatScreenOpensWithItsInput() {
        device.pressHome()
        launch("MainChatActivity")
        assertTrue("the chat screen never appeared", device.wait(Until.hasObject(By.pkg(pkg).depth(0)), 20_000))
        val input = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 15_000) ?: device.wait(Until.findObject(By.textContains("Ask Orion")), 3_000)
        val seen = device.findObjects(By.pkg(device.currentPackageName)).flatMap { listOf(it.text, it.contentDescription) }.filterNotNull().filter { it.isNotBlank() }.distinct().take(40)
        device.takeScreenshot(java.io.File("/sdcard/chat.png"))
        assertTrue("the chat input is not on screen. In front: ${device.currentPackageName}. Visible text: $seen", input != null)
    }
}

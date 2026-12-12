package com.phoneai.app

import android.app.Activity
import android.app.Application
import android.os.Bundle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first

/**
 * Whether any Orion screen is on screen. Delay-based UI refresh loops keep running while the app is
 * backgrounded (frame animations stop, coroutines do not), which wakes the CPU for nothing. Loops call
 * [awaitForeground] each round so they sleep until the app is visible again.
 */
object OrionVisibility {
    private val started = MutableStateFlow(0)
    private val visible = MutableStateFlow(true)

    fun install(app: Application) {
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityStarted(activity: Activity) { started.value = started.value + 1; visible.value = true }
            override fun onActivityStopped(activity: Activity) { started.value = (started.value - 1).coerceAtLeast(0); visible.value = started.value > 0 }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
            override fun onActivityResumed(activity: Activity) {}
            override fun onActivityPaused(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
            override fun onActivityDestroyed(activity: Activity) {}
        })
    }

    val isVisible: Boolean get() = visible.value

    /** Returns at once while a screen is visible; otherwise suspends until one is. */
    suspend fun awaitForeground() { if (!visible.value) visible.first { it } }
}

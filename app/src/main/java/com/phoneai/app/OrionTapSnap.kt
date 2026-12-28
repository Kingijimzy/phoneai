package com.phoneai.app

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Coordinates read off a screenshot are rough, so a tap can land just beside a button. When the point touches no control but one small
 * control is a finger's width away, the tap moves onto it. Screens drawn without accessibility (games) are left exactly as asked.
 */
internal object OrionTapSnap {
    data class Target(val left: Int, val top: Int, val right: Int, val bottom: Int, val label: String) {
        fun contains(x: Float, y: Float) = x >= left && x < right && y >= top && y < bottom
        fun distance(x: Float, y: Float): Float {
            val dx = maxOf(left - x, 0f, x - right)
            val dy = maxOf(top - y, 0f, y - bottom)
            return kotlin.math.sqrt(dx * dx + dy * dy)
        }
        val centerX get() = (left + right) / 2f
        val centerY get() = (top + bottom) / 2f
    }

    /** Pure: the control to move to, or null to tap exactly where asked. */
    fun pick(x: Float, y: Float, targets: List<Target>, radius: Float): Target? {
        if (targets.any { it.contains(x, y) }) return null
        return targets.filter { it.distance(x, y) <= radius }.minByOrNull { it.distance(x, y) }
    }

    private fun collect(root: AccessibilityNodeInfo?, maxArea: Long): List<Target> {
        val out = ArrayList<Target>()
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        root?.let { queue.add(it) }
        var seen = 0
        while (queue.isNotEmpty() && seen < 700) {
            val n = queue.removeFirst()
            seen++
            for (i in 0 until n.childCount) n.getChild(i)?.let { queue.add(it) }
            if (!n.isVisibleToUser || !(n.isClickable || n.isCheckable) || n.isPassword) continue
            val r = Rect().also { n.getBoundsInScreen(it) }
            if (r.isEmpty || r.width().toLong() * r.height() > maxArea) continue
            out += Target(r.left, r.top, r.right, r.bottom, (n.text ?: n.contentDescription ?: "").toString().take(40))
        }
        return out
    }

    fun tap(service: PhoneAiService, x: Float, y: Float): String {
        val metrics = service.resources.displayMetrics
        val maxArea = metrics.widthPixels.toLong() * metrics.heightPixels / 4
        val target = runCatching { pick(x, y, collect(service.rootInActiveWindow, maxArea), 24f * metrics.density) }.getOrNull()
            ?: return service.tap(x, y)
        val result = service.tap(target.centerX, target.centerY)
        return if (result.startsWith("error")) result
        else result + " (the point ${x.toInt()},${y.toInt()} was beside the control \"${target.label}\", so it tapped that control; check the screen)"
    }
}

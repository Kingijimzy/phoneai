package com.phoneai.app

/**
 * Runs in Shizuku's shell/root identity. This service accepts only named, validated operations
 * and constructs every process argument locally. It never accepts a command line from the model.
 */
internal class OrionShizukuUserService : IOrionDeviceService.Stub() {
    private val side = OrionSideScreenHost { cmd, timeout -> runFixed(*cmd.toTypedArray(), timeoutMs = timeout) }

    private fun sideOp(operation: String, argument: String): String {
        side.closeIfIdle()
        return when (operation) {
            "side_status" -> side.status()
            "side_start" -> side.start(argument.trim())
            "side_shot" -> side.shot()
            "side_tap" -> OrionSideScreenPolicy.ints(argument, 2)?.takeIf { OrionSideScreenPolicy.point(it[0], it[1]) }
                ?.let { side.tap(it[0], it[1]) } ?: "error: side_screen_tap needs \"x y\" inside ${OrionSideScreenPolicy.WIDTH}x${OrionSideScreenPolicy.HEIGHT}"
            "side_swipe" -> {
                val v = OrionSideScreenPolicy.ints(argument, 5) ?: OrionSideScreenPolicy.ints(argument, 4)?.plus(300)
                if (v == null || !OrionSideScreenPolicy.point(v[0], v[1]) || !OrionSideScreenPolicy.point(v[2], v[3])) "error: side_screen_swipe needs \"x1 y1 x2 y2 [ms]\" inside the side-screen space"
                else side.swipe(v[0], v[1], v[2], v[3], v[4].coerceIn(50, 2_000))
            }
            "side_text" -> OrionSideScreenPolicy.inputText(argument)?.let { side.text(it) } ?: "error: side_screen_text accepts printable ASCII up to ${OrionSideScreenPolicy.MAX_TEXT} characters"
            "side_key" -> OrionSideScreenPolicy.keyCode(argument)?.let { side.key(it) } ?: "error: unknown key; use back, home, enter, delete, tab, recents, up, down, left, right, search"
            "side_stop" -> side.close()
            else -> "error: unsupported side screen operation"
        }
    }

    override fun execute(operation: String, argument: String): String {
        return try {
            if (operation.startsWith("side_")) return sideOp(operation, argument)
            when (operation) {
            "read_brightness" -> runFixed("settings", "get", "system", "screen_brightness")
            "read_screen_timeout" -> runFixed("settings", "get", "system", "screen_off_timeout")
            "read_airplane_mode" -> runFixed("settings", "get", "global", "airplane_mode_on")
            "read_battery" -> runFixed("dumpsys", "battery")
            "list_user_packages" -> runFixed("cmd", "package", "list", "packages", "-3")
            "set_brightness" -> {
                val value = argument.toIntOrNull()?.takeIf { it in 0..255 }
                    ?: return "error: brightness must be an integer from 0 to 255"
                val changed = runFixed("settings", "put", "system", "screen_brightness", value.toString())
                if (changed.startsWith("error", true)) changed else {
                    val actual = runFixed("settings", "get", "system", "screen_brightness").trim()
                    if (actual == value.toString()) "verified: screen brightness=$actual"
                    else "error: brightness write was not verified (read-back=$actual)"
                }
            }
            "set_screen_timeout" -> {
                val value = argument.toLongOrNull()?.takeIf { it in 15_000L..1_800_000L }
                    ?: return "error: screen timeout must be 15000..1800000 milliseconds"
                val changed = runFixed("settings", "put", "system", "screen_off_timeout", value.toString())
                if (changed.startsWith("error", true)) changed else {
                    val actual = runFixed("settings", "get", "system", "screen_off_timeout").trim()
                    if (actual == value.toString()) "verified: screen timeout=$actual ms"
                    else "error: screen timeout write was not verified (read-back=$actual)"
                }
            }
            // Owner-granted maximum: arbitrary shell as the Shizuku identity (adb shell / root), long timeout, large output.
            "exec" -> runFixed("sh", "-c", argument, timeoutMs = 60_000L, cap = 64_000)
            else -> "error: unsupported Shizuku operation"
            }
        } catch (failure: Throwable) {
            "error: Shizuku operation failed (" + failure.javaClass.simpleName + ")"
        }
    }

    private fun runFixed(vararg command: String, timeoutMs: Long = 3_000L, cap: Int = 8_000): String {
        val process = try { ProcessBuilder(*command).redirectErrorStream(true).start() }
        catch (failure: Exception) { return "error: command could not start (" + failure.javaClass.simpleName + ")" }
        val output = StringBuilder()
        val reader = Thread {
            runCatching {
                process.inputStream.bufferedReader().use { input ->
                    val buffer = CharArray(512)
                    while (output.length < cap) {
                        val count = input.read(buffer, 0, minOf(buffer.size, cap - output.length))
                        if (count <= 0) break
                        synchronized(output) { output.append(buffer, 0, count) }
                    }
                }
            }
        }.apply { isDaemon = true; start() }
        val finished = process.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        if (!finished) {
            process.destroy()
            process.destroyForcibly()
            reader.join(200)
            return "error: Shizuku command timed out"
        }
        reader.join(250)
        val text = synchronized(output) { output.toString().trim() }.take(cap)
        return if (process.exitValue() != 0) "error: command exited " + process.exitValue() + ": " + text
        else text.ifBlank { "ok" }
    }
}
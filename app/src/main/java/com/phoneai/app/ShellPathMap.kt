package com.phoneai.app

/**
 * The phone has three views of the same files and Orion mixes them: the Android shell sees real paths, the Linux guest
 * sees /workspace, /sdcard and /android-app, and he reaches for whichever he last saw. A command like
 * `cd /workspace/x 2>/dev/null || cd /data/user/0/com.phoneai.app/files/y` then fails in whichever world it is not from.
 * This translates paths into the world the command is about to run in, so the fallback chain works.
 */
internal object ShellPathMap {
    /** Words are matched as whole path starts so `/workspaceX` and `/my/workspace` are left alone. */
    private fun startOfPath(prefix: String) = Regex("(?<![A-Za-z0-9_./~-])" + Regex.escape(prefix) + "(?=/|\\s|$|[\"';&|)])")

    /** For the Android shell: the guest's /workspace is really [workspaceHost]. /sdcard already exists natively. */
    fun toHost(command: String, workspaceHost: String): String =
        startOfPath("/workspace").replace(command, java.util.regex.Matcher.quoteReplacement(workspaceHost))

    /** For the Linux guest: host paths become the guest's mount points. The workspace is rewritten first, as it lives under app data. */
    fun toGuest(command: String, workspaceHost: String, appDataDirs: List<String>): String {
        var out = command
        out = startOfPath(workspaceHost).replace(out, "/workspace")
        appDataDirs.filter { it.isNotBlank() }.forEach { out = startOfPath(it).replace(out, "/android-app") }
        out = startOfPath("/storage/emulated/0").replace(out, "/sdcard")
        out = startOfPath("/storage/self/primary").replace(out, "/sdcard")
        return out
    }

    fun forBackend(c: android.content.Context, command: String, backend: ShellExecutionRouting.Backend): String = runCatching {
        val workspace = ShellRunner.workspace(c).absolutePath
        when (backend) {
            ShellExecutionRouting.Backend.BUILTIN -> toHost(command, workspace)
            ShellExecutionRouting.Backend.LINUX, ShellExecutionRouting.Backend.UBUNTU ->
                toGuest(command, workspace, listOf(c.applicationInfo.dataDir, "/data/data/" + c.packageName, "/data/user/0/" + c.packageName).distinct())
            else -> command
        }
    }.getOrDefault(command)
}

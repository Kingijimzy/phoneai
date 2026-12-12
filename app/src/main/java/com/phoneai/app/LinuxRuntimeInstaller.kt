package com.phoneai.app

import android.content.Context
import android.net.ConnectivityManager
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InterruptedIOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream

internal data class LinuxTerminalLaunchConfig(val executable: String, val workingDirectory: String, val arguments: Array<String>, val environment: Array<String>)

/**
 * Installs the pinned Alpine rootfs in app-private storage. PRoot is packaged as an ABI-specific
 * native library and executed from nativeLibraryDir (never copied from downloads to filesDir).
 */
private val linkEmulationCache = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

internal class LinuxRuntimeInstaller(
    context: Context,
    private val flavor: Flavor = Flavor.ALPINE,
    private val progress: (String, Long, Long) -> Unit = { _, _, _ -> }
) {
    /** Which distribution this installer manages; each has its own private rootfs directory. */
    enum class Flavor(val dir: String, val label: String) { ALPINE("orion-linux", "Alpine"), UBUNTU("orion-ubuntu", "Ubuntu") }

    constructor(context: Context, progress: (String, Long, Long) -> Unit) : this(context, Flavor.ALPINE, progress)

    private val app = context.applicationContext
    private val base = File(app.filesDir, flavor.dir)
    private val downloads = File(base, "downloads")
    private val prootTmp = File(base, "proot-tmp")
    private val rootfs = File(base, "rootfs")
    private val proot = File(app.applicationInfo.nativeLibraryDir, "libproot.so")
    private val prootLoader = File(app.applicationInfo.nativeLibraryDir, "libproot-loader.so")
    private val marker = File(base, "installed-version")
    /** Survives process death during apk mutation; the next Linux command restores the pinned base rootfs. */
    private val packageOperationMarker = File(base, "package-operation-in-progress")

    fun isReady(manifest: LinuxRuntimePolicy.Manifest): Boolean =
        !packageOperationMarker.exists() && isReadyIgnoringPackageMarker(manifest)

    private fun isReadyIgnoringPackageMarker(manifest: LinuxRuntimePolicy.Manifest): Boolean =
        LinuxRuntimePolicy.validate(manifest) == null &&
            LinuxRuntimePolicy.isReady(marker.takeIf { it.isFile }?.readText()?.trim(), manifest) &&
            proot.isFile && proot.canExecute() && sha256(proot) == manifest.prootSha256 &&
            prootLoader.isFile && prootLoader.canExecute() && sha256(prootLoader) == LinuxRuntimePolicy.PROOT_LOADER_SHA256 &&
            File(rootfs, "bin/sh").exists()

    fun install(manifest: LinuxRuntimePolicy.Manifest): Result<Unit> =
        synchronized(PACKAGE_DATABASE_LOCK) { runCatching {
        LinuxRuntimePolicy.validate(manifest)?.let { error("Invalid Linux manifest: $it") }
        check(proot.isFile && proot.canExecute()) {
            "Bundled ARM64 PRoot is missing or not executable. Rebuild the APK with the pinned native runtime."
        }
        check(sha256(proot) == manifest.prootSha256) { "Bundled PRoot SHA-256 mismatch; refusing Linux runtime." }
        check(prootLoader.isFile && prootLoader.canExecute()) {
            "Bundled PRoot loader is missing or not executable. Rebuild the APK with libproot-loader.so."
        }
        check(sha256(prootLoader) == LinuxRuntimePolicy.PROOT_LOADER_SHA256) {
            "Bundled PRoot loader SHA-256 mismatch; refusing Linux runtime."
        }
        check(base.mkdirs() || base.isDirectory) { "Could not create Linux runtime directory." }
        check(downloads.mkdirs() || downloads.isDirectory) { "Could not create downloads directory." }

        val archive = download(manifest.rootfs(), "rootfs-${manifest.version}.tar.gz", LinuxRuntimePolicy.MAX_ROOTFS_BYTES)
        val staging = File(base, "rootfs.staging")
        val backup = File(base, "rootfs.previous")
        val markerBackup = File(base, "installed-version.previous")
        val markerTemp = File(base, "installed-version.part")
        staging.deleteRecursively()
        check(staging.mkdirs()) { "Could not create staging directory." }
        try {
            progress("Extracting ${flavor.label} root filesystem", 0L, 0L)
            GZIPInputStream(BufferedInputStream(archive.inputStream())).use { TarExtractor.extract(it, staging) }
            progress("Validating ${flavor.label} root filesystem", 0L, 0L)
            val guestShell = File(staging, "bin/sh")
            check(guestShell.exists()) { "Verified rootfs has no /bin/sh." }
            if (flavor == Flavor.ALPINE) check(File(staging, "etc/alpine-release").isFile) { "Rootfs is not a valid Alpine installation." }
            else {
                val osRelease = File(staging, "etc/os-release")
                check(osRelease.isFile && osRelease.readText().contains("Ubuntu")) { "Rootfs is not a valid Ubuntu installation." }
                prepareUbuntu(staging)
            }

            // Verify the symlink target and executable mode before invoking PRoot. A file's
            // existence alone is insufficient: Android's extraction defaults can strip +x.
            val resolvedShell = runCatching { guestShell.canonicalFile }.getOrNull()
            check(resolvedShell != null && resolvedShell.isFile) {
                "Alpine /bin/sh is a broken symlink. Resolved path: ${resolvedShell?.path ?: "unavailable"}"
            }
            check(resolvedShell.canExecute()) {
                "Alpine shell target is not executable: ${resolvedShell.path}; mode restoration failed."
            }
            check(guestShell.canExecute()) {
                "Alpine /bin/sh is not executable after extraction: ${guestShell.path}."
            }

            // Acceptance test runs against staging before touching the working installation.
            val smoke = runGuest(staging, "printf 'ORION_PROOT_OK\\n'; uname -m; " +
                if (flavor == Flavor.ALPINE) "cat /etc/alpine-release" else "grep -m1 '^VERSION_ID' /etc/os-release", 20_000L)
            check(smoke.exitCode == 0 && smoke.output.contains("ORION_PROOT_OK") &&
                Regex("(?m)^aarch64\\s*$").containsMatchIn(smoke.output) &&
                smoke.output.contains(if (flavor == Flavor.ALPINE) "3.22.7" else "24.04")) {
                "Guest-shell acceptance test failed; previous runtime was preserved. Output: ${smoke.output.take(500)}"
            }
            progress("Activating verified ${flavor.label} runtime", 0L, 0L)
            markerTemp.writeText(manifest.version)
            backup.deleteRecursively()
            markerBackup.delete()
            try {
                if (rootfs.exists()) check(rootfs.renameTo(backup)) { "Could not back up existing rootfs." }
                if (marker.exists()) check(marker.renameTo(markerBackup)) { "Could not back up install marker." }
                check(staging.renameTo(rootfs)) { "Could not activate new rootfs." }
                check(markerTemp.renameTo(marker)) { "Could not commit install marker." }
                check(isReadyIgnoringPackageMarker(manifest)) { "Installed runtime failed readiness checks." }
                // Clear the interrupted-operation marker only after the fresh rootfs passes all checks.
                if (packageOperationMarker.exists()) {
                    check(packageOperationMarker.delete()) { "Could not clear the package recovery marker after rootfs repair." }
                }
            } catch (failure: Throwable) {
                rootfs.deleteRecursively()
                marker.delete()
                if (backup.exists()) check(backup.renameTo(rootfs)) { "Rollback failed restoring rootfs." }
                if (markerBackup.exists()) check(markerBackup.renameTo(marker)) { "Rollback failed restoring install marker." }
                throw failure
            }
            backup.deleteRecursively()
            markerBackup.delete()
            progress("${flavor.label} runtime ready", 1L, 1L)
        } finally {
            staging.deleteRecursively()
            markerTemp.delete()
        }
    } }

    fun execute(
        manifest: LinuxRuntimePolicy.Manifest,
        command: String,
        timeoutMs: Long = 60_000L,
        onOutput: (String) -> Unit = {},
        workspaceHostPath: String? = null,
        shouldStop: () -> Boolean = { false },
        extraEnvironment: Map<String, String> = emptyMap(),
        androidAppDataPath: String? = null,
        sharedStoragePath: String? = null
    ): String {
        if (!isReady(manifest)) return "error: Alpine runtime is not installed or failed readiness checks. Install/repair the pinned Linux runtime first."
        // Never leak provider/model timeout values into the process supervisor unchecked.
        // The old rejection caused otherwise valid Python work to fail before launch when a
        // caller supplied a sub-250 ms timeout or requested the FULL profile's 30 minutes.
        val boundedTimeoutMs = LinuxRuntimePolicy.normalizeProcessTimeout(timeoutMs)
        if (command == "__orion_install__") return "error: internal command is not executable"
        val workspace = workspaceHostPath?.let { candidate ->
            val directory = runCatching { File(candidate).canonicalFile }.getOrNull()
                ?: return "error: Linux working directory is unavailable."
            if (!directory.isDirectory || !directory.canRead() || !directory.canWrite()) {
                return "error: Linux working directory is unavailable."
            }
            directory.absolutePath
        }
        val args = LinuxRuntimePolicy.prootArgs(
            proot.absolutePath, rootfs.absolutePath, command, workspace,
            androidAppDataPath, sharedStoragePath, linkEmulation = supportsLinkEmulation(proot)
        )
            ?: return "error: Linux command rejected by runtime policy."
        // Android's resolver is network-specific. Public DNS literals inside a PRoot guest
        // can be unreachable on mobile carriers/private DNS, so mirror the active Android
        // network's resolver list into the private Alpine rootfs before each command.
        val dnsStatus = syncGuestDns()
        if (dnsStatus != null) onOutput("Network DNS setup warning: $dnsStatus\n")
        val packageMutation = flavor == Flavor.ALPINE && ShellExecutionRouting.isPackageOperation(command)
        val result = try {
            if (packageMutation) synchronized(PACKAGE_DATABASE_LOCK) {
                // Serialize package database mutations across all runtime instances.
                check(base.mkdirs() || base.isDirectory) { "Could not create Linux runtime directory." }
                packageOperationMarker.writeText("Interrupted apk operation requires recovery.")
                val packageResult = runProcess(args, rootfs, boundedTimeoutMs, onOutput, shouldStop, extraEnvironment)
                val recoveryRequired = packageResult.cancelled || packageResult.timedOut ||
                    packageResult.exitCode in setOf(9, 137, 143)
                if (!recoveryRequired) packageOperationMarker.delete()
                packageResult
            } else {
                runProcess(args, rootfs, boundedTimeoutMs, onOutput, shouldStop, extraEnvironment)
            }
        } catch (failure: IOException) {
            return "error: Linux process I/O failed safely: " + (failure.message ?: failure.javaClass.simpleName).take(240)
        } catch (failure: SecurityException) {
            return "error: Android denied Linux process execution: " + (failure.message ?: "permission denied").take(240)
        } catch (failure: Exception) {
            return "error: Linux package operation failed safely: " + (failure.message ?: failure.javaClass.simpleName).take(240)
        }
        // A normal non-zero apk exit is not necessarily corruption. Keep recovery armed only
        // when package mutation was interrupted or the process was killed.
        val packageRecoveryRequired = packageMutation &&
            (result.cancelled || result.timedOut || result.exitCode in setOf(9, 137, 143))
        return if (result.cancelled) "error: Linux command cancelled; the guest process was terminated."
        else if (result.timedOut) "error: Linux command timed out after ${boundedTimeoutMs} ms. HOW TO FIX: run long work in the background (nohup sh -c '...' > out.log 2>&1 &), return at once, then poll with short commands (tail out.log); never sleep or block near the limit. Do not open another app or screen to recover." +
            if (packageMutation) ". The next Linux command will restore the pinned base rootfs before continuing." else ""
        else "exit=${result.exitCode}\n${result.output}" +
            if (packageRecoveryRequired) "\nPackage operation was interrupted; the next Linux command will restore the pinned base rootfs before continuing." else ""
    }

    /**
     * Starts a guest command detached from any reply: no timeout, no stop hook, output appended to [log]. The caller keeps the
     * Process and decides when to read its log or end it (see [LinuxJobs]).
     */
    fun startBackground(
        manifest: LinuxRuntimePolicy.Manifest, command: String, log: File,
        workspaceHostPath: String? = null, androidAppDataPath: String? = null, sharedStoragePath: String? = null
    ): Result<Process> = runCatching {
        check(isReady(manifest)) { "Alpine runtime is not installed or failed readiness checks." }
        val workspace = workspaceHostPath?.let { File(it).canonicalFile }?.takeIf { it.isDirectory && it.canWrite() }?.absolutePath
        val args = LinuxRuntimePolicy.prootArgs(
            proot.absolutePath, rootfs.absolutePath, command, workspace,
            androidAppDataPath, sharedStoragePath, linkEmulation = supportsLinkEmulation(proot)
        ) ?: error("Linux command rejected by runtime policy.")
        syncGuestDns()
        check(prootTmp.mkdirs() || prootTmp.isDirectory && prootTmp.canWrite()) { "PRoot temporary directory is not writable." }
        ProcessBuilder(args).directory(rootfs).redirectErrorStream(true)
            .redirectOutput(ProcessBuilder.Redirect.appendTo(log)).apply {
                environment().clear()
                environment()["HOME"] = "/root"
                environment()["PATH"] = "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
                environment()["TERM"] = "dumb"
                environment()["LANG"] = "C.UTF-8"
                environment()["TMPDIR"] = "/tmp"
                if (flavor == Flavor.UBUNTU) environment()["DEBIAN_FRONTEND"] = "noninteractive"
                environment()["PROOT_TMP_DIR"] = prootTmp.absolutePath
                environment()["PROOT_LOADER"] = prootLoader.absolutePath
            }.start()
    }

    /**
     * Prepares the exact PRoot launch tuple for the maintained Termux terminal emulator.
     * The emulator owns PTY creation, VT parsing, keyboard translation and screen resizing.
     */
    fun interactiveLaunchConfig(
        workspaceHostPath: String,
        androidAppDataPath: String? = null,
        sharedStoragePath: String? = null
    ): LinuxTerminalLaunchConfig {
        val manifest = LinuxRuntimePolicy.productionManifest
        check(isReady(manifest)) { "Alpine runtime is not installed or failed readiness checks." }
        val supplied = File(workspaceHostPath).canonicalFile
        check(supplied.isDirectory && supplied.canRead() && supplied.canWrite()) {
            "Linux working directory is unavailable."
        }
        check(proot.isFile && proot.canExecute() && sha256(proot) == manifest.prootSha256) {
            "Pinned ARM64 PRoot binary is missing or failed checksum verification."
        }
        check(prootLoader.isFile && prootLoader.canExecute() &&
            sha256(prootLoader) == LinuxRuntimePolicy.PROOT_LOADER_SHA256) {
            "Pinned PRoot loader is missing or failed checksum verification."
        }
        check(prootTmp.mkdirs() || prootTmp.isDirectory) { "Could not create PRoot temporary directory." }
        syncGuestDns()?.let { warning ->
            // DNS synchronization is best-effort, matching one-shot Linux execution.
            android.util.Log.w("OrionLinux", warning)
        }
        val argv = LinuxRuntimePolicy.prootArgs(
            proot.absolutePath, rootfs.absolutePath, "exec /bin/sh -i", supplied.absolutePath,
            androidAppDataPath, sharedStoragePath, linkEmulation = supportsLinkEmulation(proot)
        ) ?: error("Interactive Linux command rejected by runtime policy.")
        val environment = arrayOf(
            "HOME=/root",
            "PATH=/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin",
            "TERM=xterm-256color",
            "LANG=C.UTF-8",
            "TMPDIR=/tmp",
            "PS1=orion:/root# ",
            "PROOT_TMP_DIR=${prootTmp.absolutePath}",
            "PROOT_LOADER=${prootLoader.absolutePath}"
        )
        return LinuxTerminalLaunchConfig(argv.first(), rootfs.absolutePath, argv.toTypedArray(), environment)
    }

    /**
     * apt inside PRoot cannot drop to the _apt user or run init scripts; configure that once at install time
     * so `apt-get install` works unattended exactly like on a normal Ubuntu box.
     */
    private fun prepareUbuntu(root: File) {
        val conf = File(root, "etc/apt/apt.conf.d").apply { mkdirs() }
        File(conf, "99orion").writeText(
            "APT::Sandbox::User \"root\";\nAPT::Install-Recommends \"false\";\nDpkg::Options { \"--force-unsafe-io\"; };\nAcquire::Retries \"3\";\n")
        File(root, "usr/sbin").mkdirs()
        File(root, "usr/sbin/policy-rc.d").apply { writeText("#!/bin/sh\nexit 101\n"); setExecutable(true, false) }
        File(root, "tmp").mkdirs()
    }

    private data class ProcessResult(val exitCode: Int, val output: String, val timedOut: Boolean, val cancelled: Boolean = false)

    /** Only pass --link2symlink when this PRoot build lists it, so an older binary never fails to start. */
    private fun supportsLinkEmulation(proot: File): Boolean = linkEmulationCache.getOrPut(proot.absolutePath) {
        runCatching {
            val pr = ProcessBuilder(proot.absolutePath, "--help").redirectErrorStream(true).start()
            val text = pr.inputStream.bufferedReader().readText()
            pr.waitFor(); text.contains("link2symlink")
        }.getOrDefault(false)
    }

    private fun syncGuestDns(): String? {
        return try {
            val manager = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val network = manager.activeNetwork
            val servers = network?.let { manager.getLinkProperties(it)?.dnsServers }
                ?.mapNotNull { it.hostAddress?.substringBefore('%') }
                ?.filter { it.isNotBlank() && !it.contains('\n') && !it.contains('\r') }
                ?.distinct().orEmpty()
            val usable = (servers + listOf("1.1.1.1", "8.8.8.8")).distinct().take(4)
            val etc = File(rootfs, "etc")
            check(etc.isDirectory) { "Alpine /etc directory is missing" }
            val resolver = File(etc, "resolv.conf")
            if (java.nio.file.Files.isSymbolicLink(resolver.toPath())) {
                check(resolver.delete()) { "could not replace Alpine resolv.conf symlink" }
            }
            resolver.writeText(usable.joinToString(separator = "\n", postfix = "\n") { "nameserver $it" } +
                "options timeout:2 attempts:2\n")
            null
        } catch (failure: Exception) {
            "could not synchronize Android DNS: ${(failure.message ?: failure.javaClass.simpleName).take(120)}"
        }
    }

    private fun runGuest(root: File, command: String, timeoutMs: Long): ProcessResult {
        val args = LinuxRuntimePolicy.prootArgs(proot.absolutePath, root.absolutePath, command)
            ?: error("Linux acceptance command rejected by policy.")
        return runProcess(args, root, timeoutMs)
    }

    private fun runProcess(args: List<String>, workingDir: File, timeoutMs: Long, onOutput: (String) -> Unit = {}, shouldStop: () -> Boolean = { false }, extraEnvironment: Map<String, String> = emptyMap()): ProcessResult {
        check(prootTmp.mkdirs() || prootTmp.isDirectory) {
            "Could not create writable PRoot temporary directory."
        }
        check(prootTmp.isDirectory && prootTmp.canWrite()) {
            "PRoot temporary directory is not writable."
        }
        val process = ProcessBuilder(args).directory(workingDir).redirectErrorStream(true).apply {
            environment().clear()
            environment()["HOME"] = "/root"
            environment()["PATH"] = "/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
            environment()["TERM"] = "dumb"
            environment()["LANG"] = "C.UTF-8"
            environment()["TMPDIR"] = "/tmp"
            if (flavor == Flavor.UBUNTU) environment()["DEBIAN_FRONTEND"] = "noninteractive"
            environment()["PROOT_TMP_DIR"] = prootTmp.absolutePath
            // Required on Android 10+ to execute guest ELF binaries despite app-data W^X policy.
            environment()["PROOT_LOADER"] = prootLoader.absolutePath
            extraEnvironment.forEach { (key, value) ->
                require(key.matches(Regex("^[A-Z0-9_]{1,64}$")) && value.length <= 4096 && !value.contains('\u0000')) {
                    "Invalid additional Linux process environment."
                }
                environment()[key] = value
            }
        }.start()
        val output = StringBuilder()
        // A process may close its pipe while the worker is blocked in read(). Android can
        // surface that race as InterruptedIOException when cancellation/timeout closes the
        // stream on another thread. Keep expected shutdown noise inside the worker instead of
        // letting it become an uncaught thread exception.
        val readerFailure = java.util.concurrent.atomic.AtomicReference<IOException?>(null)
        val reader = Thread({
            try {
                process.inputStream.bufferedReader().use { reader ->
                    val buffer = CharArray(512)
                    while (true) {
                        val count = try {
                            reader.read(buffer, 0, buffer.size)
                        } catch (closed: InterruptedIOException) {
                            if (process.isAlive) readerFailure.compareAndSet(null, closed)
                            break
                        }
                        if (count < 0) break
                        val chunk = String(buffer, 0, count)
                        synchronized(output) {
                            if (output.length < 100_000) output.append(chunk.take(100_000 - output.length))
                        }
                        // Stream raw chunks immediately, including partial lines and progress bars.
                        runCatching { onOutput(chunk) }
                    }
                }
            } catch (closed: IOException) {
                // Closing the pipe after process exit is normal; retain only unexpected errors.
                if (process.isAlive) readerFailure.compareAndSet(null, closed)
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
            } catch (failure: Throwable) {
                readerFailure.compareAndSet(null, IOException("Process output reader failed", failure))
            }
        }, "OrionLinuxProcessOutput").apply {
            isDaemon = true
            start()
        }

        val deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(LinuxRuntimePolicy.normalizeProcessTimeout(timeoutMs))
        var cancelled = false
        val finished = try {
            var done = process.waitFor(200, TimeUnit.MILLISECONDS)
            while (!done && System.nanoTime() < deadline && !shouldStop()) {
                done = process.waitFor(200, TimeUnit.MILLISECONDS)
            }
            if (!done && shouldStop()) {
                cancelled = true
                process.destroy()
                if (!process.waitFor(300, TimeUnit.MILLISECONDS)) process.destroyForcibly()
                false
            } else done
        } catch (interrupted: InterruptedException) {
            process.destroy()
            if (!process.waitFor(250, TimeUnit.MILLISECONDS)) process.destroyForcibly()
            Thread.currentThread().interrupt()
            throw IOException("Interrupted while waiting for Linux process.", interrupted)
        }

        if (!finished) {
            process.destroy()
            if (!process.waitFor(500, TimeUnit.MILLISECONDS)) process.destroyForcibly()
        }

        // Process termination closes the pipe and releases a blocked reader. Give it time to
        // drain remaining output, then close the stream only after the process is no longer alive.
        try {
            reader.join(1_000)
            if (reader.isAlive && !process.isAlive) {
                runCatching { process.inputStream.close() }
                reader.join(250)
            }
        } catch (interrupted: InterruptedException) {
            process.destroyForcibly()
            runCatching { process.inputStream.close() }
            reader.interrupt()
            Thread.currentThread().interrupt()
            throw IOException("Interrupted while collecting Linux process output.", interrupted)
        }

        val captured = synchronized(output) { output.toString().take(100_000) }
        if (finished && readerFailure.get() != null) {
            throw IOException("Could not reliably collect Linux process output.", readerFailure.get())
        }
        return if (cancelled) ProcessResult(-1, captured, false, true)
        else if (!finished) ProcessResult(-1, captured, true)
        else ProcessResult(process.exitValue(), captured, false)
    }

    private fun download(a: LinuxRuntimePolicy.Artifact, name: String, maxBytes: Long): File {
        require(a.bytes in 1..maxBytes) { "Artifact size exceeds policy." }
        val destination = File(downloads, name)
        if (destination.isFile && destination.length() == a.bytes && sha256(destination) == a.sha256) {
            progress(name, a.bytes, a.bytes); return destination
        }
        val part = File(downloads, "$name.part")
        if (part.length() > a.bytes) part.delete()
        val offset = part.length()
        val connection = (URL(a.url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000; readTimeout = 45_000; instanceFollowRedirects = true
            if (offset > 0) setRequestProperty("Range", "bytes=$offset-")
        }
        try {
            val status = connection.responseCode
            if (offset > 0 && status != HttpURLConnection.HTTP_PARTIAL) {
                part.delete(); connection.disconnect(); return download(a, name, maxBytes)
            }
            check(status in 200..299) { "Rootfs download failed: HTTP $status" }
            val append = offset > 0 && status == HttpURLConnection.HTTP_PARTIAL
            var total = if (append) offset else 0L
            BufferedInputStream(connection.inputStream).use { input ->
                FileOutputStream(part, append).use { output ->
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val n = input.read(buffer); if (n < 0) break
                        total += n
                        check(total <= a.bytes && total <= maxBytes) { "Rootfs exceeded pinned size." }
                        output.write(buffer, 0, n); progress(name, total, a.bytes)
                    }
                }
            }
            check(part.length() == a.bytes) { "Rootfs length does not match pinned manifest." }
            check(sha256(part) == a.sha256) { "Rootfs SHA-256 mismatch; refusing archive." }
            if (destination.exists()) check(destination.delete()) { "Could not replace stale rootfs archive." }
            check(part.renameTo(destination)) { "Could not commit verified rootfs archive." }
            return destination
        } finally { connection.disconnect() }
    }

    companion object {
        /** Shared across provider/runtime instances so concurrent apk writers cannot corrupt Alpine's package database. */
        private val PACKAGE_DATABASE_LOCK = Any()
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().buffered().use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) { val count = input.read(buffer); if (count < 0) break; digest.update(buffer, 0, count) }
        }
        return digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}

package com.phoneai.app

import java.io.File

/**
 * Live frames from the sandbox: headless Chromium, Playwright or the side-screen virtual display.
 * Anything that writes an image to workspace/.live/frame.jpg (or any fresh png/jpg in the workspace)
 * is shown in the live dock as a low-framerate feed.
 */
object OrionLiveFrames {
    const val LIVE_DIR = ".live"
    const val FRESH_MS = 20_000L
    const val POLL_MS = 700L
    const val IDLE_POLL_MS = 2000L
    private val IMAGE = Regex("(?i).*\\.(png|jpe?g)$")

    /** The freshest frame (modified within [freshMs] of [now]) or null. The explicit live file wins over any other image. */
    fun newest(workspace: File, now: Long = System.currentTimeMillis(), freshMs: Long = FRESH_MS): File? {
        val live = File(workspace, "$LIVE_DIR/frame.jpg")
        if (live.isFile && now - live.lastModified() <= freshMs && live.length() > 0) return live
        val found = ArrayList<File>()
        collect(workspace, 0, found)
        return found.filter { now - it.lastModified() <= freshMs && it.length() > 0 }.maxByOrNull { it.lastModified() }
    }

    private fun collect(dir: File, depth: Int, out: MutableList<File>) {
        val kids = dir.listFiles() ?: return
        for (f in kids) {
            if (f.isDirectory) { if (depth < 2 && !f.name.startsWith(".git") && f.name != "node_modules") collect(f, depth + 1, out) }
            else if (IMAGE.matches(f.name)) out.add(f)
        }
    }

    /** Save a frame the same atomic way the helper script does, so the dock never reads half a file. */
    fun publish(workspace: File, bytes: ByteArray) {
        runCatching {
            val dir = File(workspace, LIVE_DIR).apply { mkdirs() }
            val tmp = File(dir, "frame.tmp")
            tmp.writeBytes(bytes)
            tmp.renameTo(File(dir, "frame.jpg"))
        }
    }

    /** Drops the helper Orion's scripts import to stream what a headless browser sees. */
    fun ensureHelper(workspace: File) {
        runCatching {
            val f = File(workspace, "orion_live.py")
            if (!f.isFile || f.length() != HELPER.length.toLong()) f.writeText(HELPER)
            val chk = File(workspace, "orion_selfcheck.sh")
            if (!chk.isFile || chk.length() != SELF_CHECK.length.toLong()) chk.writeText(SELF_CHECK)
        }
    }

    const val HELPER = """# Streams frames to Orion's live dock. Usage:
#   from orion_live import frame, watch
#   watch(page)            # Playwright page: low-rate screenshots until stop()
#   frame(page)            # one frame now (Playwright page, bytes, or an image path)
import os, threading, time
_DIR = os.path.join(os.path.dirname(os.path.abspath(__file__)), ".live")
def frame(src):
    os.makedirs(_DIR, exist_ok=True)
    if hasattr(src, "screenshot"):
        data = src.screenshot(type="jpeg", quality=55)
    elif isinstance(src, (bytes, bytearray)):
        data = bytes(src)
    else:
        data = open(src, "rb").read()
    tmp = os.path.join(_DIR, "frame.tmp")
    with open(tmp, "wb") as f:
        f.write(data)
    os.replace(tmp, os.path.join(_DIR, "frame.jpg"))
def watch(page, interval=1.5):
    stop_flag = threading.Event()
    def loop():
        while not stop_flag.is_set():
            try: frame(page)
            except Exception: pass
            stop_flag.wait(interval)
    t = threading.Thread(target=loop, daemon=True); t.start()
    return stop_flag.set
"""

    /** Plain PASS/FAIL report on the sandbox: run with `bash /workspace/orion_selfcheck.sh`. */
    const val SELF_CHECK = """#!/bin/bash
# Orion sandbox self-check: one line per probe, PASS or FAIL, in plain words.
ok() { echo "PASS  ${'$'}1"; }
bad() { echo "FAIL  ${'$'}1  -> ${'$'}2"; }
cd /workspace 2>/dev/null && ok "workspace folder is reachable" || bad "workspace folder" "the /workspace mapping is missing"
t=/workspace/.selfcheck.${'$'}${'$'}; echo hi > "${'$'}t" 2>/dev/null && [ "${'$'}(cat "${'$'}t")" = hi ] && ok "workspace is writable" || bad "workspace write" "storage full or read-only"; rm -f "${'$'}t"
for c in python3 node git curl pip3; do command -v ${'$'}c >/dev/null && ok "${'$'}c installed" || bad "${'$'}c missing" "install it as a background job"; done
python3 - <<'PY' 2>/dev/null && ok "can open a local port" || bad "local port" "sockets are blocked in this sandbox"
import socket
s = socket.socket(); s.bind(("127.0.0.1", 0)); s.close()
PY
python3 -c "import socket; socket.getaddrinfo('pypi.org', 443)" 2>/dev/null && ok "DNS resolves (internet reachable)" || bad "DNS" "offline or host not on the allowed list"
df -k /workspace 2>/dev/null | awk 'NR==2 { if (${'$'}4 > 200000) print "PASS  free space " int(${'$'}4/1024) " MB"; else print "FAIL  free space only " int(${'$'}4/1024) " MB  -> clear storage" }'
grep -E "MemAvailable" /proc/meminfo 2>/dev/null | awk '{ if (${'$'}2 > 300000) print "PASS  free memory " int(${'$'}2/1024) " MB"; else print "FAIL  free memory " int(${'$'}2/1024) " MB  -> close apps or shrink the job" }'
"""
}

package com.phoneai.app

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.ConcurrentHashMap

/**
 * Serves a folder of static files on 127.0.0.1 so a site Orion built (index.html plus css/js/vendor folders)
 * actually works in the in-app browser. Opening index.html as a bare file breaks every relative script and
 * stylesheet, which is why "Tap the file to open it" failed for a multi-file site. Loopback only.
 */
internal object OrionSiteServer {
    private val servers = ConcurrentHashMap<String, Pair<ServerSocket, Int>>()

    internal fun contentType(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "html", "htm" -> "text/html; charset=utf-8"
        "css" -> "text/css; charset=utf-8"
        "js", "mjs" -> "application/javascript; charset=utf-8"
        "json" -> "application/json; charset=utf-8"
        "svg" -> "image/svg+xml"
        "png" -> "image/png"; "jpg", "jpeg" -> "image/jpeg"; "gif" -> "image/gif"; "webp" -> "image/webp"
        "ico" -> "image/x-icon"; "woff2" -> "font/woff2"; "woff" -> "font/woff"; "wasm" -> "application/wasm"
        "txt", "md" -> "text/plain; charset=utf-8"
        else -> "application/octet-stream"
    }

    /** Pure: maps a request path to a file inside root, or null when it would escape it. */
    internal fun resolve(root: File, requestPath: String): File? {
        val clean = requestPath.substringBefore('?').substringBefore('#')
        val decoded = runCatching { java.net.URLDecoder.decode(clean, "UTF-8") }.getOrDefault(clean)
        var rel = decoded.trimStart('/')
        if (rel.isEmpty()) rel = "index.html"
        val rootCanon = root.canonicalFile
        var f = File(rootCanon, rel).canonicalFile
        if (f.isDirectory) f = File(f, "index.html")
        return if (f.path == rootCanon.path || f.path.startsWith(rootCanon.path + File.separator)) f else null
    }

    /**
     * Pure: a local page the model named instead of a URL ("/workspace/site/index.html", "file:///...", "site/index.html").
     * Returns the folder to serve and the page inside it, or null when [raw] is a web address or names nothing that exists.
     */
    internal fun localTarget(raw: String, workspace: File): Pair<File, String>? {
        val t = raw.trim().removePrefix("file://")
        if (t.isBlank() || t.startsWith("http://", true) || t.startsWith("https://", true)) return null
        val mapped = when {
            t == "/workspace" || t.startsWith("/workspace/") -> File(workspace, t.removePrefix("/workspace").trimStart('/'))
            t.startsWith("/") -> File(t)
            else -> File(workspace, t)
        }
        val f = runCatching { mapped.canonicalFile }.getOrNull() ?: return null
        return when {
            f.isFile -> (f.parentFile ?: return null) to f.name
            f.isDirectory -> f to ""
            else -> null
        }
    }

    /** Pure: the URL to open for [page] under a served root URL. */
    internal fun pageUrl(rootUrl: String, page: String): String =
        if (page.isBlank() || page == "index.html") rootUrl else rootUrl.trimEnd('/') + "/" + page

    /** Pure: the port when [url] points at this phone's loopback, else null. */
    internal fun loopbackPort(url: String): Int? = runCatching {
        val u = java.net.URI(url.trim())
        val host = u.host?.lowercase()
        if (host != "127.0.0.1" && host != "localhost") null
        else if (u.port > 0) u.port else if (u.scheme.equals("https", true)) 443 else 80
    }.getOrNull()

    /** True when something accepts connections on 127.0.0.1:[port]. */
    internal fun listening(port: Int, timeoutMs: Int = 400): Boolean = runCatching {
        Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", port), timeoutMs); true }
    }.getOrDefault(false)

    /** Pure: only folders in shared storage or Orion's own files may be served. */
    internal fun servable(dir: File, roots: List<File>): Boolean {
        val c = runCatching { dir.canonicalFile }.getOrNull() ?: return false
        if (!c.isDirectory) return false
        return roots.any { r ->
            val rc = runCatching { r.canonicalFile }.getOrNull() ?: return@any false
            c.path == rc.path || c.path.startsWith(rc.path + File.separator)
        }
    }

    /** Starts (or reuses) a server for [root]; returns the URL to open. */
    @Synchronized fun urlFor(root: File): String {
        val key = root.canonicalPath
        val existing = servers[key]
        if (existing != null && !existing.first.isClosed) return "http://127.0.0.1:${existing.second}/"
        val ss = ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"))
        servers[key] = ss to ss.localPort
        Thread({ acceptLoop(ss, root) }, "orion-site-server").apply { isDaemon = true; start() }
        return "http://127.0.0.1:${ss.localPort}/"
    }

    private fun acceptLoop(ss: ServerSocket, root: File) {
        while (!ss.isClosed) {
            val s = try { ss.accept() } catch (_: Exception) { return }
            Thread({ serve(s, root) }, "orion-site-conn").apply { isDaemon = true; start() }
        }
    }

    private fun serve(s: Socket, root: File) {
        s.use { sock ->
            runCatching {
                sock.soTimeout = 8000
                val input = sock.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                val line = input.readLine().orEmpty()
                while (true) { val h = input.readLine() ?: break; if (h.isEmpty()) break }
                val parts = line.split(' ')
                val out = sock.getOutputStream()
                val file = if (parts.size >= 2 && parts[0] == "GET") resolve(root, parts[1]) else null
                if (file == null || !file.isFile) {
                    val msg = "Not found".toByteArray()
                    out.write("HTTP/1.1 404 Not Found\r\nContent-Type: text/plain\r\nContent-Length: ${msg.size}\r\nConnection: close\r\n\r\n".toByteArray()); out.write(msg)
                } else {
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: ${contentType(file.name)}\r\nContent-Length: ${file.length()}\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray())
                    file.inputStream().use { it.copyTo(out) }
                }
                out.flush()
            }
        }
    }
}

package com.phoneai.app

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.InetAddress
import java.net.Socket
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocketFactory

/**
 * When the phone's own DNS cannot resolve a provider (a flaky carrier resolver, a broken private DNS, a data saver) the
 * request used to die with UnknownHostException even though the internet was up. This asks public resolvers over HTTPS
 * by IP address instead (no DNS needed to reach them) and connects to the answer while still presenting and verifying the
 * real host name, so TLS stays fully checked.
 */
internal object OrionDnsFallback {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, List<InetAddress>>>()
    private const val TTL_MS = 5 * 60_000L

    /** Pure: the A records out of a DNS-over-HTTPS JSON answer. */
    fun parseAnswer(json: String): List<String> = runCatching {
        val answers = JSONObject(json).optJSONArray("Answer") ?: return emptyList()
        (0 until answers.length()).map { answers.getJSONObject(it) }
            .filter { it.optInt("type") == 1 }
            .map { it.optString("data") }
            .filter { Regex("""\d{1,3}(\.\d{1,3}){3}""").matches(it) }
    }.getOrDefault(emptyList())

    fun dohLookup(host: String): List<InetAddress> {
        cache[host]?.let { (at, list) -> if (System.currentTimeMillis() - at < TTL_MS && list.isNotEmpty()) return list }
        for (resolver in listOf("https://1.1.1.1/dns-query", "https://8.8.8.8/resolve", "https://9.9.9.9:5053/dns-query")) {
            val ips = runCatching {
                val c = URL("$resolver?name=$host&type=A").openConnection() as HttpURLConnection
                c.connectTimeout = 4000; c.readTimeout = 4000
                c.setRequestProperty("Accept", "application/dns-json")
                c.inputStream.bufferedReader().use { parseAnswer(it.readText()) }
            }.getOrDefault(emptyList())
            val list = ips.mapNotNull { runCatching { InetAddress.getByName(it) }.getOrNull() }
            if (list.isNotEmpty()) { cache[host] = System.currentTimeMillis() to list; return list }
        }
        return emptyList()
    }

    /** Opens [url] with the system resolver; if that cannot resolve the host, reaches it through a public resolver. */
    fun open(url: String): HttpURLConnection {
        val u = URL(url)
        val host = u.host
        val systemOk = runCatching { InetAddress.getAllByName(host).isNotEmpty() }.getOrDefault(false)
        if (systemOk || u.protocol != "https" || Regex("""[\d.]+|\[.*]""").matches(host)) return u.openConnection() as HttpURLConnection
        val ip = dohLookup(host).firstOrNull() ?: return u.openConnection() as HttpURLConnection // nothing better: fail as before
        val port = if (u.port == -1) 443 else u.port
        val viaIp = URL("https", ip.hostAddress, port, u.file)
        val conn = viaIp.openConnection() as HttpsURLConnection
        conn.setRequestProperty("Host", host)
        val base = HttpsURLConnection.getDefaultSSLSocketFactory()
        conn.sslSocketFactory = object : SSLSocketFactory() {
            override fun getDefaultCipherSuites(): Array<String> = base.defaultCipherSuites
            override fun getSupportedCipherSuites(): Array<String> = base.supportedCipherSuites
            // The socket is made for the real name so SNI and certificate checks use it, not the IP.
            override fun createSocket(s: Socket, h: String, p: Int, auto: Boolean): Socket = base.createSocket(s, host, p, auto)
            override fun createSocket(h: String, p: Int): Socket = base.createSocket(host, p)
            override fun createSocket(h: String, p: Int, a: InetAddress, lp: Int): Socket = base.createSocket(host, p, a, lp)
            override fun createSocket(a: InetAddress, p: Int): Socket = base.createSocket(a, p)
            override fun createSocket(a: InetAddress, p: Int, la: InetAddress, lp: Int): Socket = base.createSocket(a, p, la, lp)
        }
        val verifier = HttpsURLConnection.getDefaultHostnameVerifier()
        conn.hostnameVerifier = javax.net.ssl.HostnameVerifier { _, session -> verifier.verify(host, session) }
        return conn
    }

    @Suppress("unused") private fun unresolved(host: String): Nothing = throw UnknownHostException(host)
}

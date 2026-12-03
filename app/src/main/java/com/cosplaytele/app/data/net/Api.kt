package com.cosplaytele.app.data.net

import android.util.Log
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.net.InetAddress
import java.util.concurrent.TimeUnit

/**
 * cosplaytele.com API client.
 *
 * Network policy: use the SYSTEM DNS by default (same as the browser), so a
 * VPN / system proxy with clean DNS works. An optional pinned IP can be set in
 * Settings for networks where the site's DNS is poisoned; when set, it is tried
 * first and the system DNS result is kept as fallback.
 */
object Api {
    private const val TAG = "CT_Api"
    const val HOST = "cosplaytele.com"
    const val BASE = "https://cosplaytele.com"

    private const val UA = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 " +
        "(KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    /** Last error message, surfaced in the UI so failures are visible. */
    @Volatile
    var lastError: String = ""

    /**
     * DNS that uses the system resolver (VPN/proxy aware), and only pins an IP
     * when the user explicitly configured one in Settings.
     */
    private val siteDns = object : Dns {
        override fun lookup(hostname: String): List<InetAddress> {
            if (!hostname.equals(HOST, ignoreCase = true)) return Dns.SYSTEM.lookup(hostname)
            val result = mutableListOf<InetAddress>()
            val pinned = com.cosplaytele.app.data.Settings.hostIp
            if (pinned.isNotEmpty()) {
                runCatching { InetAddress.getByName(pinned) }
                    .onSuccess { if (!result.contains(it)) result.add(it) }
                    .onFailure { Log.w(TAG, "pinned IP invalid: $pinned") }
            }
            runCatching {
                Dns.SYSTEM.lookup(hostname).forEach { if (!result.contains(it)) result.add(it) }
            }
            return if (result.isEmpty()) Dns.SYSTEM.lookup(hostname) else result
        }
    }

    @Volatile
    private var client: OkHttpClient? = null

    private fun buildClient() = OkHttpClient.Builder()
        .dns(siteDns)
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .callTimeout(40, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()

    private fun client(): OkHttpClient = client ?: synchronized(this) { client ?: buildClient().also { client = it } }

    /** Rebuild the client after network settings change (pinned IP). */
    fun invalidate() {
        synchronized(this) { client = null }
    }

    /** Configured client (site-aware DNS, redirects, timeouts) for binary downloads. */
    fun downloadClient(): OkHttpClient = client()

    /** GET with a few retries — Cloudflare occasionally drops keep-alive connections. */
    fun get(path: String, tries: Int = 3): String {
        val url = if (path.startsWith("http")) path else BASE + path
        var last: Exception? = null
        repeat(tries) { attempt ->
            try {
                val req = Request.Builder()
                    .url(url)
                    .header("User-Agent", UA)
                    .header("Accept", "application/json,text/html;q=0.9,*/*;q=0.8")
                    .header("Accept-Language", "en-US,en;q=0.9")
                    .header("Connection", "close")
                    .build()
                client().newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) throw IllegalStateException("HTTP ${resp.code}")
                    val body = resp.body?.string() ?: throw IllegalStateException("empty body")
                    if (body.length < 2) throw IllegalStateException("short body")
                    lastError = ""
                    return body
                }
            } catch (e: Exception) {
                last = e
                lastError = describe(e)
                Log.w(TAG, "GET $url attempt $attempt failed: ${e.message}")
                if (attempt < tries - 1) Thread.sleep(400L * (attempt + 1))
            }
        }
        throw last ?: IllegalStateException("GET failed")
    }

    /** Turn an exception into a short, user-readable reason. */
    private fun describe(e: Exception): String = when (e) {
        is java.net.UnknownHostException -> "DNS resolve failed (try VPN or set an IP in Settings)"
        is javax.net.ssl.SSLException -> "TLS handshake failed (check proxy/VPN)"
        is java.net.SocketTimeoutException -> "Connection timed out (network slow or blocked)"
        is java.io.IOException -> "Network error: ${e.message ?: "I/O failure"}"
        else -> "${e.javaClass.simpleName}: ${e.message ?: "unknown"}"
    }

    fun json(path: String): JSONObject = JSONObject(get(path))
    fun jsonArray(path: String): JSONArray = JSONArray(get(path))

    /**
     * Read a response header via GET (HEAD is often stripped / blocked by CDNs,
     * which used to make the random banner always pick page 1).
     */
    fun header(path: String, name: String): String? = try {
        val url = if (path.startsWith("http")) path else BASE + path
        val req = Request.Builder().url(url)
            .header("User-Agent", UA).header("Connection", "close").build()
        client().newCall(req).execute().use { resp: Response -> resp.header(name) }
    } catch (e: Exception) {
        lastError = describe(e)
        null
    }

    /** Total page count for a posts query, from X-WP-TotalPages (or X-WP-Total / size). */
    fun totalPages(path: String, perPage: Int = 1): Int {
        header(path, "X-WP-TotalPages")?.toIntOrNull()?.let { if (it > 0) return it }
        val total = header(path, "X-WP-Total")?.toIntOrNull() ?: 0
        return if (total > 0 && perPage > 0) (total + perPage - 1) / perPage else 0
    }

    fun imageHeaders(): Map<String, String> = mapOf(
        "User-Agent" to UA,
        "Accept" to "image/avif,image/webp,image/apng,image/*,*/*;q=0.8",
        "Referer" to BASE + "/",
    )
}

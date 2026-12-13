package com.enrp.launcher.endless

import okhttp3.ConnectionPool
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit

/**
 * ENDLESS: ONE HTTP client for the whole app (launcher + Infinia).
 *
 * Before, every API call opened a brand-new HttpURLConnection (new TCP + TLS handshake each time, 2-4 extra round
 * trips on mobile data). OkHttp keeps the HTTPS connection open and reuses it (connection pool, HTTP/2 when the
 * server offers it, transparent gzip), so after the first request each call costs a single round trip.
 *
 * Blocking – call from Dispatchers.IO / a worker thread (EndlessApi and InfiniaApi do).
 */
object EndlessHttp {

    private val JSON = "application/json; charset=utf-8".toMediaType()

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(5, 5, TimeUnit.MINUTES))
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)        // hard cap: a call can never hang the UI flow forever
            .retryOnConnectionFailure(true)           // stale pooled connection -> one silent retry on a fresh one
            .build()
    }

    /** longer timeouts for uploads (Infinia photos) */
    val uploadClient: OkHttpClient by lazy {
        client.newBuilder().readTimeout(30, TimeUnit.SECONDS).writeTimeout(45, TimeUnit.SECONDS)
            .callTimeout(60, TimeUnit.SECONDS).build()
    }

    class HttpFail(message: String, val retryable: Boolean) : Exception(message)

    /**
     * POSTs [body] as JSON to [url] and returns the "data" of {"ok":true,"data":...}.
     * {"ok":false,"error":"..."} becomes [HttpFail] with the server's (player-readable) message.
     * [retries] = extra attempts for network failures; only use it for requests that are safe to repeat.
     */
    fun postJson(url: String, body: JSONObject, retries: Int = 0, upload: Boolean = false): Any? {
        if (!url.startsWith("https://") && !com.enrp.game.BuildConfig.DEBUG)
            throw HttpFail("The game service is not available right now. Please try again later.", false)
        var attempt = 0
        while (true) {
            try {
                return postOnce(url, body, upload)
            } catch (e: HttpFail) {
                if (!e.retryable || attempt >= retries) throw e
            }
            attempt++
            try { Thread.sleep(400L * attempt) } catch (_: InterruptedException) { throw HttpFail("Cancelled.", false) }
        }
    }

    private fun postOnce(url: String, body: JSONObject, upload: Boolean): Any? {
        val req = Request.Builder().url(url)
            .header("Accept", "application/json")
            .post(body.toString().toRequestBody(JSON))
            .build()
        try {
            (if (upload) uploadClient else client).newCall(req).execute().use { res ->
                val text = res.body?.string() ?: ""
                val json = try { JSONObject(text) } catch (e: Exception) {
                    throw HttpFail(
                        if (res.code >= 500) "Server is not available (HTTP ${res.code}). Try again later."
                        else "Unexpected answer from the server (HTTP ${res.code}).",
                        res.code >= 500)
                }
                if (!json.optBoolean("ok")) {
                    // 5xx = server-side trouble (DB restart...) -> worth one retry for safe requests
                    throw HttpFail(json.optString("error", "Server error, try again."), res.code >= 500)
                }
                return json.opt("data").let { if (it == JSONObject.NULL) null else it }
            }
        } catch (e: HttpFail) { throw e
        } catch (e: UnknownHostException) { throw HttpFail("No internet connection.", true)
        } catch (e: SocketTimeoutException) { throw HttpFail("Server is not responding. Try again.", true)
        } catch (e: java.io.InterruptedIOException) { throw HttpFail("Server is not responding. Try again.", true)
        } catch (e: IOException) { throw HttpFail("Connection problem. Check your internet.", true) }
    }

    /** GET raw bytes (Infinia photos). Uses the shared pool. Throws IOException on failure. */
    fun getBytes(url: String): ByteArray {
        val req = Request.Builder().url(url).get().build()
        client.newCall(req).execute().use { res ->
            if (!res.isSuccessful) throw IOException("HTTP ${res.code}")
            return res.body?.bytes() ?: throw IOException("empty body")
        }
    }
}

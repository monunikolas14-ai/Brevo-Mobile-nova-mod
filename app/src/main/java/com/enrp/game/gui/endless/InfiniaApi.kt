package com.enrp.game.gui.endless

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Base64
import android.util.LruCache
import android.view.PixelCopy
import android.view.SurfaceView
import android.widget.ImageView
import com.enrp.game.R
import com.enrp.game.core.Samp
import com.enrp.launcher.endless.EndlessConfig
import com.enrp.launcher.endless.EndlessHttp
import com.enrp.launcher.endless.Session
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executors

/** INFINIA backend calls (server/infinia-api). All callbacks arrive on the main thread. */
object InfiniaApi {

    class Fail(message: String) : Exception(message)

    private val main = Handler(Looper.getMainLooper())
    private val pool = Executors.newFixedThreadPool(3)

    private fun session() = Session(Samp.activity)

    /** the character being played = the Infinia account */
    val me: String get() = session().characterName ?: ""

    fun call(action: String, params: Map<String, Any?> = emptyMap(), onError: (String) -> Unit, onOk: (Any?) -> Unit) {
        pool.execute {
            val result: Pair<Any?, String?> = try {
                Pair(callBlocking(action, params), null)
            } catch (e: Fail) { Pair(null, e.message ?: "Something went wrong")
            } catch (e: com.enrp.launcher.endless.InfiniaDirectDb.Fail) { Pair(null, e.message ?: "Something went wrong")
            } catch (e: java.sql.SQLException) {
                android.util.Log.w("Infinia", "$action failed", e)
                Pair(null, "Infinia server is not reachable. Try again")
            } catch (e: java.net.UnknownHostException) { Pair(null, "No internet connection")
            } catch (e: java.net.SocketTimeoutException) { Pair(null, "Infinia is not responding")
            } catch (e: Exception) { Pair(null, "Connection problem") }
            main.post { if (result.second != null) onError(result.second!!) else onOk(result.first) }
        }
    }

    private fun callBlocking(action: String, params: Map<String, Any?>): Any? {
        // ENDLESS: direct database mode - Infinia lives in the same MySQL database as the launcher
        if (EndlessConfig.USE_DIRECT_DB) {
            val s = session()
            return com.enrp.launcher.endless.InfiniaDirectDb.call(action, s.token ?: "", s.characterName ?: "", params)
        }
        val url = EndlessConfig.INFINIA_URL
        if (url.isBlank() || url.contains("YOUR")) throw Fail("Infinia is not available yet")
        val s = session()
        val body = JSONObject().put("action", action).put("token", s.token ?: "").put("as", s.characterName ?: "")
        for ((k, v) in params) body.put(k, v)   // null = key left out (same as before)
        // ENDLESS: shared pooled HTTPS client (one kept-alive connection instead of a new one per tap);
        // only read-only actions are retried after a network hiccup
        val safe = action in READ_ONLY
        return try {
            EndlessHttp.postJson(url, body, retries = if (safe) 1 else 0, upload = action == "upload_photo")
        } catch (e: EndlessHttp.HttpFail) { throw Fail(e.message ?: "Connection problem") }
    }

    private val READ_ONLY = setOf("me", "feed", "explore", "post", "comments", "profile", "search", "followers",
        "following", "stories", "story_list", "inbox", "activity", "reports")

    fun imgUrl(id: Int): String = EndlessConfig.INFINIA_URL.trimEnd('/') + "/img/" + id

    // ------------------------------------------------------------------ images
    private val cache = object : LruCache<Int, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: Int, value: Bitmap) = value.byteCount
    }
    private val imgPool = Executors.newFixedThreadPool(4)

    /** loads picture [id] into [iv] (0 = empty avatar) */
    fun load(id: Int, iv: ImageView, maxSide: Int = 1080) {
        iv.tag = id
        if (id <= 0) { iv.setImageDrawable(null); return }
        cache.get(id)?.let { iv.setImageBitmap(it); return }
        iv.setImageDrawable(null)
        imgPool.execute {
            val bmp = try {
                val bytes = if (EndlessConfig.USE_DIRECT_DB) {
                    com.enrp.launcher.endless.InfiniaDirectDb.photo(id) ?: throw Fail("missing")
                } else {
                    EndlessHttp.getBytes(imgUrl(id))
                }
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                var sample = 1
                while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            } catch (e: Exception) { null }
            if (bmp != null) {
                cache.put(id, bmp)
                main.post { if (iv.tag == id) iv.setImageBitmap(bmp) }
            }
        }
    }

    // ------------------------------------------------------------------ in-game camera
    private val copyThread by lazy { HandlerThread("infinia-capture").apply { start() } }

    /** screenshot of the game picture (without HUD / panels) */
    fun capture(onError: (String) -> Unit, onOk: (Bitmap) -> Unit) {
        val sv = Samp.activity.findViewById<SurfaceView>(R.id.main_sv)
        if (sv == null || sv.width <= 0 || sv.height <= 0) { onError("Camera is not available"); return }
        val bmp = Bitmap.createBitmap(sv.width, sv.height, Bitmap.Config.ARGB_8888)
        try {
            PixelCopy.request(sv, bmp, { res ->
                main.post { if (res == PixelCopy.SUCCESS) onOk(bmp) else onError("Could not take the photo") }
            }, Handler(copyThread.looper))
        } catch (e: Exception) { onError("Could not take the photo") }
    }

    /** JPEG, longest side 1080 px, as base64 for upload */
    fun toJpegBase64(src: Bitmap, square: Boolean = false): String {
        var b = src
        if (square) {
            val side = minOf(b.width, b.height)
            b = Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side)
        }
        val max = if (square) 640 else 1080
        val scale = minOf(1f, max.toFloat() / maxOf(b.width, b.height))
        if (scale < 1f) b = Bitmap.createScaledBitmap(b, (b.width * scale).toInt(), (b.height * scale).toInt(), true)
        val out = ByteArrayOutputStream()
        b.compress(Bitmap.CompressFormat.JPEG, 74, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    /** upload a picture, then [onOk] with its id */
    fun upload(bmp: Bitmap, square: Boolean, onError: (String) -> Unit, onOk: (Int) -> Unit) {
        pool.execute {
            val b64 = try { toJpegBase64(bmp, square) } catch (e: Exception) { "" }
            main.post {
                if (b64.isEmpty()) onError("Could not prepare the photo")
                else call("upload_photo", mapOf("jpeg" to b64), onError) { id -> onOk((id as? Number)?.toInt() ?: 0) }
            }
        }
    }
}

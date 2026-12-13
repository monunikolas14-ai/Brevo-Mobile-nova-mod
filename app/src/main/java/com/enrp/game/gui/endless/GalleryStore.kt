package com.enrp.game.gui.endless

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.os.Build
import android.provider.MediaStore
import android.util.LruCache
import com.enrp.game.core.Samp
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** ENDLESS gallery: in-game photos kept in the app's own storage (files/gallery). No permissions needed. */
object GalleryStore {

    private val dir: File get() = File(Samp.activity.filesDir, "gallery").apply { mkdirs() }

    private val thumbs = object : LruCache<String, Bitmap>(12 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }

    /** newest first */
    fun list(): List<File> = (dir.listFiles { f -> f.name.endsWith(".jpg") } ?: emptyArray()).sortedByDescending { it.lastModified() }

    fun count(): Int = list().size

    /** saves a photo (longest side 1920 px), returns the file */
    fun save(src: Bitmap): File {
        var b = src
        val scale = minOf(1f, 1920f / maxOf(b.width, b.height))
        if (scale < 1f) b = Bitmap.createScaledBitmap(b, (b.width * scale).toInt(), (b.height * scale).toInt(), true)
        val name = "BREVO_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date()) + ".jpg"
        val f = File(dir, name)
        FileOutputStream(f).use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return f
    }

    fun delete(f: File) { thumbs.remove(f.path + "@t"); f.delete() }

    /** decoded with sampling so the longest side is about [maxSide] */
    fun load(f: File, maxSide: Int): Bitmap? = try {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.path, o)
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / (sample * 2) >= maxSide) sample *= 2
        BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (e: Throwable) { null }

    fun thumb(f: File): Bitmap? {
        val key = f.path + "@t"
        thumbs.get(key)?.let { return it }
        return load(f, 320)?.also { thumbs.put(key, it) }
    }

    /** copy to the phone's Pictures/Brevo Mobile RP (Android 10+) */
    fun exportToPhone(f: File): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        return try {
            val cr = Samp.activity.contentResolver
            val v = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, f.name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Brevo Mobile RP")
            }
            val uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v) ?: return false
            cr.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
            true
        } catch (e: Exception) { false }
    }

    // ------------------------------------------------------------------ filters
    val FILTERS = listOf("Normal", "Vivid", "Warm", "Cool", "B&W", "Vintage", "Fade")

    private fun matrix(name: String): ColorMatrix? = when (name) {
        "Vivid" -> ColorMatrix().apply { setSaturation(1.5f) }
        "Warm" -> ColorMatrix(floatArrayOf(1.12f, 0f, 0f, 0f, 8f, 0f, 1.02f, 0f, 0f, 0f, 0f, 0f, 0.88f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
        "Cool" -> ColorMatrix(floatArrayOf(0.9f, 0f, 0f, 0f, 0f, 0f, 1.0f, 0f, 0f, 0f, 0f, 0f, 1.14f, 0f, 8f, 0f, 0f, 0f, 1f, 0f))
        "B&W" -> ColorMatrix().apply { setSaturation(0f) }
        "Vintage" -> ColorMatrix(floatArrayOf(0.393f, 0.769f, 0.189f, 0f, 0f, 0.349f, 0.686f, 0.168f, 0f, 0f, 0.272f, 0.534f, 0.131f, 0f, 0f, 0f, 0f, 0f, 1f, 0f))
        "Fade" -> ColorMatrix().apply { setSaturation(0.7f); postConcat(ColorMatrix(floatArrayOf(0.85f, 0f, 0f, 0f, 30f, 0f, 0.85f, 0f, 0f, 30f, 0f, 0f, 0.85f, 0f, 30f, 0f, 0f, 0f, 1f, 0f))) }
        else -> null
    }

    fun colorFilter(name: String): ColorMatrixColorFilter? = matrix(name)?.let { ColorMatrixColorFilter(it) }

    /** new bitmap with the filter baked in */
    fun applyFilter(src: Bitmap, name: String): Bitmap {
        val m = matrix(name) ?: return src
        val out = Bitmap.createBitmap(src.width, src.height, Bitmap.Config.ARGB_8888)
        Canvas(out).drawBitmap(src, 0f, 0f, Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = ColorMatrixColorFilter(m) })
        return out
    }
}

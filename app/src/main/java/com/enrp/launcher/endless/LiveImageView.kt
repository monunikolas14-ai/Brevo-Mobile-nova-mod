package com.enrp.launcher.endless

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.os.SystemClock
import android.util.AttributeSet
import android.view.View
import com.enrp.game.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * ENDLESS live background.
 *  - The whole picture (R.drawable.endless_bg) is always visible: it is fitted inside the screen, never cropped.
 *    Space left on very wide / narrow screens is filled with a blurred, darker copy (R.drawable.endless_bg_blur)
 *    and the picture edges fade softly into it, so there are no black bars.
 *  - "Live": very slow zoom/drift of the picture + glowing city-light particles floating up.
 *  - [progress] 0..100 = cache download mode: the picture is grey and gets its colour from left to right.
 *    -1 (default) = normal colour background.
 */
class LiveImageView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    // ENDLESS premium: put your own in-game screenshot as res/drawable-nodpi/launcher_photo.jpg (or .webp / .png)
    // and it replaces the key art on every launcher screen - no code change needed.
    private val photoId: Int = context.resources.getIdentifier("launcher_photo", "drawable", context.packageName)
    private val sharp: Bitmap? = decode(if (photoId != 0) photoId else R.drawable.endless_bg)
    private val blur: Bitmap? = if (photoId != 0) sharp else decode(R.drawable.endless_bg_blur)

    private val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val grayPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        val m = ColorMatrix().apply { setSaturation(0f) }
        m.postConcat(ColorMatrix(floatArrayOf(
            0.55f, 0f, 0f, 0f, 0f,
            0f, 0.55f, 0f, 0f, 0f,
            0f, 0f, 0.55f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f)))
        colorFilter = ColorMatrixColorFilter(m)
    }
    private val featherPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val glowWarm = glowBitmap(Color.rgb(255, 190, 110))
    private val glowCool = glowBitmap(Color.rgb(190, 215, 255))
    private val glowRect = RectF()
    private val edgeLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 255, 214, 120) }

    private val blurMatrix = Matrix()
    private val sharpMatrix = Matrix()
    private val fitRect = RectF()
    private var blurShader: BitmapShader? = null

    /** -1 = normal; 0..100 = download progress (grey → colour from left to right) */
    var progress: Int = -1
        set(value) { field = value.coerceIn(-1, 100); invalidate() }

    private class Spark(var x: Float, var y: Float, val r: Float, val speed: Float, val phase: Float, val warm: Boolean)
    private val sparks = ArrayList<Spark>()
    private val rnd = java.util.Random(7)
    private val start = SystemClock.uptimeMillis()
    private var running = false

    private fun glowBitmap(color: Int): Bitmap {
        val size = 64
        val b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(size / 2f, size / 2f, size / 2f, color, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        Canvas(b).drawCircle(size / 2f, size / 2f, size / 2f, p)
        return b
    }

    private fun decode(id: Int): Bitmap? = try {
        BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
        })
    } catch (e: Throwable) { null }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        super.onSizeChanged(w, h, ow, oh)
        if (w == 0 || h == 0) return
        blur?.let { b ->
            // cover (centerCrop) for the blurred fill
            val s = max(w / b.width.toFloat(), h / b.height.toFloat())
            blurMatrix.reset()
            blurMatrix.setScale(s, s)
            blurMatrix.postTranslate((w - b.width * s) / 2f, (h - b.height * s) / 2f)
            blurShader = BitmapShader(b, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).also { it.setLocalMatrix(blurMatrix) }
        }
        sharp?.let { b ->
            // contain (fitCenter): the whole picture is visible
            val s = min(w / b.width.toFloat(), h / b.height.toFloat())
            val dw = b.width * s; val dh = b.height * s
            fitRect.set((w - dw) / 2f, (h - dh) / 2f, (w + dw) / 2f, (h + dh) / 2f)
        }
        sparks.clear()
        val n = 0   // ENDLESS premium: no floating "magic" particles over the picture
        for (i in 0 until n) {
            sparks.add(Spark(rnd.nextFloat() * w, rnd.nextFloat() * h,
                (2f + rnd.nextFloat() * 5f) * resources.displayMetrics.density,
                (6f + rnd.nextFloat() * 16f) * resources.displayMetrics.density,
                rnd.nextFloat() * 6.28f, rnd.nextFloat() < 0.6f))
        }
    }

    override fun onAttachedToWindow() { super.onAttachedToWindow(); running = true; postInvalidateOnAnimation() }
    override fun onDetachedFromWindow() { running = false; super.onDetachedFromWindow() }
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        running = isVisible && isAttachedToWindow
        if (running) postInvalidateOnAnimation()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val t = (SystemClock.uptimeMillis() - start) / 1000f

        // 1) blurred fill behind everything
        val bl = blur
        if (bl != null) canvas.drawBitmap(bl, blurMatrix, bmpPaint) else canvas.drawColor(Color.BLACK)

        // 2) the picture, fitted, with a very slow zoom (max +2.5 %) and drift
        val sp = sharp
        if (sp != null && !fitRect.isEmpty) {
            val breathe = 1f + 0.025f * (0.5f - 0.5f * cos((t / 26f) * 2f * PI.toFloat()))
            val dx = sin(t / 37f * 2f * PI.toFloat()) * fitRect.width() * 0.006f
            val dy = cos(t / 41f * 2f * PI.toFloat()) * fitRect.height() * 0.006f
            val s = fitRect.width() / sp.width * breathe
            sharpMatrix.reset()
            sharpMatrix.setScale(s, s)
            sharpMatrix.postTranslate(fitRect.centerX() - sp.width * s / 2f + dx, fitRect.centerY() - sp.height * s / 2f + dy)

            canvas.save()
            canvas.clipRect(fitRect)
            if (progress < 0) {
                canvas.drawBitmap(sp, sharpMatrix, bmpPaint)
            } else {
                canvas.drawBitmap(sp, sharpMatrix, grayPaint)
                val edge = fitRect.left + fitRect.width() * progress / 100f
                canvas.save()
                canvas.clipRect(fitRect.left, fitRect.top, edge, fitRect.bottom)
                canvas.drawBitmap(sp, sharpMatrix, bmpPaint)
                canvas.restore()
                if (progress in 1..99) canvas.drawRect(edge - 1.5f, fitRect.top, edge + 1.5f, fitRect.bottom, edgeLinePaint)
            }
            canvas.restore()
            drawFeather(canvas, w, h)
        }

        // 3) floating city lights
        for (p in sparks) {
            p.y -= p.speed / 60f
            p.x += sin(t * 0.6f + p.phase) * 0.15f
            if (p.y < -p.r * 4) { p.y = h + p.r * 4; p.x = rnd.nextFloat() * w }
            val tw = 0.35f + 0.65f * (0.5f + 0.5f * sin(t * 1.7f + p.phase))
            glowPaint.alpha = ((if (p.warm) 150 else 120) * tw).toInt()
            glowRect.set(p.x - p.r * 3f, p.y - p.r * 3f, p.x + p.r * 3f, p.y + p.r * 3f)
            canvas.drawBitmap(if (p.warm) glowWarm else glowCool, null, glowRect, glowPaint)
        }

        if (running) postInvalidateOnAnimation()
    }

    /** soft fade from the picture edge into the blurred fill (only where there is free space) */
    private fun drawFeather(canvas: Canvas, w: Float, h: Float) {
        val bs = blurShader ?: return
        val fw = fitRect.width() * 0.05f
        val fh = fitRect.height() * 0.07f
        if (fitRect.left > 0.5f) feather(canvas, bs, RectF(fitRect.left - 1f, fitRect.top, fitRect.left + fw, fitRect.bottom), true, true)
        if (fitRect.right < w - 0.5f) feather(canvas, bs, RectF(fitRect.right - fw, fitRect.top, fitRect.right + 1f, fitRect.bottom), true, false)
        if (fitRect.top > 0.5f) feather(canvas, bs, RectF(fitRect.left, fitRect.top - 1f, fitRect.right, fitRect.top + fh), false, true)
        if (fitRect.bottom < h - 0.5f) feather(canvas, bs, RectF(fitRect.left, fitRect.bottom - fh, fitRect.right, fitRect.bottom + 1f), false, false)
    }

    private fun feather(canvas: Canvas, bs: BitmapShader, r: RectF, horizontal: Boolean, startOpaque: Boolean) {
        val a = Color.BLACK; val z = Color.TRANSPARENT
        val g = if (horizontal) LinearGradient(r.left, 0f, r.right, 0f, if (startOpaque) a else z, if (startOpaque) z else a, Shader.TileMode.CLAMP)
                else LinearGradient(0f, r.top, 0f, r.bottom, if (startOpaque) a else z, if (startOpaque) z else a, Shader.TileMode.CLAMP)
        featherPaint.shader = ComposeShader(bs, g, PorterDuff.Mode.DST_IN)
        canvas.drawRect(r, featherPaint)
        featherPaint.shader = null
    }
}

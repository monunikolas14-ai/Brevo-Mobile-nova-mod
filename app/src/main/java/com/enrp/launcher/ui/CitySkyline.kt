package com.enrp.launcher.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.View
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * ENDLESS: animated launcher background – starry night, red/magenta aurora wave, skyline with coloured windows,
 * a dark river with red / white light streaks and slowly floating lights (bokeh).
 * The static part is painted once into a bitmap; only stars, lights and a few windows are animated (~30 fps).
 *
 * [sun] = big setting sun behind the skyline (home screen).
 */
class CitySkyline(context: Context, var sun: Boolean = false) : View(context) {

    private val rnd = Random(11)
    private var base: Bitmap? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var t = 0f
    private var last = 0L

    private class Star(val x: Float, val y: Float, val r: Float, val ph: Float)
    private class Bokeh(var x: Float, var y: Float, val r: Float, val vx: Float, val vy: Float, val color: Int, val ph: Float)
    private class Win(val x: Float, val y: Float, val w: Float, val h: Float, val color: Int, val ph: Float, val speed: Float)

    private val stars = ArrayList<Star>()
    private val bokeh = ArrayList<Bokeh>()
    private val blinking = ArrayList<Win>()
    private var horizon = 0f

    private val windowColors = intArrayOf(
        Color.parseColor("#E9D5FF"), Color.parseColor("#C084FC"), Color.parseColor("#7DD3FC"),
        Color.parseColor("#F0ABFC"), Color.parseColor("#E6E0FF")
    )

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        base?.recycle(); base = null
        if (w > 0 && h > 0) build(w, h)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        base?.recycle(); base = null
    }

    private fun build(w: Int, h: Int) {
        // the static picture is painted at most 1280 px wide to keep memory low (scaled when drawn)
        val scale = min(1f, 1280f / w)
        val bw = (w * scale).toInt().coerceAtLeast(1); val bh = (h * scale).toInt().coerceAtLeast(1)
        val bmp = try { Bitmap.createBitmap(bw, bh, Bitmap.Config.RGB_565) } catch (e: OutOfMemoryError) { null } ?: return
        val c = Canvas(bmp)
        blinking.clear()
        val W = bw.toFloat(); val H = bh.toFloat()
        horizon = h * 0.74f
        val hz = H * 0.74f
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // sky
        p.shader = LinearGradient(0f, 0f, 0f, hz, intArrayOf(Color.parseColor("#05030C"), Color.parseColor("#0E0820"), Color.parseColor("#2A0F3D")),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W, hz, p); p.shader = null

        // aurora: a few soft red / magenta waves across the sky
        fun wave(y0: Float, amp: Float, thick: Float, color: Int, blur: Float, phase: Float) {
            val path = Path()
            path.moveTo(-20f, y0)
            var x = -20f
            while (x <= W + 20f) { path.lineTo(x, y0 + sin(x / W * 6.28f * 1.1f + phase) * amp + sin(x / W * 15f + phase) * amp * 0.25f); x += 8f }
            p.style = Paint.Style.STROKE; p.strokeWidth = thick; p.color = color
            p.maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
            c.drawPath(path, p)
            p.maskFilter = null; p.style = Paint.Style.FILL
        }
        wave(H * 0.30f, H * 0.07f, H * 0.16f, Color.parseColor("#3A5B21B6"), H * 0.08f, 0.6f)
        wave(H * 0.27f, H * 0.06f, H * 0.05f, Color.parseColor("#55A21CAF"), H * 0.03f, 0.9f)
        wave(H * 0.36f, H * 0.05f, H * 0.03f, Color.parseColor("#304C1D95"), H * 0.03f, 2.1f)

        // sun
        if (sun) {
            val cx = W * 0.72f; val cy = hz - H * 0.02f; val r = H * 0.13f
            p.shader = RadialGradient(cx, cy, r * 2.6f, Color.parseColor("#55C026D3"), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r * 2.6f, p)
            p.shader = LinearGradient(0f, cy - r, 0f, cy + r, Color.parseColor("#F0ABFC"), Color.parseColor("#7C3AED"), Shader.TileMode.CLAMP)
            c.drawCircle(cx, cy, r, p); p.shader = null
        }

        // skyline: 3 layers back -> front
        val layers = listOf(
            Triple(Color.parseColor("#1E1433"), 0.20f to 0.46f, 0.05f),
            Triple(Color.parseColor("#120E1C"), 0.14f to 0.40f, 0.18f),
            Triple(Color.parseColor("#0B0912"), 0.08f to 0.30f, 0.32f),
        )
        for ((li, layer) in layers.withIndex()) {
            val (col, hr, winChance) = layer
            var x = -rnd.nextFloat() * W * 0.03f
            while (x < W) {
                val bw2 = W * (0.025f + rnd.nextFloat() * 0.055f)
                val bh2 = H * (hr.first + rnd.nextFloat() * (hr.second - hr.first))
                val top = hz - bh2
                p.color = col
                c.drawRect(x, top, x + bw2, hz, p)
                if (rnd.nextFloat() < 0.18f) c.drawRect(x + bw2 * 0.45f, top - H * 0.03f, x + bw2 * 0.5f, top, p) // antenna
                // windows
                val ws = max(2f, H * 0.008f)
                var wy = top + ws * 2
                while (wy < hz - ws * 2) {
                    var wx = x + ws * 1.2f
                    while (wx < x + bw2 - ws * 1.5f) {
                        if (rnd.nextFloat() < winChance) {
                            val wc = windowColors[rnd.nextInt(windowColors.size)]
                            p.color = (wc and 0x00FFFFFF) or ((if (li == 2) 0xC0 else 0x70) shl 24)
                            c.drawRect(wx, wy, wx + ws, wy + ws * 1.1f, p)
                            if (li == 2 && rnd.nextFloat() < 0.04f && blinking.size < 40)
                                blinking += Win(wx / scale, wy / scale, ws / scale, ws * 1.1f / scale, wc, rnd.nextFloat() * 6f, 0.4f + rnd.nextFloat())
                        }
                        wx += ws * 2.2f
                    }
                    wy += ws * 2.6f
                }
                x += bw2 + W * 0.004f
            }
        }

        // river + reflections
        p.shader = LinearGradient(0f, hz, 0f, H, Color.parseColor("#110A1F"), Color.parseColor("#05030B"), Shader.TileMode.CLAMP)
        c.drawRect(0f, hz, W, H, p); p.shader = null
        p.color = Color.parseColor("#3A2C55"); c.drawRect(0f, hz, W, hz + max(1f, H * 0.003f), p)
        for (i in 0 until 46) {
            val y = hz + H * 0.02f + rnd.nextFloat() * (H - hz) * 0.9f
            val len = W * (0.02f + rnd.nextFloat() * 0.10f)
            val x0 = rnd.nextFloat() * W
            val red = rnd.nextFloat() < 0.45f
            p.color = if (red) Color.parseColor("#80C026D3") else Color.parseColor("#55E6E0FF")
            p.alpha = (40 + rnd.nextInt(110))
            c.drawRect(x0, y, x0 + len, y + max(1f, H * 0.0035f), p)
        }
        // centre reflection column (like light from the city)
        for (i in 0 until 16) {
            val y = hz + H * 0.03f + i * (H - hz) * 0.055f
            val len = W * (0.10f + rnd.nextFloat() * 0.12f) * (1f - i / 22f)
            val cx = W * (if (sun) 0.72f else 0.78f)
            p.color = Color.parseColor("#A855F7"); p.alpha = (70 - i * 3).coerceAtLeast(15)
            c.drawRect(cx - len / 2, y, cx + len / 2, y + max(1f, H * 0.004f), p)
        }

        // vignette for readable UI
        p.shader = RadialGradient(W / 2f, H * 0.45f, max(W, H) * 0.8f, Color.TRANSPARENT, Color.parseColor("#B0000000"), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, W, H, p); p.shader = null

        base = bmp

        stars.clear(); bokeh.clear()
        repeat(60) { stars += Star(rnd.nextFloat() * w, rnd.nextFloat() * h * 0.55f, (0.6f + rnd.nextFloat() * 1.3f) * resources.displayMetrics.density * 0.7f, rnd.nextFloat() * 6f) }
        val bc = intArrayOf(Color.parseColor("#E04BF0"), Color.parseColor("#A855F7"), Color.parseColor("#7DD3FC"))
        repeat(16) {
            bokeh += Bokeh(rnd.nextFloat() * w, rnd.nextFloat() * h, h * (0.006f + rnd.nextFloat() * 0.012f),
                (rnd.nextFloat() - 0.5f) * w * 0.006f, -h * (0.004f + rnd.nextFloat() * 0.01f), bc[rnd.nextInt(bc.size)], rnd.nextFloat() * 6f)
        }
    }

    private val dst = android.graphics.Rect()

    override fun onDraw(canvas: Canvas) {
        val w = width; val h = height
        if (w == 0 || h == 0) return
        if (base == null) build(w, h)
        val now = System.nanoTime()
        val dt = if (last == 0L) 0f else ((now - last) / 1e9f).coerceAtMost(0.1f)
        last = now; t += dt

        base?.let { dst.set(0, 0, w, h); canvas.drawBitmap(it, null, dst, paint) } ?: canvas.drawColor(Ui.BG)

        paint.shader = null; paint.style = Paint.Style.FILL
        for (s in stars) {
            paint.color = Color.WHITE
            paint.alpha = (120 + 110 * sin(t * 1.4f + s.ph)).toInt().coerceIn(15, 230)
            canvas.drawCircle(s.x, s.y, s.r, paint)
        }
        for (b in blinking) {
            val a = (0.5f + 0.5f * sin(t * b.speed + b.ph))
            paint.color = b.color; paint.alpha = (a * 220).toInt()
            canvas.drawRect(b.x, b.y, b.x + b.w, b.y + b.h, paint)
        }
        for (b in bokeh) {
            b.x += b.vx * dt; b.y += b.vy * dt
            if (b.y < -b.r * 3) { b.y = h + b.r * 3; b.x = rnd.nextFloat() * w }
            if (b.x < -b.r * 3) b.x = w + b.r * 2 else if (b.x > w + b.r * 3) b.x = -b.r * 2
            val a = 0.35f + 0.25f * sin(t * 0.8f + b.ph)
            paint.color = b.color; paint.alpha = (a * 255).toInt().coerceIn(0, 255)
            paint.shader = RadialGradient(b.x, b.y, b.r * 2.2f, (b.color and 0x00FFFFFF) or ((a * 200).toInt() shl 24), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            canvas.drawCircle(b.x, b.y, b.r * 2.2f, paint)
            paint.shader = null
        }
        postInvalidateDelayed(33)
    }
}

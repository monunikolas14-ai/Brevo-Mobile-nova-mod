package com.enrp.launcher.endless

import android.content.Context
import android.graphics.*
import android.util.AttributeSet
import android.view.View
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * Live "night city" background drawn in code: skyline with windows switching on/off,
 * cars with head/tail lights driving both ways, people walking on the sidewalk.
 * If you prefer a real video, put res/raw/endless_bg.mp4 – activities use it automatically.
 *
 * app:theme via [palette]: 0 = blue night (home), 1 = purple (characters)
 */
class NightCityView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {

    var palette: Int = 0
        set(value) { field = value; built = false; invalidate() }

    private val rnd = Random(7)
    private var built = false
    private var lastFrame = 0L
    private var time = 0f

    private class Building(val rect: RectF, val layer: Int, val windows: MutableList<Window>)
    private class Window(val rect: RectF, var on: Boolean, var timer: Float)
    private class Car(var x: Float, val lane: Int, val speed: Float, val color: Int)
    private class Walker(var x: Float, val speed: Float, val height: Float, var phase: Float)
    private class Star(val x: Float, val y: Float, val r: Float, val phase: Float)

    private val buildings = mutableListOf<Building>()
    private val cars = mutableListOf<Car>()
    private val walkers = mutableListOf<Walker>()
    private val stars = mutableListOf<Star>()

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private var skyShader: Shader? = null
    private var roadTop = 0f

    private val skyTop get() = if (palette == 1) 0xFF0E0620.toInt() else 0xFF050A18.toInt()
    private val skyBottom get() = if (palette == 1) 0xFF3A1460.toInt() else 0xFF1B2A4E.toInt()
    private val layerColors get() = if (palette == 1)
        intArrayOf(0xFF241038.toInt(), 0xFF1A0B2A.toInt(), 0xFF10061C.toInt())
    else intArrayOf(0xFF16213A.toInt(), 0xFF0E1628.toInt(), 0xFF080D19.toInt())
    private val windowOn get() = if (palette == 1) 0xFFE9B8FF.toInt() else 0xFFFFD58A.toInt()

    private fun build(w: Int, h: Int) {
        buildings.clear(); cars.clear(); walkers.clear(); stars.clear()
        roadTop = h * 0.80f
        skyShader = LinearGradient(0f, 0f, 0f, roadTop, skyTop, skyBottom, Shader.TileMode.CLAMP)

        repeat(70) { stars += Star(rnd.nextFloat() * w, rnd.nextFloat() * h * 0.45f, 0.8f + rnd.nextFloat() * 1.6f, rnd.nextFloat() * 6f) }

        for (layer in 0..2) {
            var x = -rnd.nextFloat() * 40f
            val minH = h * (0.18f + layer * 0.06f)
            val maxH = h * (0.62f - layer * 0.10f)
            while (x < w) {
                val bw = w * (0.04f + rnd.nextFloat() * 0.07f)
                val bh = minH + rnd.nextFloat() * (maxH - minH)
                val rect = RectF(x, roadTop - bh, x + bw, roadTop)
                val wins = mutableListOf<Window>()
                val ws = max(4f, bw / 9f)
                var wy = rect.top + ws * 1.5f
                while (wy < rect.bottom - ws * 2) {
                    var wx = rect.left + ws
                    while (wx < rect.right - ws * 1.5f) {
                        wins += Window(RectF(wx, wy, wx + ws * 0.7f, wy + ws), rnd.nextFloat() < 0.45f, rnd.nextFloat() * 8f)
                        wx += ws * 1.6f
                    }
                    wy += ws * 1.9f
                }
                buildings += Building(rect, layer, wins)
                x += bw + rnd.nextFloat() * w * 0.012f
            }
        }

        repeat(7) { i ->
            val lane = i % 2
            cars += Car(rnd.nextFloat() * w, lane, (if (lane == 0) 1 else -1) * (w * (0.10f + rnd.nextFloat() * 0.08f)),
                listOf(0xFFFFFFFF, 0xFFDDE6FF, 0xFFFFE8B0).random(rnd).toInt())
        }
        repeat(6) {
            walkers += Walker(rnd.nextFloat() * w, (if (rnd.nextBoolean()) 1 else -1) * w * (0.012f + rnd.nextFloat() * 0.01f),
                h * (0.06f + rnd.nextFloat() * 0.015f), rnd.nextFloat() * 6f)
        }
        // draw back-to-front
        buildings.sortBy { -it.layer }
        built = true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { built = false }

    override fun onDraw(canvas: Canvas) {
        val w = width; val h = height
        if (w == 0 || h == 0) return
        if (!built) build(w, h)

        val now = System.nanoTime()
        val dt = if (lastFrame == 0L) 0f else ((now - lastFrame) / 1e9f).coerceAtMost(0.05f)
        lastFrame = now
        time += dt

        // sky
        paint.shader = skyShader
        canvas.drawRect(0f, 0f, w.toFloat(), roadTop, paint)
        paint.shader = null

        // stars
        for (s in stars) {
            paint.color = Color.WHITE
            paint.alpha = (110 + 100 * sin(time * 1.3f + s.phase)).toInt().coerceIn(20, 230)
            canvas.drawCircle(s.x, s.y, s.r, paint)
        }
        paint.alpha = 255

        // buildings + windows switching on/off
        val colors = layerColors
        for (b in buildings) {
            paint.color = colors[b.layer.coerceIn(0, 2)]
            canvas.drawRect(b.rect, paint)
            if (b.layer == 0) continue // far layer: no windows, keeps it calm
            for (win in b.windows) {
                win.timer -= dt
                if (win.timer <= 0f) {
                    win.on = rnd.nextFloat() < 0.5f
                    win.timer = 3f + rnd.nextFloat() * 10f
                }
                if (win.on) {
                    paint.color = windowOn
                    paint.alpha = if (b.layer == 2) 235 else 150
                    canvas.drawRect(win.rect, paint)
                }
            }
            paint.alpha = 255
        }

        // sidewalk + road
        val sidewalk = h * 0.035f
        paint.color = if (palette == 1) 0xFF1C1028.toInt() else 0xFF12161F.toInt()
        canvas.drawRect(0f, roadTop, w.toFloat(), roadTop + sidewalk, paint)
        paint.color = if (palette == 1) 0xFF120A1C.toInt() else 0xFF0A0D13.toInt()
        canvas.drawRect(0f, roadTop + sidewalk, w.toFloat(), h.toFloat(), paint)
        paint.color = 0x55FFFFFF
        val laneY = roadTop + sidewalk + (h - roadTop - sidewalk) * 0.5f
        var dx = -((time * w * 0.05f) % 60f)
        while (dx < w) { canvas.drawRect(dx, laneY - 1.5f, dx + 30f, laneY + 1.5f, paint); dx += 60f }

        // walkers on the sidewalk (simple silhouettes with a walk cycle)
        for (p in walkers) {
            p.x += p.speed * dt
            if (p.x > w + 30) p.x = -30f
            if (p.x < -30) p.x = w + 30f
            p.phase += dt * 6f
            val baseY = roadTop + sidewalk * 0.6f
            paint.color = 0xFF05060A.toInt()
            val bodyTop = baseY - p.height
            canvas.drawCircle(p.x, bodyTop + p.height * 0.1f, p.height * 0.09f, paint)
            canvas.drawRoundRect(p.x - p.height * 0.09f, bodyTop + p.height * 0.2f, p.x + p.height * 0.09f,
                bodyTop + p.height * 0.62f, 6f, 6f, paint)
            val swing = sin(p.phase) * p.height * 0.12f
            paint.strokeWidth = p.height * 0.07f
            paint.strokeCap = Paint.Cap.ROUND
            canvas.drawLine(p.x, bodyTop + p.height * 0.6f, p.x + swing, baseY, paint)
            canvas.drawLine(p.x, bodyTop + p.height * 0.6f, p.x - swing, baseY, paint)
        }

        // cars: headlights moving right (near lane), tail lights moving left (far lane)
        for (c in cars) {
            c.x += c.speed * dt
            if (c.x > w + 200) c.x = -200f
            if (c.x < -200) c.x = w + 200f
            val y = if (c.lane == 0) laneY + (h - laneY) * 0.45f else roadTop + sidewalk + (laneY - roadTop - sidewalk) * 0.5f
            val head = c.lane == 0
            val col = if (head) c.color else 0xFFFF3B3B.toInt()
            val r = if (head) h * 0.012f else h * 0.008f
            glow.shader = RadialGradient(c.x, y, r * 7f, (col and 0x00FFFFFF) or 0x66000000, 0, Shader.TileMode.CLAMP)
            canvas.drawCircle(c.x, y, r * 7f, glow)
            glow.shader = null
            paint.color = col
            canvas.drawCircle(c.x, y, r, paint)
            canvas.drawCircle(c.x - (if (head) 1 else -1) * r * 4f, y, r, paint)
            if (head) { // light beam on the road
                glow.shader = LinearGradient(c.x, y, c.x + w * 0.12f, y, 0x40FFF6D8, 0, Shader.TileMode.CLAMP)
                val beam = Path().apply {
                    moveTo(c.x, y - r); lineTo(c.x + w * 0.12f, y - r * 3); lineTo(c.x + w * 0.12f, y + r * 3); lineTo(c.x, y + r); close()
                }
                canvas.drawPath(beam, glow)
                glow.shader = null
            }
        }

        // soft vignette so UI on top stays readable
        paint.shader = RadialGradient(w / 2f, h / 2f, max(w, h) * 0.75f, 0x00000000, 0xAA000000.toInt(), Shader.TileMode.CLAMP)
        canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), paint)
        paint.shader = null

        postInvalidateOnAnimation()
    }
}

package com.enrp.launcher.ui

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import com.enrp.launcher.endless.EndlessConfig
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** the original ENDLESS "E" mark (res/drawable/endless_logo_mark.xml) with a soft red glow behind it */
class LogoMark(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mark = androidx.core.content.ContextCompat.getDrawable(context, com.enrp.game.R.drawable.endless_logo_mark)?.mutate()

    override fun onDraw(c: Canvas) {
        val s = minOf(width, height).toFloat()
        val cx = width / 2f; val cy = height / 2f
        p.shader = RadialGradient(cx, cy, s * 0.55f, Color.parseColor("#88FF3B5C"), Color.TRANSPARENT, Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, s * 0.55f, p); p.shader = null
        val m = mark ?: return
        val half = (s * 0.40f).toInt()
        m.setBounds((cx - half).toInt(), (cy - half).toInt(), (cx + half).toInt(), (cy + half).toInt())
        m.draw(c)
    }
}

/** brand wordmark with "— MOBILE —" under it (text from EndlessConfig.BRAND / BRAND_SUB). */
class LogoWordmark(context: Context) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        setMeasuredDimension(w, (w * 0.42f).toInt())
    }

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        p.typeface = Ui.fBlack; p.textAlign = Paint.Align.CENTER; p.textSkewX = -0.2f
        val brand = EndlessConfig.BRAND
        p.textSize = h * 0.72f
        // fit the width
        val tw = p.measureText(brand)
        if (tw > w * 0.96f) p.textSize *= w * 0.96f / tw
        val base = h * 0.66f
        // shadow
        p.color = Color.parseColor("#66FF3B5C"); c.drawText(brand, w / 2f + h * 0.02f, base + h * 0.03f, p)
        p.shader = LinearGradient(0f, base - p.textSize * 0.75f, 0f, base, Color.WHITE, Color.parseColor("#D8B4FE"), Shader.TileMode.CLAMP)
        c.drawText(brand, w / 2f, base, p); p.shader = null
        p.textSkewX = 0f
        // subtitle  —  M O B I L E  R P  —
        val sub = EndlessConfig.BRAND_SUB
        p.typeface = Ui.fBold; p.textSize = h * 0.13f; p.letterSpacing = 0.55f
        val y = h * 0.93f
        val words = sub.split(" ")
        val last = if (words.size > 1) words.last() else ""
        val first = if (words.size > 1) words.dropLast(1).joinToString(" ") + " " else sub
        val w1 = p.measureText(first); val w2 = p.measureText(last)
        var x = w / 2f - (w1 + w2) / 2f
        p.textAlign = Paint.Align.LEFT
        p.color = Color.WHITE; c.drawText(first, x, y, p); x += w1
        p.color = Ui.ACCENT; c.drawText(last, x, y, p)
        p.letterSpacing = 0f
        p.strokeWidth = h * 0.012f; p.color = Ui.ACCENT
        val lineY = y - p.textSize * 0.33f
        c.drawLine(w * 0.02f, lineY, w / 2f - (w1 + w2) / 2f - h * 0.06f, lineY, p)
        c.drawLine(w / 2f + (w1 + w2) / 2f + h * 0.02f, lineY, w * 0.98f, lineY, p)
    }
}

/**
 * Character figure in a suit (character cards, citizen ID). [active] = coloured, otherwise a dim placeholder.
 * Head and hands get the skin tone, the tie is red, women get longer hair.
 */
class SuitFigure(context: Context) : View(context) {
    var active = false; set(v) { field = v; invalidate() }
    var female = false; set(v) { field = v; invalidate() }
    var glow = true
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val r = RectF()

    override fun onDraw(c: Canvas) {
        val w = width.toFloat(); val h = height.toFloat()
        if (w <= 0 || h <= 0) return
        // the figure is drawn in a 100 x 200 box, centred
        val s = minOf(w / 100f, h / 200f)
        c.save()
        c.translate((w - 100 * s) / 2f, (h - 200 * s) / 2f)
        c.scale(s, s)
        val skin = if (active) Color.parseColor("#FFD6DC") else Color.parseColor("#4A3E4C")
        val suit = if (active) Color.parseColor("#2E2A20") else Color.parseColor("#1E1A20")
        val suitHi = if (active) Color.parseColor("#3A3528") else Color.parseColor("#241F26")
        val shirt = if (active) Color.parseColor("#0E0D12") else Color.parseColor("#141218")
        val tie = if (active) Color.parseColor("#A855F7") else Color.parseColor("#3B2366")
        val legs = if (active) Color.parseColor("#17151C") else Color.parseColor("#14121A")
        val hair = if (active) Color.parseColor("#141118") else Color.parseColor("#2A2430")

        if (glow) {
            p.shader = RadialGradient(50f, 20f, 26f, Color.parseColor(if (active) "#80FF2E55" else "#55FF2E55"), Color.TRANSPARENT, Shader.TileMode.CLAMP)
            c.drawCircle(50f, 20f, 26f, p); p.shader = null
        }
        // legs
        p.color = legs
        c.drawRect(37f, 110f, 49f, 188f, p); c.drawRect(51f, 110f, 63f, 188f, p)
        p.color = Color.parseColor("#0B0A0E"); r.set(34f, 186f, 50f, 194f); c.drawRoundRect(r, 3f, 3f, p); r.set(50f, 186f, 66f, 194f); c.drawRoundRect(r, 3f, 3f, p)
        // jacket
        p.color = suit
        path.reset(); path.moveTo(26f, 58f); path.quadTo(50f, 48f, 74f, 58f); path.lineTo(80f, 118f); path.lineTo(20f, 118f); path.close()
        c.drawPath(path, p)
        // arms
        p.color = suitHi
        r.set(14f, 60f, 27f, 116f); c.drawRoundRect(r, 6f, 6f, p); r.set(73f, 60f, 86f, 116f); c.drawRoundRect(r, 6f, 6f, p)
        // hands
        p.color = skin; c.drawCircle(20.5f, 120f, 6f, p); c.drawCircle(79.5f, 120f, 6f, p)
        // shirt V + tie
        p.color = shirt
        path.reset(); path.moveTo(40f, 54f); path.lineTo(60f, 54f); path.lineTo(54f, 84f); path.lineTo(46f, 84f); path.close(); c.drawPath(path, p)
        p.color = Color.parseColor(if (active) "#F2F2F2" else "#3A343E")
        path.reset(); path.moveTo(40f, 54f); path.lineTo(50f, 60f); path.lineTo(44f, 64f); path.close(); c.drawPath(path, p)
        path.reset(); path.moveTo(60f, 54f); path.lineTo(50f, 60f); path.lineTo(56f, 64f); path.close(); c.drawPath(path, p)
        p.color = tie
        path.reset(); path.moveTo(48f, 60f); path.lineTo(52f, 60f); path.lineTo(55f, 84f); path.lineTo(50f, 90f); path.lineTo(45f, 84f); path.close(); c.drawPath(path, p)
        // neck + head
        p.color = skin
        c.drawRect(45f, 40f, 55f, 56f, p)
        r.set(36f, 10f, 64f, 44f); c.drawOval(r, p)
        // hair
        p.color = hair
        if (female) {
            path.reset(); path.moveTo(34f, 30f); path.quadTo(34f, 6f, 50f, 6f); path.quadTo(66f, 6f, 66f, 30f); path.lineTo(68f, 56f)
            path.lineTo(61f, 56f); path.lineTo(61f, 24f); path.quadTo(50f, 16f, 39f, 24f); path.lineTo(39f, 56f); path.lineTo(32f, 56f); path.close()
        } else {
            path.reset(); path.moveTo(35.5f, 24f); path.quadTo(36f, 6f, 50f, 6f); path.quadTo(64f, 6f, 64.5f, 24f); path.quadTo(50f, 16f, 35.5f, 24f); path.close()
        }
        c.drawPath(path, p)
        c.restore()
    }
}

/** fake barcode on the citizen ID (stable for one [seed]) */
class Barcode(context: Context) : View(context) {
    var seed = 1L; set(v) { field = v; invalidate() }
    private val p = Paint().apply { color = Color.WHITE }
    override fun onDraw(c: Canvas) {
        val rnd = Random(seed)
        var x = 0f
        val unit = width / 150f
        while (x < width) {
            val bw = unit * (1 + rnd.nextInt(3))
            c.drawRect(x, 0f, x + bw, height.toFloat(), p)
            x += bw + unit * (1 + rnd.nextInt(2))
        }
    }
}

/** signal bars (server ping) */
class SignalBars(context: Context) : View(context) {
    var level = 3; set(v) { field = v; invalidate() }
    var color = Ui.GREEN; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        val bw = width / 5.5f
        for (i in 0 until 4) {
            p.color = if (i < level) color else Color.parseColor("#3A3744")
            val bh = height * (0.35f + 0.65f * i / 3f)
            c.drawRect(i * bw * 1.45f, height - bh, i * bw * 1.45f + bw, height.toFloat(), p)
        }
    }
}

package com.enrp.game.gui.endless

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.view.View
import androidx.core.content.ContextCompat

/**
 * Phone app icons drawn in code (no image files): a glossy gradient squircle with a white glyph.
 * Every glyph is drawn in a 100 x 100 box and scaled to the view.
 */
object PhoneIcons {

    class Style(val top: String, val bottom: String, val accent: String = "#FFFFFFFF")

    val STYLES = mapOf(
        "gps" to Style("#FFC08BFF", "#FF7F45F0", "#FFDCC8FF"),
        "vehicles" to Style("#FF6A6F77", "#FF33373D", "#FF33373D"),
        "home" to Style("#FFFFE9C7", "#FFFFC27E", "#FFFFC98C"),
        "vacancies" to Style("#FF6FE6EC", "#FF20B2C6", "#FF20B2C6"),
        "business" to Style("#FF6B7787", "#FF3A4452", "#FF3A4452"),
        "family" to Style("#FFF9D3D8", "#FFE59FAA", "#FFE59FAA"),
        "workbook" to Style("#FFFFE979", "#FFFFC21A", "#FFFFC21A"),
        "garage" to Style("#FF9AA6FF", "#FF5A63E8", "#FF5A63E8"),
        "music" to Style("#FFFFC071", "#FFFF7A1A", "#FFFF7A1A"),
        "auction" to Style("#FFEC7BFF", "#FFA43BE8", "#FFA43BE8"),
        "phone" to Style("#FF5BE88A", "#FF1FB44E"),
        "contacts" to Style("#FFE3E7EC", "#FFA9B3BF", "#FF8E959E"),
        "apps" to Style("#FF585C63", "#FF24272C"),
        "settings" to Style("#FFD3D7DC", "#FF8E949C", "#FF8E949C"),
        "messages" to Style("#FF5BE88A", "#FF1FB44E", "#FF1FB44E"),
        // second page (drawn with the existing eui_* glyphs)
        "bank" to Style("#FF5FE08B", "#FF1E9E52"),
        "pay" to Style("#FF4F86FF", "#FF0B1B4D"),   // ENDLESS PAY
        "infinia" to Style("#FFEC4899", "#FF8B5CF6"),   // INFINIA
        "camera" to Style("#FF8E8E93", "#FF3A3A3C"),   // CAMERA
        "gallery" to Style("#FFFFD36B", "#FFFF7A59"),  // GALLERY
        "org" to Style("#FF6F8BFF", "#FF3A55D8"),
        "inv" to Style("#FFFFD36B", "#FFE89A12"),
        "report" to Style("#FFFF8A8A", "#FFE5393B"),
        "licenses" to Style("#FF7FD3FF", "#FF2E8BE0"),
        "services" to Style("#FFFF9B6B", "#FFE8571A"),
        "stats" to Style("#FFFF8FC0", "#FFE0408A"),
        "donate" to Style("#FFFFE36B", "#FFFFB21A"),
    )

    private fun c(s: String) = Color.parseColor(s)

    /** draws the whole icon into a 100x100 box */
    fun draw(cv: Canvas, ctx: Context, kind: String, glyphRes: Int) {
        val st = STYLES[kind] ?: Style("#FF777777", "#FF444444")
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val box = RectF(0f, 0f, 100f, 100f)
        p.shader = LinearGradient(0f, 0f, 0f, 100f, c(st.top), c(st.bottom), Shader.TileMode.CLAMP)
        cv.drawRoundRect(box, 26f, 26f, p)
        // gloss on the upper half + light rim
        p.shader = LinearGradient(0f, 0f, 0f, 55f, Color.argb(70, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        cv.drawRoundRect(RectF(0f, 0f, 100f, 60f), 26f, 26f, p)
        p.shader = null
        p.style = Paint.Style.STROKE; p.strokeWidth = 1.5f; p.color = Color.argb(60, 255, 255, 255)
        cv.drawRoundRect(RectF(0.8f, 0.8f, 99.2f, 99.2f), 25f, 25f, p)
        p.style = Paint.Style.FILL

        if (glyphRes != 0) {
            val d = ContextCompat.getDrawable(ctx, glyphRes)?.mutate() ?: return
            d.colorFilter = PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN)
            d.setBounds(24, 24, 76, 76); d.draw(cv); return
        }
        glyph(cv, kind, st)
    }

    private fun glyph(cv: Canvas, kind: String, st: Style) {
        val w = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val acc = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = c(st.accent) }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(45, 0, 0, 0) }
        when (kind) {
            "gps" -> {
                val pin = Path().apply {
                    arcTo(RectF(28f, 18f, 72f, 62f), 140f, 260f); lineTo(50f, 84f); close()
                }
                cv.save(); cv.translate(0f, 2f); cv.drawPath(pin, shadow); cv.restore()
                cv.drawPath(pin, w)
                cv.drawCircle(50f, 40f, 9f, acc)
            }
            "vehicles" -> { // kick scooter
                line.strokeWidth = 6f
                cv.drawLine(28f, 68f, 66f, 68f, line)          // deck
                cv.drawLine(66f, 68f, 60f, 28f, line)          // stem
                cv.drawLine(52f, 28f, 66f, 28f, line)          // handlebar
                cv.drawCircle(28f, 70f, 10f, w); cv.drawCircle(28f, 70f, 4f, acc)
                cv.drawCircle(70f, 70f, 10f, w); cv.drawCircle(70f, 70f, 4f, acc)
            }
            "home" -> {
                val house = Path().apply {
                    moveTo(50f, 22f); lineTo(80f, 48f); lineTo(74f, 48f); lineTo(74f, 74f)
                    quadTo(74f, 80f, 68f, 80f); lineTo(32f, 80f); quadTo(26f, 80f, 26f, 74f)
                    lineTo(26f, 48f); lineTo(20f, 48f); close()
                }
                cv.drawPath(house, w)
                cv.drawRoundRect(RectF(43f, 58f, 57f, 80f), 4f, 4f, acc)
            }
            "vacancies" -> { // briefcase
                line.strokeWidth = 5f
                cv.drawRoundRect(RectF(40f, 24f, 60f, 40f), 5f, 5f, line)
                cv.drawRoundRect(RectF(22f, 36f, 78f, 76f), 9f, 9f, w)
                acc.strokeWidth = 3f; acc.style = Paint.Style.STROKE
                cv.drawLine(22f, 52f, 78f, 52f, acc)
                acc.style = Paint.Style.FILL
                cv.drawRoundRect(RectF(45f, 47f, 55f, 58f), 2f, 2f, acc)
            }
            "business" -> { // bar chart
                cv.drawRoundRect(RectF(26f, 50f, 37f, 74f), 2f, 2f, w)
                cv.drawRoundRect(RectF(42f, 28f, 53f, 74f), 2f, 2f, w)
                cv.drawRoundRect(RectF(58f, 40f, 69f, 74f), 2f, 2f, w)
                cv.drawRoundRect(RectF(22f, 74f, 78f, 79f), 2f, 2f, w)
            }
            "family" -> {
                val back = Paint(w).apply { alpha = 215 }
                cv.drawCircle(63f, 37f, 10f, back)
                cv.drawRoundRect(RectF(47f, 51f, 80f, 72f), 11f, 11f, back)
                cv.drawCircle(40f, 40f, 12f, w)
                cv.drawRoundRect(RectF(20f, 57f, 60f, 80f), 12f, 12f, w)
            }
            "workbook" -> { // notebook with a label
                cv.drawRoundRect(RectF(28f, 20f, 72f, 80f), 9f, 9f, w)
                acc.style = Paint.Style.STROKE; acc.strokeWidth = 4f
                cv.drawRoundRect(RectF(38f, 32f, 62f, 46f), 3f, 3f, acc)
                acc.style = Paint.Style.FILL
            }
            "garage" -> {
                val g = Path().apply {
                    moveTo(50f, 20f); lineTo(80f, 40f); lineTo(80f, 74f); quadTo(80f, 80f, 74f, 80f)
                    lineTo(26f, 80f); quadTo(20f, 80f, 20f, 74f); lineTo(20f, 40f); close()
                }
                cv.drawPath(g, w)
                cv.drawRoundRect(RectF(32f, 50f, 68f, 80f), 3f, 3f, acc)
                line.strokeWidth = 3.5f; line.strokeCap = Paint.Cap.BUTT
                for (y in listOf(57f, 64f, 71f)) cv.drawLine(32f, y, 68f, y, line)
                cv.drawRoundRect(RectF(40f, 33f, 60f, 40f), 3f, 3f, acc)
            }
            "music" -> {
                line.strokeWidth = 6f; line.strokeCap = Paint.Cap.BUTT
                cv.drawLine(43f, 34f, 43f, 66f, line)
                cv.drawLine(71f, 26f, 71f, 58f, line)
                val beam = Path().apply { moveTo(40f, 30f); lineTo(74f, 21f); lineTo(74f, 33f); lineTo(40f, 42f); close() }
                cv.drawPath(beam, w)
                cv.drawOval(RectF(24f, 59f, 46f, 75f), w)
                cv.drawOval(RectF(52f, 51f, 74f, 67f), w)
            }
            "auction" -> { // gavel
                cv.save(); cv.rotate(-45f, 50f, 50f)
                cv.drawRoundRect(RectF(30f, 18f, 70f, 40f), 7f, 7f, w)
                cv.drawRoundRect(RectF(45f, 36f, 55f, 78f), 4f, 4f, w)
                cv.restore()
                cv.drawRoundRect(RectF(22f, 74f, 56f, 82f), 3f, 3f, w)
            }
            "phone" -> { // handset
                val h = Path().apply {
                    moveTo(33f, 22f); cubicTo(27f, 22f, 22f, 28f, 23f, 36f)
                    cubicTo(26f, 58f, 42f, 74f, 64f, 77f); cubicTo(72f, 78f, 78f, 73f, 78f, 67f)
                    lineTo(78f, 61f); cubicTo(78f, 58f, 76f, 56f, 73f, 55f); lineTo(64f, 52f)
                    cubicTo(61f, 51f, 58f, 52f, 57f, 54f); lineTo(54f, 59f)
                    cubicTo(46f, 55f, 45f, 54f, 41f, 46f); lineTo(46f, 43f)
                    cubicTo(48f, 42f, 49f, 39f, 48f, 36f); lineTo(45f, 27f)
                    cubicTo(44f, 24f, 42f, 22f, 39f, 22f); close()
                }
                cv.drawPath(h, w)
            }
            "contacts" -> {
                cv.drawRoundRect(RectF(30f, 18f, 70f, 82f), 11f, 11f, w)
                cv.drawCircle(50f, 43f, 8f, acc)
                cv.drawRoundRect(RectF(38f, 55f, 62f, 66f), 6f, 6f, acc)
            }
            "apps" -> {
                cv.drawRoundRect(RectF(25f, 25f, 47f, 47f), 4f, 4f, w)
                cv.drawRoundRect(RectF(53f, 25f, 75f, 47f), 4f, 4f, w)
                cv.drawRoundRect(RectF(25f, 53f, 47f, 75f), 4f, 4f, w)
                cv.drawRoundRect(RectF(53f, 53f, 75f, 75f), 4f, 4f, w)
            }
            "settings" -> { // gear
                cv.save()
                for (i in 0 until 8) { cv.drawRoundRect(RectF(44f, 18f, 56f, 32f), 3f, 3f, w); cv.rotate(45f, 50f, 50f) }
                cv.restore()
                cv.drawCircle(50f, 50f, 22f, w)
                cv.drawCircle(50f, 50f, 9f, acc)
            }
            "messages" -> {
                cv.drawOval(RectF(20f, 22f, 80f, 70f), w)
                val tail = Path().apply { moveTo(30f, 58f); lineTo(24f, 80f); lineTo(46f, 66f); close() }
                cv.drawPath(tail, w)
            }
        }
    }
}

/** one app icon */
class AppIconView(ctx: Context, private val kind: String, private val glyphRes: Int = 0) : View(ctx) {
    override fun onDraw(canvas: Canvas) {
        if (width == 0) return
        canvas.save()
        canvas.scale(width / 100f, height / 100f)
        PhoneIcons.draw(canvas, context, kind, glyphRes)
        canvas.restore()
    }
}

/** big "Store" tile: yellow rays, a shopping bag and an EC coin (original art) */
class StoreTileView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(cv: Canvas) {
        if (width == 0) return
        cv.save(); cv.scale(width / 100f, height / 100f)
        p.shader = LinearGradient(0f, 0f, 100f, 100f, Color.parseColor("#FFFFEE8A"), Color.parseColor("#FFFFC21A"), Shader.TileMode.CLAMP)
        cv.drawRoundRect(RectF(0f, 0f, 100f, 100f), 19f, 19f, p)
        p.shader = null
        // light rays from the bottom centre
        cv.save()
        cv.clipPath(Path().apply { addRoundRect(RectF(0f, 0f, 100f, 100f), 19f, 19f, Path.Direction.CW) })
        p.color = Color.argb(85, 255, 255, 255)
        for (a in listOf(-58f, -22f, 22f, 58f)) {
            cv.save(); cv.rotate(a, 50f, 105f)
            cv.drawPath(Path().apply { moveTo(50f, 105f); lineTo(42f, -20f); lineTo(58f, -20f); close() }, p)
            cv.restore()
        }
        cv.restore()
        // bag
        val bag = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFE8A200"); style = Paint.Style.STROKE; strokeWidth = 4f; strokeCap = Paint.Cap.ROUND }
        cv.drawArc(RectF(37f, 22f, 63f, 50f), 180f, 180f, false, edge.apply { strokeWidth = 5f })
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(50, 120, 70, 0) }
        cv.drawRoundRect(RectF(26f, 40f, 74f, 86f), 9f, 9f, shadow)
        cv.drawRoundRect(RectF(24f, 36f, 72f, 82f), 9f, 9f, bag)
        cv.drawCircle(38f, 48f, 2.6f, Paint(edge).apply { style = Paint.Style.FILL })
        cv.drawCircle(58f, 48f, 2.6f, Paint(edge).apply { style = Paint.Style.FILL })
        // coin
        val coin = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(62f, 60f, 92f, 92f, Color.parseColor("#FF4A3A12"), Color.parseColor("#FF1E1606"), Shader.TileMode.CLAMP)
        }
        cv.drawCircle(77f, 76f, 16f, coin)
        cv.drawCircle(77f, 76f, 13f, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFE0A82A"); style = Paint.Style.STROKE; strokeWidth = 2f })
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#FFF2C14E"); textSize = 12f; textAlign = Paint.Align.CENTER; typeface = Typeface.DEFAULT_BOLD
        }
        cv.drawText("EC", 77f, 80.5f, t)
        cv.restore()
    }
}

/** level ring of the Statistics widget */
class LevelRingView(ctx: Context) : View(ctx) {
    var progress = 0f
        set(v) { field = v.coerceIn(0f, 1f); invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    override fun onDraw(cv: Canvas) {
        val sw = width * 0.085f
        val r = RectF(sw / 2, sw / 2, width - sw / 2, height - sw / 2)
        p.strokeWidth = sw
        p.color = Color.parseColor("#FF4A4A4C"); cv.drawArc(r, 0f, 360f, false, p)
        if (progress > 0f) { p.color = Color.parseColor("#FF22C55E"); cv.drawArc(r, 100f, 360f * progress, false, p) }
    }
}

/** signal bars (or a plane in airplane mode) + battery */
class PhoneStatusView(ctx: Context) : View(ctx) {
    var airplane = false; set(v) { field = v; invalidate() }
    var battery = 100; set(v) { field = v; invalidate() }
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    override fun onDraw(cv: Canvas) {
        val h = height.toFloat(); val u = h / 10f
        // bars: 4 x (2u wide), heights 3..9u
        if (airplane) {
            p.textSize = h * 1.05f; cv.drawText("\u2708\uFE0E", 0f, h * 0.92f, p)
        } else for (i in 0 until 4) {
            val bh = u * (3 + i * 2)
            cv.drawRoundRect(RectF(i * 3.2f * u, h - bh, i * 3.2f * u + 2.2f * u, h), u * 0.5f, u * 0.5f, p)
        }
        // battery
        val x0 = 16f * u
        val stroke = Paint(p).apply { style = Paint.Style.STROKE; strokeWidth = u * 0.9f; alpha = 230 }
        cv.drawRoundRect(RectF(x0, u * 0.6f, x0 + 22f * u, h - u * 0.6f), u * 2.2f, u * 2.2f, stroke)
        cv.drawRoundRect(RectF(x0 + 22.8f * u, h * 0.35f, x0 + 24.2f * u, h * 0.65f), u * 0.5f, u * 0.5f, p)
        val fill = (battery.coerceIn(5, 100) / 100f) * 18.6f * u
        cv.drawRoundRect(RectF(x0 + 1.7f * u, u * 2.3f, x0 + 1.7f * u + fill, h - u * 2.3f), u * 1.2f, u * 1.2f, p)
    }
}

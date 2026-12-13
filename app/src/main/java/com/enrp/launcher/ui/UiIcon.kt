package com.enrp.launcher.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable

/**
 * ENDLESS: Font Awesome Free icons (solid + brands).
 * Usage: imageView.setImageDrawable(UiIcon(UiIcon.MAIL, color))
 */
class UiIcon(private val kind: Int, color: Int, @Suppress("unused") private val strokeRatio: Float = 2f) : Drawable() {

    companion object {
        const val MAIL = 1; const val LOCK = 2; const val EYE = 3; const val EYE_OFF = 4; const val CLOUD = 5
        const val PHONE = 6; const val USERS = 7; const val VOLUME = 8; const val MUTE = 9; const val BACK = 10
        const val PLUS = 11; const val PLAY = 12; const val HEADSET = 13; const val GEAR = 14; const val DICE = 15
        const val MALE = 16; const val FEMALE = 17; const val USER = 18; const val CHECK = 19; const val SEARCH = 20
        const val FLAG = 21; const val REFRESH = 22; const val BOOK = 23; const val CHAT = 24; const val CHEVRON = 25
        const val TRASH = 26; const val CLOSE = 27; const val LOGOUT = 28; const val TARGET = 29; const val INFO = 30
        const val SEND_ICON = 31; const val GLOBE = 32; const val DISCORD = 33; const val TELEGRAM = 34; const val WRENCH = 35
    }

    // ENDLESS premium: icons are Font Awesome Free glyphs (res/font/fa_solid.ttf, fa_brands.ttf - OFL / CC BY 4.0,
    // credits in assets/endless/licenses.txt) instead of thin lines drawn in code.
    private val glyph: String
    private val brand: Boolean
    init {
        val (cp, br) = when (kind) {
            MAIL -> 0xf0e0 to false; LOCK -> 0xf023 to false; EYE -> 0xf06e to false; EYE_OFF -> 0xf070 to false
            CLOUD -> 0xf0c2 to false; PHONE -> 0xf3cd to false; USERS -> 0xf0c0 to false; VOLUME -> 0xf028 to false
            MUTE -> 0xf6a9 to false; BACK -> 0xf060 to false; PLUS -> 0x2b to false; PLAY -> 0xf04b to false
            HEADSET -> 0xf590 to false; GEAR -> 0xf013 to false; DICE -> 0xf522 to false; MALE -> 0xf222 to false
            FEMALE -> 0xf221 to false; USER -> 0xf007 to false; CHECK -> 0xf00c to false; SEARCH -> 0xf002 to false
            FLAG -> 0xf024 to false; REFRESH -> 0xf2f9 to false; BOOK -> 0xf518 to false; CHAT -> 0xf075 to false
            CHEVRON -> 0xf054 to false; TRASH -> 0xf1f8 to false; CLOSE -> 0xf00d to false; LOGOUT -> 0xf2f5 to false
            TARGET -> 0xf05b to false; INFO -> 0xf05a to false; SEND_ICON -> 0xf1d8 to false; GLOBE -> 0xf0ac to false
            DISCORD -> 0xf392 to true; TELEGRAM -> 0xf2c6 to true; WRENCH -> 0xf0ad to false
            else -> 0xf128 to false
        }
        glyph = String(Character.toChars(cp)); brand = br
    }
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        this.color = color; textAlign = Paint.Align.CENTER
    }
    private val tb = android.graphics.Rect()

    fun setColor(c: Int) { tp.color = c; invalidateSelf() }

    override fun draw(canvas: Canvas) {
        val b = bounds
        val size = minOf(b.width(), b.height()).toFloat()
        if (size <= 0f) return
        tp.typeface = if (brand) Ui.fBrands else Ui.fIcons
        tp.textSize = size * 0.92f
        tp.getTextBounds(glyph, 0, glyph.length, tb)
        // centre the glyph's real ink box inside the bounds
        val cx = b.exactCenterX()
        val cy = b.exactCenterY() - tb.exactCenterY()
        canvas.drawText(glyph, cx, cy, tp)
    }

    override fun setAlpha(alpha: Int) { tp.alpha = alpha; invalidateSelf() }
    override fun setColorFilter(colorFilter: ColorFilter?) { tp.colorFilter = colorFilter; invalidateSelf() }
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

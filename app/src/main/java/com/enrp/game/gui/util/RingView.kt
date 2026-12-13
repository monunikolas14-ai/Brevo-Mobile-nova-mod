package com.enrp.game.gui.util

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View

/**
 * ENDLESS: simple ring progress (radar health ring, car fuel / health rings).
 * Configured from code: ringColor, trackColor, strokeWidthPx, startAngle, sweepAngle, max, progress.
 */
class RingView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = Color.parseColor("#40FFFFFF")
    }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; color = Color.WHITE
    }
    private val rect = RectF()

    var max = 100f
        set(v) { field = if (v <= 0f) 1f else v; invalidate() }
    var progress = 100f
        set(v) { field = v.coerceIn(0f, max); invalidate() }
    var startAngle = -90f
        set(v) { field = v; invalidate() }
    var sweepAngle = 360f
        set(v) { field = v; invalidate() }
    var ringColor: Int
        get() = ringPaint.color
        set(v) { ringPaint.color = v; invalidate() }
    var trackColor: Int
        get() = trackPaint.color
        set(v) { trackPaint.color = v; invalidate() }
    var strokeWidthPx: Float = resources.displayMetrics.density * 3f
        set(v) { field = v; invalidate() }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val half = strokeWidthPx / 2f
        rect.set(paddingLeft + half, paddingTop + half,
            width - paddingRight - half, height - paddingBottom - half)
        trackPaint.strokeWidth = strokeWidthPx
        ringPaint.strokeWidth = strokeWidthPx
        canvas.drawArc(rect, startAngle, sweepAngle, false, trackPaint)
        val p = sweepAngle * (progress / max)
        if (kotlin.math.abs(p) > 0.5f) canvas.drawArc(rect, startAngle, p, false, ringPaint)
    }
}

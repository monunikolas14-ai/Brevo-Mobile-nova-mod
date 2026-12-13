package com.enrp.game.gui.util

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.min

/**
 * ENDLESS: Brevo Mobile RP style glass joystick.
 * One stick for everything: walking on foot and steering in a vehicle (native reads it in pad.cpp).
 * Only the finger that started on the stick moves it, so gas / brake / camera can be used at the same time.
 *
 * listener(x, y, active): x = left -1 .. right +1, y = up -1 .. down +1.
 *
 * ENDLESS: floating mode (default in the HUD). The view is a large invisible touch zone; the stick is hidden
 * while nobody touches it, appears under the finger on touch and fades out again on release.
 *
 * ENDLESS: [showIdle] (helicopter / plane pilot). The stick stays visible at its rest place in the
 * bottom-left corner of the zone, follows the finger while held and springs back on release.
 */
class GlassJoystick @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null, defStyle: Int = 0
) : View(context, attrs, defStyle) {

    var listener: ((Float, Float, Boolean) -> Unit)? = null

    private val d = resources.displayMetrics.density
    private val basePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.parseColor("#6E0C0E14") }
    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.parseColor("#78FFFFFF"); strokeWidth = 1.6f * d }
    private val innerRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.parseColor("#26FFFFFF"); strokeWidth = 1f * d }
    private val arrowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL; color = Color.parseColor("#59FFFFFF") }
    private val knobPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val knobRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = Color.parseColor("#B3FFFFFF"); strokeWidth = 1.6f * d }
    private val path = android.graphics.Path()

    /** floating = hidden until pressed, centred under the finger */
    var floating = true
    /** stick radius in floating mode (px); 0 = derived from the view size */
    var stickRadiusPx = 0f
    /** keep the stick visible (dimmed) at its rest place while nobody touches it */
    var showIdle = false
        set(v) {
            if (field == v) return
            field = v
            if (v) { restCenter(); fade.cancel(); shown = IDLE_ALPHA } else if (pointerId == -1) { fade.cancel(); shown = 0f }
            invalidate()
        }
    private var centerX = 0f
    private var centerY = 0f
    private var shown = 0f // 0..1 fade of the floating stick
    private val fade = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 140
        addUpdateListener { shown = it.animatedValue as Float; invalidate() }
    }

    private var pointerId = -1
    private var knobX = 0f   // offset from the centre, px
    private var knobY = 0f
    private var lastSentX = 0f
    private var lastSentY = 0f

    private companion object { const val IDLE_ALPHA = 0.65f }

    /** rest place of the visible idle stick: bottom-left, like a real control stick */
    private fun restCenter() {
        if (width == 0 || height == 0) return
        val r = baseR + rimPaint.strokeWidth
        centerX = (r + 34f * d).coerceAtMost(width / 2f)
        centerY = (height - r - 26f * d).coerceAtLeast(height / 2f)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (showIdle && pointerId == -1) restCenter()
    }

    private val baseR get() =
        if (floating && stickRadiusPx > 0f) stickRadiusPx
        else min(width, height) / 2f - rimPaint.strokeWidth
    private val knobR get() = baseR * 0.40f
    private val travel get() = baseR - knobR * 0.55f

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (floating && shown <= 0.01f) return // hidden while not pressed
        val cx = if (floating) centerX else width / 2f
        val cy = if (floating) centerY else height / 2f
        val r = baseR
        val layerAlpha = if (floating) (shown * 255).toInt() else 255
        val saved = canvas.saveLayerAlpha(0f, 0f, width.toFloat(), height.toFloat(), layerAlpha)
        canvas.drawCircle(cx, cy, r, basePaint)
        canvas.drawCircle(cx, cy, r, rimPaint)
        canvas.drawCircle(cx, cy, r * 0.62f, innerRimPaint)

        // four small direction arrows on the ring
        val a = r * 0.09f; val off = r * 0.80f
        for (i in 0 until 4) {
            canvas.save()
            canvas.rotate(i * 90f, cx, cy)
            path.reset()
            path.moveTo(cx, cy - off - a)
            path.lineTo(cx - a, cy - off + a * 0.4f)
            path.lineTo(cx + a, cy - off + a * 0.4f)
            path.close()
            canvas.drawPath(path, arrowPaint)
            canvas.restore()
        }

        val kx = cx + knobX; val ky = cy + knobY; val kr = knobR
        val active = pointerId != -1
        knobPaint.shader = RadialGradient(kx, ky - kr * 0.35f, kr * 1.2f,
            if (active) Color.parseColor("#80FFFFFF") else Color.parseColor("#55FFFFFF"),
            Color.parseColor("#22FFFFFF"), Shader.TileMode.CLAMP)
        canvas.drawCircle(kx, ky, kr, knobPaint)
        canvas.drawCircle(kx, ky, kr, knobRimPaint)
        canvas.restoreToCount(saved)
    }

    private fun placeCenter(x: Float, y: Float) {
        val r = baseR + rimPaint.strokeWidth
        centerX = x.coerceIn(r, (width - r).coerceAtLeast(r))
        centerY = y.coerceIn(r, (height - r).coerceAtLeast(r))
    }

    private fun fadeTo(target: Float) {
        fade.cancel()
        fade.setFloatValues(shown, target)
        fade.start()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                if (pointerId == -1) {
                    val i = e.actionIndex
                    pointerId = e.getPointerId(i)
                    if (floating) { placeCenter(e.getX(i), e.getY(i)); fadeTo(1f) }
                    move(e.getX(i), e.getY(i))
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val i = e.findPointerIndex(pointerId)
                if (i >= 0) move(e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (e.getPointerId(e.actionIndex) == pointerId) release()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> release()
        }
        return true
    }

    private fun move(x: Float, y: Float) {
        var dx = x - (if (floating) centerX else width / 2f)
        var dy = y - (if (floating) centerY else height / 2f)
        val dist = hypot(dx, dy)
        val max = travel
        if (dist > max && dist > 0f) { dx = dx / dist * max; dy = dy / dist * max }
        knobX = dx; knobY = dy
        var nx = dx / max; var ny = dy / max
        // small dead zone in the middle
        if (hypot(nx, ny) < 0.12f) { nx = 0f; ny = 0f }
        send(nx, ny, true)
        invalidate()
    }

    fun release() {
        val wasActive = pointerId != -1
        pointerId = -1
        if (floating && wasActive) {
            if (showIdle) { restCenter(); fadeTo(IDLE_ALPHA) } else fadeTo(0f)
        }
        knobX = 0f; knobY = 0f
        send(0f, 0f, false)
        invalidate()
    }

    private fun send(x: Float, y: Float, active: Boolean) {
        if (active && x == lastSentX && y == lastSentY) return
        lastSentX = x; lastSentY = y
        listener?.invoke(x, y, active)
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE && pointerId != -1) release()
    }

    override fun onDetachedFromWindow() {
        if (pointerId != -1) release()
        super.onDetachedFromWindow()
    }
}

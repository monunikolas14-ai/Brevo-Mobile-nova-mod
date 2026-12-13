package com.enrp.game.gui.util

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import com.nvidia.devtech.NvEventQueueActivity

/**
 * ENDLESS multi-touch fix.
 *
 * Problem: with one finger on a Java HUD control (joystick, steering arrows, ALT ...) Android gives every
 * further finger that lands on an empty spot of the HUD to that SAME control (ViewGroup "fallback target").
 * The control ignores it, so the game never saw the 2nd finger: no camera, no fire, no jump, no gas while walking.
 *
 * Fix: this invisible, full-screen view is the FIRST (lowest) child of the HUD layout. A finger that does not
 * hit a real HUD control now lands here (a real target instead of the fallback) and is forwarded to the game
 * exactly like a touch on the game surface. Fingers on HUD controls are untouched.
 */
class TouchPassthroughView(context: Context) : View(context) {

    private val loc = IntArray(2)
    private val surfaceLoc = IntArray(2)

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val act = context as? NvEventQueueActivity ?: return false
        val surface = act.GetSurfaceView() ?: return false
        // the game expects coordinates of the game surface
        getLocationOnScreen(loc)
        surface.getLocationOnScreen(surfaceLoc)
        val dx = (loc[0] - surfaceLoc[0]).toFloat()
        val dy = (loc[1] - surfaceLoc[1]).toFloat()
        if (dx == 0f && dy == 0f) return act.onTouch(surface, event)
        val copy = MotionEvent.obtain(event)
        copy.offsetLocation(dx, dy)
        try { return act.onTouch(surface, copy) } finally { copy.recycle() }
    }
}

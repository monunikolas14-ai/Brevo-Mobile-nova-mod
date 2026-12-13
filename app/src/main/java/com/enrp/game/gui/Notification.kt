package com.enrp.game.gui

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.CountDownTimer
import android.view.GestureDetector
import android.view.GestureDetector.SimpleOnGestureListener
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.MarginLayoutParams
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.TextView
import androidx.constraintlayout.widget.ConstraintLayout
import com.enrp.game.R
import com.enrp.game.core.Samp
import com.enrp.game.core.Samp.Companion.activity
import com.rommansabbir.animationx.Bounce
import com.rommansabbir.animationx.animationXBounce
import kotlin.math.abs

class Notification {
    var constraintLayout: ConstraintLayout
    var br_not_bg: FrameLayout
    var br_not_fl: FrameLayout
    var br_not_view: View
    var br_not_icon: ImageView
    var br_title_text: FrameLayout
    var br_title_text_title: TextView
    var br_title_text_text: TextView
    var br_not_text: TextView
    var br_not_text2: TextView
    var br_not_firstbutton: Button
    var br_not_secondbutton: Button
    var br_not_progress: ProgressBar

    external fun sendClick(actionId: Int, buttonId: Int)
    external fun init()
    var countDownTimer: CountDownTimer? = null
    fun ShowNotification(type: Int, text: String?, duration: Int, actionId: Int, butt1: String?, butt2: String?) {
        activity.runOnUiThread {

            if (duration != 0) {
                br_not_progress.max = duration * 990
                br_not_progress.progress = duration * 990
            } else {
                br_not_progress.max = 100
                br_not_progress.progress = 100
            }
            when (type) {
                0 -> {
                    val progressbar = activity.getDrawable(R.drawable.notify_progressbar_red)
                    br_not_bg.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#9F0A0A"))
                    //   br_not_bg.setBackgroundResource(R.drawable.notify_background_red);
                    br_not_progress.progressDrawable = progressbar
                    br_not_firstbutton.visibility = View.GONE
                    br_not_secondbutton.visibility = View.GONE
                    br_not_fl.visibility = View.VISIBLE
                    setMargins(br_title_text, 0, 2, 25, 12)
                    br_title_text.visibility = View.GONE
                    br_not_text2.visibility = View.VISIBLE
                    br_not_text.visibility = View.GONE
                    br_not_view.setBackgroundResource(R.drawable.notify_error_bg)
                    br_not_icon.setImageResource(R.drawable.notify_error)
                    br_not_text2.text = com.enrp.game.gui.endless.Emoji.process(text)
                }

                1 -> {
                    val progressbar1 = activity.getDrawable(R.drawable.notify_progressbar_green)
                    // br_not_bg.setBackgroundResource(R.drawable.notify_background_green);
                    br_not_bg.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#025200"))
                    br_not_progress.progressDrawable = progressbar1
                    br_not_firstbutton.visibility = View.GONE
                    br_not_secondbutton.visibility = View.GONE
                    br_not_fl.visibility = View.VISIBLE
                    setMargins(br_not_text, 0, 2, 25, 12)
                    br_title_text.visibility = View.GONE
                    br_not_text2.visibility = View.GONE
                    br_not_text.visibility = View.VISIBLE
                    br_not_view.setBackgroundResource(R.drawable.notify_ruble_bg)
                    br_not_icon.setImageResource(R.drawable.notify_ruble)
                    br_not_text.text = com.enrp.game.gui.endless.Emoji.process(text)
                }

                2 -> {
                    val progressbar2 = activity.getDrawable(R.drawable.notify_progressbar_red)
                    br_not_bg.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#9F0A0A"))
                    //  br_not_bg.setBackgroundResource(R.drawable.notify_background_red);
                    br_not_progress.progressDrawable = progressbar2
                    br_not_firstbutton.visibility = View.GONE
                    br_not_secondbutton.visibility = View.GONE
                    br_not_fl.visibility = View.VISIBLE
                    setMargins(br_not_text, 0, 2, 25, 12)
                    br_title_text.visibility = View.GONE
                    br_not_text2.visibility = View.GONE
                    br_not_text.visibility = View.VISIBLE
                    br_not_view.setBackgroundResource(R.drawable.notify_ruble_bg)
                    br_not_icon.setImageResource(R.drawable.notify_ruble)
                    br_not_text.text = com.enrp.game.gui.endless.Emoji.process(text)
                }

                3 -> {
                    val progressbar3 = activity.getDrawable(R.drawable.notify_progressbar_green)
                    //  br_not_bg.setBackgroundResource(R.drawable.notify_background_green);
                    br_not_bg.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#025200"))
                    br_not_progress.progressDrawable = progressbar3
                    br_not_firstbutton.visibility = View.GONE
                    br_not_secondbutton.visibility = View.GONE
                    br_not_fl.visibility = View.VISIBLE
                    setMargins(br_title_text, 0, 2, 25, 12)
                    br_title_text.visibility = View.GONE
                    br_not_text2.visibility = View.VISIBLE
                    br_not_text.visibility = View.GONE
                    br_not_view.setBackgroundResource(R.drawable.notify_success_bg)
                    br_not_icon.setImageResource(R.drawable.notify_success)
                    br_not_text2.text = com.enrp.game.gui.endless.Emoji.process(text)
                }

                4 -> {
                    val progressbar4 = activity.getDrawable(R.drawable.notify_progressbar_yellow)
                    // br_not_bg.setBackgroundResource(R.drawable.notify_background_blue);
                    br_not_bg.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#003752"))
                    br_not_progress.progressDrawable = progressbar4
                    br_not_firstbutton.visibility = View.VISIBLE
                    br_not_secondbutton.visibility = View.GONE
                    br_not_fl.visibility = View.GONE
                    setMargins(br_not_text, 25, 2, 25, 12)
                    br_title_text.visibility = View.GONE
                    br_not_text2.visibility = View.GONE
                    br_not_text.visibility = View.VISIBLE
                    br_not_text.text = com.enrp.game.gui.endless.Emoji.process(text)
                    br_not_firstbutton.text = ">>"
                }

                5 -> {
                    val progressbar5 = activity.getDrawable(R.drawable.notify_progressbar_yellow)
                    // br_not_bg.setBackgroundResource(R.drawable.notify_background_blue);
                    br_not_bg.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#003752"))
                    br_not_progress.progressDrawable = progressbar5
                    br_not_firstbutton.visibility = View.VISIBLE
                    br_not_secondbutton.visibility = View.GONE
                    br_not_fl.visibility = View.GONE
                    setMargins(br_title_text, 25, 2, 25, 12)
                    br_title_text.visibility = View.VISIBLE
                    br_not_text2.visibility = View.GONE
                    br_not_text.visibility = View.GONE
                    br_title_text_title.text = com.enrp.game.gui.endless.Emoji.process(text)
                    br_title_text_text.text = "Tap to enter"
                    br_not_firstbutton.text = "Enter"
                }

                6 -> {
                    val progressbar6 = activity.getDrawable(R.drawable.notify_progressbar_yellow)
                    br_not_bg.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#003752"))
                    //  br_not_bg.setBackgroundResource(R.drawable.notify_background_blue);
                    br_not_progress.progressDrawable = progressbar6
                    br_not_firstbutton.visibility = View.VISIBLE
                    br_not_secondbutton.visibility = View.VISIBLE
                    br_not_fl.visibility = View.GONE
                    setMargins(br_title_text, 25, 2, 25, 12)
                    br_title_text.visibility = View.VISIBLE
                    br_not_text2.visibility = View.GONE
                    br_not_text.visibility = View.GONE
                    br_title_text_title.text = "New offer"
                    br_title_text_text.text = com.enrp.game.gui.endless.Emoji.process(text)
                    br_not_firstbutton.text = butt1
                    br_not_secondbutton.text = butt2
                }

                7 -> {
                    val progressbar7 = activity.getDrawable(R.drawable.notify_progressbar_yellow)
                    //  br_not_bg.setBackgroundResource(R.drawable.notify_background_green);
                    br_not_bg.backgroundTintList = ColorStateList.valueOf(Color.parseColor("#705802"))
                    br_not_progress.progressDrawable = progressbar7
                    br_not_firstbutton.visibility = View.GONE
                    br_not_secondbutton.visibility = View.GONE
                    br_not_fl.visibility = View.VISIBLE
                    setMargins(br_title_text, 0, 2, 25, 12)
                    br_title_text.visibility = View.GONE
                    br_not_text2.visibility = View.VISIBLE
                    br_not_text.visibility = View.GONE
                    br_not_view.setBackgroundResource(R.drawable.notify_info_bg)
                    br_not_icon.setImageResource(R.drawable.notify_info)
                    br_not_text2.text = com.enrp.game.gui.endless.Emoji.process(text)
                }
            }
            glassify(type) // ENDLESS: every notification in the glass theme
            br_not_firstbutton.setOnClickListener { view: View ->
                view.startAnimation(Samp.clickAnim)
                sendClick(actionId, POSSITIVE)
                hide(true)
            }
            br_not_secondbutton.setOnClickListener { view: View ->
                view.startAnimation(Samp.clickAnim)
                sendClick(actionId, NEGATIVE)
                hide(true)
            }
            if (duration != 0) {
                startCountdown()
            }
            constraintLayout.animate().cancel()
            constraintLayout.visibility = View.GONE
            constraintLayout.translationX = 0f
            constraintLayout.alpha = 1f
            constraintLayout.visibility = View.VISIBLE
            constraintLayout.animationXBounce(Bounce.BOUNCE_IN_UP, duration = 500)
        }
    }

    /** ENDLESS glass theme: frosted rim + dark glass, coloured accent per type, glass buttons and progress line */
    private fun glassify(type: Int) {
        val d = activity.resources.displayMetrics.density
        val accent = when (type) {
            0, 2 -> Color.parseColor("#FFFF453A")
            1, 3 -> Color.parseColor("#FF34C759")
            7 -> Color.parseColor("#FFFF9F0A")
            else -> Color.parseColor("#FF0A84FF")
        }
        val rim = android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.argb(92, 235, 235, 240)); cornerRadius = 18 * d; setStroke((1 * d).toInt().coerceAtLeast(1), Color.argb(90, 255, 255, 255))
        }
        val glass = android.graphics.drawable.GradientDrawable().apply { setColor(Color.argb(235, 24, 24, 27)); cornerRadius = 15 * d }
        val bg = android.graphics.drawable.LayerDrawable(arrayOf(rim, glass)).apply { val i = (3 * d).toInt(); setLayerInset(1, i, i, i, i) }
        br_not_bg.backgroundTintList = null
        br_not_bg.background = bg
        br_not_bg.elevation = 6 * d
        br_not_view.background = android.graphics.drawable.GradientDrawable().apply {
            shape = android.graphics.drawable.GradientDrawable.OVAL
            setColor(Color.argb(70, Color.red(accent), Color.green(accent), Color.blue(accent)))
        }
        val track = android.graphics.drawable.GradientDrawable().apply { setColor(Color.argb(30, 255, 255, 255)); cornerRadius = 4 * d }
        val fill = android.graphics.drawable.ClipDrawable(android.graphics.drawable.GradientDrawable().apply { setColor(accent); cornerRadius = 4 * d },
            android.view.Gravity.START, android.graphics.drawable.ClipDrawable.HORIZONTAL)
        br_not_progress.progressDrawable = android.graphics.drawable.LayerDrawable(arrayOf(track, fill)).apply {
            setId(0, android.R.id.background); setId(1, android.R.id.progress)
            val i = (3 * d).toInt(); setLayerInset(0, 6 * i, 0, 6 * i, i); setLayerInset(1, 6 * i, 0, 6 * i, i)
        }
        br_not_firstbutton.background = android.graphics.drawable.GradientDrawable().apply { setColor(Color.parseColor("#FF0A84FF")); cornerRadius = 12 * d }
        br_not_secondbutton.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Color.argb(50, 255, 255, 255)); cornerRadius = 12 * d; setStroke((1 * d).toInt().coerceAtLeast(1), Color.argb(70, 255, 255, 255))
        }
        listOf(br_not_text, br_not_text2, br_title_text_title).forEach { it.setTextColor(Color.WHITE) }
        br_title_text_text.setTextColor(Color.argb(180, 255, 255, 255))
    }

    private fun setMargins(view: View, left: Int, top: Int, right: Int, bottom: Int) {
        if (view.layoutParams is MarginLayoutParams) {
            val p = view.layoutParams as MarginLayoutParams
            p.setMargins(left, top, right, bottom)
            view.requestLayout()
        }
    }

    fun startCountdown() {
        if (countDownTimer != null) {
            countDownTimer?.cancel()
            countDownTimer = null
        }
        countDownTimer = object : CountDownTimer(br_not_progress.progress.toLong(), 1) {
            override fun onTick(j: Long) {
                br_not_progress.progress = j.toInt()
            }

            override fun onFinish() {
                hide(true)
            }
        }.start()
    }

    fun hide(right: Boolean) {
        activity.runOnUiThread {
            if (constraintLayout.visibility == View.VISIBLE) {
                if (countDownTimer != null) {
                    countDownTimer?.cancel()
                    countDownTimer = null
                }
                if (right) {
                    constraintLayout.animate().translationXBy(300.0f)
                        .alpha(0f)
                        .setDuration(500)
                        .withEndAction {
                            constraintLayout.visibility = View.GONE
                            constraintLayout.translationX = 0f
                            constraintLayout.alpha = 1f
                        }
                        .start()
                } else {
                    constraintLayout.animate().translationXBy(-300.0f)
                        .alpha(0f)
                        .setDuration(500)
                        .withEndAction {
                            constraintLayout.visibility = View.GONE
                            constraintLayout.translationX = 0f
                            constraintLayout.alpha = 1f
                        }
                        .start()
                }
                
            }
        }
    }

    init {
        init()

        constraintLayout = activity.findViewById(R.id.constraintLayout_notif)
        br_not_bg = activity.findViewById(R.id.br_not_bg)
        br_not_fl = activity.findViewById(R.id.br_not_fl)
        br_not_view = activity.findViewById(R.id.br_not_view)
        br_not_icon = activity.findViewById(R.id.br_not_icon)
        br_title_text = activity.findViewById(R.id.br_title_text)
        br_title_text_title = activity.findViewById(R.id.br_title_text_title)
        br_title_text_text = activity.findViewById(R.id.br_title_text_text)
        br_not_text = activity.findViewById(R.id.br_not_text)
        br_not_text2 = activity.findViewById(R.id.br_not_text2)
        br_not_firstbutton = activity.findViewById(R.id.br_not_firstbutton)
        br_not_secondbutton = activity.findViewById(R.id.br_not_secondbutton)
        br_not_progress = activity.findViewById(R.id.br_not_progress)
        constraintLayout.visibility = View.GONE
        val gdt = GestureDetector(GestureListener())
        br_not_bg.setOnTouchListener { view: View?, event: MotionEvent? ->
            gdt.onTouchEvent(event!!)
            true
        }
    }

    private inner class GestureListener : SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            hide(false)
            return false
        }

        override fun onFling(e1: MotionEvent?, e2: MotionEvent, velocityX: Float, velocityY: Float): Boolean {
            if (e1!!.x - e2.x > SWIPE_MIN_DISTANCE && abs(velocityX) > SWIPE_THRESHOLD_VELOCITY) {
                hide(false)
            } else if (e2.x - e1.x > SWIPE_MIN_DISTANCE && abs(velocityX) > SWIPE_THRESHOLD_VELOCITY) {
                hide(true)
            }
            return false
        }
    }

    companion object {
        // end static //
        const val POSSITIVE = 1
        const val NEGATIVE = 0
        private const val SWIPE_MIN_DISTANCE = 120
        private const val SWIPE_THRESHOLD_VELOCITY = 200
    }
}
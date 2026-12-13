package com.enrp.game.gui

import android.graphics.Color
import android.text.Html
import android.view.View
import android.widget.ImageView
import com.enrp.game.R
import com.enrp.game.core.Samp
import com.enrp.game.core.Samp.Companion.activity
import com.enrp.game.databinding.SpeedometrBinding

/**
 * ENDLESS: Brevo Mobile RP style car HUD.
 * Buttons: turn left / hazard / turn right, engine (/engine), lock (/lk), radio (/fm), lights (/light).
 */
class Speedometer : NativeGui<SpeedometrBinding>(SpeedometrBinding::class) {
    var timer_turnlight_left: Thread? = null
    var timer_turnlight_right: Thread? = null
    var timer_turnlight_all: Thread? = null
    var turnlight_left_state = false
    var turnlight_right_state = false
    var turnlight_all_state = false

    private var lastSpeed = -1
    private var currentTurn = 0

    private val turnlight_tick_sound_1 = Samp.soundPool.load(activity, R.raw.turnlight_tick_1, 0)
    private val turnlight_tick_sound_2 = Samp.soundPool.load(activity, R.raw.turnlight_tick_2, 0)

    external fun ClickSpedometr(turnID: Int, toggle: Boolean)
    external fun sendClick(clickId: Int)

    init {
        activity.runOnUiThread {
            val d = activity.resources.displayMetrics.density
            binding.fuelRing.apply {
                max = 100f; progress = 0f
                startAngle = 135f; sweepAngle = 270f
                strokeWidthPx = 2.6f * d
                ringColor = Color.parseColor("#FFF88903")
                trackColor = Color.parseColor("#40FFFFFF")
            }
            binding.hpRing.apply {
                max = 100f; progress = 100f
                startAngle = 135f; sweepAngle = 270f
                strokeWidthPx = 2.6f * d
                ringColor = Color.parseColor("#FF4FCB6A")
                trackColor = Color.parseColor("#40FFFFFF")
            }

            binding.btnEngine.setOnClickListener { click(BUTTON_ENGINE) }
            binding.btnLight.setOnClickListener { click(BUTTON_LIGHT) }
            binding.btnLock.setOnClickListener { click(BUTTON_LOCK) }
            binding.btnFm.setOnClickListener { click(BUTTON_FM) }
            binding.btnTurnLeft.setOnClickListener { click(BUTTON_TURN_LEFT) }
            binding.btnTurnRight.setOnClickListener { click(BUTTON_TURN_RIGHT) }
            binding.btnHazard.setOnClickListener { click(BUTTON_TURN_ALL) }
            binding.btnWindow.setOnClickListener { click(BUTTON_WINDOW) }
            binding.btnMask.setOnClickListener { click(BUTTON_MASK) }
            updateSpeed(0)
        }
    }

    private fun click(id: Int) {
        try { sendClick(id) } catch (e: UnsatisfiedLinkError) { }
    }

    private fun deleteThreads() {
        timer_turnlight_left?.interrupt(); timer_turnlight_left = null
        timer_turnlight_right?.interrupt(); timer_turnlight_right = null
        timer_turnlight_all?.interrupt(); timer_turnlight_all = null
        setBlink(binding.btnTurnLeft, false)
        setBlink(binding.btnTurnRight, false)
        setBlink(binding.btnHazard, false)
    }

    override fun destroy() {
        activity.runOnUiThread {
            Samp.soundPool.unload(turnlight_tick_sound_1)
            Samp.soundPool.unload(turnlight_tick_sound_2)
            deleteThreads()
            super.destroy()
        }
    }

    override fun receivePacket(actionId: Int, data: String) {
        // no packets for this window
    }

    fun updateSpeed(speed: Int) {
        val s = speed.coerceIn(0, 999)
        if (s == lastSpeed) return
        lastSpeed = s
        activity.runOnUiThread {
            val digits = String.format("%03d", s)
            val lead = when {
                s >= 100 -> 0
                s >= 10 -> 1
                s > 0 -> 2
                else -> 2
            }
            val html = "<font color='#5A6070'>" + digits.substring(0, lead) + "</font>" + digits.substring(lead)
            binding.speedText.text = Html.fromHtml(html)
        }
    }

    private fun setActive(view: ImageView, on: Boolean) {
        view.setBackgroundResource(if (on) R.drawable.grx_glass_circle_active else R.drawable.grx_glass_circle)
    }

    private fun setBlink(view: ImageView, on: Boolean) {
        view.setBackgroundResource(if (on) R.drawable.grx_glass_circle_warn else R.drawable.grx_glass_circle)
    }

    fun updateInfo(fuel: Int, hp: Int, mileage: Int, engine: Int, light: Int, lock: Int, turnlight: Int) {
        activity.runOnUiThread {
            binding.fuelText.text = fuel.toString()
            binding.fuelRing.progress = fuel.coerceIn(0, 100).toFloat()

            val hpPercent = (hp / 10).coerceIn(0, 100)
            binding.hpRing.progress = hpPercent.toFloat()
            binding.hpRing.ringColor = Color.parseColor(
                when {
                    hpPercent > 60 -> "#FF4FCB6A"
                    hpPercent > 30 -> "#FFF5A524"
                    else -> "#FFE5484D"
                }
            )

            binding.milleageText.text = String.format("KM/H  %06d", mileage.coerceAtLeast(0))

            setActive(binding.btnEngine, engine == 1)
            setActive(binding.btnLight, light == 1)
            binding.btnLock.setImageResource(if (lock == 1) R.drawable.grx_ic_lock else R.drawable.grx_ic_unlock)
            setActive(binding.btnLock, lock == 1)

            // indicators: engine warning lights up when the engine is off / car is badly damaged
            binding.speedEngine.alpha = if (engine != 1 || hpPercent <= 30) 1f else 0.35f
            binding.speedEngine.setColorFilter(if (hpPercent <= 30) Color.parseColor("#FFE5484D") else Color.WHITE)
            binding.speedDoors.alpha = if (lock == 1) 1f else 0.35f
            binding.speedLights.alpha = if (light == 1) 1f else 0.35f
            binding.speedLights.setColorFilter(if (light == 1) Color.parseColor("#FF7CC4FF") else Color.WHITE)

            if (turnlight == currentTurn &&
                (turnlight == 0 || timer_turnlight_left?.isAlive == true || timer_turnlight_right?.isAlive == true || timer_turnlight_all?.isAlive == true)
            ) return@runOnUiThread
            currentTurn = turnlight

            when (turnlight) {
                TURN_SIGNAL_LEFT -> {
                    deleteThreads()
                    timer_turnlight_left = Thread(runnable_turnlight_left).also { it.start() }
                }
                TURN_SIGNAL_RIGHT -> {
                    deleteThreads()
                    timer_turnlight_right = Thread(runnable_turnlight_right).also { it.start() }
                }
                TURN_SIGNAL_ALL -> {
                    deleteThreads()
                    timer_turnlight_all = Thread(runnable_turnlight_all).also { it.start() }
                }
                else -> deleteThreads()
            }
        }
    }

    private fun blinkLoop(views: List<ImageView>, left: Float, right: Float) = Runnable {
        var state = false
        while (!Thread.currentThread().isInterrupted) {
            state = !state
            val s = state
            activity.runOnUiThread {
                views.forEach { setBlink(it, s) }
                Samp.soundPool.play(if (s) turnlight_tick_sound_2 else turnlight_tick_sound_1, left, right, 1, 0, 1.0f)
            }
            try {
                Thread.sleep(400)
            } catch (e: InterruptedException) {
                break
            }
        }
        activity.runOnUiThread { views.forEach { setBlink(it, false) } }
    }

    private val runnable_turnlight_all by lazy { blinkLoop(listOf(binding.btnTurnLeft, binding.btnTurnRight, binding.btnHazard), 0.2f, 0.2f) }
    private val runnable_turnlight_left by lazy { blinkLoop(listOf(binding.btnTurnLeft), 0.2f, 0.1f) }
    private val runnable_turnlight_right by lazy { blinkLoop(listOf(binding.btnTurnRight), 0.1f, 0.2f) }

    companion object {
        const val BUTTON_ENGINE = 0
        const val BUTTON_LIGHT = 1
        const val BUTTON_TURN_LEFT = 2
        const val BUTTON_TURN_RIGHT = 3
        const val BUTTON_TURN_ALL = 4
        const val BUTTON_LOCK = 5
        const val BUTTON_FM = 6
        const val BUTTON_WINDOW = 7
        const val BUTTON_MASK = 8
        const val TURN_SIGNAL_LEFT = 1
        const val TURN_SIGNAL_RIGHT = 2
        const val TURN_SIGNAL_ALL = 3
    }
}

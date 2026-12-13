package com.enrp.game.gui.hud

import android.graphics.Color
import android.text.Html
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import com.enrp.game.R
import com.enrp.game.core.Samp
import com.enrp.game.core.Samp.Companion.activity
import com.enrp.game.gui.util.ConvertViewCoordsToGta
import com.enrp.game.gui.util.GlassJoystick
import com.enrp.game.gui.util.RingView
import com.enrp.game.gui.util.TouchPassthroughView
import com.enrp.game.gui.util.Utils
import com.enrp.launcher.domain.enums.StorageElements
import com.enrp.launcher.storage.Storage1
import com.enrp.launcher.utils.SettingsManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Timer

/**
 * ENDLESS: Brevo Mobile RP style HUD (glass buttons, radar health ring, money pill, stats).
 */
class HudManager : Chat() {
    private companion object {
        // ENDLESS: gamemode commands of the quick-action buttons
        const val CMD_PHONE = "/phone"
        const val CMD_ANIM = "/anim"
        const val CMD_SIREN = "/siren"
    }

    private val hudMoney: TextView
    private val healthText: TextView
    private val armourText: TextView
    private val eatText: TextView
    private val hudButtonMenu: View
    private val hudButtonStar: View
    private val hudButtonInv: View
    private val hudButtonShop: View
    private val hudButtonHelp: View
    private val hudLogoText: TextView
    private val hudLogoId: TextView
    private val hudLogoName: TextView
    private val hudLogoImg: ImageView
    private val ringHealth: RingView
    private val ringArmour: RingView
    private val statsLayout: View

    private val moneyText: AnimatedMoneyText
    private var salaryNotify = SalaryNotify()
    private lateinit var settingsManager: SettingsManager

    private val hud_main: View
    private val hud_weapon: ImageView
    private val hud_ammo: TextView
    private val hud_serverlogo: View
    private val hud_wanted: ArrayList<ImageView>
    private val radarZone: View
    private val joystick: GlassJoystick?
    private val steerLayout: View?
    private var steerLeft = false
    private var steerRight = false

    // ENDLESS: set by native (WidgetGta.cpp) when the local player enters / leaves a vehicle
    private var sirenButton: View? = null
    @Volatile private var inVehicle = false
    @Volatile private var isDriver = false
    @Volatile private var isAircraft = false   // ENDLESS: driver of a helicopter / plane -> joystick

    var take_damage_timer: Timer? = null
    var give_damage_timer: Timer? = null
    var buttonLockCD: Long = 0
    private var isHudSetPos = false

    // state requested by native; applied also after the first layout pass (fixes the HUD staying hidden)
    @Volatile private var hudShown = false
    @Volatile private var chatShown = true

    private external fun HudInit()
    private external fun ClickLockVehicleButton()
    private external fun SetRadarBgPos(x1: Float, y1: Float, x2: Float, y2: Float)
    private external fun nativeSetRadarPos(x1: Float, y1: Float, width: Float, height: Float)
    private external fun clickCameraMode()
    private external fun clickMultText()
    private external fun sendTorpedo()
    private external fun changeWeapon()
    /** glass joystick → native (pad.cpp): x -1..1 (right +), y -1..1 (down +) */
    private external fun nativeSetJoystick(x: Float, y: Float, active: Boolean)
    private external fun nativeSetAlt(held: Boolean)
    var damageSound = 0

    fun toggleTorpedoButt(toggle: Boolean) {}
    fun addGiveDamageNotify(nick: String?, weapon: String?, damage: Float, bodypart: String?) {}
    fun addTakeDamageNotify(nick: String?, weapon: String?, damage: Float) {}
    fun toggleLockButton(toggle: Boolean) {}
    fun toggleGreenZone(toggle: Boolean) {}
    fun toggleGps(toggle: Boolean) {}
    fun updateLevelInfo(level: Int, currentexp: Int, maxexp: Int) {}
    fun showUpdateTargetNotify(type: Int, text: String?) {}
    fun hideTargetNotify() {}

    fun toggleProgressTexts(toggle: Boolean) {
        activity.runOnUiThread {
            statsEnabled = toggle
            statsLayout.visibility = if (toggle && (hudShown || !isHudSetPos)) View.VISIBLE else View.GONE
        }
    }

    fun updateBars(health: Int, armour: Int, hunger: Int) {
        activity.runOnUiThread {
            val hp = health.coerceIn(0, 100)
            val arm = armour.coerceIn(0, 100)
            healthText.text = hp.toString()
            armourText.text = arm.toString()
            eatText.text = hunger.coerceIn(0, 100).toString()
            ringHealth.progress = hp.toFloat()
            ringArmour.progress = arm.toFloat()
        }
    }

    fun updateAmmo(weaponid: Int, ammo: Int, ammoclip: Int) {
        activity.runOnUiThread {
            if (weaponid == 0) {
                hud_weapon.setImageResource(R.drawable.grx_ic_fist)
            } else {
                val id = activity.resources.getIdentifier(String.format("weapon_%d", weaponid), "drawable", activity.packageName)
                if (id > 0) hud_weapon.setImageResource(id)
            }
            ammoVisible = (weaponid > 15) and (weaponid < 44) and (weaponid != 21)
            if (ammoVisible) {
                if (hudShown) Utils.ShowLayout(hud_ammo, false)
                val ss = String.format("%d<font color='#B0B0B0'>/%d</font>", ammoclip, ammo - ammoclip)
                hud_ammo.text = Html.fromHtml(ss)
            } else {
                hud_ammo.visibility = View.GONE
            }
        }
    }

    fun updateMoney(money: Int) {
        moneyText.updateMoney(money)
    }

    fun UpdateWanted(wantedLVL: Int) {
        activity.runOnUiThread {
            for (i in hud_wanted.indices) {
                hud_wanted[i].visibility = if (wantedLVL > 0) View.VISIBLE else View.GONE
                hud_wanted[i].setImageResource(if (i < wantedLVL) R.drawable.ic_starnew_on else R.drawable.ic_starnew_off)
            }
        }
    }

    fun toggleAll(toggle: Boolean, isWithChat: Boolean) {
        hudShown = toggle
        chatShown = isWithChat
        activity.runOnUiThread { applyVisibility() }
    }

    private var statsEnabled = true
    private var ammoVisible = false

    // HUD parts hidden by toggleAll(false). The chat is separate: it stays visible on the
    // login / connecting screen (server messages) unless native asks to hide it.
    private val hudGroup: List<View> by lazy {
        listOf(R.id.hud_left_column, R.id.radar_layout, R.id.hud_money_layout, R.id.select_weapon)
            .mapNotNull { activity.findViewById<View>(it) }
    }

    private fun applyVisibility() {
        if (!isHudSetPos) return // first layout pass not done yet; applied right after it
        hud_main.visibility = View.VISIBLE
        val v = if (hudShown) View.VISIBLE else View.GONE
        for (view in hudGroup) view.visibility = v
        statsLayout.visibility = if (hudShown && statsEnabled) View.VISIBLE else View.GONE
        hud_ammo.visibility = if (hudShown && ammoVisible) View.VISIBLE else View.GONE
        chat_box.visibility = if (chatShown) View.VISIBLE else View.GONE
        if (!chatShown && isInputOpen()) closeInput()
        applyDriveControls()
    }

    /** on foot: floating joystick. Heli / plane pilot: fixed joystick (roll + pitch). Car driver: steering arrows. Passenger: nothing. */
    private fun applyDriveControls() {
        val flying = inVehicle && isDriver && isAircraft
        val showJoy = hudShown && (!inVehicle || flying)
        val showSteer = hudShown && inVehicle && isDriver && !isAircraft
        // in the air the stick always stays on screen, so the pilot can see where it is
        if (joystick != null && joystick.showIdle != flying) { joystick.release(); joystick.showIdle = flying }
        joystick?.visibility = if (showJoy) View.VISIBLE else View.GONE
        steerLayout?.visibility = if (showSteer) View.VISIBLE else View.GONE
        if (!showJoy) joystick?.release()
        if (!showSteer && (steerLeft || steerRight)) { steerLeft = false; steerRight = false; sendSteer() }
        sirenButton?.visibility = if (hudShown && inVehicle && isDriver) View.VISIBLE else View.GONE
        activity.findViewById<View>(R.id.hud_quick_row)?.visibility = if (hudShown) View.VISIBLE else View.GONE
    }

    /** called by native from the game thread */
    fun onVehicleState(vehicle: Boolean, driver: Boolean, aircraft: Boolean) {
        inVehicle = vehicle
        isDriver = driver
        isAircraft = aircraft
        activity.runOnUiThread { if (isHudSetPos) applyDriveControls() }
    }

    private fun sendSteer() {
        val x = (if (steerRight) 1f else 0f) - (if (steerLeft) 1f else 0f)
        try { nativeSetJoystick(x, 0f, steerLeft || steerRight) } catch (e: UnsatisfiedLinkError) { }
    }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun bindSteerButton(v: View?, left: Boolean) {
        v?.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    if (left) steerLeft = true else steerRight = true
                    view.isPressed = true; view.animate().scaleX(0.92f).scaleY(0.92f).setDuration(60).start()
                    sendSteer()
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    if (left) steerLeft = false else steerRight = false
                    view.isPressed = false; view.animate().scaleX(1f).scaleY(1f).setDuration(90).start()
                    sendSteer()
                }
            }
            true
        }
    }

    // ENDLESS: ALT is held while the finger is down. A quick tap is kept for at least 300 ms
    // so the server always gets it (OnPlayerKeyStateChange: KEY_WALK on foot, KEY_FIRE in a vehicle).
    private var altDownAt = 0L
    private val altRelease = Runnable { try { nativeSetAlt(false) } catch (e: UnsatisfiedLinkError) { } }

    @android.annotation.SuppressLint("ClickableViewAccessibility")
    private fun bindAltButton(v: View?) {
        v?.setOnTouchListener { view, e ->
            when (e.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> {
                    view.removeCallbacks(altRelease)
                    altDownAt = android.os.SystemClock.uptimeMillis()
                    view.isPressed = true; view.animate().scaleX(0.92f).scaleY(0.92f).setDuration(60).start()
                    view.performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
                    try { nativeSetAlt(true) } catch (ex: UnsatisfiedLinkError) { }
                }
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> {
                    view.isPressed = false; view.animate().scaleX(1f).scaleY(1f).setDuration(90).start()
                    val held = android.os.SystemClock.uptimeMillis() - altDownAt
                    view.postDelayed(altRelease, (300L - held).coerceAtLeast(0L))
                }
            }
            true
        }
    }

    fun initServerLogo() {
        activity.runOnUiThread {
            settingsManager = SettingsManager(activity)
            val serverColorRaw = Storage1.getProperty(StorageElements.SERVER_COLOR, activity)
            val savedName = settingsManager.getValue("client", "name")
            val displayName = if (!savedName.isNullOrEmpty()) savedName else "Player"

            refreshLogoId()
            hudLogoName.text = displayName
            hudLogoText.text = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date())

            val safeColorString = when {
                serverColorRaw.isNullOrBlank() -> "#FFFFFFFF"
                serverColorRaw.startsWith("#") -> serverColorRaw
                else -> "#$serverColorRaw"
            }
            val mainColor = try { Color.parseColor(safeColorString) } catch (e: Exception) { Color.WHITE }
            hudLogoName.setTextColor(mainColor)
        }
    }

    /** ENDLESS: real in-game player ID on the HUD logo (was hard-coded "ID: 0") */
    private var shownLogoId = Int.MIN_VALUE
    private val logoIdTicker = object : Runnable {
        override fun run() {
            refreshLogoId()
            hudLogoId.postDelayed(this, 2000)
        }
    }

    private fun refreshLogoId() {
        val id = com.enrp.game.core.LocalPlayerInfo.playerId()
        if (id == shownLogoId) return
        shownLogoId = id
        hudLogoId.text = if (id >= 0) "ID: $id" else "ID: -"
    }

    fun toggleServerLogo(toggle: Boolean) {
        activity.runOnUiThread {
            if (toggle) {
                Utils.ShowLayout(hud_serverlogo, false)
                hudLogoText.text = SimpleDateFormat("dd.MM HH:mm", Locale.getDefault()).format(Date())
            } else {
                Utils.HideLayout(hud_serverlogo, false)
            }
        }
    }

    init {
        hud_main = activity.findViewById<View>(R.id.hudView) ?: activity.findViewById<View>(R.id.main_hud) ?: View(activity)
        radarZone = activity.findViewById(R.id.radar_zone) ?: View(activity)
        joystick = activity.findViewById(R.id.hud_joystick)
        steerLayout = activity.findViewById(R.id.hud_steer)

        hud_serverlogo = activity.findViewById(R.id.hud_logo_layout) ?: View(activity)
        hud_ammo = activity.findViewById(R.id.hud_ammo) ?: TextView(activity)
        hud_weapon = activity.findViewById(R.id.weapon_button) ?: ImageView(activity)

        hudMoney = activity.findViewById(R.id.hud_money) ?: TextView(activity)
        healthText = activity.findViewById(R.id.health_text) ?: TextView(activity)
        armourText = activity.findViewById(R.id.armour_text) ?: TextView(activity)
        eatText = activity.findViewById(R.id.eat_text) ?: TextView(activity)
        statsLayout = activity.findViewById(R.id.hud_stats_layout) ?: View(activity)

        hudLogoText = activity.findViewById(R.id.hud_logo_text) ?: TextView(activity)
        hudLogoId = activity.findViewById(R.id.hud_logo_id) ?: TextView(activity)
        hudLogoName = activity.findViewById(R.id.hud_logo_name) ?: TextView(activity)
        hudLogoImg = activity.findViewById(R.id.hud_logo_img) ?: ImageView(activity)

        hudButtonMenu = activity.findViewById(R.id.hud_button_menu) ?: View(activity)
        hudButtonStar = activity.findViewById(R.id.hud_button_star) ?: View(activity)
        hudButtonInv = activity.findViewById(R.id.hud_button_inv) ?: View(activity)
        hudButtonShop = activity.findViewById(R.id.hud_button_shop) ?: View(activity)
        hudButtonHelp = activity.findViewById(R.id.hud_button_help) ?: View(activity)

        ringHealth = activity.findViewById(R.id.radar_ring_health) ?: RingView(activity)
        ringArmour = activity.findViewById(R.id.radar_ring_armour) ?: RingView(activity)

        moneyText = AnimatedMoneyText(hudMoney)

        hud_wanted = ArrayList()
        listOf(R.id.star_1, R.id.star_2, R.id.star_3, R.id.star_4, R.id.star_5).forEach { id ->
            activity.findViewById<ImageView>(id)?.let { hud_wanted.add(it) }
        }

        damageSound = Samp.soundPool.load(activity.application, R.raw.hit, 0)

        activity.runOnUiThread {
            hud_serverlogo.visibility = View.GONE
            for (star in hud_wanted) {
                star.setImageResource(R.drawable.ic_starnew_off)
                star.visibility = View.GONE
            }

            // ENDLESS: one ring around the radar, split in two halves:
            // left half = health (red), right half = armour (blue). Both fill from the bottom up.
            val d = activity.resources.displayMetrics.density
            ringHealth.ringColor = Color.parseColor("#FFE5484D")
            ringHealth.trackColor = Color.parseColor("#40E5484D")
            ringHealth.strokeWidthPx = 3f * d
            ringHealth.startAngle = 96f
            ringHealth.sweepAngle = 168f
            ringHealth.progress = 100f
            ringArmour.ringColor = Color.parseColor("#FF5AB4FF")
            ringArmour.trackColor = Color.parseColor("#405AB4FF")
            ringArmour.strokeWidthPx = 3f * d
            ringArmour.startAngle = 84f
            ringArmour.sweepAngle = -168f
            ringArmour.progress = 0f
            ringArmour.visibility = View.VISIBLE

            eatText.text = "100"
        }

        initServerLogo()
        HudInit()
        hudLogoId.post(logoIdTicker)

        // menu buttons -> gamemode commands
        hudButtonMenu.setOnClickListener { com.enrp.game.gui.endless.PlayerMenu.open() }
        hudButtonMenu.postDelayed({ com.enrp.game.gui.endless.NovaNative.applySaved() }, 4000)
        hudButtonInv.setOnClickListener { Chat.sendCommand("/inv") }
        hudButtonShop.setOnClickListener { Chat.sendCommand("/donate") }
        hudButtonStar.setOnClickListener { Chat.sendCommand("/gps") }
        hudButtonHelp.setOnClickListener { Chat.sendCommand("/report") }

        // ENDLESS: quick actions (top right). Change the commands here if your gamemode uses other names.
        activity.findViewById<View>(R.id.hud_button_phone)?.setOnClickListener { Chat.sendCommand(CMD_PHONE) }
        activity.findViewById<View>(R.id.hud_button_anim)?.setOnClickListener { Chat.sendCommand(CMD_ANIM) }
        sirenButton = activity.findViewById(R.id.hud_button_siren)
        sirenButton?.setOnClickListener { Chat.sendCommand(CMD_SIREN) }

        hud_weapon.setOnClickListener { changeWeapon() }

        // ENDLESS: multi-touch fix - fingers that miss every HUD control go to the game (see TouchPassthroughView)
        activity.runOnUiThread {
            val hudRoot = hud_main as? android.view.ViewGroup
            if (hudRoot != null && (0 until hudRoot.childCount).none { hudRoot.getChildAt(it) is TouchPassthroughView }) {
                val pass = TouchPassthroughView(activity)
                val lp = if (hudRoot is androidx.constraintlayout.widget.ConstraintLayout)
                    androidx.constraintlayout.widget.ConstraintLayout.LayoutParams(0, 0).apply {
                        startToStart = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                        endToEnd = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                        topToTop = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                        bottomToBottom = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
                    }
                else android.view.ViewGroup.LayoutParams(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                hudRoot.addView(pass, 0, lp)   // index 0 = below every HUD control
            }
            // the same for the whole UI layer (panels next to the HUD)
            (activity.findViewById<View>(R.id.ui_layout) as? android.view.ViewGroup)?.isMotionEventSplittingEnabled = true
            hudRoot?.isMotionEventSplittingEnabled = true
        }

        joystick?.floating = true
        joystick?.stickRadiusPx = 48f * activity.resources.displayMetrics.density
        joystick?.listener = { x, y, active ->
            if (!inVehicle || (isDriver && isAircraft)) try { nativeSetJoystick(x, y, active) } catch (e: UnsatisfiedLinkError) { }
        }
        bindSteerButton(activity.findViewById(R.id.hud_steer_left), true)
        bindSteerButton(activity.findViewById(R.id.hud_steer_right), false)
        bindAltButton(activity.findViewById(R.id.hud_button_alt))

        radarZone.post {
            if (isHudSetPos) return@post
            SetRadarBgPos(radarZone.x, radarZone.y, radarZone.x + radarZone.width, radarZone.y + radarZone.height)

            val data = ConvertViewCoordsToGta.convertCoordsToGta(
                ConvertViewCoordsToGta.Data(radarZone.x, radarZone.y, radarZone.width.toFloat(), radarZone.height.toFloat())
            )
            nativeSetRadarPos(data.x, data.y, data.width * 0.94f, data.width * 0.94f)

            radarZone.visibility = View.INVISIBLE
            isHudSetPos = true
            // apply what native asked for meanwhile (before, this always hid the HUD -> HUD stayed invisible)
            applyVisibility()
        }
    }

    fun updateSalary(salary: Int, lvl: Int, exp: Float) {
        activity.runOnUiThread { salaryNotify.update(salary, lvl, exp) }
    }
}

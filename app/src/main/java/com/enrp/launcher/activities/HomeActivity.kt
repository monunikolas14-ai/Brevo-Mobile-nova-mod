package com.enrp.launcher.activities

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color
import android.os.Build
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.util.Patterns
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.enrp.launcher.endless.EndlessApi
import com.enrp.launcher.endless.EndlessConfig
import com.enrp.launcher.endless.EndlessDialogs
import com.enrp.launcher.endless.EndlessDocs
import com.enrp.launcher.endless.LauncherMusic
import com.enrp.launcher.endless.Session
import com.enrp.launcher.endless.showSettings
import com.enrp.launcher.ui.EndlessActivity
import com.enrp.launcher.ui.LogoMark
import com.enrp.launcher.ui.LogoWordmark
import com.enrp.launcher.ui.Ui
import com.enrp.launcher.ui.Ui.tap
import com.enrp.launcher.ui.UiIcon
import com.enrp.launcher.ui.ServerStatus
import com.enrp.launcher.utils.CrashLogger
import com.enrp.launcher.utils.SystemUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * BREVO MOBILE RP – entry screen.
 *  • signed out: logo + features on the left, SIGN UP / LOG IN card on the right
 *  • signed in : account chip, server card with live online / ping and the big PLAY button
 * PLAY opens the character screen, the server card opens "Choose your city".
 */
class HomeActivity : EndlessActivity() {

    companion object {
        /** "Remember me" is applied once per app start */
        private var rememberChecked = false
    }

    override val sunBackground = true

    private lateinit var session: Session
    private var settingsBadge: View? = null
    private var serverTitle: TextView? = null
    private var serverInfo: TextView? = null
    private var serverDot: View? = null
    private var signUpMode = false
    private var firstResume = true

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { }

    // Android 8–9 only – "save as" picker for the crash log (Android 10+ saves straight to Download/ENRP)
    private var pendingReport: String? = null
    private val saveLogAs =
        registerForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
            val report = pendingReport
            pendingReport = null
            if (uri == null || report == null) return@registerForActivityResult
            lifecycleScope.launch {
                val ok = withContext(Dispatchers.IO) {
                    try { CrashLogger.writeTo(this@HomeActivity, uri, report); true } catch (e: Exception) { false }
                }
                Toast.makeText(this@HomeActivity,
                    if (ok) "Log saved. Send this file to support." else "Could not save the log file.", Toast.LENGTH_LONG).show()
            }
        }

    override fun build() {
        if (EndlessConfig.MAINTENANCE) { showMaintenance(); return }
        session = Session(this)
        if (!rememberChecked) {
            rememberChecked = true
            if (!session.rememberMe) session.logout()
        }
        render()
    }


    // BREVO: "Server under maintenance" popup – blocks the launcher; Join Discord opens the invite, Exit closes the app
    private fun showMaintenance() {
        val orange = Color.parseColor("#F0A028")
        val dim = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#E0060812")); isClickable = true }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.rect(Color.parseColor("#232323"), Ui.uf(14f), orange, Ui.uf(1.5f))
            setPadding(Ui.u(24f), Ui.u(18f), Ui.u(24f), Ui.u(18f)); isClickable = true
        }
        val icon = ImageView(this).apply { setImageDrawable(UiIcon(UiIcon.WRENCH, orange)) }
        card.addView(icon, LinearLayout.LayoutParams(Ui.u(30f), Ui.u(30f)).apply { bottomMargin = Ui.u(10f) })
        card.addView(Ui.text(this, EndlessConfig.MAINTENANCE_TITLE, 19f, Color.parseColor("#F5C26B")).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = Ui.u(8f) })
        card.addView(Ui.text(this, EndlessConfig.MAINTENANCE_TEXT, 13f, Color.parseColor("#D0D0D0")).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { bottomMargin = Ui.u(16f) })
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val join = Ui.text(this, "Join Discord", 14f, Color.parseColor("#2A1A05")).apply {
            gravity = Gravity.CENTER; background = Ui.rect(orange, Ui.uf(9f)); setPadding(Ui.u(18f), Ui.u(9f), Ui.u(18f), Ui.u(9f))
        }.tap { SystemUtils.openWebPage(this, EndlessConfig.MAINTENANCE_DISCORD) }
        val exit = Ui.text(this, "Exit", 14f, Color.WHITE).apply {
            gravity = Gravity.CENTER; background = Ui.rect(Color.TRANSPARENT, Ui.uf(9f), Color.parseColor("#9A9A9A"), Ui.uf(1.2f)); setPadding(Ui.u(22f), Ui.u(9f), Ui.u(22f), Ui.u(9f))
        }.tap { finishAffinity(); android.os.Process.killProcess(android.os.Process.myPid()) }
        row.addView(join, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { rightMargin = Ui.u(12f) })
        row.addView(exit)
        card.addView(row)
        dim.addView(card, FrameLayout.LayoutParams(Ui.u(330f), FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        root.addView(dim, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    override fun onResume() {
        super.onResume()
        // ENDLESS: the first onResume comes right after build() (which already did this) – skip the duplicate requests
        if (firstResume) { firstResume = false; return }
        if (EndlessConfig.MAINTENANCE) return
        if (::session.isInitialized && session.isLoggedIn) { showServer(); refreshStatus(); refreshSettingsBadge() }
    }

    override fun onBack() {
        if (EndlessConfig.MAINTENANCE) { finishAffinity(); return }
        if (root.childCount > BASE_CHILDREN) { super.onBack(); return }
        finishAffinity()
    }

    private fun render() {
        content.removeAllViews()
        serverInfo = null; serverTitle = null; serverDot = null; settingsBadge = null
        if (session.isLoggedIn) buildHome() else buildAuth()
        // top-left: music on / off (both modes)
        lateinit var mute: FrameLayout
        mute = Ui.iconButton(this, if (LauncherMusic.muted) UiIcon.MUTE else UiIcon.VOLUME, 34f) {
            LauncherMusic.muted = !LauncherMusic.muted
            (mute.getChildAt(0) as? ImageView)?.setImageDrawable(UiIcon(if (LauncherMusic.muted) UiIcon.MUTE else UiIcon.VOLUME, Ui.TEXT))
        }
        content.addView(mute, Ui.flp(Ui.u(34f), Ui.u(34f), Gravity.TOP or Gravity.START).apply { topMargin = Ui.u(12f); leftMargin = Ui.u(14f) })
    }

    /** hexagon + ENDLESS wordmark */
    private fun logoBlock(widthU: Float): LinearLayout {
        val box = Ui.vbox(this, Gravity.CENTER_HORIZONTAL)
        box.addView(LogoMark(this), Ui.lp(Ui.u(widthU * 0.34f), Ui.u(widthU * 0.34f)))
        box.addView(LogoWordmark(this), Ui.lp(Ui.u(widthU), Ui.WRAP).apply { topMargin = Ui.u(2f) })
        return box
    }

    // =====================================================================================================
    //  SIGNED OUT
    // =====================================================================================================
    private fun buildAuth() {
        val row = Ui.hbox(this, Gravity.CENTER_VERTICAL)
        row.setPadding(Ui.u(30f), Ui.u(14f), Ui.u(24f), Ui.u(14f))

        // ENDLESS premium: the left side stays empty so the key art (logo + city) is visible
        val left = View(this)
        row.addView(left, Ui.lp(0, 1, 1f))

        // right: card in a scroll view (keyboard)
        val (card, col) = Ui.accentCard(this)
        col.setPadding(Ui.u(16f), Ui.u(16f), Ui.u(16f), Ui.u(14f))
        val sv = ScrollView(this).apply { isVerticalScrollBarEnabled = false; isFillViewport = true }
        val holder = FrameLayout(this)
        holder.addView(card, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.CENTER_VERTICAL))
        sv.addView(holder)
        row.addView(sv, Ui.lp(Ui.u(300f), Ui.MATCH))
        content.addView(row, Ui.flp(Ui.MATCH, Ui.MATCH))
        fillAuthCard(col)
    }

    private fun fillAuthCard(col: LinearLayout) {
        col.removeAllViews()
        // tabs
        val tabs = Ui.hbox(this).apply {
            background = Ui.rect(Color.parseColor("#221838"), 6f, Ui.STROKE, 1f)
            setPadding(Ui.u(3f), Ui.u(3f), Ui.u(3f), Ui.u(3f))
        }
        fun tab(label: String, on: Boolean, action: () -> Unit) = Ui.heading(this, label, 12.5f, if (on) Ui.TEXT else Ui.MUTED, 0.06f).apply {
            gravity = Gravity.CENTER; setPadding(0, Ui.u(8f), 0, Ui.u(8f))
            background = if (on) Ui.grad(4f) else null
        }.tap(action)
        tabs.addView(tab("SIGN UP", signUpMode) { if (!signUpMode) { signUpMode = true; fillAuthCard(col) } }, Ui.lp(0, Ui.WRAP, 1f))
        tabs.addView(tab("LOG IN", !signUpMode) { if (signUpMode) { signUpMode = false; fillAuthCard(col) } }, Ui.lp(0, Ui.WRAP, 1f))
        col.addView(tabs, Ui.lp(Ui.MATCH, Ui.WRAP))

        col.addView(Ui.heading(this, if (signUpMode) "Create your account" else "Welcome back", 19f),
            Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(14f) })
        col.addView(Ui.text(this, if (signUpMode) "Create your Brevo Mobile RP account." else "Log in with your Brevo Mobile RP account.", 11f, Ui.MUTED),
            Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(4f) })

        val (emailBox, email) = Ui.input(this, "E-mail", UiIcon.MAIL, email = true, maxLen = 120)
        session.email?.let { email.setText(it) }
        col.addView(emailBox, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(12f) })
        val (passBox, pass) = Ui.input(this, if (signUpMode) "Password (6+ characters)" else "Password", UiIcon.LOCK, password = true, maxLen = 64)
        col.addView(passBox, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(8f) })

        var repeat: EditText? = null
        var accept: Ui.Check? = null
        var remember: Ui.Check? = null
        if (signUpMode) {
            // password strength (4 bars)
            val meter = Ui.hbox(this)
            val off = Color.parseColor("#2E2345")
            val bars = (0 until 4).map { View(this).apply { background = Ui.rect(off, 2f) } }
            bars.forEachIndexed { i, b -> meter.addView(b, Ui.lp(0, Ui.u(3f), 1f).apply { if (i > 0) leftMargin = Ui.u(4f) }) }
            col.addView(meter, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(6f) })
            pass.addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    val score = strength(s?.toString() ?: "")
                    val color = when (score) { 1 -> Ui.RED; 2 -> Ui.ORANGE; 3 -> Ui.YELLOW; else -> Ui.GREEN }
                    bars.forEachIndexed { i, b -> b.background = Ui.rect(if (i < score) color else off, 2f) }
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
            val (repBox, rep) = Ui.input(this, "Repeat password", UiIcon.LOCK, password = true, maxLen = 64)
            repeat = rep
            col.addView(repBox, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(8f) })
            val acc = Ui.check(this, docsLabel(), 11f)
            (acc.row.getChildAt(1) as? TextView)?.movementMethod = LinkMovementMethod.getInstance()
            accept = acc
            col.addView(acc.row, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(10f) })
        } else {
            val line = Ui.hbox(this)
            val rem = Ui.check(this, "Remember me", 11.5f, session.rememberMe)
            remember = rem
            line.addView(rem.row, Ui.lp(0, Ui.WRAP, 1f))
            line.addView(Ui.text(this, "Forgot password?", 11.5f, Ui.CYAN, Ui.fBold).tap {
                Ui.message(this, root, "FORGOT PASSWORD",
                    "Passwords can't be reset automatically yet.\n\nOpen a ticket with support and write from the e-mail " +
                        "address you registered with – an admin will reset it for you.")
            })
            col.addView(line, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(10f) })
        }

        val error = Ui.text(this, "", 10.5f, Ui.RED, Ui.fSemi).apply { visibility = View.GONE }
        col.addView(error, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(8f) })

        val register = signUpMode
        val label = if (register) "CREATE ACCOUNT" else "LOG IN"
        var submit: TextView? = null
        submit = Ui.primary(this, label, 15f) {
            val btn = submit ?: return@primary
            val e = email.text.toString().trim().lowercase()
            val p = pass.text.toString()
            fun fail(msg: String) { error.text = msg; error.visibility = View.VISIBLE }
            if (!Patterns.EMAIL_ADDRESS.matcher(e).matches()) { fail("Enter a valid e-mail address."); return@primary }
            if (p.length < 6) { fail("The password needs at least 6 characters."); return@primary }
            if (register) {
                if (p != repeat?.text?.toString()) { fail("The passwords do not match."); return@primary }
                if (accept?.checked != true) { fail("Please accept the Privacy Policy and EULA."); return@primary }
            }
            error.visibility = View.GONE
            Ui.hideKeyboard(col)
            btn.isEnabled = false; btn.text = "PLEASE WAIT…"
            lifecycleScope.launch {
                try {
                    val token = if (register) EndlessApi.register(e, p) else EndlessApi.login(e, p)
                    session.token = token
                    session.email = e
                    session.privacyAccepted = true
                    session.rememberMe = register || (remember?.checked ?: true)
                    requestNotifications()
                    render()
                } catch (ex: kotlinx.coroutines.CancellationException) {
                    throw ex
                } catch (ex: Exception) {
                    fail(ex.message ?: "Something went wrong.")
                    btn.isEnabled = true; btn.text = label
                }
            }
        }
        col.addView(submit, Ui.lp(Ui.MATCH, Ui.u(44f)).apply { topMargin = Ui.u(8f) })

        val switch = SpannableStringBuilder()
        switch.append(if (signUpMode) "Already have an account? " else "New here? ")
        val start = switch.length
        switch.append(if (signUpMode) "Log in" else "Create an account")
        switch.setSpan(ForegroundColorSpan(Ui.TEXT), start, switch.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        col.addView(Ui.text(this, switch, 11.5f, Ui.MUTED).apply { gravity = Gravity.CENTER }.tap { signUpMode = !signUpMode; fillAuthCard(col) },
            Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(12f) })
    }

    /** "I accept the Privacy Policy and EULA" with tappable links */
    private fun docsLabel(): CharSequence {
        val s = SpannableStringBuilder("I accept the ")
        fun link(text: String, title: String, file: String) {
            val a = s.length; s.append(text)
            s.setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) = EndlessDocs.show(this@HomeActivity, title, file)
                override fun updateDrawState(ds: android.text.TextPaint) { ds.color = Ui.CYAN; ds.isUnderlineText = false }
            }, a, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        link("Privacy Policy", "Privacy Policy", EndlessDocs.PRIVACY)
        s.append(" and ")
        link("EULA", "EULA", EndlessDocs.EULA)
        return s
    }

    private fun strength(p: String): Int {
        if (p.isEmpty()) return 0
        var score = 0
        if (p.length >= 6) score++
        if (p.length >= 10) score++
        if (p.any { it.isDigit() } && p.any { it.isLetter() }) score++
        if (p.any { !it.isLetterOrDigit() } || (p.any { it.isUpperCase() } && p.any { it.isLowerCase() })) score++
        return score.coerceIn(1, 4)
    }

    // =====================================================================================================
    //  SIGNED IN
    // =====================================================================================================
    private fun buildHome() {
        // ENDLESS premium layout: the key art (logo + city) stays clear in the middle.
        //  top-left: account | top-right: rules, reports, support, settings (mute is added by render)
        //  bottom-left: server bar | bottom-right: PLAY | right edge: social buttons

        // ---- top-left: account chip (avatar circle + name + "Account")
        val chip = Ui.hbox(this).apply {
            background = Ui.rect(Color.parseColor("#99120B1E"), 22f, Color.parseColor("#33FFFFFF"), 1f)
            setPadding(Ui.u(4f), Ui.u(4f), Ui.u(14f), Ui.u(4f))
        }
        val avatar = FrameLayout(this).apply { background = Ui.grad(14f, Ui.GRAD, android.graphics.drawable.GradientDrawable.Orientation.TL_BR) }
        avatar.addView(Ui.iconView(this, UiIcon.USER, Ui.TEXT), Ui.flp(Ui.u(14f), Ui.u(14f), Gravity.CENTER))
        chip.addView(avatar, Ui.lp(Ui.u(28f), Ui.u(28f)))
        val who = Ui.vbox(this)
        who.addView(Ui.ellipsize(Ui.text(this, (session.email ?: "Player").substringBefore('@'), 11.5f, Ui.TEXT, Ui.fBold)).apply { maxWidth = Ui.u(150f) })
        who.addView(Ui.text(this, "Account", 8.5f, Ui.MUTED, Ui.fSemi), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(1f) })
        chip.addView(who, Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.u(8f) })
        chip.tap { accountMenu() }
        content.addView(chip, Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.TOP or Gravity.START).apply { topMargin = Ui.u(12f); leftMargin = Ui.u(56f) })

        // ---- top-right: small round buttons
        val right = Ui.hbox(this)
        fun topBtn(icon: Int, action: () -> Unit): FrameLayout = FrameLayout(this).apply {
            background = Ui.oval(Color.parseColor("#99120B1E"), Color.parseColor("#33FFFFFF"))
            addView(Ui.iconView(this@HomeActivity, icon, Ui.TEXT), Ui.flp(Ui.u(15f), Ui.u(15f), Gravity.CENTER))
        }.tap(action)
        fun addTop(v: View) = right.addView(v, Ui.lp(Ui.u(34f), Ui.u(34f)).apply { if (right.childCount > 0) leftMargin = Ui.u(8f) })
        addTop(topBtn(UiIcon.BOOK) { go(RulesActivity::class.java) })
        addTop(topBtn(UiIcon.FLAG) { go(ReportsActivity::class.java) })
        addTop(topBtn(UiIcon.HEADSET) { openSupport() })
        val gearBox = FrameLayout(this)
        gearBox.addView(topBtn(UiIcon.GEAR) { openSettings() }, Ui.flp(Ui.u(34f), Ui.u(34f)))
        val badge = View(this).apply { background = Ui.oval(Ui.RED, Color.parseColor("#0B0714")); visibility = View.GONE }
        settingsBadge = badge
        gearBox.addView(badge, Ui.flp(Ui.u(10f), Ui.u(10f), Gravity.TOP or Gravity.END))
        addTop(gearBox)
        content.addView(right, Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.TOP or Gravity.END).apply { topMargin = Ui.u(12f); rightMargin = Ui.u(14f) })

        // ---- bottom-left: server bar (tap = choose server)
        val srv = Ui.hbox(this).apply {
            background = Ui.rect(Color.parseColor("#CC120B1E"), 10f, Color.parseColor("#40A855F7"), 1f)
            setPadding(Ui.u(12f), Ui.u(8f), Ui.u(12f), Ui.u(8f))
            elevation = Ui.uf(6f)
        }
        val ring = FrameLayout(this).apply { background = Ui.oval(Color.parseColor("#26A855F7"), Ui.ACCENT) }
        val dot = View(this).apply { background = Ui.oval(Ui.MUTED) }
        serverDot = dot
        ring.addView(dot, Ui.flp(Ui.u(9f), Ui.u(9f), Gravity.CENTER))
        srv.addView(ring, Ui.lp(Ui.u(26f), Ui.u(26f)))
        val col = Ui.vbox(this)
        col.addView(Ui.caps(this, "Server", 8f, Ui.MUTED))
        val title = Ui.heading(this, "", 14f)
        serverTitle = title
        col.addView(Ui.ellipsize(title).apply { maxWidth = Ui.u(190f) }, Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(2f) })
        val info = Ui.text(this, "Checking server…", 9.5f, Ui.CYAN, Ui.fSemi)
        serverInfo = info
        col.addView(info, Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(2f) })
        srv.addView(col, Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.u(10f) })
        val change = Ui.hbox(this).apply {
            background = Ui.rect(Color.parseColor("#1FFFFFFF"), 6f)
            setPadding(Ui.u(8f), Ui.u(5f), Ui.u(6f), Ui.u(5f))
        }
        change.addView(Ui.caps(this, "Change", 8f, Ui.TEXT))
        change.addView(Ui.iconView(this, UiIcon.CHEVRON, Ui.TEXT), Ui.lp(Ui.u(10f), Ui.u(10f)).apply { leftMargin = Ui.u(3f) })
        srv.addView(change, Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.u(16f) })
        srv.tap { go(ChooseServerActivity::class.java) }
        content.addView(srv, Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.START).apply { leftMargin = Ui.u(14f); bottomMargin = Ui.u(28f) })

        // ---- bottom-right: PLAY
        val play = Ui.vbox(this).apply { clipChildren = false; clipToPadding = false }
        val playBtn = Ui.hbox(this, Gravity.CENTER)
        val circle = FrameLayout(this).apply { background = Ui.oval(Color.parseColor("#33FFFFFF"), Color.parseColor("#66FFFFFF")) }
        circle.addView(Ui.iconView(this, UiIcon.PLAY, Ui.TEXT), Ui.flp(Ui.u(15f), Ui.u(15f), Gravity.CENTER))
        playBtn.addView(circle, Ui.lp(Ui.u(32f), Ui.u(32f)))
        playBtn.addView(Ui.heading(this, "PLAY", 26f, spacing = 0.14f), Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.u(14f) })

        // soft purple glow behind the button + a light sweep running across it
        val playWrap = FrameLayout(this).apply { clipChildren = false; clipToPadding = false }
        val glow = View(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                gradientType = android.graphics.drawable.GradientDrawable.RADIAL_GRADIENT
                gradientRadius = Ui.uf(140f)
                colors = intArrayOf(Color.parseColor("#80A855F7"), Color.TRANSPARENT)
            }
        }
        playWrap.addView(glow, Ui.flp(Ui.MATCH, Ui.MATCH).apply { setMargins(-Ui.u(24f), -Ui.u(18f), -Ui.u(24f), -Ui.u(18f)) })
        glow.animate().alpha(0.55f).setDuration(1400).withEndAction(object : Runnable {
            override fun run() { if (glow.isAttachedToWindow) glow.animate().alpha(if (glow.alpha < 0.8f) 1f else 0.55f).setDuration(1400).withEndAction(this).start() }
        }).start()
        val btnHost = FrameLayout(this).apply { background = Ui.grad(10f); clipToOutline = true; elevation = Ui.uf(8f) }
        btnHost.addView(playBtn, Ui.flp(Ui.MATCH, Ui.MATCH))
        val shine = View(this).apply {
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.TRANSPARENT, Color.parseColor("#55FFFFFF"), Color.TRANSPARENT))
            rotation = 18f; isClickable = false; isFocusable = false
        }
        btnHost.addView(shine, Ui.flp(Ui.u(40f), Ui.MATCH))
        shine.translationX = -Ui.uf(80f)
        fun sweep() {
            if (!shine.isAttachedToWindow) return
            shine.translationX = -Ui.uf(80f)
            shine.animate().translationX(Ui.uf(300f)).setDuration(1100).setStartDelay(2200).withEndAction { if (shine.isAttachedToWindow) sweep() }.start()
        }
        shine.post { sweep() }
        playWrap.addView(btnHost, Ui.flp(Ui.MATCH, Ui.MATCH))
        btnHost.tap {
            if (!session.isLoggedIn) render() else go(CharacterActivity::class.java)
        }
        play.addView(playWrap, Ui.lp(Ui.MATCH, Ui.u(60f)))
        content.addView(play, Ui.flp(Ui.u(230f), Ui.WRAP, Gravity.BOTTOM or Gravity.END).apply { rightMargin = Ui.u(20f); bottomMargin = Ui.u(28f) })

        // ---- right edge: social buttons (only links that are configured in EndlessConfig)
        val social = Ui.vbox(this, Gravity.CENTER_HORIZONTAL)
        fun socialBtn(icon: Int, url: String) {
            if (url.isBlank() || url.contains("YOUR")) return
            val b = FrameLayout(this).apply {
                background = Ui.oval(Color.parseColor("#99120B1E"), Color.parseColor("#33FFFFFF"))
                addView(Ui.iconView(this@HomeActivity, icon, Ui.TEXT), Ui.flp(Ui.u(15f), Ui.u(15f), Gravity.CENTER))
            }.tap { SystemUtils.openWebPage(this, url) }
            social.addView(b, Ui.lp(Ui.u(34f), Ui.u(34f)).apply { if (social.childCount > 0) topMargin = Ui.u(8f) })
        }
        socialBtn(UiIcon.DISCORD, EndlessConfig.DISCORD_URL)
        socialBtn(UiIcon.TELEGRAM, EndlessConfig.TELEGRAM_URL)
        socialBtn(UiIcon.GLOBE, EndlessConfig.WEBSITE_URL)
        if (social.childCount > 0)
            content.addView(social, Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = Ui.u(14f); bottomMargin = Ui.u(40f) })

        showServer()
        refreshStatus()
        refreshSettingsBadge()
        // ENDLESS: load the character list in the background now, so YOUR CHARACTERS opens without waiting
        EndlessApi.prefetchCharacters(session.token)
    }

    private fun showServer() {
        val s = session.server()
        serverTitle?.text = "${s.name} · ${s.region}"
    }

    private fun refreshStatus() {
        if (serverInfo == null) return
        // ENDLESS: show the last known status at once, then the fresh one (shared + cached in ServerStatus)
        ServerStatus.cached()?.get(session.server().id)?.let { showStatus(it) }
        lifecycleScope.launch {
            val st = ServerStatus.loadSafe()[session.server().id]
            if (st == null) { serverInfo?.text = "Status unknown"; return@launch }
            showStatus(st)
        }
    }

    private fun showStatus(st: ServerStatus.Status) {
        val info = serverInfo ?: return
        val ping = if (st.pingMs >= 0) " · ${st.pingMs} ms" else ""
        info.text = if (st.up) "${st.online} / ${st.max} online$ping" else "Offline – try again later"
        info.setTextColor(if (st.up) Ui.CYAN else Ui.MUTED)
        serverDot?.background = Ui.oval(if (st.up) Ui.GREEN else Ui.RED)
    }

    /** red dot on the gear when the game crashed and Settings has not been opened since */
    private fun refreshSettingsBadge() {
        lifecycleScope.launch {
            val unseen = withContext(Dispatchers.IO) { try { CrashLogger.hasUnseenCrash(this@HomeActivity) } catch (e: Exception) { false } }
            settingsBadge?.visibility = if (unseen) View.VISIBLE else View.GONE
        }
    }

    private fun accountMenu() {
        val (_, col, close) = Ui.overlay(this, root, 320f)
        col.addView(Ui.heading(this, "ACCOUNT", 18f))
        col.addView(Ui.text(this, session.email ?: "", 12f, Ui.MUTED), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(4f) })
        col.addView(Ui.outline(this, "My reports", 12f, UiIcon.FLAG) { close(); go(ReportsActivity::class.java) },
            Ui.lp(Ui.MATCH, Ui.u(38f)).apply { topMargin = Ui.u(14f) })
        col.addView(Ui.outline(this, "Settings", 12f, UiIcon.GEAR) { close(); openSettings() },
            Ui.lp(Ui.MATCH, Ui.u(38f)).apply { topMargin = Ui.u(8f) })
        col.addView(Ui.outline(this, "Log out", 12f, UiIcon.LOGOUT) {
            close()
            Ui.confirm(this, root, "LOG OUT?", "You can log in again with the same e-mail and password.", "LOG OUT") {
                session.logout(); render()
            }
        }, Ui.lp(Ui.MATCH, Ui.u(38f)).apply { topMargin = Ui.u(8f) })
    }

    private fun openSupport() {
        val url = EndlessConfig.SUPPORT_URL.ifBlank { EndlessConfig.DISCORD_URL }
        if (url.isNotBlank() && !url.contains("YOUR")) SystemUtils.openWebPage(this, url) else openSettings()
    }

    private fun openSettings() {
        settingsBadge?.visibility = View.GONE
        EndlessDialogs.showSettings(
            this, lifecycleScope,
            saveAs = { name, report ->
                pendingReport = report
                try { saveLogAs.launch(name) } catch (e: Exception) {
                    pendingReport = null
                    Toast.makeText(this, "No file manager found – use SHARE instead.", Toast.LENGTH_LONG).show()
                }
            },
            onClose = { render() },
            onChangeServer = { go(ChooseServerActivity::class.java) },
            onLogout = { render() }
        )
    }

    private fun requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            try { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) } catch (_: Exception) {}
        }
    }
}

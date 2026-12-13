package com.enrp.launcher.ui

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.widget.FrameLayout
import androidx.appcompat.app.AppCompatActivity
import com.enrp.game.R
import com.enrp.launcher.endless.LauncherMusic
import com.enrp.launcher.utils.SystemUtils

/**
 * ENDLESS: base of the redesigned launcher screens (built in code with [Ui]).
 * root = animated city background + [content] (screen) – overlays (dialogs, create-character) are added to [root].
 */
abstract class EndlessActivity : AppCompatActivity() {

    companion object {
        /** background + shade + footer + content - anything above that is an overlay (dialog) */
        const val BASE_CHILDREN = 4
    }

    lateinit var root: FrameLayout; private set
    lateinit var content: FrameLayout; private set
    lateinit var background: CitySkyline; private set

    /** setting sun behind the skyline */
    protected open val sunBackground = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.enrp.launcher.utils.CrashLogger.install(this)
        Ui.init(this)
        root = FrameLayout(this).apply { setBackgroundColor(Ui.BG) }
        background = CitySkyline(this, sunBackground)
        // ENDLESS premium: the Brevo Mobile RP key art (res/drawable-nodpi/endless_bg.webp) is the background of
        // every launcher screen (slow "live" drift). The drawn city is only a fallback if the picture is missing.
        val art: android.view.View? = try { com.enrp.launcher.endless.LiveImageView(this) } catch (e: Throwable) { null }
        if (art != null) {
            root.addView(art, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        } else {
            root.addView(background, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        }
        // shade: dark top + bottom so the UI reads on the bright picture; inner screens are darker overall
        val shade = android.view.View(this).apply {
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                if (sunBackground) intArrayOf(android.graphics.Color.parseColor("#B3070410"), android.graphics.Color.parseColor("#00070410"),
                    android.graphics.Color.parseColor("#00070410"), android.graphics.Color.parseColor("#E6070410"))
                else intArrayOf(android.graphics.Color.parseColor("#D9070410"), android.graphics.Color.parseColor("#B3100822"),
                    android.graphics.Color.parseColor("#E6070410")))
        }
        root.addView(shade, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH))
        content = FrameLayout(this)
        root.addView(content, FrameLayout.LayoutParams(Ui.MATCH, Ui.MATCH, Gravity.CENTER))
        setContentView(root)

        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = onBack()
        })
        try { SystemUtils.hideSystemUI(window); window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) } catch (_: Exception) {}
        LauncherMusic.start(this)
        com.enrp.game.gui.endless.Emoji.install(this)
        build()
        addFooter()
    }

    /** "Powered by Brevo Studios" - small, bottom-left corner of every launcher screen */
    protected fun addFooter() {
        val tv = Ui.text(this, "Powered by Brevo Studios", 8.5f, android.graphics.Color.parseColor("#99FFFFFF"), Ui.fSemi).apply {
            letterSpacing = 0.04f; tag = "enrp_footer"
        }
        root.addView(tv, 2, Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.BOTTOM or Gravity.START).apply { leftMargin = Ui.u(14f); bottomMargin = Ui.u(8f) })
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) try { SystemUtils.hideSystemUI(window) } catch (_: Exception) {}
    }

    /** build the screen into [content] */
    protected abstract fun build()

    /** back button / gesture: an open overlay closes first */
    protected open fun onBack() {
        if (root.childCount > BASE_CHILDREN) {
            val top = root.getChildAt(root.childCount - 1)
            top.performClick()   // overlays close on a tap outside the card
            return
        }
        finish()
        overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
    }

    /** ENDLESS: a second tap within 700 ms (double tap / impatient tap) does not open the screen twice */
    private var lastGoAt = 0L

    fun go(target: Class<*>, finishThis: Boolean = false, extras: Bundle? = null) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastGoAt < 700L) return
        lastGoAt = now
        try {
            startActivity(Intent(this, target).also { i -> extras?.let { i.putExtras(it) } })
            overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
            if (finishThis) finish()
        } catch (e: Exception) { e.printStackTrace() }
    }

    /** standard header: back button + heavy italic title (+ optional subtitle) */
    protected fun header(title: String, subtitle: String? = null, onBack: () -> Unit = { this.onBack() }): android.widget.LinearLayout {
        val row = Ui.hbox(this)
        row.addView(Ui.iconButton(this, UiIcon.BACK, 34f, Ui.ACCENT, Ui.ACCENT) { onBack() }, Ui.lp(Ui.u(34f), Ui.u(34f)))
        val titles = Ui.vbox(this)
        titles.addView(Ui.heading(this, title, 21f, spacing = 0.04f))
        if (subtitle != null) titles.addView(Ui.caps(this, subtitle, 8.5f, Ui.MUTED), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(3f) })
        row.addView(titles, Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.u(12f) })
        return row
    }
}

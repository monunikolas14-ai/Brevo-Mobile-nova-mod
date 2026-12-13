package com.enrp.launcher.endless

import android.annotation.SuppressLint
import android.app.Activity
import android.app.ActivityManager
import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.StatFs
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.pm.PackageInfoCompat
import androidx.core.content.res.ResourcesCompat
import androidx.lifecycle.LifecycleCoroutineScope
import com.enrp.game.R
import com.enrp.launcher.utils.CrashLogger
import com.enrp.launcher.utils.SettingsManager
import com.enrp.launcher.utils.SystemUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * ENRP: Settings (gear button on the home screen).
 *
 * Seven sections in a sidebar: Graphics, Interface, Audio, Account, Game files, Support, About.
 * Everything shown here really works:
 *  - Graphics / Interface write SAMP/settings.ini – the same keys the game reads in CSettings::LoadSettings
 *    (the in-game settings dialog writes the same file, so both stay in sync). Applied on the next game start.
 *  - Audio: launcher music on/off + volume (LauncherMusic), applied at once.
 *  - Account: e-mail, server, log out.
 *  - Game files: size, version, verify, clear temporary files, download again (on the next PLAY).
 *  - Support: crash log download / share / clear, community links.
 *  - About: version, device, rules / privacy / EULA, copy support info.
 *
 * The whole panel is built in code (no XML), scaled to the screen like the sdp layouts.
 * [saveAs] is only used on Android 8–9, where saving to Downloads needs the system file picker (HomeActivity owns it).
 */
fun EndlessDialogs.showSettings(
    activity: Activity,
    scope: LifecycleCoroutineScope,
    saveAs: (fileName: String, report: String) -> Unit,
    onClose: () -> Unit,
    onChangeServer: (() -> Unit)? = null,
    onLogout: (() -> Unit)? = null
) {
    if (activity.isFinishing || activity.isDestroyed) return
    SettingsPanel(activity, scope, saveAs, onChangeServer, onLogout).show(onClose)
}

/** settings.ini access for the game options (keys = CSettings.cpp). */
private class GameIni(ctx: Context) {
    private val m = SettingsManager(ctx)
    fun int(section: String, key: String, def: Int): Int =
        m.getValue(section, key)?.trim()?.toFloatOrNull()?.toInt() ?: def
    fun set(section: String, key: String, value: String): Boolean { m.setValue(section, key, value); return m.isSaved }
}

private class SettingsPanel(
    private val activity: Activity,
    private val scope: LifecycleCoroutineScope,
    private val saveAs: (String, String) -> Unit,
    private val onChangeServer: (() -> Unit)?,
    private val onLogout: (() -> Unit)?
) {
    // ---------------------------------------------------------------- look
    private val ACCENT = Color.parseColor("#A855F7")
    private val ACCENT_TEXT = Color.parseColor("#FFFFFF")
    private val TEXT = Color.WHITE
    private val TEXT_2 = Color.parseColor("#B3FFFFFF")
    private val TEXT_3 = Color.parseColor("#73FFFFFF")
    private val DANGER = Color.parseColor("#FF6B6B")
    private val OK = Color.parseColor("#7CE3A1")
    private val TILE = Color.parseColor("#14FFFFFF")
    private val TILE_STROKE = Color.parseColor("#1FFFFFFF")

    private val dm = activity.resources.displayMetrics
    /** 1 unit ≈ 1sdp: the short screen side is 360 units (same scaling as the launcher's XML layouts) */
    private val unit = minOf(dm.widthPixels, dm.heightPixels) / 360f
    private fun u(v: Float) = (v * unit).toInt()
    private fun u(v: Int) = u(v.toFloat())

    private fun font(id: Int): Typeface? = try { ResourcesCompat.getFont(activity, id) } catch (e: Exception) { null }
    private val fBold = font(R.font.montserrat_bold)
    private val fSemi = font(R.font.montserrat_semibold)
    private val fBody = font(R.font.roboto_medium)
    private val fTitle = font(R.font.montserrat_black)

    private val session = Session(activity)
    private lateinit var dialog: Dialog
    private lateinit var root: FrameLayout
    private lateinit var content: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var pageTitle: TextView
    private lateinit var pageSub: TextView
    private lateinit var toast: TextView
    private val navItems = ArrayList<Pair<Section, View>>()
    private var current: Section? = null
    private val game by lazy { GameIni(activity) }

    private enum class Section(val title: String, val sub: String, val icon: Int) {
        GRAPHICS("Graphics", "Frame rate and performance", R.drawable.endless_ic_tools),
        INTERFACE("Interface", "Chat, texts and HUD", R.drawable.endless_ic_chat),
        AUDIO("Audio", "Launcher music", R.drawable.endless_ic_play),
        ACCOUNT("Account", "Profile, server and sign-in", R.drawable.endless_ic_user),
        FILES("Game files", "Storage, check and repair", R.drawable.endless_ic_check),
        SUPPORT("Support", "Crash log and community", R.drawable.endless_ic_mail),
        ABOUT("About", "Version, device and documents", R.drawable.endless_ic_globe),
    }

    // ---------------------------------------------------------------- drawables
    private fun rect(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
        setColor(color); cornerRadius = radius * unit
        if (stroke > 0) setStroke(u(stroke.toFloat()).coerceAtLeast(1), strokeColor)
    }
    private fun pill(color: Int) = rect(color, 100f)

    // ---------------------------------------------------------------- text helpers
    private fun text(s: CharSequence, size: Float, color: Int = TEXT, tf: Typeface? = fBody) = TextView(activity).apply {
        text = s; setTextColor(color); typeface = tf
        setTextSize(TypedValue.COMPLEX_UNIT_PX, size * unit)
        includeFontPadding = false
    }

    private fun lp(w: Int = ViewGroup.LayoutParams.MATCH_PARENT, h: Int = ViewGroup.LayoutParams.WRAP_CONTENT, top: Int = 0) =
        LinearLayout.LayoutParams(w, h).apply { topMargin = top }

    // ---------------------------------------------------------------- show
    fun show(onClose: () -> Unit) {
        dialog = Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen).apply {
            setCancelable(true)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            setOnDismissListener { onClose() }
        }
        dialog.setContentView(build())
        dialog.window?.let { w -> try { SystemUtils.hideSystemUI(w) } catch (_: Exception) { } }
        select(Section.GRAPHICS)
        // a crash since the last visit -> open Support directly
        scope.launch {
            val unseen = withContext(Dispatchers.IO) { try { CrashLogger.hasUnseenCrash(activity) } catch (e: Exception) { false } }
            if (unseen && dialog.isShowing) select(Section.SUPPORT)
        }
        dialog.show()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun build(): View {
        root = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor("#B305040A"))
            setOnClickListener { dialog.dismiss() }   // tap outside the card closes
        }

        val w = minOf((dm.widthPixels * 0.88f).toInt(), u(640))
        val h = (dm.heightPixels * 0.86f).toInt()
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.parseColor("#F21D1430"), Color.parseColor("#F20E0918"))).apply {
                cornerRadius = 14f * unit; setStroke(u(1).coerceAtLeast(1), Color.parseColor("#2EFFFFFF"))
            }
            clipToOutline = true
            isClickable = true   // eat taps so they don't close the dialog
        }
        root.addView(card, FrameLayout.LayoutParams(w, h, Gravity.CENTER))

        card.addView(buildSidebar(), LinearLayout.LayoutParams(u(150), ViewGroup.LayoutParams.MATCH_PARENT))
        card.addView(buildContent(), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))

        // entrance
        card.alpha = 0f; card.scaleX = 0.96f; card.scaleY = 0.96f
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).setInterpolator(DecelerateInterpolator()).start()

        toast = text("", 9f, TEXT, fSemi).apply {
            background = pill(Color.parseColor("#EE201734"))
            setPadding(u(12), u(7), u(12), u(7))
            visibility = View.GONE
            elevation = u(6).toFloat()
        }
        root.addView(toast, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = (dm.heightPixels - h) / 2 + u(14) })
        return root
    }

    private fun buildSidebar(): View {
        val side = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#33000000"))
            setPadding(u(10), u(14), u(10), u(10))
        }
        side.addView(text("SETTINGS", 15f, TEXT, fTitle).apply { setPadding(u(6), 0, 0, 0) })
        side.addView(text("${EndlessConfig.BRAND} ${EndlessConfig.BRAND_SUB}", 7.5f, ACCENT, fBold).apply {
            setPadding(u(6), u(3), 0, u(10)); letterSpacing = 0.15f
        })
        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        for (s in Section.values()) {
            val item = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(u(8), 0, u(6), 0)
                isClickable = true; isFocusable = true
                setOnClickListener { select(s) }
            }
            item.addView(ImageView(activity).apply {
                setImageResource(s.icon); imageTintList = ColorStateList.valueOf(TEXT_2)
                scaleType = ImageView.ScaleType.FIT_CENTER
            }, LinearLayout.LayoutParams(u(13), u(13)))
            item.addView(text(s.title, 10f, TEXT_2, fSemi).apply {
                setPadding(u(8), 0, 0, 0); maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            list.addView(item, lp(h = u(30), top = u(2)))
            navItems += s to item
        }
        side.addView(ScrollView(activity).apply { isVerticalScrollBarEnabled = false; addView(list) },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        side.addView(text("v" + versionName(), 7.5f, TEXT_3).apply { setPadding(u(6), u(6), 0, 0) })
        return side
    }

    private fun buildContent(): View {
        val col = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val header = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(u(16), u(14), u(12), u(8))
        }
        val titles = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        pageTitle = text("", 14f, TEXT, fBold)
        pageSub = text("", 8.5f, TEXT_3)
        titles.addView(pageTitle); titles.addView(pageSub, lp(top = u(3)))
        header.addView(titles, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(ImageView(activity).apply {
            setImageResource(R.drawable.endless_ic_plus); rotation = 45f
            imageTintList = ColorStateList.valueOf(TEXT)
            background = rect(Color.parseColor("#1FFFFFFF"), 100f)
            setPadding(u(6), u(6), u(6), u(6))
            contentDescription = "Close"
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(u(26), u(26)))
        col.addView(header)
        col.addView(View(activity).apply { setBackgroundColor(Color.parseColor("#1AFFFFFF")) }, lp(h = 1))

        content = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(u(16), u(10), u(16), u(16))
        }
        scroll = ScrollView(activity).apply { isVerticalScrollBarEnabled = false; isFillViewport = true; addView(content) }
        col.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        return col
    }

    private fun select(s: Section) {
        if (current == s) return
        current = s
        for ((sec, v) in navItems) {
            val on = sec == s
            v.background = if (on) rect(Color.parseColor("#24FFFFFF"), 8f) else null
            ((v as LinearLayout).getChildAt(0) as ImageView).imageTintList = ColorStateList.valueOf(if (on) ACCENT else TEXT_2)
            (v.getChildAt(1) as TextView).setTextColor(if (on) TEXT else TEXT_2)
        }
        pageTitle.text = s.title
        pageSub.text = s.sub
        content.removeAllViews()
        when (s) {
            Section.GRAPHICS -> pageGraphics()
            Section.INTERFACE -> pageInterface()
            Section.AUDIO -> pageAudio()
            Section.ACCOUNT -> pageAccount()
            Section.FILES -> pageFiles()
            Section.SUPPORT -> pageSupport()
            Section.ABOUT -> pageAbout()
        }
        scroll.scrollTo(0, 0)
        content.alpha = 0f; content.translationY = u(6).toFloat()
        content.animate().alpha(1f).translationY(0f).setDuration(160).start()
    }

    // ================================================================ building blocks
    private fun group(title: String) {
        content.addView(text(title.uppercase(Locale.US), 7.5f, TEXT_3, fBold).apply {
            letterSpacing = 0.12f; setPadding(u(2), 0, 0, 0)
        }, lp(top = if (content.childCount == 0) u(4) else u(14)))
    }

    /** a tile with title + description on the left and [control] on the right (or below if [below]) */
    private fun row(title: String, desc: String?, control: View?, below: Boolean = false): LinearLayout {
        val tile = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = rect(TILE, 10f, 1, TILE_STROKE)
            setPadding(u(12), u(10), u(12), u(10))
        }
        val top = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(text(title, 10f, TEXT, fSemi))
        if (!desc.isNullOrEmpty()) texts.addView(text(desc, 8f, TEXT_3).apply { setLineSpacing(u(1.5f).toFloat(), 1f) }, lp(top = u(3)))
        top.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (control != null && !below) top.addView(control, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply { marginStart = u(10) })
        tile.addView(top)
        if (control != null && below) tile.addView(control, lp(top = u(8)))
        content.addView(tile, lp(top = u(6)))
        return tile
    }

    private fun note(s: String, color: Int = TEXT_3) {
        content.addView(text(s, 7.5f, color).apply { setPadding(u(2), 0, u(2), 0); setLineSpacing(u(1.5f).toFloat(), 1f) },
            lp(top = u(8)))
    }

    private fun toggle(initial: Boolean, onChange: (Boolean) -> Unit): View {
        val w = u(34); val h = u(19); val p = u(2.5f); val t = h - 2 * p
        val track = FrameLayout(activity).apply { isClickable = true; isFocusable = true }
        val thumb = View(activity).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }; elevation = u(1).toFloat() }
        track.addView(thumb, FrameLayout.LayoutParams(t, t, Gravity.CENTER_VERTICAL or Gravity.START))
        var on = initial
        fun render(animate: Boolean) {
            track.background = pill(if (on) ACCENT else Color.parseColor("#40FFFFFF"))
            (thumb.background as GradientDrawable).setColor(if (on) ACCENT_TEXT else Color.WHITE)
            val x = (if (on) w - t - p else p).toFloat()
            if (animate) thumb.animate().translationX(x).setDuration(140).start() else thumb.translationX = x
            track.contentDescription = if (on) "On" else "Off"
        }
        render(false)
        track.setOnClickListener { on = !on; render(true); onChange(on) }
        return FrameLayout(activity).apply { addView(track, FrameLayout.LayoutParams(w, h)) }
    }

    /** segmented control; [labels] and [values] have the same size */
    private fun <T> segmented(labels: List<String>, values: List<T>, selected: T, onPick: (T) -> Unit): View {
        val bar = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            background = pill(Color.parseColor("#33000000"))
            setPadding(u(2), u(2), u(2), u(2))
        }
        val cells = ArrayList<TextView>()
        var cur = selected
        fun render() {
            cells.forEachIndexed { i, c ->
                val on = values[i] == cur
                c.background = if (on) pill(ACCENT) else null
                c.setTextColor(if (on) ACCENT_TEXT else TEXT_2)
            }
        }
        labels.forEachIndexed { i, l ->
            val c = text(l, 8.5f, TEXT_2, fBold).apply {
                gravity = Gravity.CENTER; maxLines = 1
                isClickable = true; isFocusable = true
                setOnClickListener { if (cur != values[i]) { cur = values[i]; render(); onPick(cur) } }
            }
            cells += c
            bar.addView(c, LinearLayout.LayoutParams(0, u(24), 1f))
        }
        render()
        return bar
    }

    private fun slider(initial: Int, max: Int, format: (Int) -> String, onStop: (Int) -> Unit): Pair<View, SeekBar> {
        val box = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val value = text(format(initial), 9f, TEXT, fBold).apply { gravity = Gravity.END }
        val bar = SeekBar(activity).apply {
            this.max = max; progress = initial
            progressTintList = ColorStateList.valueOf(ACCENT)
            thumbTintList = ColorStateList.valueOf(ACCENT)
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#59FFFFFF"))
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) { value.text = format(p); if (fromUser) onStop(p) }
                override fun onStartTrackingTouch(s: SeekBar) {}
                override fun onStopTrackingTouch(s: SeekBar) { onStop(s.progress) }
            })
        }
        box.addView(bar, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        box.addView(value, LinearLayout.LayoutParams(u(40), ViewGroup.LayoutParams.WRAP_CONTENT))
        return box to bar
    }

    private enum class Style { PRIMARY, NORMAL, DANGER }

    private fun button(label: String, style: Style = Style.NORMAL, onClick: (TextView) -> Unit): TextView =
        text(label, 9f, when (style) { Style.PRIMARY -> ACCENT_TEXT; Style.DANGER -> DANGER; else -> TEXT }, fBold).apply {
            gravity = Gravity.CENTER
            background = when (style) {
                Style.PRIMARY -> pill(ACCENT)
                Style.DANGER -> rect(Color.parseColor("#1FFF6B6B"), 100f, 1, Color.parseColor("#59FF6B6B"))
                else -> rect(Color.parseColor("#1FFFFFFF"), 100f, 1, Color.parseColor("#33FFFFFF"))
            }
            setPadding(u(14), 0, u(14), 0)
            minWidth = u(70)
            isClickable = true; isFocusable = true
            setOnClickListener { onClick(this) }
        }

    private fun buttons(vararg b: TextView): LinearLayout = LinearLayout(activity).apply {
        orientation = LinearLayout.HORIZONTAL
        b.forEachIndexed { i, v ->
            addView(v, LinearLayout.LayoutParams(0, u(28), 1f).apply { if (i > 0) marginStart = u(6) })
        }
    }

    private fun setEnabled(v: View, on: Boolean) { v.isEnabled = on; v.alpha = if (on) 1f else 0.45f }

    private fun showToast(s: String, color: Int = TEXT) {
        toast.text = s; toast.setTextColor(color)
        toast.animate().cancel()
        toast.visibility = View.VISIBLE; toast.alpha = 0f
        toast.animate().alpha(1f).setStartDelay(0).setDuration(150).withEndAction {
            toast.animate().alpha(0f).setStartDelay(2200).setDuration(250).withEndAction { toast.visibility = View.GONE }.start()
        }.start()
    }

    /** in-panel confirmation (no second system dialog) */
    private fun confirm(title: String, message: String, action: String, danger: Boolean, onYes: () -> Unit) {
        val shade = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor("#99000000")); isClickable = true
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            background = rect(Color.parseColor("#FA160F24"), 14f, 1, Color.parseColor("#33FFFFFF"))
            setPadding(u(18), u(16), u(18), u(14))
            isClickable = true
        }
        box.addView(text(title, 12f, TEXT, fBold))
        box.addView(text(message, 9f, TEXT_2).apply { setLineSpacing(u(2).toFloat(), 1f) }, lp(top = u(8)))
        fun close() { (shade.parent as? ViewGroup)?.removeView(shade) }
        box.addView(buttons(
            button("Cancel") { close() },
            button(action, if (danger) Style.DANGER else Style.PRIMARY) { close(); onYes() }
        ), lp(top = u(14)))
        shade.addView(box, FrameLayout.LayoutParams(u(250), ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        shade.setOnClickListener { close() }
        root.addView(shade, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        box.alpha = 0f; box.scaleX = 0.94f; box.scaleY = 0.94f
        box.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(160).start()
    }

    private fun saveIni(section: String, key: String, value: String) {
        val ok = try { game.set(section, key, value) } catch (e: Exception) { false }
        if (!ok) showToast("Could not save. Free some storage and try again.", DANGER)
    }

    // ================================================================ GRAPHICS
    private fun maxRefresh(): Int = try {
        @Suppress("DEPRECATION") activity.windowManager.defaultDisplay.refreshRate.toInt()
    } catch (e: Exception) { 60 }

    private fun pageGraphics() {
        val maxHz = maxRefresh().coerceAtLeast(60)
        val fpsValues = listOf(30, 45, 60, 90, 120, 144).filter { it <= maxHz }
        val cur = game.int("gui", "fps", 60).let { v -> fpsValues.minByOrNull { kotlin.math.abs(it - v) } ?: 60 }

        group("Performance")
        row("Frame rate limit",
            "Higher is smoother, lower saves battery and keeps the phone cool. Your screen supports up to $maxHz FPS.",
            segmented(fpsValues.map { "$it" }, fpsValues, cur) { saveIni("gui", "fps", "$it") }, below = true)
        row("Show FPS counter", "Shows the current frame rate in the corner of the screen.",
            toggle(game.int("client", "debug", 0) == 1) { saveIni("client", "debug", if (it) "1" else "0") })

        group("Effects")
        row("Weapons on the body", "Show carried weapons on your character's back and hips.",
            toggle(game.int("gui", "outfit", 1) == 1) { saveIni("gui", "outfit", if (it) "1" else "0") })

        note("Changes apply the next time the game starts.")
        content.addView(buttons(button("Reset graphics to default") {
            confirm("Reset graphics?", "Frame rate, FPS counter and weapons on the body go back to their default values.", "Reset", false) {
                saveIni("gui", "fps", "60"); saveIni("client", "debug", "0"); saveIni("gui", "outfit", "1")
                current = null; select(Section.GRAPHICS); showToast("Graphics settings reset.", OK)
            }
        }), lp(top = u(12)))
    }

    // ================================================================ INTERFACE
    private fun pageInterface() {
        group("Chat")
        val chatNow = game.int("gui", "ChatFontSize", -1)
        val chatSel = if (chatNow < 20) -1 else (listOf(24, 30, 36, 42).minByOrNull { kotlin.math.abs(it - chatNow) } ?: -1)
        row("Chat text size", "Default uses the size of the chat design.",
            segmented(listOf("Default", "Small", "Medium", "Large", "XL"), listOf(-1, 24, 30, 36, 42), chatSel) {
                saveIni("gui", "ChatFontSize", "$it")
            }, below = true)

        group("Texts in the world")
        val fontNow = game.int("gui", "FontSize", 30)
        row("Name tags and labels", "Size of player names and 3D texts above the world.",
            segmented(listOf("Small", "Normal", "Large"), listOf(24, 30, 36),
                listOf(24, 30, 36).minByOrNull { kotlin.math.abs(it - fontNow) } ?: 30) {
                saveIni("gui", "FontSize", String.format(Locale.US, "%.6f", it.toFloat()))
            }, below = true)
        row("Text outline", "A darker outline makes texts easier to read on bright backgrounds.",
            segmented(listOf("Off", "Thin", "Normal", "Bold"), listOf(0, 1, 2, 3),
                game.int("gui", "FontOutline", 2).coerceIn(0, 3)) { saveIni("gui", "FontOutline", "$it") }, below = true)
        row("3D texts while driving", "Show labels above houses, businesses and pickups while you are in a vehicle.",
            toggle(game.int("gui", "text3dinveh", 1) == 1) { saveIni("gui", "text3dinveh", if (it) "1" else "0") })

        group("HUD")
        row("Health and armour numbers", "Show exact values on the health and armour rings.",
            toggle(game.int("gui", "hparmourtext", 0) == 1) { saveIni("gui", "hparmourtext", if (it) "1" else "0") })
        row("Damage indicator", "Show how much damage you deal and take.",
            toggle(game.int("gui", "damageinformer", 1) == 1) { saveIni("gui", "damageinformer", if (it) "1" else "0") })

        note("Changes apply the next time the game starts. Chat size can also be changed in the game settings.")
        content.addView(buttons(button("Reset interface to default") {
            confirm("Reset interface?", "Chat, text and HUD options go back to their default values.", "Reset", false) {
                saveIni("gui", "ChatFontSize", "-1"); saveIni("gui", "FontSize", "30.000000")
                saveIni("gui", "FontOutline", "2"); saveIni("gui", "text3dinveh", "1")
                saveIni("gui", "hparmourtext", "0"); saveIni("gui", "damageinformer", "1")
                current = null; select(Section.INTERFACE); showToast("Interface settings reset.", OK)
            }
        }), lp(top = u(12)))
    }

    // ================================================================ AUDIO
    private fun pageAudio() {
        group("Launcher")
        lateinit var volumeTile: View
        row("Launcher music", "Music on the launcher and loading screens. It stops when you join the server.",
            toggle(!LauncherMusic.muted) { on ->
                LauncherMusic.muted = !on
                setEnabled(volumeTile, on)
            })
        val (sl, _) = slider(LauncherMusic.volumePercent, 100, { "$it%" }) { LauncherMusic.volumePercent = it }
        volumeTile = row("Music volume", null, sl, below = true)
        setEnabled(volumeTile, !LauncherMusic.muted)
        note("Game sound, radio and voice volume are set in the game's own settings.")
    }

    // ================================================================ ACCOUNT
    private fun pageAccount() {
        group("Profile")
        row("Signed in as", session.email ?: "Not signed in", null)

        group("Server")
        val server = session.server()
        row(server.name, "${server.region}  •  ${server.ip}:${server.port}",
            if (onChangeServer != null) button("Change") { dialog.dismiss(); onChangeServer?.invoke() } else null)

        group("Security")
        row("Password", "Forgot your password? Contact support from the e-mail address you registered with.", null)
        row("Sign out", "You will need your e-mail and password to sign in again.",
            button("Log out", Style.DANGER) {
                confirm("Log out?", "You will be signed out of ${session.email ?: "your account"} on this device.", "Log out", true) {
                    session.logout()
                    dialog.dismiss()
                    onLogout?.invoke()
                }
            })
        if (!session.isLoggedIn) note("You are not signed in.", DANGER)
    }

    // ================================================================ GAME FILES
    private fun gameDir(): File? = try { activity.getExternalFilesDir(null) } catch (e: Exception) { null }

    private fun dirSize(f: File): Long =
        if (f.isFile) f.length() else (f.listFiles()?.sumOf { dirSize(it) } ?: 0L)

    private fun fmtSize(bytes: Long): String = when {
        bytes >= 1_073_741_824 -> String.format(Locale.US, "%.2f GB", bytes / 1_073_741_824.0)
        bytes >= 1_048_576 -> String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)
        else -> String.format(Locale.US, "%d KB", bytes / 1024)
    }

    private fun pageFiles() {
        val installed = session.cacheVersion == EndlessConfig.CACHE_VERSION && !session.unpackPending
        group("Status")
        val status = row(
            when {
                EndlessCacheService.isRunning -> "Downloading…"
                installed -> "Installed and up to date"
                session.cacheInstalled -> "Update needed"
                else -> "Not installed"
            },
            when {
                EndlessCacheService.isRunning -> "The game files are being downloaded in the background."
                installed -> "Version ${EndlessConfig.CACHE_VERSION}"
                session.cacheInstalled -> "A new version will download when you press PLAY."
                else -> "The game files download the first time you press PLAY."
            }, null)
        ((status.getChildAt(0) as LinearLayout).getChildAt(0) as LinearLayout).getChildAt(0).let {
            (it as TextView).setTextColor(if (installed) OK else ACCENT)
        }
        val storage = row("Storage", "Calculating…", null)
        val storageText = ((storage.getChildAt(0) as LinearLayout).getChildAt(0) as LinearLayout).getChildAt(1) as TextView
        scope.launch {
            val root = gameDir()
            val (used, free) = withContext(Dispatchers.IO) {
                val u = try { root?.let { dirSize(it) } ?: 0L } catch (e: Exception) { 0L }
                val f = try { root?.let { StatFs(it.path).availableBytes } ?: 0L } catch (e: Exception) { 0L }
                u to f
            }
            storageText.text = "Game files: ${fmtSize(used)}   •   Free on phone: ${fmtSize(free)}"
            if (free in 1 until 300L * 1024 * 1024) storageText.setTextColor(DANGER)
        }

        val busy = EndlessCacheService.isRunning
        group("Maintenance")
        row("Check game files", "Looks for missing or damaged files. Problems are repaired on the next PLAY.",
            button("Check", Style.PRIMARY) { b -> verifyFiles(b) }.also { setEnabled(it, !busy) })
        row("Clear temporary files", "Deletes unfinished downloads and temporary data. Your game files stay.",
            button("Clear") { b -> clearTemp(b) }.also { setEnabled(it, !busy) })
        row("Download game files again", "Use this if the game keeps crashing or looks wrong. Everything is downloaded on the next PLAY.",
            button("Re-download", Style.DANGER) {
                confirm("Download game files again?",
                    "All game files will be downloaded again the next time you press PLAY. This can use a lot of mobile data.",
                    "Re-download", true) {
                    session.cacheVersion = -1
                    gameDir()?.let { try { EndlessCacheDownloader.clearIndex(it) } catch (_: Exception) { } }
                    showToast("Game files will be downloaded on the next PLAY.", OK)
                    current = null; select(Section.FILES)
                }
            }.also { setEnabled(it, !busy) })
        if (busy) note("Maintenance is not available while a download is running.")
    }

    private fun verifyFiles(b: TextView) {
        val root = gameDir() ?: run { showToast("Storage is not available.", DANGER); return }
        if (!session.cacheInstalled && session.cacheVersion <= 0) {
            showToast("Game files are not installed yet. Press PLAY to download them."); return
        }
        setEnabled(b, false); b.text = "Checking…"
        scope.launch {
            val (missing, damaged) = withContext(Dispatchers.IO) {
                val m: MutableList<String> = (try { EndlessCacheDownloader.quickCheck(root) } catch (e: Exception) { emptyList() }).toMutableList()
                for (dir in listOf("SAMP", "texdb")) {
                    val ok = File(root, dir).isDirectory || root.listFiles()?.any { it.isDirectory && it.name.equals(dir, true) } == true
                    if (!ok) m += "$dir/"
                }
                m to (try { EndlessCacheDownloader.damagedMessage(root) } catch (e: Exception) { null })
            }
            if (!dialog.isShowing) return@launch
            setEnabled(b, true); b.text = "Check"
            when {
                damaged != null -> showToast("Damaged files found on the server. Please contact support.", DANGER)
                missing.isEmpty() -> showToast("All game files are OK.", OK)
                else -> {
                    session.cacheVersion = -1
                    showToast("${missing.size} file(s) missing or changed. They will be repaired on the next PLAY.", ACCENT)
                }
            }
        }
    }

    private fun clearTemp(b: TextView) {
        if (EndlessCacheService.isRunning) { showToast("A download is running. Try again later.", DANGER); return }
        setEnabled(b, false)
        scope.launch {
            val freed = withContext(Dispatchers.IO) {
                var n = 0L
                try {
                    gameDir()?.let { File(it, ".endless_dl") }?.takeIf { it.exists() }?.let { n += dirSize(it); it.deleteRecursively() }
                    activity.cacheDir.listFiles()?.filter { it.name != "logs" }?.forEach { n += dirSize(it); it.deleteRecursively() }
                } catch (e: Exception) { }
                n
            }
            if (!dialog.isShowing) return@launch
            setEnabled(b, true)
            showToast(if (freed > 0) "Freed ${fmtSize(freed)}." else "Nothing to clear.", OK)
        }
    }

    // ================================================================ SUPPORT
    private fun pageSupport() {
        group("Crash log")
        val crashTile = row("Checking…", "If the game closes unexpectedly, send the log file to support. It shows what went wrong.", null)
        val crashTitle = ((crashTile.getChildAt(0) as LinearLayout).getChildAt(0) as LinearLayout).getChildAt(0) as TextView
        val progress = ProgressBar(activity).apply { isIndeterminate = true; indeterminateTintList = ColorStateList.valueOf(ACCENT); visibility = View.GONE }

        fun refresh() {
            scope.launch {
                val crash = withContext(Dispatchers.IO) { try { CrashLogger.lastCrash(activity) } catch (e: Exception) { null } }
                if (!dialog.isShowing) return@launch
                crashTitle.text = crash?.let { "Last crash: ${CrashLogger.stamp(it.time)}" } ?: "No crashes recorded"
                crashTitle.setTextColor(if (crash != null) DANGER else OK)
                if (crash != null && crashTile.childCount < 2) {
                    crashTile.addView(text(crash.text, 7.5f, TEXT_2).apply {
                        typeface = Typeface.MONOSPACE; maxLines = 4; ellipsize = TextUtils.TruncateAt.END
                        background = rect(Color.parseColor("#33000000"), 6f); setPadding(u(8), u(6), u(8), u(6))
                    }, lp(top = u(8)))
                } else if (crash == null && crashTile.childCount >= 2) crashTile.removeViewAt(1)
                withContext(Dispatchers.IO) { try { CrashLogger.markSeen(activity) } catch (_: Exception) { } }
            }
        }
        refresh()

        lateinit var actions: LinearLayout
        fun busy(on: Boolean) {
            progress.visibility = if (on) View.VISIBLE else View.GONE
            for (i in 0 until actions.childCount) setEnabled(actions.getChildAt(i), !on)
        }
        fun withReport(action: (String, String) -> Unit) {
            busy(true)
            scope.launch {
                try {
                    val report = withContext(Dispatchers.IO) { CrashLogger.buildReport(activity) }
                    action(CrashLogger.reportFileName(), report)
                } catch (e: kotlinx.coroutines.CancellationException) { throw e
                } catch (e: Exception) { showToast("Could not create the log.", DANGER)
                } finally { if (dialog.isShowing) busy(false) }
            }
        }
        actions = buttons(
            button("Download", Style.PRIMARY) {
                withReport { name, report ->
                    scope.launch {
                        try {
                            val saved = withContext(Dispatchers.IO) { CrashLogger.saveToDownloads(activity, report, name) }
                            if (saved != null) showToast("Saved to $saved", OK) else saveAs(name, report)
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e
                        } catch (e: Exception) { showToast("Could not save the file.", DANGER) }
                    }
                }
            },
            button("Share") {
                withReport { name, report ->
                    scope.launch {
                        try {
                            val intent = withContext(Dispatchers.IO) { CrashLogger.shareIntent(activity, report, name) }
                            activity.startActivity(intent)
                        } catch (e: kotlinx.coroutines.CancellationException) { throw e
                        } catch (e: Exception) { showToast("Could not share the file.", DANGER) }
                    }
                }
            },
            button("Clear", Style.DANGER) {
                confirm("Clear crash logs?", "The saved logs are deleted. Only do this after support has received them.", "Clear", true) {
                    scope.launch {
                        withContext(Dispatchers.IO) { try { CrashLogger.clear(activity) } catch (_: Exception) { } }
                        showToast("Logs cleared.", OK); refresh()
                    }
                }
            }
        )
        content.addView(actions, lp(top = u(8)))
        content.addView(progress, LinearLayout.LayoutParams(u(18), u(18)).apply { topMargin = u(8); gravity = Gravity.CENTER_HORIZONTAL })

        val links = listOf("Telegram" to EndlessConfig.TELEGRAM_URL, "Discord" to EndlessConfig.DISCORD_URL,
            "Website" to EndlessConfig.WEBSITE_URL).filter { it.second.isNotBlank() && !it.second.contains("YOUR") }
        if (links.isNotEmpty()) {
            group("Community")
            note("News, updates and help from the team.")
            content.addView(buttons(*links.map { (n, url) -> button(n) { SystemUtils.openWebPage(activity, url) } }.toTypedArray()),
                lp(top = u(8)))
        }
    }

    // ================================================================ ABOUT
    private fun versionName(): String = try {
        activity.packageManager.getPackageInfo(activity.packageName, 0).versionName ?: "?"
    } catch (e: Exception) { "?" }

    private fun versionCode(): Long = try {
        PackageInfoCompat.getLongVersionCode(activity.packageManager.getPackageInfo(activity.packageName, 0))
    } catch (e: Exception) { 0 }

    private fun deviceInfo(): String {
        val ram = try {
            val mi = ActivityManager.MemoryInfo()
            (activity.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).getMemoryInfo(mi)
            String.format(Locale.US, "%.1f GB", mi.totalMem / 1_073_741_824.0)
        } catch (e: Exception) { "?" }
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "?"
        return "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}\n" +
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})  •  $abi  •  RAM $ram  •  ${maxRefresh()} Hz"
    }

    private fun pageAbout() {
        group("Application")
        row("${EndlessConfig.BRAND} ${EndlessConfig.BRAND_SUB}", "Version ${versionName()}  (build ${versionCode()})  •  Game files v${EndlessConfig.CACHE_VERSION}", null)
        row("This device", deviceInfo(), null)
        row("Support information", "Copy version and device details to paste in a support message.",
            button("Copy") {
                val info = "${EndlessConfig.BRAND} ${EndlessConfig.BRAND_SUB} ${versionName()} (${versionCode()})\n" +
                    "Game files: v${session.cacheVersion} / required v${EndlessConfig.CACHE_VERSION}\n" +
                    "Server: ${session.server().name}\nAccount: ${session.email ?: "-"}\n" + deviceInfo()
                try {
                    (activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                        .setPrimaryClip(ClipData.newPlainText("Support info", info))
                    showToast("Copied.", OK)
                } catch (e: Exception) { showToast("Could not copy.", DANGER) }
            })

        group("Legal")
        content.addView(buttons(
            button("Server Rules") { EndlessDocs.show(activity, "Server Rules", EndlessDocs.RULES) },
            button("Privacy Policy") { EndlessDocs.show(activity, "Privacy Policy", EndlessDocs.PRIVACY) },
            button("Terms (EULA)") { EndlessDocs.show(activity, "End User License Agreement", EndlessDocs.EULA) },
            button("Licenses") { EndlessDocs.show(activity, "Open-source licenses", EndlessDocs.LICENSES) }
        ), lp(top = u(6)))
        note("${EndlessConfig.BRAND} ${EndlessConfig.BRAND_SUB} is an independent project and is not affiliated with Rockstar Games or Take-Two Interactive.")
    }
}

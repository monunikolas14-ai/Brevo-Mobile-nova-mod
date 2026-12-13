package com.enrp.game.gui.endless

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.enrp.game.NewUiList
import com.enrp.game.R
import com.enrp.game.UiPanel
import com.enrp.game.core.Samp
import com.enrp.game.gui.NativeGui
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

/** UI ids shared with the gamemode (endless_ui.pwn, EUI_* defines). Keep both in sync. */
object EndlessIds {
    const val SIDE_MENU = 101
    const val REPORT    = 102
    const val PROMO     = 103
    const val BANK      = 104
    const val ORG       = 105
    const val FAMILY    = 106
    const val PHONE     = 107
    const val INVENTORY = 108
    const val INTERACT  = 109   // long press on a player / vehicle
    const val STORE     = 110   // store + daily crate
}

/** Colours of the Brevo Mobile RP glass theme (same frosted / dark glass as the phone). */
object GlassColors {
    // ENDLESS: purple theme
    val PANEL       = Color.parseColor("#E6170F26")
    val PANEL_EDGE  = Color.parseColor("#55A855F7")
    val TILE        = Color.parseColor("#2EC4A6FF")
    val TILE_PRESS  = Color.parseColor("#47C4A6FF")
    val TILE_EDGE   = Color.parseColor("#2AC4A6FF")
    val SCRIM_TOP   = Color.parseColor("#40000000")
    val SCRIM_BOT   = Color.parseColor("#73000000")
    val TEXT        = Color.WHITE
    val TEXT_DIM    = Color.parseColor("#B3FFFFFF")
    val GOLD        = Color.parseColor("#FFF5C542")
    val GREEN       = Color.parseColor("#FF5BE36B")
    val RED         = Color.parseColor("#FFFF5A5F")
    val YELLOW_BTN  = Color.parseColor("#FFFFC928")
    val PURPLE_ACC  = Color.parseColor("#FFA855F7")
}

object G {
    val ctx: Context get() = Samp.activity

    private val unit: Float by lazy {
        // same idea as the sdp library: 1u = 1dp on a 360dp-high landscape screen
        val m = ctx.resources.displayMetrics
        val shortSide = minOf(m.widthPixels, m.heightPixels) / m.density
        m.density * (shortSide / 360f)
    }
    fun u(v: Float): Int = (v * unit + 0.5f).toInt()
    fun u(v: Int): Int = u(v.toFloat())
    fun uf(v: Float): Float = v * unit

    val fontRegular: Typeface by lazy { font(R.font.montserrat_medium) }
    val fontBold: Typeface by lazy { font(R.font.montserrat_semibold) }
    val fontTitle: Typeface by lazy { font(R.font.bebas_neue_regular) }
    private fun font(id: Int): Typeface = try { ResourcesCompat.getFont(ctx, id) ?: Typeface.DEFAULT } catch (e: Exception) { Typeface.DEFAULT }

    fun money(v: Long): String = Money.group(v)   // ENDLESS: Indian grouping 12,50,000
    fun inr(v: Long): String = Money.inr(v)       // ENDLESS: ₹12,50,000
    fun toast(msg: String) { try { android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show() } catch (e: Exception) { } }

    fun rect(fill: Int, radius: Float = 12f, stroke: Int = 0, strokeW: Float = 1f) = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = uf(radius)
        setColor(fill)
        if (stroke != 0) setStroke(u(strokeW).coerceAtLeast(1), stroke)
    }
    fun gradient(top: Int, bottom: Int, radius: Float = 0f) =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply { cornerRadius = uf(radius) }
    fun oval(fill: Int, stroke: Int = 0, strokeW: Float = 1.5f) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL; setColor(fill); if (stroke != 0) setStroke(u(strokeW).coerceAtLeast(1), stroke)
    }
    fun glass(radius: Float = 14f) = rect(GlassColors.PANEL, radius, GlassColors.PANEL_EDGE)
    fun tile(radius: Float = 10f) = rect(GlassColors.TILE, radius, GlassColors.TILE_EDGE)

    fun text(s: CharSequence, size: Float = 11f, color: Int = GlassColors.TEXT, bold: Boolean = false, gravity: Int = Gravity.START) =
        TextView(ctx).apply {
            text = Emoji.process(s) // ENDLESS: Fluent 3D emoji
            setTextColor(color)
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, uf(size))
            typeface = if (bold) fontBold else fontRegular
            this.gravity = gravity
            includeFontPadding = false
        }
    fun title(s: CharSequence, size: Float = 20f, color: Int = GlassColors.TEXT) = text(s, size, color).apply { typeface = fontTitle }
    fun ellipsize(t: TextView) = t.apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

    fun icon(res: Int, sizeU: Float, tint: Int = Color.WHITE) = ImageView(ctx).apply {
        setImageResource(res)
        setColorFilter(tint)
        scaleType = ImageView.ScaleType.FIT_CENTER
        layoutParams = LinearLayout.LayoutParams(u(sizeU), u(sizeU))
    }

    fun vbox(gravity: Int = Gravity.NO_GRAVITY) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; this.gravity = gravity }
    fun hbox(gravity: Int = Gravity.CENTER_VERTICAL) = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; this.gravity = gravity }
    fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
    fun flp(w: Int, h: Int, gravity: Int = Gravity.NO_GRAVITY) = FrameLayout.LayoutParams(w, h, gravity)
    const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    fun space(w: Float = 0f, h: Float = 0f) = View(ctx).apply { layoutParams = LinearLayout.LayoutParams(u(w), u(h)) }
    fun divider() = View(ctx).apply {
        setBackgroundColor(Color.parseColor("#33FFFFFF"))
        layoutParams = LinearLayout.LayoutParams(MATCH, u(1f).coerceAtLeast(1)).apply { topMargin = u(6f); bottomMargin = u(6f) }
    }

    /** pressed feedback (scale + brightness) and a debounced click */
    @SuppressLint("ClickableViewAccessibility")
    fun <T : View> T.onTap(action: () -> Unit): T {
        var last = 0L
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> v.animate().scaleX(0.95f).scaleY(0.95f).alpha(0.85f).setDuration(70).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).alpha(1f).setDuration(110).start()
            }
            false
        }
        setOnClickListener {
            val now = System.currentTimeMillis()
            if (now - last < 350) return@setOnClickListener
            last = now
            action()
        }
        return this
    }

    /** round glass button with an icon (close, side bar icons) */
    fun circleButton(iconRes: Int, sizeU: Float = 34f, fill: Int = GlassColors.TILE, onClick: () -> Unit): FrameLayout =
        FrameLayout(ctx).apply {
            background = rect(fill, 10f, GlassColors.TILE_EDGE)
            layoutParams = LinearLayout.LayoutParams(u(sizeU), u(sizeU))
            addView(ImageView(ctx).apply { setImageResource(iconRes); setColorFilter(Color.WHITE) },
                flp(u(sizeU * 0.55f), u(sizeU * 0.55f), Gravity.CENTER))
        }.onTap(onClick)

    fun button(label: String, fill: Int, textColor: Int = Color.WHITE, outline: Boolean = false, onClick: () -> Unit): TextView =
        text(label, 12f, textColor, bold = true, gravity = Gravity.CENTER).apply {
            background = if (outline) rect(Color.TRANSPARENT, 6f, Color.WHITE, 1.2f) else rect(fill, 6f)
            setPadding(u(14f), u(9f), u(14f), u(9f))
        }.onTap(onClick)

    fun input(hint: String, numeric: Boolean = false, maxLen: Int = 128) = EditText(ctx).apply {
        this.hint = hint
        setHintTextColor(Color.parseColor("#80FFFFFF"))
        setTextColor(Color.WHITE)
        setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, uf(12f))
        typeface = fontRegular
        background = rect(Color.parseColor("#33000000"), 8f, Color.parseColor("#33FFFFFF"))
        setPadding(u(10f), u(8f), u(10f), u(8f))
        setSingleLine(true)
        imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_DONE
        inputType = if (numeric) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
        filters = arrayOf<android.text.InputFilter>(android.text.InputFilter.LengthFilter(maxLen))
    }

    fun hideKeyboard(v: View) {
        (ctx.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
    }

    /** strips the '|' separator used in client -> server messages */
    fun clean(s: String) = s.replace('|', '/').replace('\n', ' ').trim()
}

/**
 * Base of every new glass panel. The server opens it (packet 254, ACTION_CREATE or the first data packet),
 * the panel builds its views once, queues packets that arrive before that, and tells the server when it
 * closes (ACTION_ONCLOSED) so the gamemode can clean up.
 *
 * Client -> server messages are plain text "field|field|..." (easy to sscanf in Pawn),
 * server -> client messages are JSON.
 */
abstract class GlassPanel(private val dimBackground: Boolean = true, private val shellTitle: String? = null) : UiPanel {
    protected val ctx: Context get() = Samp.activity
    /** where the panel puts its views: the whole screen, or the dark screen of the glass shell */
    protected lateinit var root: FrameLayout
    private lateinit var outer: FrameLayout
    /** size of [root] in px (use these instead of displayMetrics so a panel fits inside the shell) */
    protected var hostW = 0
    protected var hostH = 0
    private var built = false
    private var closed = false
    private val pending = ArrayList<Pair<Int, String>>()
    private val uiRoot: FrameLayout? get() = Samp.activity.findViewById(R.id.ui_layout)

    init {
        // posted, so subclass fields are initialised before build() runs
        Handler(Looper.getMainLooper()).post { create() }
    }

    private fun create() {
        if (closed) return
        val dm = ctx.resources.displayMetrics
        val sw = maxOf(dm.widthPixels, dm.heightPixels); val sh = minOf(dm.widthPixels, dm.heightPixels)
        outer = FrameLayout(ctx).apply {
            isClickable = true // the game must not get touches through an open panel
            isFocusable = true
            if (dimBackground && shellTitle == null) background = G.gradient(GlassColors.SCRIM_TOP, GlassColors.SCRIM_BOT)
            alpha = 0f
        }
        if (shellTitle != null) buildShell(sw, sh) else { root = outer; hostW = sw; hostH = sh }
        build(root)
        uiRoot?.addView(outer, FrameLayout.LayoutParams(G.MATCH, G.MATCH))
        outer.animate().alpha(1f).setDuration(160).start()
        built = true
        pending.forEach { onPacket(it.first, it.second) }
        pending.clear()
    }

    /** ENDLESS glass shell: the same frosted frame, status bar and red close button as the phone */
    private fun buildShell(sw: Int, sh: Int) {
        val side = (sh * 0.20f).toInt()
        val w = sw - side * 2; val h = (sh * 0.88f).toInt()
        val edge = (sh * 0.014f).toInt(); val bar = (sh * 0.075f).toInt()
        val shell = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(92, 235, 235, 240), Color.argb(70, 210, 210, 218))).apply {
                cornerRadius = sh * 0.045f; setStroke(maxOf(1, (sh * 0.002f).toInt()), Color.argb(90, 255, 255, 255))
            }
            isClickable = true
        }
        outer.addView(shell, FrameLayout.LayoutParams(w, h, Gravity.CENTER))
        // status bar
        val ts = sh * 0.028f
        fun label(t: String, bold: Boolean) = TextView(ctx).apply {
            text = t; setTextColor(Color.WHITE); setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, ts)
            typeface = if (bold) G.fontBold else G.fontRegular; includeFontPadding = false
            setShadowLayer(ts * 0.15f, 0f, ts * 0.05f, Color.argb(110, 0, 0, 0)); gravity = Gravity.CENTER_VERTICAL
        }
        val clock = label("", false)
        shell.addView(clock, FrameLayout.LayoutParams(G.WRAP, bar, Gravity.START).apply { leftMargin = (sh * 0.05f).toInt() })
        shell.addView(label(shellTitle!!.uppercase(), true), FrameLayout.LayoutParams(G.WRAP, bar, Gravity.CENTER_HORIZONTAL))
        val status = PhoneStatusView(ctx)
        shell.addView(status, FrameLayout.LayoutParams((sh * 0.094f).toInt(), (sh * 0.02f).toInt(), Gravity.END).apply {
            rightMargin = (sh * 0.05f).toInt(); topMargin = (bar - sh * 0.02f).toInt() / 2
        })
        val tick = object : Runnable {
            override fun run() {
                if (closed) return
                clock.text = java.text.SimpleDateFormat("HH:mm", Locale.getDefault()).format(java.util.Date())
                status.battery = try {
                    val i = ctx.registerReceiver(null, android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED))
                    val l = i?.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) ?: -1
                    val sc = i?.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100) ?: 100
                    if (l >= 0) l * 100 / sc else 100
                } catch (e: Exception) { 100 }
                shell.postDelayed(this, 20000)
            }
        }
        shell.post(tick)
        // dark screen = the panel's root
        root = FrameLayout(ctx).apply {
            background = GradientDrawable().apply { setColor(Color.argb(235, 24, 24, 27)); cornerRadius = sh * 0.035f }
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        }
        hostW = w - edge * 2; hostH = h - bar - edge
        shell.addView(root, FrameLayout.LayoutParams(hostW, hostH).apply { leftMargin = edge; topMargin = bar })
        // red close button (same place as on the phone)
        val cb = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#FFFF6060"), Color.parseColor("#FFE53935"))).apply {
                cornerRadius = sh * 0.026f
            }
            elevation = sh * 0.01f
            addView(android.widget.ImageView(ctx).apply { setImageResource(R.drawable.eui_close); setColorFilter(Color.WHITE) },
                FrameLayout.LayoutParams((sh * 0.05f).toInt(), (sh * 0.05f).toInt(), Gravity.CENTER))
        }
        with(G) { cb.onTap { close() } }
        outer.addView(cb, FrameLayout.LayoutParams((sh * 0.108f).toInt(), (sh * 0.108f).toInt(), Gravity.TOP or Gravity.END).apply {
            topMargin = (sh * 0.061f).toInt(); rightMargin = (sh * 0.068f).toInt()
        })
        outer.setOnClickListener { close() } // tap outside the shell
        shell.translationY = sh * 0.05f; shell.scaleX = 0.97f; shell.scaleY = 0.97f
        shell.animate().translationY(0f).scaleX(1f).scaleY(1f).setDuration(220).start()
    }

    protected abstract fun build(root: FrameLayout)
    protected abstract fun onPacket(action: Int, json: String)

    final override fun receivePacket(actionId: Int, json: String) {
        if (closed) return
        if (!built) pending.add(actionId to json) else onPacket(actionId, json)
    }

    protected val uiId: Int get() = NewUiList.getUiId(this)

    protected fun send(action: Int, data: String = "") {
        try { NativeGui.nativeSendPacket(uiId, action, data) } catch (e: UnsatisfiedLinkError) { }
    }

    /** closed by the player: remove and tell the server */
    protected fun close() {
        if (closed) return
        val id = uiId
        removeViews()
        NewUiList.forget(this)
        try { NativeGui.nativeSendPacket(id, NewUiList.ACTION_ONCLOSED, "") } catch (e: UnsatisfiedLinkError) { }
    }

    /** closed by the server */
    override fun destroy() { removeViews() }

    /** called once when the panel goes away (closed by the player or by the server) */
    protected open fun onClosing() {}

    private fun removeViews() {
        if (closed) return
        closed = true
        if (!built) return
        try { onClosing() } catch (e: Exception) { }
        G.hideKeyboard(root)
        val r = outer
        r.animate().alpha(0f).setDuration(120).withEndAction { (r.parent as? ViewGroup)?.removeView(r) }.start()
    }

    override fun toggle(show: Boolean) {
        if (built) outer.visibility = if (show) View.VISIBLE else View.GONE
    }

    /** small banner at the top of the panel (result of an action) */
    protected fun notice(msg: String, ok: Boolean) {
        if (!built || msg.isEmpty()) return
        // ENDLESS glass notice: frosted rim + dark glass + green / red dot
        val t = G.hbox().apply {
            val rim = GradientDrawable().apply { setColor(Color.argb(92, 235, 235, 240)); cornerRadius = G.uf(16f); setStroke(G.u(1f).coerceAtLeast(1), Color.argb(90, 255, 255, 255)) }
            val glass = GradientDrawable().apply { setColor(Color.argb(240, 24, 24, 27)); cornerRadius = G.uf(14f) }
            background = android.graphics.drawable.LayerDrawable(arrayOf(rim, glass)).apply { val i = G.u(2.5f); setLayerInset(1, i, i, i, i) }
            elevation = G.uf(6f)
            setPadding(G.u(14f), G.u(9f), G.u(16f), G.u(9f))
            addView(View(ctx).apply { background = G.oval(if (ok) Color.parseColor("#FF34C759") else Color.parseColor("#FFFF453A")) }, G.lp(G.u(9f), G.u(9f)))
            addView(G.text(msg, 11.5f, Color.WHITE, bold = true), G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(9f) })
            alpha = 0f; translationY = -G.uf(10f)
        }
        root.addView(t, G.flp(G.WRAP, G.WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply { topMargin = G.u(14f) })
        t.animate().alpha(1f).translationY(0f).setDuration(180).withEndAction {
            t.animate().alpha(0f).setStartDelay(2600).setDuration(300).withEndAction { root.removeView(t) }.start()
        }.start()
    }
}

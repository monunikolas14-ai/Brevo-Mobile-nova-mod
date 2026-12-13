package com.enrp.launcher.ui

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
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
import com.enrp.game.R

/**
 * BREVO MOBILE RP – launcher look (dark panels, purple accents, Bebas Neue headings, Inter text, Font Awesome icons).
 * Everything is sized in "u": 1 u = (short screen side / 360). On a normal phone 1 u ≈ 1 dp,
 * on tablets everything grows with the screen (like the sdp layouts of the old launcher).
 */
object Ui {
    // ---------------------------------------------------------------- palette
    val BG = Color.parseColor("#0B0714")
    val PANEL = Color.parseColor("#E6160F24")
    val PANEL_SOLID = Color.parseColor("#160F24")
    val FIELD = Color.parseColor("#1D1530")
    val STROKE = Color.parseColor("#3A2C55")
    val STROKE_SOFT = Color.parseColor("#22FFFFFF")
    val RED = Color.parseColor("#FF3B5C")
    val ORANGE = Color.parseColor("#FF7A3D")
    /** info / link colour – lavender in the purple theme (name kept so nothing else changes) */
    val CYAN = Color.parseColor("#C9B6FF")
    /** purple theme accents (selection, borders, back buttons, highlights) */
    val ACCENT = Color.parseColor("#A855F7")
    val ACCENT2 = Color.parseColor("#E04BF0")
    val ACCENT_DEEP = Color.parseColor("#6D28D9")
    val GREEN = Color.parseColor("#22C55E")
    val YELLOW = Color.parseColor("#FACC15")
    val TEXT = Color.WHITE
    val MUTED = Color.parseColor("#A79CC0")
    val DIM = Color.parseColor("#6E6488")
    val GRAD = intArrayOf(Color.parseColor("#8B3DF0"), Color.parseColor("#B04BF2"))
    val GRAD_OFF = intArrayOf(Color.parseColor("#3B2366"), Color.parseColor("#5A2160"))

    // ---------------------------------------------------------------- units + fonts
    private var unit = 1f
    lateinit var fBlack: Typeface; private set
    lateinit var fBold: Typeface; private set
    lateinit var fSemi: Typeface; private set
    lateinit var fBody: Typeface; private set
    lateinit var fBodyMed: Typeface; private set
    lateinit var fMono: Typeface; private set
    /** Font Awesome Free solid / brands (icons) */
    var fIcons: Typeface = Typeface.DEFAULT; private set
    var fBrands: Typeface = Typeface.DEFAULT; private set
    private var ready = false

    fun init(ctx: Context) {
        val dm = ctx.resources.displayMetrics
        unit = minOf(dm.widthPixels, dm.heightPixels) / 360f
        if (ready) return
        fun f(id: Int, fallback: Typeface) = try { ResourcesCompat.getFont(ctx, id) ?: fallback } catch (e: Exception) { fallback }
        // ENDLESS premium: upright condensed display font for headings, Inter for everything else
        fBlack = f(R.font.bebas_neue_regular, Typeface.DEFAULT_BOLD)
        fBold = f(R.font.inter_bold, Typeface.DEFAULT_BOLD)
        fSemi = f(R.font.inter_semibold, Typeface.DEFAULT_BOLD)
        fBody = f(R.font.inter_regular, Typeface.DEFAULT)
        fBodyMed = f(R.font.inter_medium, Typeface.DEFAULT)
        fIcons = f(R.font.fa_solid, Typeface.DEFAULT)
        fBrands = f(R.font.fa_brands, Typeface.DEFAULT)
        fMono = Typeface.MONOSPACE
        ready = true
    }

    fun u(v: Float): Int = (v * unit).toInt().let { if (v > 0f && it == 0) 1 else it }
    fun uf(v: Float): Float = v * unit

    const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    fun lp(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
    fun flp(w: Int, h: Int, gravity: Int = Gravity.NO_GRAVITY) = FrameLayout.LayoutParams(w, h, gravity)

    // ---------------------------------------------------------------- drawables
    fun rect(fill: Int, radius: Float, stroke: Int = 0, strokeW: Float = 1f) = GradientDrawable().apply {
        setColor(fill); cornerRadius = uf(radius)
        if (stroke != 0) setStroke(u(strokeW).coerceAtLeast(1), stroke)
    }

    fun grad(radius: Float, colors: IntArray = GRAD, orientation: GradientDrawable.Orientation = GradientDrawable.Orientation.LEFT_RIGHT) =
        GradientDrawable(orientation, colors).apply { cornerRadius = uf(radius) }

    fun oval(fill: Int, stroke: Int = 0) = GradientDrawable().apply {
        shape = GradientDrawable.OVAL; setColor(fill); if (stroke != 0) setStroke(u(1f).coerceAtLeast(1), stroke)
    }

    /** input field: cyan border while focused */
    fun fieldBg(): Drawable = StateListDrawable().apply {
        addState(intArrayOf(android.R.attr.state_focused), rect(FIELD, 6f, CYAN, 1.2f))
        addState(intArrayOf(), rect(FIELD, 6f, STROKE, 1f))
    }

    // ---------------------------------------------------------------- text
    fun text(ctx: Context, s: CharSequence, size: Float, color: Int = TEXT, face: Typeface? = null): TextView =
        TextView(ctx).apply {
            text = s; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_PX, uf(size))
            typeface = face ?: fBody; includeFontPadding = false
        }

    /** heading ("YOUR CHARACTERS", "WELCOME BACK"): upright condensed display font, always upper case */
    fun heading(ctx: Context, s: CharSequence, size: Float, color: Int = TEXT, spacing: Float = 0.02f): TextView =
        text(ctx, if (s is String) s.uppercase() else s, size * 1.28f, color, fBlack).apply {
            letterSpacing = maxOf(spacing, 0.04f); setPadding(0, 0, u(1f), 0)
        }

    fun caps(ctx: Context, s: CharSequence, size: Float, color: Int = MUTED): TextView =
        text(ctx, s.toString().uppercase(), size, color, fBold).apply { letterSpacing = 0.12f }

    fun gradientText(tv: TextView, top: Int, bottom: Int) {
        tv.post {
            tv.paint.shader = LinearGradient(0f, 0f, 0f, tv.height.toFloat().coerceAtLeast(1f), top, bottom, Shader.TileMode.CLAMP)
            tv.invalidate()
        }
    }

    fun ellipsize(tv: TextView): TextView = tv.apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }

    // ---------------------------------------------------------------- touch feedback
    @SuppressLint("ClickableViewAccessibility")
    fun <T : View> T.tap(action: () -> Unit): T {
        isClickable = true
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> if (v.isEnabled) v.animate().scaleX(0.96f).scaleY(0.96f).setDuration(70).start()
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> v.animate().scaleX(1f).scaleY(1f).setDuration(110).start()
            }
            false
        }
        setOnClickListener { if (isEnabled) action() }
        return this
    }

    // ---------------------------------------------------------------- buttons
    /** big gradient button with heavy italic caps text */
    fun primary(ctx: Context, label: String, size: Float = 15f, action: () -> Unit): TextView =
        heading(ctx, label.uppercase(), size).apply {
            gravity = Gravity.CENTER
            background = grad(5f)
            setPadding(u(16f), u(10f), u(16f), u(10f))
            letterSpacing = 0.06f
            elevation = uf(4f)
        }.tap(action)

    fun setPrimaryEnabled(tv: TextView, enabled: Boolean) {
        tv.isEnabled = enabled
        tv.background = grad(5f, if (enabled) GRAD else GRAD_OFF)
        tv.setTextColor(if (enabled) TEXT else Color.parseColor("#80FFFFFF"))
    }

    /** dark button with a thin border ("CANCEL", "Discord", "RULES") */
    fun outline(ctx: Context, label: String, size: Float = 12f, icon: Int = 0, italic: Boolean = false, action: () -> Unit): LinearLayout {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
            background = rect(Color.parseColor("#B3120B1E"), 5f, STROKE, 1f)
            setPadding(u(12f), u(7f), u(12f), u(7f))
        }
        if (icon != 0) row.addView(iconView(ctx, icon, TEXT), lp(u(size + 2f), u(size + 2f)).apply { rightMargin = u(6f) })
        val t = if (italic) heading(ctx, label, size) else text(ctx, label, size, TEXT, fSemi)
        row.addView(t)
        return row.tap(action)
    }

    /** square icon button (back arrow, mute, settings) */
    fun iconButton(ctx: Context, icon: Int, size: Float = 34f, tint: Int = TEXT, stroke: Int = STROKE, action: () -> Unit): FrameLayout =
        FrameLayout(ctx).apply {
            background = rect(Color.parseColor("#99120B1E"), 5f, stroke, 1f)
            addView(iconView(ctx, icon, tint), flp(u(size * 0.5f), u(size * 0.5f), Gravity.CENTER))
            layoutParams = ViewGroup.LayoutParams(u(size), u(size))
        }.tap(action)

    fun iconView(ctx: Context, icon: Int, tint: Int): ImageView =
        ImageView(ctx).apply { setImageDrawable(UiIcon(icon, tint)); scaleType = ImageView.ScaleType.FIT_CENTER }

    /** gradient rounded square with a white icon (feature list on the log-in screen) */
    fun iconBadge(ctx: Context, icon: Int, size: Float): FrameLayout = FrameLayout(ctx).apply {
        background = grad(6f, GRAD, GradientDrawable.Orientation.TL_BR)
        addView(iconView(ctx, icon, TEXT), flp(u(size * 0.52f), u(size * 0.52f), Gravity.CENTER))
    }

    fun chip(ctx: Context, label: String, fill: Int, textColor: Int = TEXT, size: Float = 8.5f): TextView =
        text(ctx, label, size, textColor, fBold).apply {
            background = rect(fill, 4f); setPadding(u(6f), u(2.5f), u(6f), u(2.5f)); letterSpacing = 0.04f
        }

    // ---------------------------------------------------------------- inputs
    fun input(ctx: Context, hint: String, icon: Int = 0, password: Boolean = false, maxLen: Int = 64,
              email: Boolean = false, size: Float = 13f): Pair<FrameLayout, EditText> {
        val box = FrameLayout(ctx).apply { background = fieldBg() }
        val et = EditText(ctx).apply {
            this.hint = hint
            setHintTextColor(DIM); setTextColor(TEXT)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, uf(size)); typeface = fBody
            background = null; isSingleLine = true
            filters = arrayOf(InputFilter.LengthFilter(maxLen))
            inputType = when {
                password -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                email -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                else -> InputType.TYPE_CLASS_TEXT
            }
            imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_DONE
            setPadding(u(if (icon != 0) 34f else 12f), u(10f), u(if (password) 38f else 12f), u(10f))
        }
        // the border of the box follows the focus of the text field (cyan while typing)
        box.addView(et, flp(MATCH, WRAP, Gravity.CENTER_VERTICAL))
        box.isFocusable = false
        et.setOnFocusChangeListener { _, has -> box.background = if (has) rect(FIELD, 6f, CYAN, 1.2f) else rect(FIELD, 6f, STROKE, 1f) }
        box.background = rect(FIELD, 6f, STROKE, 1f)
        if (icon != 0) box.addView(iconView(ctx, icon, MUTED), flp(u(15f), u(15f), Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = u(12f) })
        if (password) {
            val eye = iconView(ctx, UiIcon.EYE, MUTED)
            var shown = false
            eye.setPadding(u(8f), u(8f), u(8f), u(8f))
            eye.setOnClickListener {
                shown = !shown
                val pos = et.selectionEnd
                et.inputType = if (shown) InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    else InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                et.typeface = fBody
                et.setSelection(pos.coerceIn(0, et.text.length))
                eye.setImageDrawable(UiIcon(if (shown) UiIcon.EYE_OFF else UiIcon.EYE, MUTED))
            }
            box.addView(eye, flp(u(34f), u(34f), Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = u(4f) })
        }
        return box to et
    }

    fun hideKeyboard(v: View) {
        try {
            (v.context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(v.windowToken, 0)
            v.clearFocus()
        } catch (_: Exception) {}
    }

    /** purple square checkbox with a label; returns (row, isChecked getter, setter) */
    class Check(val row: LinearLayout, private val box: FrameLayout, private val mark: ImageView) {
        var checked = false
            set(v) { field = v; draw(); onChange?.invoke(v) }
        var onChange: ((Boolean) -> Unit)? = null
        fun draw() {
            box.background = if (checked) grad(3f) else rect(Color.TRANSPARENT, 3f, ACCENT, 1.4f)
            mark.visibility = if (checked) View.VISIBLE else View.INVISIBLE
        }
    }

    fun check(ctx: Context, label: CharSequence, size: Float = 12f, initial: Boolean = false): Check {
        val row = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val box = FrameLayout(ctx)
        val mark = iconView(ctx, UiIcon.CHECK, TEXT)
        box.addView(mark, flp(u(12f), u(12f), Gravity.CENTER))
        row.addView(box, lp(u(17f), u(17f)))
        val t = text(ctx, label, size, Color.parseColor("#E6FFFFFF"))
        row.addView(t, lp(WRAP, WRAP).apply { leftMargin = u(8f) })
        val c = Check(row, box, mark)
        c.checked = initial
        box.setOnClickListener { c.checked = !c.checked }
        t.setOnClickListener { c.checked = !c.checked }
        return c
    }

    // ---------------------------------------------------------------- panels
    /** dark glass card with the red → orange line on top (log-in card, create-character modal) */
    fun accentCard(ctx: Context): Pair<FrameLayout, LinearLayout> {
        val card = FrameLayout(ctx).apply {
            background = rect(PANEL, 8f, Color.parseColor("#33FFFFFF"), 1f)
            clipToOutline = true; elevation = uf(10f)
        }
        val line = View(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(ACCENT_DEEP, ACCENT2, Color.parseColor("#00E04BF0")))
        }
        val col = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        card.addView(col, flp(MATCH, WRAP))
        card.addView(line, flp(MATCH, u(2.5f), Gravity.TOP))
        return card to col
    }

    fun vbox(ctx: Context, gravity: Int = Gravity.NO_GRAVITY) = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; this.gravity = gravity }
    fun hbox(ctx: Context, gravity: Int = Gravity.CENTER_VERTICAL) = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; this.gravity = gravity }
    fun space(ctx: Context) = View(ctx)

    // ---------------------------------------------------------------- overlays / dialogs
    /** full-screen dim layer with a centred card; returns (overlay, card column, close) */
    fun overlay(activity: Activity, host: FrameLayout, widthU: Float, cancelable: Boolean = true,
                onClosed: (() -> Unit)? = null): Triple<FrameLayout, LinearLayout, () -> Unit> {
        val dim = FrameLayout(activity).apply {
            setBackgroundColor(Color.parseColor("#C0070410")); isClickable = true; alpha = 0f
        }
        val (card, col) = accentCard(activity)
        col.setPadding(u(20f), u(18f), u(20f), u(18f))
        card.isClickable = true
        val sv = android.widget.ScrollView(activity).apply { isVerticalScrollBarEnabled = false; isFillViewport = false; addView(card) }
        dim.addView(sv, flp(minOf(u(widthU), host.width.takeIf { it > 0 }?.let { it - u(24f) } ?: u(widthU)), WRAP, Gravity.CENTER))
        var closed = false
        val close = {
            if (!closed) {
                closed = true
                hideKeyboard(dim)
                dim.animate().alpha(0f).setDuration(140).withEndAction { host.removeView(dim); onClosed?.invoke() }.start()
            }
        }
        if (cancelable) dim.setOnClickListener { close() }
        host.addView(dim, flp(MATCH, MATCH))
        card.scaleX = 0.96f; card.scaleY = 0.96f
        dim.animate().alpha(1f).setDuration(160).start()
        card.animate().scaleX(1f).scaleY(1f).setDuration(180).start()
        return Triple(dim, col, close)
    }

    /** simple message box */
    fun message(activity: Activity, host: FrameLayout, title: String, msg: CharSequence, button: String = "OK", onClose: (() -> Unit)? = null) {
        val (_, col, close) = overlay(activity, host, 360f, onClosed = onClose)
        col.addView(heading(activity, title, 18f), lp(MATCH, WRAP))
        col.addView(text(activity, msg, 12.5f, Color.parseColor("#D9FFFFFF")).apply { setLineSpacing(0f, 1.25f) },
            lp(MATCH, WRAP).apply { topMargin = u(10f) })
        col.addView(primary(activity, button, 13f) { close() }, lp(MATCH, u(40f)).apply { topMargin = u(16f) })
    }

    /** yes / no box */
    fun confirm(activity: Activity, host: FrameLayout, title: String, msg: CharSequence, yes: String, danger: Boolean = false, onYes: () -> Unit) {
        val (_, col, close) = overlay(activity, host, 360f)
        col.addView(heading(activity, title, 18f), lp(MATCH, WRAP))
        col.addView(text(activity, msg, 12.5f, Color.parseColor("#D9FFFFFF")).apply { setLineSpacing(0f, 1.25f) },
            lp(MATCH, WRAP).apply { topMargin = u(10f) })
        val row = hbox(activity)
        row.addView(outline(activity, "CANCEL", 12f, italic = true) { close() }, lp(0, u(40f), 1f))
        val ok = primary(activity, yes, 13f) { close(); onYes() }
        if (danger) ok.background = grad(5f, intArrayOf(Color.parseColor("#E11D48"), Color.parseColor("#B91C1C")))
        row.addView(ok, lp(0, u(40f), 1f).apply { leftMargin = u(10f) })
        col.addView(row, lp(MATCH, WRAP).apply { topMargin = u(16f) })
    }

    /** small toast-like note at the bottom of [host] */
    fun toast(host: FrameLayout, msg: String, ok: Boolean = true) {
        val ctx = host.context
        val t = text(ctx, msg, 12f, TEXT, fSemi).apply {
            background = rect(Color.parseColor("#F01D1530"), 6f, if (ok) GREEN else RED, 1f)
            setPadding(u(14f), u(9f), u(14f), u(9f)); alpha = 0f; elevation = uf(12f)
        }
        host.addView(t, flp(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = u(22f) })
        t.animate().alpha(1f).setDuration(150).start()
        t.postDelayed({ t.animate().alpha(0f).setDuration(220).withEndAction { host.removeView(t) }.start() }, 2600)
    }

    fun transparent(): Drawable = ColorDrawable(Color.TRANSPARENT)

    fun tint(v: ImageView, color: Int) { v.imageTintList = ColorStateList.valueOf(color) }
}

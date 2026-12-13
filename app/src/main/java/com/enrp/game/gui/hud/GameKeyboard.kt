package com.enrp.game.gui.hud

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat
import com.enrp.game.R
import com.enrp.game.gui.endless.Emoji

/**
 * ENDLESS: own in-game keyboard (Grand style glass keys).
 * Layouts: English, Russian, numbers/symbols and Fluent 3D emoji (8 pages). Shift (tap = once, double tap = caps lock),
 * backspace repeats while held, send and hide keys.
 */
@SuppressLint("ViewConstructor")
class GameKeyboard(context: Context, private val listener: Listener) : LinearLayout(context) {

    interface Listener {
        fun onKeyText(text: String)
        fun onKeyBackspace()
        fun onKeySend()
        fun onKeyHide()
    }

    private enum class Layout { EN, RU, NUM, SYM, EMOJI }
    private var emojiPage = 0

    private var kbLayout = Layout.EN
    private var lastLetters = Layout.EN
    private var shift = false
    private var capsLock = false
    private var lastShiftTap = 0L

    private val keyHandler = Handler(Looper.getMainLooper())
    private val font: Typeface? = try { ResourcesCompat.getFont(context, R.font.montserrat_semibold) } catch (e: Exception) { null }

    private val rowsEn = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
    private val rowsRu = listOf("йцукенгшщзх", "фывапролджэ", "ячсмитьбю")
    private val rowsNum = listOf("1234567890", "@#\$_&-+()/", "*\"':;!?")
    private val rowsSym = listOf("~`|•√π÷×{}", "€£¥^°=[]%\\", "<>,.©®№")

    init {
        orientation = VERTICAL
        setBackgroundResource(R.drawable.grx_keyboard_bg)
        val p = dp(4f).toInt()
        setPadding(p, p, p, p)
        isClickable = true // swallow touches: nothing under the keyboard reacts
        build()
    }

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, resources.displayMetrics)

    private fun rows(): List<String> = when (kbLayout) {
        Layout.EN -> rowsEn
        Layout.RU -> rowsRu
        Layout.NUM -> rowsNum
        Layout.SYM -> rowsSym
        Layout.EMOJI -> rowsEn
    }

    private fun build() {
        removeAllViews()
        if (kbLayout == Layout.EMOJI) { buildEmoji(); return }
        val r = rows()
        // row 1 / 2: plain keys
        addView(row().apply { r[0].forEach { addView(charKey(it)) } })
        addView(row().apply {
            if (kbLayout == Layout.EN) addView(spacer(0.5f))
            r[1].forEach { addView(charKey(it)) }
            if (kbLayout == Layout.EN) addView(spacer(0.5f))
        })
        // row 3: shift / symbols + keys + backspace
        addView(row().apply {
            when (kbLayout) {
                Layout.EN, Layout.RU -> addView(iconKey(if (capsLock) "⇪" else "⇧", 1.5f, shift || capsLock) { onShift() })
                Layout.NUM -> addView(textKey("#+=", 1.5f) { kbLayout = Layout.SYM; build() })
                Layout.SYM -> addView(textKey("123", 1.5f) { kbLayout = Layout.NUM; build() })
                Layout.EMOJI -> {}
            }
            r[2].forEach { addView(charKey(it)) }
            addView(repeatKey("⌫", 1.5f))
        })
        // row 4: 123 / lang / history / space / . / send
        addView(row().apply {
            if (kbLayout == Layout.NUM || kbLayout == Layout.SYM)
                addView(textKey("ABC", 1.3f) { kbLayout = lastLetters; build() })
            else
                addView(textKey("123", 1.3f) { lastLetters = kbLayout; kbLayout = Layout.NUM; build() })
            val letters = if (kbLayout == Layout.EN || kbLayout == Layout.RU) kbLayout else lastLetters
            val other = if (letters == Layout.RU) Layout.EN else Layout.RU
            addView(textKey(if (other == Layout.RU) "RU" else "EN", 1.1f) {
                kbLayout = other; lastLetters = other; build()
            })
            addView(emojiKey())
            addView(textKey(if (letters == Layout.RU) "space" else "space", 3.4f, special = false) { listener.onKeyText(" ") })
            addView(charKey(if (letters == Layout.RU) ',' else '.', 0.9f))
            addView(imageKey(R.drawable.grx_ic_down, 1.1f) { listener.onKeyHide() })
            addView(sendKey())
        })
    }

    /** key that opens the emoji pages */
    private fun emojiKey() = baseText("", 1.0f, R.drawable.grx_key_special_bg, 19f).apply {
        text = Emoji.process("😀")
        setOnClickListener {
            it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
            if (kbLayout == Layout.EN || kbLayout == Layout.RU) lastLetters = kbLayout
            kbLayout = Layout.EMOJI; build()
        }
    }

    /** Fluent 3D emoji: scrollable grid + category bar */
    private fun buildEmoji() {
        val pages = Emoji.keyboardPages()
        if (pages.isEmpty()) { kbLayout = lastLetters; build(); return }
        emojiPage = emojiPage.coerceIn(0, pages.size - 1)
        val cols = 10
        val w = (if (width > 0) width else resources.displayMetrics.widthPixels) - paddingLeft - paddingRight
        val cell = w / cols
        val grid = GridLayout(context).apply { columnCount = cols }
        for (e in pages[emojiPage].second) {
            grid.addView(TextView(context).apply {
                text = Emoji.process(e)
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 23f)
                includeFontPadding = false
                isSoundEffectsEnabled = false
                setOnClickListener { v ->
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    v.animate().scaleX(1.25f).scaleY(1.25f).setDuration(60).withEndAction { v.animate().scaleX(1f).scaleY(1f).setDuration(80).start() }.start()
                    listener.onKeyText(e)
                }
            }, GridLayout.LayoutParams().apply { width = cell; height = dp(42f).toInt() })
        }
        addView(ScrollView(context).apply {
            isVerticalScrollBarEnabled = false
            layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 3f)
            addView(grid)
        })
        addView(row().apply {
            addView(textKey("ABC", 1.3f) { kbLayout = lastLetters; build() })
            val tabs = LinearLayout(context).apply { orientation = HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            pages.forEachIndexed { i, (icon, _) ->
                tabs.addView(TextView(context).apply {
                    text = Emoji.process(icon)
                    gravity = Gravity.CENTER
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 19f)
                    setBackgroundResource(if (i == emojiPage) R.drawable.grx_glass_rect_selected else R.drawable.grx_key_special_bg)
                    setOnClickListener { emojiPage = i; build() }
                }, LayoutParams(dp(44f).toInt(), LayoutParams.MATCH_PARENT).apply { val m = dp(2.2f).toInt(); setMargins(m, m, m, m) })
            }
            addView(HorizontalScrollView(context).apply {
                isHorizontalScrollBarEnabled = false
                layoutParams = keyParams(6.2f)
                addView(tabs)
            })
            addView(repeatKey("⌫", 1.3f))
            addView(sendKey())
        })
    }

    private fun row() = LinearLayout(context).apply {
        orientation = HORIZONTAL
        layoutParams = LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f)
    }

    private fun keyParams(weight: Float) = LayoutParams(0, LayoutParams.MATCH_PARENT, weight).apply {
        val m = dp(2.2f).toInt(); setMargins(m, m, m, m)
    }

    private fun spacer(weight: Float) = View(context).apply { layoutParams = keyParams(weight) }

    private fun baseText(label: String, weight: Float, bg: Int, sizeSp: Float = 17f) = TextView(context).apply {
        layoutParams = keyParams(weight)
        text = label
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        if (font != null) typeface = font
        includeFontPadding = false
        setBackgroundResource(bg)
        isSoundEffectsEnabled = false
    }

    private fun charKey(c: Char, weight: Float = 1f): View {
        val shown = if ((shift || capsLock) && c.isLetter()) c.uppercaseChar() else c
        return baseText(shown.toString(), weight, R.drawable.grx_key_bg).apply {
            setOnClickListener {
                it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                listener.onKeyText(shown.toString())
                if (shift && !capsLock) { shift = false; build() }
            }
        }
    }

    private fun textKey(label: String, weight: Float, special: Boolean = true, onClick: () -> Unit) =
        baseText(label, weight, if (special) R.drawable.grx_key_special_bg else R.drawable.grx_key_bg, if (special) 13f else 14f).apply {
            setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); onClick() }
        }

    private fun iconKey(label: String, weight: Float, active: Boolean, onClick: () -> Unit) =
        baseText(label, weight, if (active) R.drawable.grx_glass_rect_selected else R.drawable.grx_key_special_bg, 18f).apply {
            if (active) setTextColor(Color.parseColor("#FF101218"))
            setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); onClick() }
        }

    private fun imageKey(res: Int, weight: Float, onClick: () -> Unit) =
        LinearLayout(context).apply {
            layoutParams = keyParams(weight)
            gravity = Gravity.CENTER
            setBackgroundResource(R.drawable.grx_key_special_bg)
            addView(ImageView(context).apply {
                setImageResource(res)
                alpha = 0.85f
                val sz = dp(13f).toInt()
                layoutParams = LayoutParams(sz, sz)
            })
            setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); onClick() }
        }

    private fun sendKey() = LinearLayout(context).apply {
        layoutParams = keyParams(1.6f)
        gravity = Gravity.CENTER
        setBackgroundResource(R.drawable.grx_key_send_bg)
        addView(ImageView(context).apply {
            setImageResource(R.drawable.grx_ic_send)
            val s = dp(16f).toInt(); layoutParams = LayoutParams(s, s)
        })
        setOnClickListener { it.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP); listener.onKeySend() }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun repeatKey(label: String, weight: Float) = baseText(label, weight, R.drawable.grx_key_special_bg, 18f).apply {
        val repeat = object : Runnable {
            override fun run() { listener.onKeyBackspace(); keyHandler.postDelayed(this, 60) }
        }
        setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    v.isPressed = true
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                    listener.onKeyBackspace()
                    keyHandler.postDelayed(repeat, 400)
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    v.isPressed = false
                    keyHandler.removeCallbacks(repeat)
                }
            }
            true
        }
    }

    private fun onShift() {
        val now = System.currentTimeMillis()
        if (capsLock) {
            capsLock = false; shift = false
        } else if (shift && now - lastShiftTap < 350) {
            capsLock = true
        } else {
            shift = !shift
        }
        lastShiftTap = now
        build()
    }

    /** back to lower case English-or-last-letters layout when opened again */
    fun reset() {
        shift = false; capsLock = false
        if (kbLayout == Layout.NUM || kbLayout == Layout.SYM || kbLayout == Layout.EMOJI) kbLayout = lastLetters
        build()
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        keyHandler.removeCallbacksAndMessages(null)
    }
}

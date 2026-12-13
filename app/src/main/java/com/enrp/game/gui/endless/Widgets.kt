package com.enrp.game.gui.endless

import android.graphics.Color
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.enrp.game.EntitySnaps
import com.enrp.game.R
import com.enrp.game.SnapShot
import com.enrp.game.data.skins.Skins
import com.enrp.game.gui.endless.G.onTap

/** Small building blocks shared by the organization, family, inventory and phone panels. */
object W {

    /** centred glass card on top of a panel; returns a function that closes it */
    fun overlay(root: FrameLayout, title: String, widthFrac: Float = 0.5f, content: (LinearLayout, () -> Unit) -> Unit): () -> Unit {
        val scrim = FrameLayout(G.ctx).apply { setBackgroundColor(Color.parseColor("#99000000")); isClickable = true }
        val card = G.vbox().apply { background = G.glass(12f); setPadding(G.u(14f), G.u(10f), G.u(14f), G.u(14f)); isClickable = true }
        val close = { G.hideKeyboard(card); root.removeView(scrim) }
        val head = FrameLayout(G.ctx)
        head.addView(G.text(title, 14f, bold = true), G.flp(G.WRAP, G.WRAP, Gravity.START or Gravity.CENTER_VERTICAL))
        head.addView(G.circleButton(R.drawable.eui_close, 26f) { close() }, G.flp(G.u(26f), G.u(26f), Gravity.END or Gravity.CENTER_VERTICAL))
        card.addView(head, G.lp(G.MATCH, G.WRAP).apply { bottomMargin = G.u(8f) })
        val body = G.vbox()
        card.addView(ScrollView(G.ctx).apply { isVerticalScrollBarEnabled = false; addView(body) }, G.lp(G.MATCH, G.WRAP))
        content(body, close)
        scrim.addView(card, G.flp((G.ctx.resources.displayMetrics.widthPixels * widthFrac).toInt(), G.WRAP, Gravity.CENTER))
        scrim.setOnClickListener { close() }
        root.addView(scrim, G.flp(G.MATCH, G.MATCH))
        card.scaleX = 0.94f; card.scaleY = 0.94f
        card.animate().scaleX(1f).scaleY(1f).setDuration(140).start()
        return close
    }

    fun prompt(root: FrameLayout, title: String, hint: String, numeric: Boolean = false, maxLen: Int = 64, okLabel: String = "OK", onOk: (String) -> Unit) {
        overlay(root, title) { body, close ->
            val input = G.input(hint, numeric, maxLen)
            body.addView(input, G.lp(G.MATCH, G.WRAP))
            val row = G.hbox(Gravity.END)
            row.addView(G.button("Cancel", Color.TRANSPARENT, outline = true) { close() })
            row.addView(G.button(okLabel, GlassColors.YELLOW_BTN, Color.parseColor("#2A1A00")) {
                val v = G.clean(input.text.toString())
                if (v.isNotEmpty()) { close(); onOk(Emoji.toCodes(v)) }
            }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(8f) })
            body.addView(row, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
            input.requestFocus()
        }
    }

    fun confirm(root: FrameLayout, title: String, text: String, okLabel: String = "Yes", onOk: () -> Unit) {
        overlay(root, title, 0.42f) { body, close ->
            body.addView(G.text(text, 12f, GlassColors.TEXT_DIM))
            val row = G.hbox(Gravity.END)
            row.addView(G.button("No", Color.TRANSPARENT, outline = true) { close() })
            row.addView(G.button(okLabel, GlassColors.RED) { close(); onOk() }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(8f) })
            body.addView(row, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(12f) })
        }
    }

    /** iOS-like switch */
    class Switch(initial: Boolean, private val onChange: (Boolean) -> Unit) : FrameLayout(G.ctx) {
        var checked = initial
            private set
        private val knob = View(G.ctx).apply { background = G.oval(Color.WHITE) }
        init {
            addView(knob, G.flp(G.u(20f), G.u(20f), Gravity.CENTER_VERTICAL))
            layoutParams = LinearLayout.LayoutParams(G.u(42f), G.u(24f))
            setPadding(G.u(2f), 0, G.u(2f), 0)
            render(false)
            onTap { set(!checked, true) }
        }
        fun set(v: Boolean, notify: Boolean = false) { checked = v; render(true); if (notify) onChange(v) }
        private fun render(anim: Boolean) {
            background = G.rect(if (checked) Color.parseColor("#FF34C759") else Color.parseColor("#66FFFFFF"), 12f)
            val x = if (checked) G.uf(18f) else 0f
            if (anim) knob.animate().translationX(x).setDuration(120).start() else knob.translationX = x
        }
    }

    fun searchBox(hint: String, onText: (String) -> Unit): EditText = G.input(hint, maxLen = 32).apply {
        background = G.rect(Color.parseColor("#33FFFFFF"), 10f)
        addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun afterTextChanged(s: Editable?) { onText(s?.toString()?.trim()?.lowercase() ?: "") }
        })
    }

    /** table row: weights per column */
    fun row(cells: List<View>, weights: List<Float>, selected: Boolean = false): LinearLayout = G.hbox().apply {
        background = if (selected) G.rect(Color.parseColor("#40FFFFFF"), 8f, Color.parseColor("#80FFFFFF")) else G.rect(Color.parseColor("#1AFFFFFF"), 8f)
        setPadding(G.u(8f), G.u(7f), G.u(8f), G.u(7f))
        cells.forEachIndexed { i, v -> addView(v, G.lp(0, G.WRAP, weights[i])) }
    }

    fun header(labels: List<String>, weights: List<Float>): LinearLayout = G.hbox().apply {
        setPadding(G.u(8f), G.u(4f), G.u(8f), G.u(4f))
        labels.forEachIndexed { i, l -> addView(G.text(l, 9.5f, GlassColors.TEXT_DIM, gravity = if (i == 1) Gravity.START else Gravity.CENTER), G.lp(0, G.WRAP, weights[i])) }
    }

    fun nameCell(name: String, sub: String, subColor: Int = Color.parseColor("#FFFF6B6B"), online: Boolean = false) = G.vbox().apply {
        val n = G.hbox()
        n.addView(G.ellipsize(G.text(name.replace('_', ' '), 11f, bold = true)))
        if (online) n.addView(View(G.ctx).apply { background = G.oval(GlassColors.GREEN) }, G.lp(G.u(6f), G.u(6f)).apply { leftMargin = G.u(5f) })
        addView(n)
        addView(G.ellipsize(G.text(sub.uppercase(), 8f, subColor)), G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(1f) })
    }

    fun cell(text: String, color: Int = Color.WHITE, size: Float = 10.5f, bold: Boolean = false) = G.ellipsize(G.text(text, size, color, bold, Gravity.CENTER))

    fun pill(text: String, color: Int) = G.text(text, 10f, color, gravity = Gravity.CENTER).apply {
        background = G.rect(Color.TRANSPARENT, 8f, color, 1.2f)
        setPadding(G.u(10f), G.u(5f), G.u(10f), G.u(5f))
    }

    /** big coloured tile with title + subtitle (family / organization boxes) */
    fun tile(title: String, sub: String, fill: Int, titleColor: Int = Color.WHITE, onClick: () -> Unit) = G.vbox().apply {
        background = G.rect(fill, 10f, Color.parseColor("#33FFFFFF"))
        setPadding(G.u(12f), G.u(10f), G.u(12f), G.u(10f))
        addView(G.title(title, 20f, titleColor))
        addView(G.text(sub, 9.5f, GlassColors.TEXT_DIM), G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(4f) })
    }.onTap(onClick)

    fun skinSnap(skin: Int, iv: ImageView) {
        // ENDLESS: new skins (13200+) ship a ready preview picture (res/drawable-nodpi/eskin_<id>.webp)
        try {
            val res = iv.context.resources
            val pic = res.getIdentifier("eskin_$skin", "drawable", iv.context.packageName)
            if (pic != 0) { iv.setImageResource(pic); return }
        } catch (e: Throwable) { }
        val snap = try { Skins.getSnap(skin) } catch (e: Exception) { SnapShot(EntitySnaps.TYPE_PED, skin, 0f, 180f, 0f, 0f, 0f, 0f) }
        try { EntitySnaps.loadEntitySnapToImageView(snap, iv) } catch (e: Throwable) { }
    }

    fun objectSnap(model: Int, iv: ImageView, rotX: Float = 0f, rotZ: Float = 0f) {
        try { EntitySnaps.loadEntitySnapToImageView(SnapShot(EntitySnaps.OBJECT, model, rotX, 0f, rotZ, 0f, 0f, 0f), iv) } catch (e: Throwable) { }
    }

    fun vehicleSnap(model: Int, iv: ImageView) {
        try { EntitySnaps.loadEntitySnapToImageView(SnapShot(EntitySnaps.TYPE_VEHICLE, model, 0f, 0f, 35f, 0f, 0f, 0f), iv) } catch (e: Throwable) { }
    }

    fun dateOf(ts: Long): String {
        if (ts <= 0) return ""
        val now = System.currentTimeMillis() / 1000
        val fmt = if (now - ts < 86400) "HH:mm" else "dd.MM HH:mm"
        return java.text.SimpleDateFormat(fmt, java.util.Locale.getDefault()).format(java.util.Date(ts * 1000))
    }
}

package com.enrp.game.gui.endless

import android.graphics.Color
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import com.enrp.game.R
import com.enrp.game.gui.endless.G.onTap
import org.json.JSONObject

/**
 * Centered glass box: title, warning text, one input, Back / Send.
 *  client -> server 1: "<text>"
 *  server -> client 1: {"ok":0/1,"msg":"..."}   ok=1 closes the box after a moment
 */
abstract class InputBoxPanel(
    private val titleText: String,
    private val attention: String,
    private val hint: String,
    private val sendLabel: String,
    private val maxLen: Int,
) : GlassPanel(shellTitle = titleText) {

    private lateinit var input: EditText
    private lateinit var sendBtn: TextView
    private var waiting = false

    override fun build(root: FrameLayout) {
        val box = G.vbox(Gravity.CENTER_HORIZONTAL).apply {
            background = G.glass(12f)
            isClickable = true
        }
        root.addView(box, G.flp((hostW * 0.62f).toInt(), G.WRAP, Gravity.CENTER))

        // header
        val header = FrameLayout(ctx).apply {
            background = G.rect(Color.parseColor("#33FFFFFF"), 12f)
            setPadding(G.u(12f), G.u(10f), G.u(10f), G.u(10f))
        }
        header.addView(G.text(titleText, 15f, bold = true, gravity = Gravity.CENTER), G.flp(G.MATCH, G.WRAP, Gravity.CENTER))
        header.addView(G.circleButton(R.drawable.eui_close, 26f, Color.TRANSPARENT) { close() }.apply {
            background = G.oval(Color.TRANSPARENT, Color.WHITE)
        }, G.flp(G.u(26f), G.u(26f), Gravity.END or Gravity.CENTER_VERTICAL))
        box.addView(header, G.lp(G.MATCH, G.WRAP))

        val body = G.vbox(Gravity.CENTER_HORIZONTAL).apply { setPadding(G.u(20f), G.u(14f), G.u(20f), G.u(16f)) }
        val warn = G.hbox(Gravity.TOP)
        warn.addView(G.icon(R.drawable.eui_info, 22f))
        warn.addView(G.text(android.text.Html.fromHtml("<font color='#FFC928'><b>Attention!</b></font> $attention"), 11f),
            G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(10f) })
        body.addView(warn, G.lp(G.MATCH, G.WRAP))

        input = G.input(hint, maxLen = maxLen).apply {
            gravity = Gravity.CENTER
            background = null
            setOnEditorActionListener { _, a, _ -> if (a == EditorInfo.IME_ACTION_DONE) { submit(); true } else false }
        }
        body.addView(input, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(14f) })
        body.addView(android.view.View(ctx).apply { setBackgroundColor(Color.parseColor("#80FFFFFF")) },
            G.lp(G.MATCH, G.u(1f).coerceAtLeast(1)).apply { leftMargin = G.u(20f); rightMargin = G.u(20f) })

        val buttons = G.hbox(Gravity.CENTER).apply { setPadding(0, G.u(16f), 0, 0) }
        buttons.addView(G.button("Back", Color.TRANSPARENT, outline = true) { close() }, G.lp(G.u(80f), G.WRAP))
        sendBtn = G.button(sendLabel, GlassColors.YELLOW_BTN, Color.parseColor("#2A1A00")) { submit() }
        buttons.addView(sendBtn, G.lp(G.u(150f), G.WRAP).apply { leftMargin = G.u(10f) })
        body.addView(buttons)
        box.addView(body, G.lp(G.MATCH, G.WRAP))

        box.scaleX = 0.92f; box.scaleY = 0.92f
        box.animate().scaleX(1f).scaleY(1f).setDuration(160).start()
    }

    private fun submit() {
        if (waiting) return
        val t = G.clean(input.text.toString())
        if (t.isEmpty()) { notice("Field is empty", false); return }
        waiting = true
        sendBtn.alpha = 0.5f
        G.hideKeyboard(input)
        send(1, t)
    }

    override fun onPacket(action: Int, json: String) {
        if (action != 1) return
        val o = try { JSONObject(json) } catch (e: Exception) { return }
        val ok = o.optInt("ok") == 1
        notice(o.optString("msg"), ok)
        waiting = false
        sendBtn.alpha = 1f
        if (ok) { input.setText(""); root.postDelayed({ close() }, 1400) }
    }
}

class ReportPanel : InputBoxPanel(
    "CONTACT ADMINISTRATION",
    "The message for the server administration should be brief and clear. If you want to file a complaint, " +
        "be sure to explain the reason and specify the player's ID.",
    "CLICK TO ENTER...", "Send", 120,
)

class PromoPanel : InputBoxPanel(
    "PROMO CODE",
    "Enter a promo code to receive your reward. Every code can be used only once per account.",
    "ENTER PROMO CODE...", "Activate", 24,
)

package com.enrp.game.gui.endless

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputFilter
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.enrp.game.R
import com.enrp.game.gui.endless.G.onTap
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ENDLESS PAY – the in-game payments app on the phone / tablet (in-game money only).
 * Uses the bank panel channel (EUI_BANK) of the gamemode:
 *  server -> client 1: bank data {"bank","cash","phone","phoneBal","house","houseCash","org","orgBal","orgWithdraw",...}
 *                   2: {"ok","msg"}   3: history {"items":[{"t","k","a","in","who"}]}
 *  client -> server 22 pay player "id_or_name|amount", 23 mobile recharge "amount", 24 house bill "amount",
 *                   25 org treasury "amount", 28 pay mobile number "number|amount", 29 history
 */
class EndlessPayPanel : GlassPanel(shellTitle = "Brevo Pay") {

    companion object {
        /** set by the phone right before it asks the server to open the bank: show Brevo Pay instead */
        @JvmField @Volatile var pending = false

        private val BLUE = Color.parseColor("#1E5EFF")
        private val NAVY = Color.parseColor("#0B1B4D")
        private val BG = Color.parseColor("#F3F6FC")
        private val CARD = Color.WHITE
        private val INK = Color.parseColor("#111827")
        private val SUB = Color.parseColor("#6B7280")
        private val LINE = Color.parseColor("#E5E9F2")
        private val GREEN = Color.parseColor("#16A34A")
        private val RED = Color.parseColor("#DC2626")
    }

    private var data = JSONObject()
    private var history: JSONArray? = null
    private var screen = "home"
    private lateinit var left: LinearLayout
    private lateinit var right: LinearLayout

    // ------------------------------------------------------------------ helpers (light theme)
    private fun t(s: CharSequence, size: Float, color: Int = INK, bold: Boolean = false) =
        G.text(s, size, color, bold).apply { setShadowLayer(0f, 0f, 0f, 0) }

    private fun box(fill: Int = CARD, radius: Float = 12f, stroke: Int = LINE) = GradientDrawable().apply {
        setColor(fill); cornerRadius = G.uf(radius); if (stroke != 0) setStroke(G.u(1f).coerceAtLeast(1), stroke)
    }

    private fun card() = G.vbox().apply { background = box(); setPadding(G.u(12f), G.u(10f), G.u(12f), G.u(10f)) }

    private fun field(hint: String, numeric: Boolean, maxLen: Int): EditText = G.input(hint, numeric, maxLen).apply {
        background = box(Color.parseColor("#F8FAFF"), 10f, Color.parseColor("#CBD5E1"))
        setTextColor(INK); setHintTextColor(Color.parseColor("#94A3B8"))
        setPadding(G.u(10f), G.u(8f), G.u(10f), G.u(8f))
        filters = arrayOf(InputFilter.LengthFilter(maxLen))
    }

    private fun primary(label: String, onClick: () -> Unit) = G.button(label, BLUE, Color.WHITE, onClick = onClick)

    // ------------------------------------------------------------------ build
    override fun build(root: FrameLayout) {
        val screenView = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(BG); cornerRadius = G.uf(14f) }
            isClickable = true
        }
        root.addView(screenView, G.flp(G.MATCH, G.MATCH))

        // header: logo + secure badge
        val header = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(NAVY, BLUE)).apply {
                cornerRadii = floatArrayOf(G.uf(14f), G.uf(14f), G.uf(14f), G.uf(14f), 0f, 0f, 0f, 0f)
            }
            setPadding(G.u(16f), G.u(8f), G.u(16f), G.u(8f))
        }
        val logo = G.hbox()
        logo.addView(t("endless", 18f, Color.WHITE, true).apply { typeface = G.fontBold })
        logo.addView(t("pay", 13f, BLUE, true).apply {
            background = box(Color.WHITE, 6f, 0); setPadding(G.u(6f), 0, G.u(6f), G.u(1f))
        }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(5f) })
        header.addView(logo, G.flp(G.WRAP, G.WRAP, Gravity.START or Gravity.CENTER_VERTICAL))
        header.addView(t("🔒 100% secure in-game payments", 9.5f, Color.parseColor("#DCE6FF")),
            G.flp(G.WRAP, G.WRAP, Gravity.END or Gravity.CENTER_VERTICAL))
        screenView.addView(header, G.lp(G.MATCH, G.WRAP))

        val body = G.hbox(Gravity.TOP).apply { setPadding(G.u(10f), G.u(10f), G.u(10f), G.u(10f)) }
        screenView.addView(body, G.lp(G.MATCH, 0, 1f))
        left = G.vbox()
        right = G.vbox()
        body.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(this@EndlessPayPanel.left) }, G.lp(0, G.MATCH, 1f))
        body.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(this@EndlessPayPanel.right) },
            G.lp(0, G.MATCH, 1.15f).apply { leftMargin = G.u(10f) })
        render()
        send(29) // recent transactions
    }

    private fun render() {
        if (!::left.isInitialized) return
        renderLeft()
        when (screen) {
            "home" -> renderHistory()
            else -> renderForm(screen)
        }
    }

    // ------------------------------------------------------------------ left: balance + actions
    private fun renderLeft() {
        left.removeAllViews()
        val bal = G.vbox().apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(BLUE, NAVY)).apply { cornerRadius = G.uf(14f) }
            setPadding(G.u(14f), G.u(12f), G.u(14f), G.u(12f))
        }
        bal.addView(t("Bank balance", 10.5f, Color.parseColor("#C7D5FF")))
        bal.addView(t(Money.inr(data.optLong("bank")), 22f, Color.WHITE, true).apply { typeface = G.fontBold },
            G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(2f) })
        val num = data.optInt("phone")
        bal.addView(t(if (num > 0) "Brevo Pay ID: $num@endless" else "Get a phone number to receive payments",
            9.5f, Color.parseColor("#C7D5FF")), G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(6f) })
        bal.addView(t("Cash in hand: ${Money.inr(data.optLong("cash"))}", 9.5f, Color.parseColor("#C7D5FF")),
            G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(2f) })
        left.addView(bal, G.lp(G.MATCH, G.WRAP))

        val grid = card()
        grid.addView(t("Pay & transfer", 12f, INK, true))
        val actions = listOf(
            Triple("mobile", "To mobile\nnumber", R.drawable.eui_phone),
            Triple("player", "To player", R.drawable.eui_swap),
            Triple("recharge", "Mobile\nrecharge", R.drawable.eui_tablet),
            Triple("house", "House\nbill", R.drawable.eui_home),
            Triple("org", "Organization", R.drawable.eui_org),
            Triple("home", "History", R.drawable.eui_stats),
        )
        for (row in actions.chunked(3)) {
            val r = G.hbox(Gravity.TOP)
            for ((key, label, ic) in row) {
                val cell = G.vbox(Gravity.CENTER_HORIZONTAL).apply { setPadding(0, G.u(8f), 0, G.u(4f)) }
                val bubble = FrameLayout(ctx).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#E8EFFF")) } }
                bubble.addView(G.icon(ic, 20f, BLUE), G.flp(G.u(20f), G.u(20f), Gravity.CENTER))
                cell.addView(bubble, G.lp(G.u(40f), G.u(40f)))
                cell.addView(t(label, 9.5f, INK).apply { gravity = Gravity.CENTER }, G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(4f) })
                cell.onTap { screen = key; render(); if (key == "home") send(29) }
                if (screen == key) cell.background = box(Color.parseColor("#EEF3FF"), 10f, 0)
                r.addView(cell, G.lp(0, G.WRAP, 1f))
            }
            grid.addView(r, G.lp(G.MATCH, G.WRAP))
        }
        left.addView(grid, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
        left.addView(t("In-game money only. Transfers to players: 0.5% fee.", 8.5f, SUB),
            G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(6f) })
    }

    // ------------------------------------------------------------------ right: history / forms
    private fun renderHistory() {
        right.removeAllViews()
        val c = card()
        c.addView(t("Recent transactions", 12f, INK, true))
        val items = history
        if (items == null) {
            c.addView(t("Loading…", 10f, SUB), G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(8f) })
        } else if (items.length() == 0) {
            c.addView(t("No transactions yet.", 10f, SUB), G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(8f) })
        } else {
            val df = SimpleDateFormat("dd MMM, HH:mm", Locale.ENGLISH)
            for (i in 0 until items.length()) {
                val o = items.getJSONObject(i)
                val incoming = o.optInt("in") == 1
                val who = o.optString("who").replace('_', ' ')
                val title = when (o.optString("k")) {
                    "transfer", "pay" -> if (incoming) "Received from ${who.ifEmpty { "player" }}" else "Paid to ${who.ifEmpty { "player" }}"
                    "phone" -> "Mobile recharge"
                    "house" -> "House bill"
                    "deposit" -> "Cash deposit"
                    "withdraw" -> "Cash withdrawal"
                    "org_donate" -> "Organization treasury"
                    "org_withdraw" -> "From organization treasury"
                    else -> o.optString("k").replaceFirstChar { it.uppercase() }
                }
                // money coming INTO the bank account: received payments, cash deposits, treasury withdrawals
                val credit = incoming || o.optString("k") == "deposit" || o.optString("k") == "org_withdraw"
                val row = G.hbox().apply { setPadding(0, G.u(8f), 0, G.u(8f)) }
                val col = G.vbox()
                col.addView(t(title, 10.5f, INK, true))
                col.addView(t(df.format(Date(o.optLong("t") * 1000)), 9f, SUB))
                row.addView(col, G.lp(0, G.WRAP, 1f))
                row.addView(t((if (credit) "+ " else "− ") + Money.inr(o.optLong("a")), 11f, if (credit) GREEN else INK, true))
                c.addView(row, G.lp(G.MATCH, G.WRAP))
                if (i < items.length() - 1) c.addView(View(ctx).apply { setBackgroundColor(LINE) }, G.lp(G.MATCH, G.u(1f).coerceAtLeast(1)))
            }
        }
        right.addView(c, G.lp(G.MATCH, G.WRAP))
    }

    private fun renderForm(kind: String) {
        right.removeAllViews()
        val c = card()
        val back = t("‹  Back", 10.5f, BLUE, true).apply { setPadding(0, 0, 0, G.u(6f)) }
        back.onTap { screen = "home"; render(); send(29) }
        c.addView(back)
        when (kind) {
            "mobile" -> {
                c.addView(t("Pay to mobile number", 13f, INK, true))
                c.addView(t("The money goes to the bank account of the player with this phone number (must be online).", 9.5f, SUB))
                val number = field("Mobile number", true, 9)
                val amount = field("Amount (₹)", true, 10)
                c.addView(number, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
                c.addView(amount, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
                c.addView(primary("Pay") {
                    val n = number.text.toString().trim(); val a = amount.text.toString().trim()
                    if (n.isEmpty() || a.isEmpty()) notice("Enter the mobile number and the amount", false)
                    else confirm("Pay ${Money.inr(a.toLongOrNull() ?: 0)} to $n?") { G.hideKeyboard(amount); send(28, "$n|$a") }
                }, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
            }
            "player" -> {
                c.addView(t("Pay a player", 13f, INK, true))
                c.addView(t("Use the player's ID or Name_Surname (must be online).", 9.5f, SUB))
                val who = field("Player ID or Name_Surname", false, 24)
                val amount = field("Amount (₹)", true, 10)
                c.addView(who, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
                c.addView(amount, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
                c.addView(primary("Pay") {
                    val w = G.clean(who.text.toString()); val a = amount.text.toString().trim()
                    if (w.isEmpty() || a.isEmpty()) notice("Enter the player and the amount", false)
                    else confirm("Pay ${Money.inr(a.toLongOrNull() ?: 0)} to $w?") { G.hideKeyboard(amount); send(22, "$w|$a") }
                }, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
            }
            "recharge" -> amountForm(c, "Mobile recharge",
                if (data.optInt("phone") > 0) "Number ${data.optInt("phone")} · balance ${Money.inr(data.optLong("phoneBal"))}" else "You don't have a phone number yet.",
                "Recharge", 23, data.optInt("phone") > 0)
            "house" -> amountForm(c, "House bill",
                if (data.optInt("house", -1) >= 0) "House #${data.optInt("house")} · account ${Money.inr(data.optLong("houseCash"))}" else "You don't own a house.",
                "Pay bill", 24, data.optInt("house", -1) >= 0)
            "org" -> {
                val org = data.optString("org")
                amountForm(c, "Organization treasury",
                    if (org.isNotEmpty()) "$org · treasury ${Money.inr(data.optLong("orgBal"))}" else "You are not in an organization.",
                    "Send", 25, org.isNotEmpty())
            }
        }
        right.addView(c, G.lp(G.MATCH, G.WRAP))
    }

    private fun amountForm(c: LinearLayout, title: String, info: String, btn: String, action: Int, enabled: Boolean) {
        c.addView(t(title, 13f, INK, true))
        c.addView(t(info, 9.5f, SUB))
        if (!enabled) return
        val amount = field("Amount (₹)", true, 10)
        c.addView(amount, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
        c.addView(primary(btn) {
            val a = amount.text.toString().trim()
            if ((a.toLongOrNull() ?: 0L) <= 0L) notice("Enter an amount", false)
            else { G.hideKeyboard(amount); send(action, a); amount.setText("") }
        }, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
    }

    private fun confirm(text: String, onYes: () -> Unit) = W.confirm(root, "Brevo Pay", text, "Pay", onYes)

    // ------------------------------------------------------------------ packets
    override fun onPacket(action: Int, json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { return }
        when (action) {
            1 -> { data = o; render() }
            2 -> {
                val ok = o.optInt("ok") == 1
                notice(o.optString("msg"), ok)
                if (ok) { screen = "home"; history = null; render(); send(29) }
            }
            3 -> { history = o.optJSONArray("items") ?: JSONArray(); if (screen == "home") renderHistory() }
        }
    }
}

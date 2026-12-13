package com.enrp.game.gui.endless

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.enrp.game.R
import com.enrp.game.gui.endless.G.onTap
import org.json.JSONObject

/**
 * Grand Bank. Opened at a bank window / ATM (/bank) and from the phone.
 *  server -> client 1: {"bank","cash","mode":0 window|1 atm|2 remote,"num","phone","phoneBal","house","houseCash",
 *                       "biz","org","orgBal","orgWithdraw":0/1,"fee":5}
 *  server -> client 2: {"ok","msg"}
 *  client -> server 20 deposit "amount", 21 withdraw "amount", 22 transfer "id_or_name|amount",
 *                   23 phone top-up "amount", 24 house account top-up "amount",
 *                   25 org donate "amount", 26 org withdraw "amount"
 */
class BankPanel : GlassPanel(shellTitle = "Bank") {

    private var data = JSONObject()
    private var page = 0
    private lateinit var content: FrameLayout
    private val navItems = ArrayList<View>()

    override fun build(root: FrameLayout) {
        val wrap = G.vbox().apply { isClickable = true }
        val w = (hostW * 0.92f).toInt()
        root.addView(wrap, G.flp(w, G.MATCH, Gravity.CENTER_HORIZONTAL).apply { topMargin = G.u(10f); bottomMargin = G.u(10f) })

        // header bar
        val header = FrameLayout(ctx).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.parseColor("#E61FA65A"), Color.parseColor("#E61487D9"))).apply { cornerRadius = G.uf(12f) }
            setPadding(G.u(16f), G.u(8f), G.u(12f), G.u(8f))
        }
        val logo = G.hbox()
        logo.addView(G.title("E", 26f))
        logo.addView(G.vbox().apply {
            addView(G.text("BANK", 8f, bold = true).apply { background = G.rect(Color.WHITE, 2f); setTextColor(Color.parseColor("#1FA65A")); setPadding(G.u(4f), 0, G.u(4f), 0) })
            addView(G.title("BREVO", 14f))
        }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(6f) })
        header.addView(logo, G.flp(G.WRAP, G.WRAP, Gravity.START or Gravity.CENTER_VERTICAL))
        header.addView(G.circleButton(R.drawable.eui_close, 30f, Color.parseColor("#33000000")) { close() },
            G.flp(G.u(30f), G.u(30f), Gravity.END or Gravity.CENTER_VERTICAL))
        wrap.addView(header, G.lp(G.MATCH, G.WRAP))

        val body = G.hbox(Gravity.TOP)
        wrap.addView(body, G.lp(G.MATCH, 0, 1f).apply { topMargin = G.u(8f) })

        // navigation
        val nav = G.vbox().apply { background = G.glass(12f); setPadding(G.u(8f), G.u(8f), G.u(8f), G.u(8f)) }
        listOf(R.drawable.eui_wallet to "Main", R.drawable.eui_phone to "Mobile Service", R.drawable.eui_home to "Real Estate",
            R.drawable.eui_org to "Organization").forEachIndexed { i, (ic, label) ->
            val item = G.hbox().apply {
                setPadding(G.u(10f), G.u(9f), G.u(10f), G.u(9f))
                addView(G.icon(ic, 18f))
                addView(G.text(label, 12f), G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(10f) })
            }.onTap { show(i) }
            navItems.add(item)
            nav.addView(item, G.lp(G.MATCH, G.WRAP).apply { bottomMargin = G.u(4f) })
        }
        body.addView(nav, G.lp(0, G.WRAP, 0.36f))

        content = FrameLayout(ctx).apply { background = G.glass(12f); setPadding(G.u(10f), G.u(10f), G.u(10f), G.u(10f)) }
        body.addView(content, G.lp(0, G.MATCH, 0.64f).apply { leftMargin = G.u(8f) })
        show(0)
    }

    private fun show(p: Int) {
        page = p
        navItems.forEachIndexed { i, v -> v.background = if (i == p) G.rect(Color.parseColor("#40FFFFFF"), 8f) else null }
        content.removeAllViews()
        val col = G.vbox()
        content.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(col) })
        when (p) {
            0 -> pageMain(col)
            1 -> pagePhone(col)
            2 -> pageEstate(col)
            3 -> pageOrg(col)
        }
    }

    private fun card(title: String, value: String, fill: Int, sub: List<String> = emptyList()) = G.vbox().apply {
        background = G.rect(fill, 10f)
        setPadding(G.u(12f), G.u(10f), G.u(12f), G.u(10f))
        addView(G.text(title, 12f))
        addView(G.text(value, 20f, bold = true), G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(6f) })
        sub.forEach { addView(G.text(android.text.Html.fromHtml(it), 9.5f, GlassColors.TEXT_DIM), G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(5f) }) }
    }

    private fun mode() = data.optInt("mode", 2)

    private fun pageMain(col: LinearLayout) {
        val cards = G.hbox(Gravity.TOP)
        val fee = data.optInt("fee", 5)
        cards.addView(card("Bank Account", "${G.inr(data.optLong("bank"))}", Color.parseColor("#E625A244"),
            listOf("Cash Withdrawal/Deposit (ATMs) - <b>$fee%</b>", "Transfers to Another Card - <b>0.5%</b>")), G.lp(0, G.WRAP, 1f))
        cards.addView(card("Cash", "${G.inr(data.optLong("cash"))}", Color.parseColor("#59FFFFFF")),
            G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(8f) })
        col.addView(cards)
        if (mode() != 2) {
            col.addView(amountForm("Deposit cash to the account", "Deposit", 20), G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
            col.addView(amountForm("Withdraw cash from the account", "Withdraw", 21), G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
        } else {
            col.addView(G.text("Cash deposit and withdrawal are available at a bank window or an ATM.", 10f, GlassColors.TEXT_DIM),
                G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
        }
        // fund transfer
        val tr = G.vbox().apply { background = G.tile(8f); setPadding(G.u(10f), G.u(8f), G.u(10f), G.u(10f)) }
        tr.addView(G.text("Fund Transfer", 12f, bold = true))
        val target = G.input("Player ID or Name_Surname", maxLen = 24)
        val amount = G.input("Amount", numeric = true, maxLen = 10)
        val row = G.hbox()
        row.addView(target, G.lp(0, G.WRAP, 1.3f))
        row.addView(amount, G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(6f) })
        tr.addView(row, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(6f) })
        tr.addView(G.button("Fund Transfer", Color.WHITE, Color.parseColor("#1B1B1B")) {
            val t = G.clean(target.text.toString()); val a = amount.text.toString().trim()
            if (t.isEmpty() || a.isEmpty()) notice("Enter the receiver and the amount", false)
            else { G.hideKeyboard(amount); send(22, "$t|$a") }
        }, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
        col.addView(tr, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
        if (mode() != 2) col.addView(G.button("Other services (card accounts, business, products)", Color.TRANSPARENT, outline = true) {
            send(27)
        }, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
    }

    private fun pagePhone(col: LinearLayout) {
        val num = data.optInt("phone")
        col.addView(card("Phone number", if (num > 0) num.toString() else "No phone", Color.parseColor("#59FFFFFF")))
        col.addView(card("Mobile balance", "${G.inr(data.optLong("phoneBal"))}", Color.parseColor("#E62C7BE5")),
            G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
        if (num > 0) col.addView(amountForm("Top up the mobile balance from the bank account", "Top up", 23),
            G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
    }

    private fun pageEstate(col: LinearLayout) {
        val house = data.optInt("house", -1)
        col.addView(card("House", if (house >= 0) "#$house" else "No house", Color.parseColor("#59FFFFFF")))
        if (house >= 0) {
            col.addView(card("House account (taxes)", "${G.inr(data.optLong("houseCash"))}", Color.parseColor("#E6C77A1F")),
                G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
            col.addView(amountForm("Top up the house account from the bank", "Top up", 24), G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
        }
        col.addView(card("Business", data.optString("biz", "-").ifEmpty { "-" }, Color.parseColor("#59FFFFFF")),
            G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
    }

    private fun pageOrg(col: LinearLayout) {
        val org = data.optString("org", "")
        if (org.isEmpty()) {
            col.addView(G.text("You are not a member of an organization.", 12f, GlassColors.TEXT_DIM))
            return
        }
        col.addView(card("Faction Balance — $org", "${G.inr(data.optLong("orgBal"))}", Color.parseColor("#E6496B1F")))
        col.addView(amountForm("Donate from your bank account to the organization treasury", "Donate", 25),
            G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
        if (data.optInt("orgWithdraw") == 1)
            col.addView(amountForm("Withdraw from the treasury to your bank account", "Withdraw", 26),
                G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
    }

    private fun amountForm(label: String, btn: String, action: Int): View {
        val box = G.vbox().apply { background = G.tile(8f); setPadding(G.u(10f), G.u(8f), G.u(10f), G.u(10f)) }
        box.addView(G.text(label, 10.5f, GlassColors.TEXT_DIM))
        val row = G.hbox()
        val amount: EditText = G.input("Amount", numeric = true, maxLen = 10)
        row.addView(amount, G.lp(0, G.WRAP, 1f))
        row.addView(G.button(btn, GlassColors.YELLOW_BTN, Color.parseColor("#2A1A00")) {
            val a = amount.text.toString().trim()
            if (a.isEmpty() || (a.toLongOrNull() ?: 0L) <= 0L) notice("Enter an amount", false)
            else { G.hideKeyboard(amount); send(action, a); amount.setText("") }
        }, G.lp(G.u(95f), G.WRAP).apply { leftMargin = G.u(8f) })
        box.addView(row, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(6f) })
        return box
    }

    override fun onPacket(action: Int, json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { return }
        when (action) {
            1 -> { data = o; show(page) }
            2 -> notice(o.optString("msg"), o.optInt("ok") == 1)
        }
    }
}

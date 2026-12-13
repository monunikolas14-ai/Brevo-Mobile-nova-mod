package com.enrp.game.gui.endless

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.enrp.game.NewUiList
import com.enrp.game.R
import com.enrp.game.UiPanel
import com.enrp.game.core.Samp
import com.enrp.game.gui.NativeGui
import com.enrp.game.gui.endless.G.onTap
import org.json.JSONArray
import org.json.JSONObject

/**
 * BREVO MOBILE RP: organisation menu (Player Menu > FACTION). UI 111 over packet 254.
 *  server -> client 1 data, 2 {"ok","msg"}, 3 {"msg"} (not in an organisation)
 *  client -> server 10 "" refresh, 11 "act|a|b"
 */
class FactionMenu : UiPanel {

    companion object {
        const val UI = 111
        const val P_INVITE = 1; const val P_RANKS = 2; const val P_FIRE = 4; const val P_WARN = 8
        const val P_ANNOUNCE = 16; const val P_WITHDRAW = 32; const val P_WAREHOUSE = 64
        /** ask the server for the menu (from the Player Menu tile) */
        fun request() { try { NativeGui.nativeSendPacket(UI, 10, "") } catch (e: Throwable) { } }
        private val PERMS = listOf(
            Triple(P_INVITE, "Invite players", "Send organisation invitations"),
            Triple(P_FIRE, "Remove members", "Remove members below your rank"),
            Triple(P_RANKS, "Change member ranks", "Promote or demote members below your rank"),
            Triple(P_WARN, "Issue / remove warnings", "Give and remove member warnings (3 = removed)"),
            Triple(P_ANNOUNCE, "Announcements", "Send messages to the whole organisation"),
            Triple(P_WAREHOUSE, "Open / close warehouse", "Lock the weapons warehouse for everyone"),
            Triple(P_WITHDRAW, "Withdraw funds", "Take money from the organisation account"),
        )
    }

    // ---------------------------------------------------------------- state
    private val act = Samp.activity
    private var root: FrameLayout? = null
    private var data = JSONObject()
    private var tab = 0
    private var memberFilter = 0
    private var search = ""
    private var openMember = -1
    private var selRank = 10
    private var content: LinearLayout? = null
    private var header: LinearLayout? = null
    private val tabViews = ArrayList<View>()
    private var sw = 0
    private var sh = 0

    private val GOLD = c("#F5C542")
    private val ORANGE = c("#F07A3A")
    private val CARD = c("#2A2117")
    private val TXT_DIM = c("#B3FFFFFF")

    private fun c(s: String) = Color.parseColor(s)
    private fun px(f: Float) = (sh * f).toInt()
    private fun pxf(f: Float) = sh * f
    private fun accent(): Int = try { c(data.optString("c", "#F5B342")) } catch (e: Exception) { GOLD }

    init {
        val dm = act.resources.displayMetrics
        sw = maxOf(dm.widthPixels, dm.heightPixels); sh = minOf(dm.widthPixels, dm.heightPixels)
    }

    // ---------------------------------------------------------------- UiPanel
    override fun receivePacket(actionId: Int, json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { JSONObject() }
        when (actionId) {
            1 -> { data = o; ensureRoot(); render() }
            2 -> G.toast(o.optString("msg"))
            3 -> { ensureRoot(); showEmpty(o.optString("msg", "You are not in any organisation")) }
        }
    }

    override fun destroy() {
        val r = root ?: return
        root = null
        (r.parent as? ViewGroup)?.removeView(r)
    }

    override fun toggle(show: Boolean) { root?.visibility = if (show) View.VISIBLE else View.GONE }

    private fun close() {
        NewUiList.forget(this)
        val r = root ?: return
        root = null
        r.animate().alpha(0f).setDuration(120).withEndAction { (r.parent as? ViewGroup)?.removeView(r) }.start()
    }

    private fun send(action: String) { try { NativeGui.nativeSendPacket(UI, 11, action) } catch (e: Throwable) { } }

    // ---------------------------------------------------------------- helpers
    private fun tv(s: String, size: Float, color: Int = Color.WHITE, font: Int = 1) = TextView(act).apply {
        text = s; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_PX, pxf(size)); includeFontPadding = false
        typeface = when (font) { 0 -> G.fontRegular; 2 -> G.fontTitle; else -> G.fontBold }
    }
    private fun icon(res: Int, color: Int, size: Float) = ImageView(act).apply { setImageResource(res); setColorFilter(color) } to px(size)
    private fun addIcon(parent: LinearLayout, res: Int, color: Int, size: Float, marginEnd: Float = 0f) {
        parent.addView(ImageView(act).apply { setImageResource(res); setColorFilter(color) }, LinearLayout.LayoutParams(px(size), px(size)).apply { rightMargin = px(marginEnd) })
    }
    private fun round(fill: Int, r: Float, stroke: Int = 0, sw: Float = 0.0025f) = GradientDrawable().apply {
        setColor(fill); cornerRadius = pxf(r); if (stroke != 0) setStroke(maxOf(1, px(sw)), stroke)
    }
    private fun grad(r: Float = 0.016f) = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(c("#F7C95C"), c("#F2A040"), c("#E8613A"))).apply { cornerRadius = pxf(r) }
    private fun card() = LinearLayout(act).apply {
        orientation = LinearLayout.VERTICAL
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c("#332818"), c("#221A10"))).apply {
            cornerRadius = pxf(0.022f); setStroke(maxOf(1, px(0.002f)), c("#33F5C542"))
        }
        setPadding(px(0.035f), px(0.03f), px(0.035f), px(0.03f))
    }
    private fun button(label: String, iconRes: Int = 0, primary: Boolean = true, onClick: () -> Unit): View = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER
        background = if (primary) grad() else round(c("#22FFFFFF"), 0.016f, c("#55FFFFFF"))
        setPadding(px(0.03f), 0, px(0.03f), 0)
        if (iconRes != 0) addIcon(this, iconRes, if (primary) c("#2A1A08") else Color.WHITE, 0.04f, 0.016f)
        addView(tv(label, 0.03f, if (primary) c("#2A1A08") else Color.WHITE))
    }.onTap(onClick)
    private fun initials(n: String): String {
        val p = n.replace('_', ' ').trim().split(" ").filter { it.isNotEmpty() }
        return when { p.size >= 2 -> "${p[0][0]}${p[1][0]}"; p.isNotEmpty() -> p[0].take(2); else -> "?" }.uppercase()
    }
    private fun perm(bit: Int) = (data.optJSONObject("me")?.optInt("p") ?: 0) and bit != 0
    private fun myRank() = data.optJSONObject("me")?.optInt("r") ?: 1
    private fun isLeader() = data.optJSONObject("me")?.optInt("l") == 1
    private fun rankName(r: Int): String {
        val ranks = data.optJSONArray("ranks") ?: return "Rank $r"
        for (i in 0 until ranks.length()) { val o = ranks.getJSONObject(i); if (o.optInt("r") == r) return o.optString("n") }
        return "Rank $r"
    }
    private fun money(v: Int) = "$" + String.format("%,d", v)

    /** small in-panel input popup */
    private fun prompt(title: String, hint: String, numeric: Boolean, maxLen: Int = 90, onOk: (String) -> Unit) {
        val r = root ?: return
        val dim = FrameLayout(act).apply { setBackgroundColor(c("#99000000")); isClickable = true }
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL; background = round(c("#2E2418"), 0.02f, c("#66F5C542"))
            setPadding(px(0.04f), px(0.035f), px(0.04f), px(0.035f))
        }
        box.addView(tv(title, 0.036f, GOLD))
        val field = EditText(act).apply {
            this.hint = hint; setHintTextColor(c("#66FFFFFF")); setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, pxf(0.032f)); typeface = G.fontRegular
            background = round(c("#40000000"), 0.014f, c("#40FFFFFF")); setPadding(px(0.025f), px(0.02f), px(0.025f), px(0.02f))
            inputType = if (numeric) InputType.TYPE_CLASS_NUMBER else InputType.TYPE_CLASS_TEXT
            filters = arrayOf(android.text.InputFilter.LengthFilter(maxLen)); isSingleLine = true
        }
        box.addView(field, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.025f) })
        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.END }
        row.addView(button("CANCEL", 0, false) { G.hideKeyboard(field); r.removeView(dim) }, LinearLayout.LayoutParams(G.WRAP, px(0.085f)))
        row.addView(button("OK", 0, true) {
            val v = G.clean(field.text.toString()).replace("\"", "'")
            if (v.isEmpty()) return@button
            G.hideKeyboard(field); r.removeView(dim); onOk(v)
        }, LinearLayout.LayoutParams(G.WRAP, px(0.085f)).apply { leftMargin = px(0.02f) })
        box.addView(row, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.03f) })
        dim.addView(box, FrameLayout.LayoutParams((sw * 0.42f).toInt(), G.WRAP, Gravity.CENTER))
        r.addView(dim, FrameLayout.LayoutParams(G.MATCH, G.MATCH))
        field.requestFocus()
        try { (act.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager).showSoftInput(field, 0) } catch (e: Exception) { }
    }

    // ---------------------------------------------------------------- frame
    private fun ensureRoot() {
        if (root != null) return
        val r = FrameLayout(act).apply { setBackgroundColor(c("#B3000000")); isClickable = true; isFocusable = true; alpha = 0f }
        root = r
        act.findViewById<FrameLayout>(R.id.ui_layout)?.addView(r, FrameLayout.LayoutParams(G.MATCH, G.MATCH))
        r.animate().alpha(1f).setDuration(160).start()
    }

    private fun showEmpty(msg: String) {
        val r = root ?: return
        r.removeAllViews()
        val box = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = round(c("#F21E1710"), 0.03f, c("#66F5C542")); setPadding(px(0.07f), px(0.06f), px(0.07f), px(0.06f))
        }
        box.addView(ImageView(act).apply { setImageResource(R.drawable.nova_fm_shield); setColorFilter(c("#55F5C542")) }, LinearLayout.LayoutParams(px(0.16f), px(0.16f)))
        box.addView(tv(msg.uppercase(), 0.05f, Color.WHITE, 2).apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.03f) })
        box.addView(tv("Ask a leader to invite you, then open this menu again.", 0.028f, TXT_DIM, 0).apply { gravity = Gravity.CENTER },
            LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.015f) })
        box.addView(button("CLOSE", 0, true) { close() }, LinearLayout.LayoutParams(px(0.3f), px(0.09f)).apply { topMargin = px(0.04f) })
        r.addView(box, FrameLayout.LayoutParams(G.WRAP, G.WRAP, Gravity.CENTER))
    }

    private fun render() {
        val r = root ?: return
        r.removeAllViews(); tabViews.clear()
        val panel = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c("#FA2A2014"), c("#FA17110B"))).apply {
                cornerRadius = pxf(0.03f); setStroke(maxOf(1, px(0.0025f)), c("#66F5C542"))
            }
            isClickable = true
        }
        r.addView(panel, FrameLayout.LayoutParams(G.MATCH, G.MATCH).apply {
            leftMargin = (sw * 0.06f).toInt(); rightMargin = (sw * 0.012f).toInt(); topMargin = px(0.025f); bottomMargin = px(0.025f)
        })
        // header
        val head = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(0.04f), px(0.03f), px(0.03f), px(0.025f)) }
        header = head
        buildHeader(head)
        panel.addView(head, LinearLayout.LayoutParams(G.MATCH, G.WRAP))
        panel.addView(View(act).apply { setBackgroundColor(c("#26F5C542")) }, LinearLayout.LayoutParams(G.MATCH, maxOf(1, px(0.002f))))
        // body
        val body = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        val side = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL; setPadding(px(0.03f), px(0.03f), px(0.025f), px(0.02f)) }
        val tabs = listOf("HOME" to R.drawable.nova_fm_home, "MEMBERS" to R.drawable.nova_fm_group, "RANKS" to R.drawable.nova_fm_layers,
            "ANNOUNCE" to R.drawable.nova_fm_announce, "FUNDS" to R.drawable.nova_fm_wallet, "STATS" to R.drawable.nova_fm_stats, "LOG" to R.drawable.nova_fm_log)
        tabs.forEachIndexed { i, (name, ic) ->
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(px(0.03f), 0, px(0.02f), 0)
                addIcon(this, ic, c("#E6FFFFFF"), 0.048f, 0.03f)
                addView(tv(name, 0.031f, c("#E6FFFFFF")).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(0, G.WRAP, 1f))
                addView(View(act).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(GOLD) }; tag = "dot" }, LinearLayout.LayoutParams(px(0.014f), px(0.014f)))
            }.onTap { tab = i; openMember = -1; paintTabs(); renderContent() }
            tabViews.add(row)
            side.addView(row, LinearLayout.LayoutParams(G.MATCH, 0, 1f).apply { bottomMargin = px(0.01f) })
        }
        body.addView(side, LinearLayout.LayoutParams((sw * 0.16f).toInt(), G.MATCH))
        body.addView(View(act).apply { setBackgroundColor(c("#1AF5C542")) }, LinearLayout.LayoutParams(maxOf(1, px(0.002f)), G.MATCH))
        val cont = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        content = cont
        body.addView(ScrollView(act).apply {
            isVerticalScrollBarEnabled = false; setPadding(px(0.035f), px(0.03f), px(0.035f), px(0.03f)); clipToPadding = false
            addView(cont)
        }, LinearLayout.LayoutParams(0, G.MATCH, 1f))
        panel.addView(body, LinearLayout.LayoutParams(G.MATCH, 0, 1f))
        paintTabs(); renderContent()
    }

    private fun paintTabs() {
        tabViews.forEachIndexed { k, v ->
            val sel = k == tab
            v.background = if (sel) GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(c("#553D2A12"), c("#334A3218"))).apply {
                cornerRadius = pxf(0.022f); setStroke(maxOf(1, px(0.003f)), c("#B3F5C542"))
            } else null
            v.findViewWithTag<View>("dot")?.visibility = if (sel) View.VISIBLE else View.INVISIBLE
        }
    }

    private fun buildHeader(head: LinearLayout) {
        val name = data.optString("n").uppercase()
        val badge = FrameLayout(act)
        badge.addView(ImageView(act).apply { setImageResource(R.drawable.nova_fm_shield); setColorFilter(GOLD) }, FrameLayout.LayoutParams(G.MATCH, G.MATCH))
        badge.addView(tv(initials(data.optString("n")), 0.04f, c("#2A1A08"), 2).apply { gravity = Gravity.CENTER }, FrameLayout.LayoutParams(G.MATCH, G.MATCH))
        head.addView(badge, LinearLayout.LayoutParams(px(0.11f), px(0.12f)))
        val titles = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        titles.addView(tv(name, 0.062f, Color.WHITE, 2).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        val role = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (isLeader()) addIcon(role, R.drawable.nova_fm_crown, GOLD, 0.035f, 0.012f)
        role.addView(tv(if (isLeader()) "LEADER" else rankName(myRank()).uppercase(), 0.028f, GOLD))
        titles.addView(role, LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.01f) })
        head.addView(titles, LinearLayout.LayoutParams(0, G.WRAP, 1f).apply { leftMargin = px(0.03f) })
        // funds pill
        val fund = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = round(c("#33F5C542"), 0.03f, c("#80F5C542")); setPadding(px(0.025f), 0, px(0.03f), 0)
            addIcon(this, R.drawable.nova_pm_money, GOLD, 0.04f, 0.015f)
            addView(tv(money(data.optInt("b")), 0.038f, GOLD, 2))
        }.onTap { tab = 4; paintTabs(); renderContent() }
        head.addView(fund, LinearLayout.LayoutParams(G.WRAP, px(0.095f)))
        // duty pill
        val on = data.optJSONObject("me")?.optInt("d") == 1
        val duty = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = round(if (on) c("#3326C281") else c("#22FFFFFF"), 0.05f, if (on) c("#9926C281") else c("#33FFFFFF")); setPadding(px(0.012f), 0, px(0.03f), 0)
            addView(FrameLayout(act).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (on) c("#26C281") else c("#55FFFFFF")) }
                addView(ImageView(act).apply { setImageResource(R.drawable.nova_fm_power); setColorFilter(Color.WHITE) }, FrameLayout.LayoutParams(px(0.035f), px(0.035f), Gravity.CENTER))
            }, LinearLayout.LayoutParams(px(0.065f), px(0.065f)).apply { rightMargin = px(0.018f) })
            addView(tv(if (on) "ON DUTY" else "OFF DUTY", 0.028f, if (on) c("#7CF0B4") else c("#CCFFFFFF")))
        }.onTap { send("duty") }
        head.addView(duty, LinearLayout.LayoutParams(G.WRAP, px(0.095f)).apply { leftMargin = px(0.02f) })
        val closeB = FrameLayout(act).apply {
            background = round(c("#22FFFFFF"), 0.06f, c("#33FFFFFF"))
            addView(ImageView(act).apply { setImageResource(R.drawable.nova_pm_close); setColorFilter(Color.WHITE) }, FrameLayout.LayoutParams(px(0.045f), px(0.045f), Gravity.CENTER))
        }.onTap { close() }
        head.addView(closeB, LinearLayout.LayoutParams(px(0.095f), px(0.095f)).apply { leftMargin = px(0.02f) })
    }

    private fun renderContent() {
        val cont = content ?: return
        cont.removeAllViews()
        when (tab) {
            0 -> tabHome(cont); 1 -> tabMembers(cont); 2 -> tabRanks(cont); 3 -> tabAnnounce(cont)
            4 -> tabFunds(cont); 5 -> tabStats(cont); else -> tabLog(cont)
        }
    }

    private fun members(): JSONArray = data.optJSONArray("m") ?: JSONArray()

    // ---------------------------------------------------------------- HOME
    private fun tabHome(cont: LinearLayout) {
        val hero = card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        hero.addView(ImageView(act).apply { setImageResource(R.drawable.nova_fm_rank) }, LinearLayout.LayoutParams(px(0.2f), px(0.22f)))
        val info = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        info.addView(tv(if (isLeader()) "LEADER" else "RANK ${myRank()} OF 10", 0.028f, GOLD))
        info.addView(tv(rankName(myRank()).uppercase(), 0.07f, Color.WHITE, 2).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
            LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.008f) })
        val bar = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        for (i in 1..10) bar.addView(View(act).apply {
            background = if (i <= myRank()) grad(0.01f) else round(c("#22FFFFFF"), 0.01f)
        }, LinearLayout.LayoutParams(0, px(0.016f), 1f).apply { if (i > 1) leftMargin = px(0.01f) })
        info.addView(bar, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.02f) })
        info.addView(tv(if (isLeader()) "Highest rank of the organisation" else "Your position in the organisation", 0.026f, TXT_DIM, 0),
            LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.015f) })
        hero.addView(info, LinearLayout.LayoutParams(0, G.WRAP, 1f).apply { leftMargin = px(0.035f); rightMargin = px(0.03f) })
        val on = data.optJSONObject("me")?.optInt("d") == 1
        hero.addView(button(if (on) "END SHIFT" else "START SHIFT", R.drawable.nova_fm_power, !on) { send("duty") }, LinearLayout.LayoutParams(G.WRAP, px(0.1f)))
        cont.addView(hero, LinearLayout.LayoutParams(G.MATCH, G.WRAP))

        val stats = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        val wh = data.optInt("wh") == 1
        listOf(
            Triple(R.drawable.nova_pm_money, "FUNDS", money(data.optInt("b"))) to GOLD,
            Triple(R.drawable.nova_fm_group, "MEMBERS", data.optInt("total").toString()) to c("#6FA0FF"),
            Triple(R.drawable.nova_fm_pulse, "ONLINE", data.optInt("online").toString()) to c("#4FD68F"),
            Triple(R.drawable.nova_fm_shield, "WAREHOUSE", if (wh) "Closed" else "Open") to (if (wh) c("#FF6B6B") else c("#4FD68F"))
        ).forEachIndexed { i, (t, col) ->
            val cardV = card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(0.025f), px(0.025f), px(0.02f), px(0.025f)) }
            cardV.addView(FrameLayout(act).apply {
                background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.argb(40, Color.red(col), Color.green(col), Color.blue(col))); setStroke(maxOf(1, px(0.003f)), col) }
                addView(ImageView(act).apply { setImageResource(t.first); setColorFilter(col) }, FrameLayout.LayoutParams(px(0.042f), px(0.042f), Gravity.CENTER))
            }, LinearLayout.LayoutParams(px(0.085f), px(0.085f)))
            cardV.addView(LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv(t.second, 0.022f, TXT_DIM))
                addView(tv(t.third, 0.048f, Color.WHITE, 2).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            }, LinearLayout.LayoutParams(0, G.WRAP, 1f).apply { leftMargin = px(0.02f) })
            if (i == 3 && perm(P_WAREHOUSE)) cardV.onTap { send("ware") }
            stats.addView(cardV, LinearLayout.LayoutParams(0, G.WRAP, 1f).apply { if (i > 0) leftMargin = px(0.02f) })
        }
        cont.addView(stats, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.025f) })

        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        val about = card()
        about.addView(sectionTitle(R.drawable.nova_fm_info, "ABOUT"))
        val ab = data.optString("about")
        about.addView(tv(if (ab.isEmpty()) "No description yet." else ab, 0.03f, if (ab.isEmpty()) c("#80FFFFFF") else Color.WHITE, 0),
            LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.025f) })
        if (isLeader()) about.addView(tv("EDIT", 0.026f, GOLD).apply { setPadding(0, px(0.02f), 0, 0) }.onTap {
            prompt("About the organisation", "Description", false) { send("about|0|$it") }
        })
        row.addView(about, LinearLayout.LayoutParams(0, G.WRAP, 1f))
        val onl = card()
        val ms = members()
        val online = (0 until ms.length()).map { ms.getJSONObject(it) }.filter { it.optInt("on") == 1 }
        onl.addView(sectionTitle(R.drawable.nova_fm_group, "ONLINE NOW", online.size.toString()))
        online.take(5).forEach { m ->
            onl.addView(memberLine(m), LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.02f) })
        }
        row.addView(onl, LinearLayout.LayoutParams(0, G.WRAP, 1.2f).apply { leftMargin = px(0.02f) })
        cont.addView(row, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.025f) })
    }

    private fun sectionTitle(iconRes: Int, title: String, badge: String = ""): View = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(FrameLayout(act).apply {
            background = round(c("#33F5C542"), 0.014f, c("#66F5C542"))
            addView(ImageView(act).apply { setImageResource(iconRes); setColorFilter(GOLD) }, FrameLayout.LayoutParams(px(0.04f), px(0.04f), Gravity.CENTER))
        }, LinearLayout.LayoutParams(px(0.075f), px(0.075f)))
        addView(tv(title, 0.04f, Color.WHITE, 2), LinearLayout.LayoutParams(0, G.WRAP, 1f).apply { leftMargin = px(0.025f) })
        if (badge.isNotEmpty()) addView(tv(badge, 0.026f, c("#7CF0B4")).apply {
            gravity = Gravity.CENTER; background = round(c("#3326C281"), 0.012f, c("#8026C281")); setPadding(px(0.02f), px(0.008f), px(0.02f), px(0.008f))
        })
    }

    private fun avatar(name: String, online: Boolean, size: Float): View = FrameLayout(act).apply {
        addView(tv(initials(name), size * 0.36f, Color.WHITE, 2).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c("#C25262"), c("#7A2A3A"))).apply { shape = GradientDrawable.OVAL }
        }, FrameLayout.LayoutParams(px(size), px(size)))
        if (online) addView(View(act).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c("#4FD68F")); setStroke(maxOf(1, px(0.004f)), c("#17110B")) }
        }, FrameLayout.LayoutParams(px(size * 0.3f), px(size * 0.3f), Gravity.BOTTOM or Gravity.END))
    }

    private fun memberLine(m: JSONObject): View = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
        addView(avatar(m.optString("n"), m.optInt("on") == 1, 0.075f))
        addView(LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            addView(tv(m.optString("n"), 0.03f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
            addView(tv(rankName(m.optInt("r")), 0.025f, TXT_DIM, 0).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        }, LinearLayout.LayoutParams(0, G.WRAP, 1f).apply { leftMargin = px(0.02f) })
    }

    // ---------------------------------------------------------------- MEMBERS
    private fun tabMembers(cont: LinearLayout) {
        val top = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val searchBox = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            background = round(c("#40000000"), 0.02f, c("#40FFFFFF")); setPadding(px(0.025f), 0, px(0.02f), 0)
            addIcon(this, R.drawable.nova_fm_search, c("#99FFFFFF"), 0.04f, 0.018f)
            addView(tv(if (search.isEmpty()) "Search members" else search, 0.03f, if (search.isEmpty()) c("#66FFFFFF") else Color.WHITE, 0))
        }.onTap { prompt("Search members", "Name", false, 24) { search = it; renderContent() } }
        top.addView(searchBox, LinearLayout.LayoutParams(0, px(0.095f), 1f))
        val seg = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL; background = round(c("#40000000"), 0.02f, c("#33FFFFFF"))
            setPadding(px(0.008f), px(0.008f), px(0.008f), px(0.008f))
        }
        listOf("ALL", "ONLINE", "ON DUTY").forEachIndexed { i, s ->
            seg.addView(tv(s, 0.026f, if (i == memberFilter) c("#2A1A08") else Color.WHITE).apply {
                gravity = Gravity.CENTER; setPadding(px(0.022f), 0, px(0.022f), 0)
                background = if (i == memberFilter) grad(0.016f) else null
            }.onTap { memberFilter = i; renderContent() }, LinearLayout.LayoutParams(G.WRAP, G.MATCH))
        }
        top.addView(seg, LinearLayout.LayoutParams(G.WRAP, px(0.095f)).apply { leftMargin = px(0.02f) })
        if (perm(P_INVITE)) top.addView(button("INVITE", R.drawable.nova_fm_invite) {
            prompt("Invite a player", "Player ID", true, 4) { send("invite|$it") }
        }, LinearLayout.LayoutParams(G.WRAP, px(0.095f)).apply { leftMargin = px(0.02f) })
        top.addView(tv("${data.optInt("online")} / ${data.optInt("total")} online", 0.027f, TXT_DIM, 0), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { leftMargin = px(0.02f) })
        cont.addView(top, LinearLayout.LayoutParams(G.MATCH, G.WRAP))

        val ms = members()
        var shown = 0
        for (i in 0 until ms.length()) {
            val m = ms.getJSONObject(i)
            if (memberFilter == 1 && m.optInt("on") != 1) continue
            if (memberFilter == 2 && m.optInt("d") != 1) continue
            if (search.isNotEmpty() && !m.optString("n").contains(search, true)) continue
            cont.addView(memberCard(m), LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.022f) })
            shown++
        }
        if (shown == 0) cont.addView(tv("No members found.", 0.03f, c("#80FFFFFF"), 0), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.04f) })
    }

    private fun memberCard(m: JSONObject): View {
        val id = m.optInt("i")
        val me = data.optJSONObject("me")?.optInt("id") == id
        val open = openMember == id
        val r = m.optInt("r")
        val online = m.optInt("on") == 1
        val box = card().apply { if (open) background = round(c("#3A2E1A"), 0.022f, c("#B3F5C542"), 0.003f) }
        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        row.addView(avatar(m.optString("n"), online, 0.1f))
        val mid = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val nameRow = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        if (r >= 10) addIcon(nameRow, R.drawable.nova_fm_crown, GOLD, 0.035f, 0.012f)
        nameRow.addView(tv(m.optString("n"), 0.036f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
        if (me) nameRow.addView(tv("YOU", 0.022f, GOLD).apply {
            background = round(c("#33F5C542"), 0.012f, c("#80F5C542")); setPadding(px(0.015f), px(0.006f), px(0.015f), px(0.006f))
        }, LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { leftMargin = px(0.02f) })
        mid.addView(nameRow)
        val w = m.optInt("w")
        mid.addView(tv("${rankName(r)}  ·  rank $r" + (if (w > 0) "  ·  warnings $w/3" else ""), 0.027f, TXT_DIM, 0).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END },
            LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.008f) })
        row.addView(mid, LinearLayout.LayoutParams(0, G.WRAP, 1f).apply { leftMargin = px(0.025f) })
        val pill = if (online) (if (m.optInt("d") == 1) "ON DUTY" else "ONLINE") else "OFFLINE"
        val pc = if (online) c("#4FD68F") else c("#80FFFFFF")
        row.addView(tv(pill, 0.024f, pc).apply {
            gravity = Gravity.CENTER; setPadding(px(0.02f), px(0.01f), px(0.02f), px(0.01f))
            background = round(Color.argb(40, Color.red(pc), Color.green(pc), Color.blue(pc)), 0.02f, Color.argb(140, Color.red(pc), Color.green(pc), Color.blue(pc)))
        })
        row.addView(ImageView(act).apply { setImageResource(R.drawable.nova_fm_rank) }, LinearLayout.LayoutParams(px(0.07f), px(0.08f)).apply { leftMargin = px(0.02f) })
        box.addView(row)
        box.onTap { openMember = if (open) -1 else id; renderContent() }
        if (open) {
            box.addView(View(act).apply { setBackgroundColor(c("#26FFFFFF")) }, LinearLayout.LayoutParams(G.MATCH, maxOf(1, px(0.002f))).apply { topMargin = px(0.025f) })
            val canTouch = !me && r < myRank()
            val acts = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            var any = false
            fun addAct(label: String, ic: Int, primary: Boolean, cb: () -> Unit) {
                acts.addView(button(label, ic, primary, cb), LinearLayout.LayoutParams(G.WRAP, px(0.085f)).apply { if (acts.childCount > 0) leftMargin = px(0.015f) })
                any = true
            }
            if (canTouch) {
                if (perm(P_RANKS) && r + 1 < myRank()) addAct("PROMOTE", R.drawable.nova_fm_swap, true) { send("up|$id") }
                if (perm(P_RANKS) && r > 1) addAct("DEMOTE", R.drawable.nova_fm_swap, false) { send("down|$id") }
                if (perm(P_WARN)) addAct("WARN", R.drawable.nova_fm_warn, false) { prompt("Warning for ${m.optString("n")}", "Reason", false, 60) { send("warn|$id|$it") } }
                if (perm(P_WARN) && w > 0) addAct("REMOVE WARN", R.drawable.nova_fm_warn, false) { send("unwarn|$id") }
                if (perm(P_FIRE)) addAct("REMOVE", R.drawable.nova_fm_remove, false) { prompt("Remove ${m.optString("n")}", "Reason", false, 60) { send("fire|$id|$it") } }
            }
            if (!any) box.addView(tv("You cannot manage this member.", 0.03f, TXT_DIM, 0), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.025f) })
            else box.addView(android.widget.HorizontalScrollView(act).apply { isHorizontalScrollBarEnabled = false; addView(acts) },
                LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.025f) })
            if (!online) box.addView(tv("Last seen: ${m.optString("last")}", 0.025f, c("#80FFFFFF"), 0), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.018f) })
        }
        return box
    }

    // ---------------------------------------------------------------- RANKS
    private fun tabRanks(cont: LinearLayout) {
        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        val list = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val ms = members()
        val counts = IntArray(11)
        for (i in 0 until ms.length()) { val r = ms.getJSONObject(i).optInt("r"); if (r in 1..10) counts[r]++ }
        val ranks = data.optJSONArray("ranks") ?: JSONArray()
        for (k in ranks.length() - 1 downTo 0) {
            val o = ranks.getJSONObject(k); val r = o.optInt("r")
            val sel = r == selRank
            val item = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                background = if (sel) round(c("#3A2E1A"), 0.02f, c("#B3F5C542"), 0.003f) else round(c("#22FFFFFF"), 0.02f, c("#1AFFFFFF"))
                setPadding(px(0.02f), px(0.018f), px(0.02f), px(0.018f))
                addView(ImageView(act).apply { setImageResource(R.drawable.nova_fm_rank) }, LinearLayout.LayoutParams(px(0.075f), px(0.085f)))
                addView(LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(tv(o.optString("n"), 0.03f).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                    addView(tv("rank $r  ·  ${counts[r]} members", 0.024f, TXT_DIM, 0))
                }, LinearLayout.LayoutParams(0, G.WRAP, 1f).apply { leftMargin = px(0.02f) })
                if (r == 10) addView(tv("LEADER", 0.022f, GOLD).apply { background = round(c("#33F5C542"), 0.012f, c("#80F5C542")); setPadding(px(0.014f), px(0.006f), px(0.014f), px(0.006f)) })
            }.onTap { selRank = r; renderContent() }
            list.addView(item, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { bottomMargin = px(0.015f) })
        }
        row.addView(list, LinearLayout.LayoutParams(0, G.WRAP, 1f))

        // detail
        var sel: JSONObject? = null
        for (k in 0 until ranks.length()) if (ranks.getJSONObject(k).optInt("r") == selRank) sel = ranks.getJSONObject(k)
        val d = card()
        val s = sel
        if (s != null) {
            val hd = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
            hd.addView(ImageView(act).apply { setImageResource(R.drawable.nova_fm_rank) }, LinearLayout.LayoutParams(px(0.13f), px(0.15f)))
            hd.addView(LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                addView(tv(s.optString("n"), 0.048f, Color.WHITE, 2).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END })
                addView(tv("Rank $selRank  ·  ${counts[selRank]} members", 0.027f, TXT_DIM, 0))
            }, LinearLayout.LayoutParams(0, G.WRAP, 1f).apply { leftMargin = px(0.025f) })
            d.addView(hd)
            if (isLeader()) {
                d.addView(tv("NAME", 0.024f, GOLD), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.03f) })
                d.addView(LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = round(c("#40000000"), 0.018f, c("#40FFFFFF")); setPadding(px(0.025f), px(0.022f), px(0.025f), px(0.022f))
                    addView(tv(s.optString("n"), 0.03f), LinearLayout.LayoutParams(0, G.WRAP, 1f))
                    addView(tv("EDIT", 0.024f, GOLD))
                }.onTap { prompt("Rank $selRank name", "Name", false, 30) { send("rname|$selRank|$it") } },
                    LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.012f) })
            }
            d.addView(tv("RANK ACTIONS", 0.026f, GOLD), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.035f) })
            val bits = s.optInt("p")
            val editable = isLeader() && selRank < 10
            PERMS.forEach { (bit, title, desc) ->
                val on = bits and bit != 0
                val line = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                    background = round(c("#22F5C542"), 0.02f, c("#33F5C542")); setPadding(px(0.022f), px(0.02f), px(0.022f), px(0.02f))
                }
                line.addView(LinearLayout(act).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(tv(title, 0.03f))
                    addView(tv(desc, 0.024f, TXT_DIM, 0))
                }, LinearLayout.LayoutParams(0, G.WRAP, 1f))
                val w = px(0.12f); val h = px(0.065f)
                val track = FrameLayout(act).apply {
                    background = if (on) grad(0.04f) else round(c("#33FFFFFF"), 0.04f)
                    alpha = if (editable) 1f else 0.6f
                    addView(View(act).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(if (on) c("#1A130B") else Color.WHITE) } },
                        FrameLayout.LayoutParams(h - px(0.012f), h - px(0.012f), Gravity.CENTER_VERTICAL or (if (on) Gravity.END else Gravity.START)).apply { leftMargin = px(0.006f); rightMargin = px(0.006f) })
                }
                if (editable) track.onTap { send("perm|$selRank|${bits xor bit}") }
                line.addView(track, LinearLayout.LayoutParams(w, h))
                d.addView(line, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.015f) })
            }
            if (!isLeader()) d.addView(tv("Only the leader can change rank access.", 0.025f, c("#80FFFFFF"), 0), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.02f) })
            else if (selRank == 10) d.addView(tv("The leader always has every access.", 0.025f, c("#80FFFFFF"), 0), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.02f) })
        }
        row.addView(d, LinearLayout.LayoutParams(0, G.WRAP, 1.6f).apply { leftMargin = px(0.025f) })
        cont.addView(row, LinearLayout.LayoutParams(G.MATCH, G.WRAP))
    }

    // ---------------------------------------------------------------- ANNOUNCE / FUNDS / STATS / LOG
    private fun tabAnnounce(cont: LinearLayout) {
        val c1 = card()
        c1.addView(sectionTitle(R.drawable.nova_fm_announce, "ANNOUNCEMENT"))
        if (perm(P_ANNOUNCE)) {
            c1.addView(tv("Your message goes to every online member of the organisation.", 0.028f, TXT_DIM, 0), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.02f) })
            c1.addView(button("WRITE ANNOUNCEMENT", R.drawable.nova_fm_announce) { prompt("Announcement", "Message", false, 90) { send("announce|0|$it") } },
                LinearLayout.LayoutParams(G.MATCH, px(0.1f)).apply { topMargin = px(0.03f) })
        } else c1.addView(tv("You don't have access to announcements.", 0.028f, TXT_DIM, 0), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.02f) })
        cont.addView(c1, LinearLayout.LayoutParams(G.MATCH, G.WRAP))
        val c2 = card()
        c2.addView(sectionTitle(R.drawable.nova_fm_shield, "WAREHOUSE", if (data.optInt("wh") == 1) "CLOSED" else "OPEN"))
        val mats = data.optInt("whm", -1)
        c2.addView(tv(if (mats >= 0) "Materials in stock: $mats" else "Weapons warehouse of the organisation", 0.028f, TXT_DIM, 0), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.02f) })
        if (perm(P_WAREHOUSE)) c2.addView(button(if (data.optInt("wh") == 1) "OPEN WAREHOUSE" else "CLOSE WAREHOUSE", R.drawable.nova_fm_shield, data.optInt("wh") == 1) { send("ware") },
            LinearLayout.LayoutParams(G.MATCH, px(0.1f)).apply { topMargin = px(0.03f) })
        cont.addView(c2, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.025f) })
    }

    private fun tabFunds(cont: LinearLayout) {
        val hero = card().apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        hero.addView(FrameLayout(act).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c("#F7C95C"), c("#E8613A"))).apply { shape = GradientDrawable.OVAL }
            addView(ImageView(act).apply { setImageResource(R.drawable.nova_pm_money); setColorFilter(c("#2A1A08")) }, FrameLayout.LayoutParams(px(0.1f), px(0.1f), Gravity.CENTER))
        }, LinearLayout.LayoutParams(px(0.17f), px(0.17f)))
        hero.addView(LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            addView(tv("ORGANISATION ACCOUNT", 0.028f, GOLD))
            addView(tv(money(data.optInt("b")), 0.1f, Color.WHITE, 2))
        }, LinearLayout.LayoutParams(0, G.WRAP, 1f).apply { leftMargin = px(0.04f) })
        cont.addView(hero, LinearLayout.LayoutParams(G.MATCH, G.WRAP))
        val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
        val dep = card()
        dep.addView(sectionTitle(R.drawable.nova_fm_invite, "DEPOSIT"))
        dep.addView(tv("Every member can put cash into the account.", 0.028f, TXT_DIM, 0), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.02f) })
        dep.addView(button("DEPOSIT", 0) { prompt("Deposit", "Amount", true, 9) { send("deposit|$it") } }, LinearLayout.LayoutParams(G.MATCH, px(0.1f)).apply { topMargin = px(0.03f) })
        row.addView(dep, LinearLayout.LayoutParams(0, G.WRAP, 1f))
        val wd = card()
        wd.addView(sectionTitle(R.drawable.nova_fm_wallet, "WITHDRAW"))
        if (perm(P_WITHDRAW)) {
            wd.addView(tv("Take money from the organisation account.", 0.028f, TXT_DIM, 0), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.02f) })
            wd.addView(button("WITHDRAW", 0) { prompt("Withdraw", "Amount", true, 9) { send("withdraw|$it") } }, LinearLayout.LayoutParams(G.MATCH, px(0.1f)).apply { topMargin = px(0.03f) })
        } else wd.addView(tv("Only the leader (or ranks with access) can withdraw.", 0.028f, TXT_DIM, 0), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.02f) })
        row.addView(wd, LinearLayout.LayoutParams(0, G.WRAP, 1f).apply { leftMargin = px(0.025f) })
        cont.addView(row, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.025f) })
    }

    private fun tabStats(cont: LinearLayout) {
        val ms = members()
        val counts = IntArray(11); var warns = 0
        for (i in 0 until ms.length()) { val m = ms.getJSONObject(i); val r = m.optInt("r"); if (r in 1..10) counts[r]++; warns += m.optInt("w") }
        val c1 = card()
        c1.addView(sectionTitle(R.drawable.nova_fm_stats, "ORGANISATION STATS"))
        listOf("Members" to data.optInt("total"), "Online now" to data.optInt("online"), "On duty" to data.optInt("duty"), "Active warnings" to warns).forEach { (k, v) ->
            c1.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(tv(k, 0.03f, TXT_DIM, 0), LinearLayout.LayoutParams(0, G.WRAP, 1f))
                addView(tv(v.toString(), 0.034f, Color.WHITE, 2))
            }, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.02f) })
        }
        cont.addView(c1, LinearLayout.LayoutParams(G.MATCH, G.WRAP))
        val c2 = card()
        c2.addView(sectionTitle(R.drawable.nova_fm_layers, "MEMBERS BY RANK"))
        val max = maxOf(1, counts.maxOrNull() ?: 1)
        for (r in 10 downTo 1) {
            c2.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(tv(rankName(r), 0.026f, TXT_DIM, 0).apply { maxLines = 1; ellipsize = TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(px(0.4f), G.WRAP))
                addView(FrameLayout(act).apply {
                    background = round(c("#1AFFFFFF"), 0.01f)
                    addView(View(act).apply { background = grad(0.01f) }, FrameLayout.LayoutParams(0, G.MATCH).apply { width = 0 })
                }.also { bar -> bar.post { (bar.getChildAt(0).layoutParams as FrameLayout.LayoutParams).width = bar.width * counts[r] / max; bar.getChildAt(0).requestLayout() } },
                    LinearLayout.LayoutParams(0, px(0.022f), 1f))
                addView(tv(counts[r].toString(), 0.026f), LinearLayout.LayoutParams(px(0.06f), G.WRAP).apply { leftMargin = px(0.02f) })
            }, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.016f) })
        }
        cont.addView(c2, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.025f) })
    }

    private fun tabLog(cont: LinearLayout) {
        val c1 = card()
        c1.addView(sectionTitle(R.drawable.nova_fm_log, "ACTIVITY LOG"))
        val log = data.optJSONArray("log") ?: JSONArray()
        if (log.length() == 0) c1.addView(tv("Nothing happened yet.", 0.028f, c("#80FFFFFF"), 0), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.02f) })
        for (i in 0 until log.length()) {
            c1.addView(tv(log.optString(i), 0.028f, Color.WHITE, 0), LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.018f) })
            c1.addView(View(act).apply { setBackgroundColor(c("#14FFFFFF")) }, LinearLayout.LayoutParams(G.MATCH, maxOf(1, px(0.0015f))).apply { topMargin = px(0.016f) })
        }
        cont.addView(c1, LinearLayout.LayoutParams(G.MATCH, G.WRAP))
    }
}

package com.enrp.game.gui.endless

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.enrp.game.R
import com.enrp.game.gui.endless.G.onTap
import org.json.JSONArray
import org.json.JSONObject

/**
 * Organization menu (+ leader Manage panel).
 *  server -> client 1: org data + members, 2: {"ok","msg"}, 3: vehicles, 4: manage (ranks + permissions)
 *  client -> server 10 refresh, 11 "act|pid|reason" (up/down/warn/unwarn/kick), 12 warehouse lock, 13 vehicles,
 *                   14 take vehicle "idx", 15 manage, 16 "rank|bits", 17 "rank|name", 18 announcement,
 *                   19 leave, 20 donate "amount", 21 withdraw "amount"
 */
class OrgMenu : GlassPanel(shellTitle = "Organization") {

    companion object {
        const val P_VEHICLES = 1; const val P_WAREHOUSE = 2; const val P_TREASURY = 4; const val P_INVITE = 8
        const val P_KICK = 16; const val P_RANKS = 32; const val P_WARNS = 64; const val P_ANNOUNCE = 128
        val PERM_LABELS = listOf(
            P_VEHICLES to "Organization vehicles", P_WAREHOUSE to "Warehouse access", P_TREASURY to "Treasury withdraw",
            P_INVITE to "Invite players", P_KICK to "Kick members", P_RANKS to "Promote / demote",
            P_WARNS to "Warnings", P_ANNOUNCE to "Announcements",
        )
        private val WEIGHTS = listOf(0.5f, 2.2f, 0.7f, 0.8f, 1.5f)
    }

    private var data = JSONObject()
    private var members = JSONArray()
    private var onlyOnline = false
    private var filter = ""
    private var selectedPid = -1

    private lateinit var orgName: TextView
    private lateinit var rankText: TextView
    private lateinit var balText: TextView
    private lateinit var wareText: TextView
    private lateinit var wareTile: LinearLayout
    private lateinit var manageTile: View
    private lateinit var list: LinearLayout
    private lateinit var onlineText: TextView
    private lateinit var totalText: TextView
    private lateinit var selName: TextView
    private lateinit var actions: LinearLayout
    private var closeVehicles: (() -> Unit)? = null
    private var closeManage: (() -> Unit)? = null
    private var manageBody: LinearLayout? = null

    override fun build(root: FrameLayout) {
        val page = G.vbox().apply { setPadding(G.u(16f), G.u(10f), G.u(16f), G.u(10f)); isClickable = true }
        root.addView(page, G.flp(G.MATCH, G.MATCH))

        // ---------- top bar
        val top = G.hbox()
        val titles = G.vbox()
        titles.addView(G.title("ORGANIZATION MENU:", 14f, GlassColors.TEXT_DIM))
        orgName = G.ellipsize(G.title("", 26f))
        titles.addView(orgName)
        top.addView(titles, G.lp(0, G.WRAP, 1f))

        top.addView(G.circleButton(R.drawable.eui_report, 38f, Color.parseColor("#80C77A1F")) {
            if (perm(P_ANNOUNCE)) W.prompt(root, "Announcement to the organization", "Text", maxLen = 90, okLabel = "Send") { send(18, it) }
            else notice("No permission", false)
        })
        val rankCard = G.hbox().apply {
            background = G.rect(Color.parseColor("#33000000"), 10f, Color.parseColor("#80FFFFFF"))
            setPadding(G.u(10f), G.u(5f), G.u(12f), G.u(5f))
            addView(G.icon(R.drawable.eui_tasks, 18f))
            addView(G.vbox().apply {
                addView(G.text("Your rank", 8f, GlassColors.TEXT_DIM))
                rankText = G.ellipsize(G.title("", 16f)); addView(rankText)
            }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(8f) })
        }
        top.addView(rankCard, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(8f) })
        val balCard = G.hbox().apply {
            background = G.rect(Color.parseColor("#4D1F7A33"), 10f, GlassColors.GREEN)
            setPadding(G.u(10f), G.u(5f), G.u(12f), G.u(5f))
            addView(G.icon(R.drawable.eui_wallet, 18f, GlassColors.GREEN))
            addView(G.vbox().apply {
                addView(G.text("Faction Balance", 8f, GlassColors.TEXT_DIM))
                balText = G.title("₹0", 18f, Color.parseColor("#FFB8FF5A")); addView(balText)
            }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(8f) })
        }.onTap { treasury(root) }
        top.addView(balCard, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(8f) })
        top.addView(G.text("Only members\ncurrently online", 8.5f, GlassColors.TEXT_DIM), G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(12f) })
        top.addView(W.Switch(false) { onlyOnline = it; renderList() }, LinearLayout.LayoutParams(G.u(42f), G.u(24f)).apply { leftMargin = G.u(6f) })
        top.addView(G.circleButton(R.drawable.eui_close, 38f) { close() }.apply { background = G.oval(Color.WHITE) ; (getChildAt(0) as ImageView).setColorFilter(Color.parseColor("#1C1A2E")) },
            LinearLayout.LayoutParams(G.u(38f), G.u(38f)).apply { leftMargin = G.u(12f) })
        page.addView(top, G.lp(G.MATCH, G.WRAP))

        // ---------- body
        val body = G.hbox(Gravity.TOP)
        page.addView(body, G.lp(G.MATCH, 0, 1f).apply { topMargin = G.u(10f) })

        val left = G.vbox()
        wareTile = G.vbox().apply {
            background = G.rect(Color.parseColor("#4DB0203A"), 10f, Color.parseColor("#80FF5A6E"))
            setPadding(G.u(12f), G.u(10f), G.u(12f), G.u(10f))
            addView(G.text("Warehouse", 12f))
            wareText = G.title("LOCKED", 22f, GlassColors.RED); addView(wareText)
        }.onTap {
            if (data.optInt("leader") == 1) send(12)
            else notice(if (data.optInt("ware") == 1) "The leader locked the warehouse" else "Warehouse is open", data.optInt("ware") != 1)
        }
        left.addView(wareTile, G.lp(G.MATCH, 0, 1f))
        left.addView(W.tile("AUTO MOBILES", "Spawn Organization Vehicles", Color.parseColor("#4D1F6FD1"), Color.parseColor("#FF8FC8FF")) { send(13) },
            G.lp(G.MATCH, 0, 1f).apply { topMargin = G.u(8f) })
        manageTile = W.tile("MANAGE", "Ranks & permissions", Color.parseColor("#33FFFFFF"), Color.parseColor("#FFD2B8FF")) { send(15) }
        left.addView(manageTile, G.lp(G.MATCH, 0, 1f).apply { topMargin = G.u(8f) })
        left.addView(G.button("Leave organization", Color.parseColor("#FFE0202A")) {
            W.confirm(root, "Leave organization", "Do you really want to leave? The organization rules (fee) apply.") { send(19) }
        }, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
        body.addView(left, G.lp(0, G.MATCH, 0.24f))

        val table = G.vbox().apply { background = G.rect(Color.parseColor("#33000000"), 12f, Color.parseColor("#66B8FF5A")); setPadding(G.u(8f), G.u(8f), G.u(8f), G.u(8f)) }
        table.addView(W.searchBox("Enter player nickname, rank, or ID") { filter = it; renderList() }, G.lp(G.MATCH, G.WRAP))
        table.addView(W.header(listOf("#", "Member Name", "lvl", "Warnings", "online"), WEIGHTS), G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(6f) })
        list = G.vbox()
        table.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(list) }, G.lp(G.MATCH, 0, 1f))

        // bottom: counters + selected member actions
        val bottom = G.hbox().apply { background = G.rect(Color.parseColor("#4D000000"), 10f); setPadding(G.u(10f), G.u(8f), G.u(10f), G.u(8f)) }
        val counters = G.vbox()
        onlineText = W.pill("Online: 0", GlassColors.GREEN); counters.addView(onlineText)
        totalText = W.pill("Number of members: 0", GlassColors.TEXT_DIM); counters.addView(totalText, G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(4f) })
        bottom.addView(counters)
        selName = G.ellipsize(G.title("", 20f).apply { gravity = Gravity.CENTER })
        bottom.addView(selName, G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(10f) })
        actions = G.hbox(Gravity.END)
        bottom.addView(actions)
        table.addView(bottom, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(6f) })
        body.addView(table, G.lp(0, G.MATCH, 0.76f).apply { leftMargin = G.u(10f) })
    }

    private fun perm(bit: Int) = data.optInt("leader") == 1 || (data.optInt("perms") and bit) != 0

    private fun renderTop() {
        orgName.text = data.optString("name").uppercase()
        rankText.text = data.optString("rank").uppercase()
        balText.text = "${G.inr(data.optLong("bal"))}"
        val locked = data.optInt("ware") == 1
        wareText.text = if (locked) "LOCKED" else "OPEN"
        wareText.setTextColor(if (locked) GlassColors.RED else GlassColors.GREEN)
        wareTile.background = G.rect(if (locked) Color.parseColor("#4DB0203A") else Color.parseColor("#4D1F7A33"), 10f,
            if (locked) Color.parseColor("#80FF5A6E") else Color.parseColor("#805BE36B"))
        manageTile.visibility = if (data.optInt("leader") == 1) View.VISIBLE else View.GONE
        onlineText.text = "●  Online: ${data.optInt("online")}"
        totalText.text = "Number of members: ${data.optInt("total")}"
    }

    private fun renderList() {
        list.removeAllViews()
        for (i in 0 until members.length()) {
            val m = members.getJSONObject(i)
            val on = m.optInt("on") == 1
            if (onlyOnline && !on) continue
            if (filter.isNotEmpty()) {
                val hay = (m.optString("n") + " " + m.optString("r") + " " + m.optInt("pid")).lowercase()
                if (!hay.contains(filter)) continue
            }
            val pid = m.optInt("id")
            val row = W.row(listOf(
                W.cell(if (on) m.optInt("pid").toString() else "-", GlassColors.TEXT_DIM),
                W.nameCell(m.optString("n"), m.optString("r"), online = on),
                W.cell("${m.optInt("l")} lvl"),
                W.cell("${m.optInt("w")} / 3", if (m.optInt("w") > 0) GlassColors.GOLD else GlassColors.TEXT_DIM),
                W.cell(if (on) "Online" else m.optString("last"), if (on) GlassColors.GREEN else GlassColors.TEXT_DIM, 9.5f),
            ), WEIGHTS, pid == selectedPid).onTap { selectedPid = pid; renderList(); renderActions(m) }
            list.addView(row, G.lp(G.MATCH, G.WRAP).apply { bottomMargin = G.u(4f) })
        }
        if (list.childCount == 0) list.addView(G.text("No members", 11f, GlassColors.TEXT_DIM, gravity = Gravity.CENTER), G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(20f) })
    }

    private fun renderActions(m: JSONObject?) {
        actions.removeAllViews()
        if (m == null) { selName.text = ""; return }
        selName.text = m.optString("n").replace('_', '\n').uppercase()
        if (m.optInt("ld") == 1) return
        val pid = m.optInt("id")
        fun add(label: String, color: Int, bit: Int, act: () -> Unit) {
            if (!perm(bit)) return
            actions.addView(G.button(label, color, onClick = act), G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(5f) })
        }
        add("Increase ↑", Color.parseColor("#FF1E9E4A"), P_RANKS) { send(11, "up|$pid") }
        add("Decrease ↓", Color.parseColor("#FF9E1E35"), P_RANKS) { send(11, "down|$pid") }
        add("Warning", Color.parseColor("#FFB0662A"), P_WARNS) { send(11, "warn|$pid") }
        add("Remove", Color.parseColor("#FF2E7D4F"), P_WARNS) { send(11, "unwarn|$pid") }
        add("Kick", Color.parseColor("#FF3A3550"), P_KICK) {
            W.prompt(root, "Kick ${m.optString("n")}", "Reason", maxLen = 40, okLabel = "Kick") { send(11, "kick|$pid|$it") }
        }
    }

    private fun treasury(root: FrameLayout) {
        W.overlay(root, "Organization treasury", 0.42f) { body, close ->
            body.addView(G.title("${G.inr(data.optLong("bal"))}", 26f, Color.parseColor("#FFB8FF5A")))
            body.addView(G.text("Donations are taken from your bank account.", 10f, GlassColors.TEXT_DIM))
            val amount = G.input("Amount", numeric = true, maxLen = 9)
            body.addView(amount, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
            val row = G.hbox(Gravity.END)
            if (perm(P_TREASURY)) row.addView(G.button("Withdraw", Color.TRANSPARENT, outline = true) {
                amount.text.toString().takeIf { it.isNotEmpty() }?.let { close(); send(21, it) }
            })
            row.addView(G.button("Donate", GlassColors.YELLOW_BTN, Color.parseColor("#2A1A00")) {
                amount.text.toString().takeIf { it.isNotEmpty() }?.let { close(); send(20, it) }
            }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(8f) })
            body.addView(row, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
        }
    }

    private fun showVehicles(o: JSONObject) {
        closeVehicles?.invoke()
        closeVehicles = W.overlay(root, "Organization vehicles", 0.6f) { body, _ ->
            val near = o.optInt("near") == 1
            body.addView(G.text(if (near) "You are at the organization parking." else "Go to your organization's parking to take a vehicle.",
                10.5f, if (near) GlassColors.GREEN else GlassColors.GOLD))
            val cars = o.optJSONArray("cars") ?: JSONArray()
            if (cars.length() == 0) body.addView(G.text("Your organization has no vehicles.", 11f, GlassColors.TEXT_DIM))
            for (i in 0 until cars.length()) {
                val c = cars.getJSONObject(i)
                val row = G.hbox().apply { background = G.tile(8f); setPadding(G.u(8f), G.u(4f), G.u(10f), G.u(4f)) }
                val iv = ImageView(ctx)
                row.addView(iv, G.lp(G.u(70f), G.u(44f)))
                W.vehicleSnap(c.optInt("m"), iv)
                row.addView(G.vbox().apply {
                    addView(G.text(c.optString("n"), 12f, bold = true))
                    addView(G.text("Free: ${c.optInt("f")}", 10f, if (c.optInt("f") > 0) GlassColors.GREEN else GlassColors.RED))
                }, G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(8f) })
                if (near && o.optInt("can") == 1 && c.optInt("f") > 0)
                    row.addView(G.button("Take", GlassColors.YELLOW_BTN, Color.parseColor("#2A1A00")) { send(14, c.optInt("i").toString()) })
                body.addView(row, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(6f) })
            }
        }
    }

    private fun showManage(o: JSONObject) {
        if (manageBody == null) {
            closeManage = W.overlay(root, "Manage: ranks & permissions", 0.78f) { body, _ -> manageBody = body }
            // the overlay removes itself; forget the body then
            root.getChildAt(root.childCount - 1).addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {}
                override fun onViewDetachedFromWindow(v: View) { manageBody = null; closeManage = null }
            })
        }
        val body = manageBody ?: return
        body.removeAllViews()
        val ranks = o.optJSONArray("ranks") ?: JSONArray()
        body.addView(G.text("Choose what every rank may do. The leader always has every permission.", 10f, GlassColors.TEXT_DIM))
        for (i in 0 until ranks.length()) {
            val r = ranks.getJSONObject(i)
            val rank = r.optInt("r")
            var bits = r.optInt("p")
            val card = G.vbox().apply { background = G.tile(8f); setPadding(G.u(10f), G.u(8f), G.u(10f), G.u(8f)) }
            val head = G.hbox()
            head.addView(G.text("$rank.", 12f, GlassColors.TEXT_DIM, bold = true))
            head.addView(G.ellipsize(G.text(r.optString("n"), 13f, bold = true)), G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(6f) })
            head.addView(G.button("Rename", Color.TRANSPARENT, outline = true) {
                W.prompt(root, "Rename rank $rank", r.optString("n"), maxLen = 30, okLabel = "Save") { send(17, "$rank|$it") }
            })
            card.addView(head)
            val grid = G.vbox()
            PERM_LABELS.chunked(4).forEach { chunk ->
                val line = G.hbox()
                chunk.forEach { (bit, label) ->
                    val cell = G.hbox().apply { setPadding(0, G.u(5f), G.u(8f), 0) }
                    cell.addView(W.Switch((bits and bit) != 0) { on -> bits = if (on) bits or bit else bits and bit.inv() })
                    cell.addView(G.ellipsize(G.text(label, 9.5f)), G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(5f) })
                    line.addView(cell, G.lp(0, G.WRAP, 1f))
                }
                grid.addView(line, G.lp(G.MATCH, G.WRAP))
            }
            card.addView(grid)
            card.addView(G.button("Save permissions", GlassColors.YELLOW_BTN, Color.parseColor("#2A1A00")) { send(16, "$rank|$bits") },
                G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(6f); gravity = Gravity.END })
            body.addView(card, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
        }
    }

    override fun onPacket(action: Int, json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { return }
        when (action) {
            1 -> {
                data = o
                members = o.optJSONArray("members") ?: JSONArray()
                renderTop(); renderList()
                var sel: JSONObject? = null
                for (i in 0 until members.length()) if (members.getJSONObject(i).optInt("id") == selectedPid) sel = members.getJSONObject(i)
                renderActions(sel)
            }
            2 -> notice(o.optString("msg"), o.optInt("ok") == 1)
            3 -> showVehicles(o)
            4 -> showManage(o)
        }
    }
}

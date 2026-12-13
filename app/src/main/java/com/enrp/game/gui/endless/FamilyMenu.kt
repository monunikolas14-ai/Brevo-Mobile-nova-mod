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
 * Family menu: main tiles, members, manage (participants / ranks / transport), treasury, upgrade, settings.
 *  server -> client 1: family data + members, 2: {"ok","msg"}, 3: {"cars":[...]}
 *  client -> server 10 refresh, 11 "act|pid" (up/down/warn/unwarn/kick/transfer), 12 deposit, 13 withdraw,
 *                   14 upgrade, 15 "rank|name", 16 colour, 17 leave, 18 notification, 19 vehicles, 20 tow all
 */
class FamilyMenu : GlassPanel(shellTitle = "Family") {

    private var data = JSONObject()
    private var members = JSONArray()
    private var page = "main"
    private var manageTab = "participants"
    private var selectedPid = -1
    private var filter = ""
    private var cars = JSONArray()
    private lateinit var content: FrameLayout

    private val COLORS = listOf("#FFFFFF", "#FFD39B", "#FFFF00", "#54FF9F", "#98F5FF")

    override fun build(root: FrameLayout) {
        content = FrameLayout(ctx).apply { isClickable = true; setPadding(G.u(16f), G.u(12f), G.u(16f), G.u(12f)) }
        root.addView(content, G.flp(G.MATCH, G.MATCH))
        render()
    }

    private fun isOwner() = data.optInt("owner") == 1
    private fun myRank() = data.optInt("myRank")
    private fun canManage() = isOwner() || myRank() >= 6

    private fun render() {
        content.removeAllViews()
        when (page) {
            "main" -> renderMain()
            "members" -> renderMembers()
            "manage" -> renderManage()
        }
    }

    // ---------------------------------------------------------------- main
    private fun renderMain() {
        root.background = G.gradient(Color.parseColor("#D9182A5A"), Color.parseColor("#E61A1240"))
        val col = G.vbox()
        content.addView(col, G.flp(G.MATCH, G.MATCH))
        val top = G.hbox()
        top.addView(G.vbox().apply {
            addView(G.title("FAMILY", 14f, GlassColors.GOLD))
            addView(G.ellipsize(G.title(data.optString("name").uppercase(), 28f, GlassColors.GOLD)))
        }, G.lp(0, G.WRAP, 1f))
        top.addView(G.hbox().apply {
            background = G.rect(Color.parseColor("#33000000"), 22f, GlassColors.GOLD, 1.5f)
            setPadding(G.u(6f), G.u(4f), G.u(14f), G.u(4f))
            addView(G.vbox(Gravity.CENTER).apply {
                background = G.oval(Color.parseColor("#4D000000"), GlassColors.GOLD)
                addView(G.text("★★★", 8f, GlassColors.GOLD, gravity = Gravity.CENTER))
                addView(G.title(data.optInt("stars").toString(), 14f))
            }, G.lp(G.u(40f), G.u(40f)))
            addView(G.title("FAMILY STARS", 16f, GlassColors.GOLD), G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(8f) })
        })
        top.addView(G.hbox().apply {
            background = G.rect(Color.parseColor("#33000000"), 10f, GlassColors.GREEN)
            setPadding(G.u(12f), G.u(4f), G.u(6f), G.u(4f))
            addView(G.vbox().apply {
                addView(G.text("In Treasury:", 9f, GlassColors.TEXT_DIM))
                addView(G.title("${G.inr(data.optLong("treasury"))}", 20f))
            })
            addView(G.circleButton(R.drawable.eui_plus, 30f, Color.parseColor("#FF9BFF3A")) { treasury() }.apply {
                background = G.oval(Color.parseColor("#FF9BFF3A")); (getChildAt(0) as ImageView).setColorFilter(Color.BLACK)
            }, LinearLayout.LayoutParams(G.u(30f), G.u(30f)).apply { leftMargin = G.u(8f) })
        }.onTap { treasury() }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(10f) })
        top.addView(closeBtn(), LinearLayout.LayoutParams(G.u(36f), G.u(36f)).apply { leftMargin = G.u(12f) })
        col.addView(top)

        val r1 = G.hbox(Gravity.TOP)
        r1.addView(W.tile("Family\nMembers", "Already ${data.optInt("total")} members  •  Online: ${data.optInt("online")}",
            Color.parseColor("#4DB0662A"), GlassColors.GOLD) { page = "members"; render() }, G.lp(0, G.MATCH, 1f))
        r1.addView(W.tile("Treasury  ${data.optInt("level")} LEVEL", "Put money into the family treasury. Do not leave personal items in the family safe.",
            Color.parseColor("#4D1F7A8A"), Color.parseColor("#FF5AE3D6")) { treasury() }, G.lp(0, G.MATCH, 1.7f).apply { leftMargin = G.u(10f) })
        r1.addView(W.tile("FAMILY\nUPGRADE", upgradeText(), Color.parseColor("#4D2E5A2A"), Color.parseColor("#FF9BFF3A")) { upgrade() },
            G.lp(0, G.MATCH, 1.1f).apply { leftMargin = G.u(10f) })
        col.addView(r1, G.lp(G.MATCH, 0, 1f).apply { topMargin = G.u(12f) })
        val r2 = G.hbox(Gravity.TOP)
        r2.addView(W.tile("Settings", "Radio colour, notification, leave the family", Color.parseColor("#4D1F6F6A"), Color.parseColor("#FF5AE3D6")) { settings() },
            G.lp(0, G.MATCH, 1f))
        r2.addView(W.tile("Manage", if (canManage()) "Edit and add. Ranks, members and transport" else "Available from rank 6",
            Color.parseColor("#4D2A3A9E"), Color.parseColor("#FF6E8BFF")) {
            if (canManage()) { page = "manage"; render(); send(19) } else notice("Available from rank 6", false)
        }, G.lp(0, G.MATCH, 1f).apply { leftMargin = G.u(10f) })
        col.addView(r2, G.lp(G.MATCH, 0, 0.8f).apply { topMargin = G.u(10f) })
    }

    private fun upgradeText(): String {
        val lvl = data.optInt("level"); val max = data.optInt("maxLevel")
        return if (lvl >= max) "Maximum level reached\nMember limit: ${data.optInt("maxm")}"
        else "Level $lvl → ${lvl + 1}\nPrice: ${G.inr(data.optLong("price"))} from the treasury\nMember limit: ${data.optInt("maxm")}"
    }

    private fun closeBtn() = G.circleButton(R.drawable.eui_close, 36f) { close() }.apply {
        background = G.oval(Color.WHITE); (getChildAt(0) as ImageView).setColorFilter(Color.parseColor("#1C1A2E"))
    }

    private fun backBtn(label: String) = G.hbox().apply {
        background = G.rect(Color.parseColor("#33FFFFFF"), 20f)
        setPadding(G.u(4f), G.u(4f), G.u(14f), G.u(4f))
        addView(G.circleButton(R.drawable.eui_left, 30f) {}.apply { background = G.oval(Color.WHITE); (getChildAt(0) as ImageView).setColorFilter(Color.BLACK); isClickable = false })
        addView(G.text(label, 12f, GlassColors.TEXT_DIM), G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(8f) })
    }.onTap { page = "main"; render() }

    private fun treasury() {
        W.overlay(root, "Family treasury", 0.42f) { body, close ->
            body.addView(G.title("${G.inr(data.optLong("treasury"))}", 26f, GlassColors.GREEN))
            body.addView(G.text("Money is taken from your cash and counted as your contribution.", 10f, GlassColors.TEXT_DIM))
            val amount = G.input("Amount", numeric = true, maxLen = 9)
            body.addView(amount, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
            val row = G.hbox(Gravity.END)
            if (isOwner()) row.addView(G.button("Withdraw", Color.TRANSPARENT, outline = true) {
                amount.text.toString().takeIf { it.isNotEmpty() }?.let { close(); send(13, it) }
            })
            row.addView(G.button("Put in", GlassColors.YELLOW_BTN, Color.parseColor("#2A1A00")) {
                amount.text.toString().takeIf { it.isNotEmpty() }?.let { close(); send(12, it) }
            }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(8f) })
            body.addView(row, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
        }
    }

    private fun upgrade() {
        if (!isOwner()) { notice("Only the family owner can upgrade", false); return }
        if (data.optInt("level") >= data.optInt("maxLevel")) { notice("Maximum level reached", true); return }
        W.confirm(root, "Family upgrade", upgradeText(), "Upgrade") { send(14) }
    }

    private fun settings() {
        W.overlay(root, "Family settings", 0.46f) { body, close ->
            body.addView(G.text("Family radio colour", 11f, GlassColors.TEXT_DIM))
            val colors = G.hbox()
            COLORS.forEachIndexed { i, c ->
                colors.addView(View(ctx).apply {
                    background = G.oval(Color.parseColor(c), if (i == data.optInt("color")) Color.WHITE else Color.TRANSPARENT, 3f)
                }.onTap { if (isOwner()) { close(); send(16, i.toString()) } else notice("Only the owner", false) },
                    G.lp(G.u(30f), G.u(30f)).apply { rightMargin = G.u(10f); topMargin = G.u(6f) })
            }
            body.addView(colors)
            body.addView(G.button("Family notification", GlassColors.YELLOW_BTN, Color.parseColor("#2A1A00")) {
                close(); W.prompt(root, "Family notification", "Text", maxLen = 90, okLabel = "Send") { send(18, it) }
            }, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(14f) })
            if (!isOwner()) body.addView(G.button("Leave the family", GlassColors.RED) {
                close(); W.confirm(root, "Leave the family", "Do you really want to leave?") { send(17) }
            }, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
        }
    }

    // ---------------------------------------------------------------- members
    private fun renderMembers() {
        root.background = G.gradient(Color.parseColor("#E62A1A10"), Color.parseColor("#F21A100A"))
        val col = G.vbox()
        content.addView(col, G.flp(G.MATCH, G.MATCH))
        val top = G.hbox()
        top.addView(G.title("Family Members", 26f, Color.parseColor("#FFF5A142")))
        top.addView(W.pill("Total members: ${data.optInt("total")}", Color.parseColor("#FFF5A142")), G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(12f) })
        top.addView(W.pill("● Online: ${data.optInt("online")}", GlassColors.GREEN), G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(8f) })
        top.addView(View(ctx), G.lp(0, 1, 1f))
        top.addView(backBtn("Back"))
        col.addView(top)

        val body = G.hbox(Gravity.TOP)
        col.addView(body, G.lp(G.MATCH, 0, 1f).apply { topMargin = G.u(10f) })
        val table = G.vbox().apply { background = G.rect(Color.parseColor("#33000000"), 12f); setPadding(G.u(8f), G.u(8f), G.u(8f), G.u(8f)) }
        val weights = listOf(0.4f, 2f, 0.9f, 0.7f, 1.6f)
        val list = G.vbox()
        fun fill() {
            list.removeAllViews()
            for (i in 0 until members.length()) {
                val m = members.getJSONObject(i)
                if (filter.isNotEmpty() && !(m.optString("n") + " " + m.optString("r")).lowercase().contains(filter)) continue
                val pid = m.optInt("id")
                list.addView(W.row(listOf(
                    W.cell("${i + 1}", GlassColors.TEXT_DIM),
                    W.nameCell(m.optString("n"), m.optString("r"), online = m.optInt("on") == 1),
                    W.cell("${m.optInt("w")} report", GlassColors.TEXT_DIM, 9.5f),
                    W.cell("${m.optInt("l")} lvl"),
                    W.cell("${G.inr(m.optLong("c"))}", GlassColors.GREEN, 12f, true),
                ), weights, pid == selectedPid).onTap { selectedPid = pid; render() }, G.lp(G.MATCH, G.WRAP).apply { bottomMargin = G.u(4f) })
            }
        }
        table.addView(W.searchBox("Enter player nickname, rank, or ID") { filter = it; fill() })
        table.addView(W.header(listOf("#", "Member Name", "Report", "lvl", "Contribution to Treasury"), weights), G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(6f) })
        table.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(list) }, G.lp(G.MATCH, 0, 1f))
        fill()
        body.addView(table, G.lp(0, G.MATCH, 0.76f))

        val sel = selected()
        val info = G.vbox().apply { setPadding(G.u(12f), 0, 0, 0) }
        if (sel != null) {
            val head = G.hbox()
            head.addView(G.vbox().apply {
                addView(G.text(sel.optString("n").replace('_', '\n'), 15f, bold = true))
                addView(G.text(if (sel.optInt("on") == 1) "● online" else "offline", 10f, if (sel.optInt("on") == 1) GlassColors.GREEN else GlassColors.TEXT_DIM))
            }, G.lp(0, G.WRAP, 1f))
            head.addView(G.vbox(Gravity.CENTER).apply {
                background = G.oval(Color.TRANSPARENT, GlassColors.GOLD, 3f)
                addView(G.title("${sel.optInt("l")}", 16f)); addView(G.text("lvl", 8f, GlassColors.TEXT_DIM))
            }, G.lp(G.u(54f), G.u(54f)))
            info.addView(head)
            info.addView(infoCard("Rank", sel.optString("r").uppercase(), Color.parseColor("#FF5AD2FF")), G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
            info.addView(infoCard("Contribution", "${G.inr(sel.optLong("c"))}", GlassColors.GREEN), G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
        }
        body.addView(info, G.lp(0, G.MATCH, 0.24f))
    }

    private fun infoCard(label: String, value: String, color: Int) = G.vbox(Gravity.CENTER).apply {
        background = G.rect(Color.parseColor("#1AFFFFFF"), 10f, Color.parseColor("#66FFFFFF"))
        setPadding(G.u(8f), G.u(8f), G.u(8f), G.u(8f))
        addView(G.text(label, 9.5f, GlassColors.TEXT_DIM))
        addView(G.ellipsize(G.title(value, 20f, color)))
    }

    private fun selected(): JSONObject? {
        for (i in 0 until members.length()) if (members.getJSONObject(i).optInt("id") == selectedPid) return members.getJSONObject(i)
        return if (members.length() > 0) members.getJSONObject(0).also { selectedPid = it.optInt("id") } else null
    }

    // ---------------------------------------------------------------- manage
    private fun renderManage() {
        root.background = G.gradient(Color.parseColor("#D91E2050"), Color.parseColor("#E6141640"))
        val col = G.vbox()
        content.addView(col, G.flp(G.MATCH, G.MATCH))
        val top = G.hbox()
        top.addView(backBtn("To Main Menu"))
        top.addView(View(ctx), G.lp(0, 1, 1f))
        top.addView(G.button("🔔  FAMILY  NOTIFICATION", GlassColors.YELLOW_BTN, Color.parseColor("#2A1A00")) {
            W.prompt(root, "Family notification", "Text", maxLen = 90, okLabel = "Send") { send(18, it) }
        })
        top.addView(View(ctx), G.lp(0, 1, 1f))
        top.addView(W.pill("Total members: ${data.optInt("total")}", Color.parseColor("#FF6E8BFF")))
        top.addView(W.pill("● Online: ${data.optInt("online")}", GlassColors.GREEN), G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(8f) })
        col.addView(top)

        val body = G.hbox(Gravity.TOP)
        col.addView(body, G.lp(G.MATCH, 0, 1f).apply { topMargin = G.u(10f) })
        val nav = G.vbox().apply { background = G.rect(Color.parseColor("#4D000000"), 12f, Color.parseColor("#33FFFFFF")); setPadding(G.u(8f), G.u(10f), G.u(8f), G.u(10f)) }
        nav.addView(G.title("Manage", 22f, Color.parseColor("#FF6E8BFF")).apply { gravity = Gravity.CENTER }, G.lp(G.MATCH, G.WRAP))
        nav.addView(G.divider())
        listOf("participants" to "Participants", "ranks" to "Ranks", "transport" to "Transport").forEach { (k, l) ->
            nav.addView(G.text(l, 11f, gravity = Gravity.CENTER).apply {
                background = if (k == manageTab) G.rect(Color.parseColor("#33FFFFFF"), 8f) else G.rect(Color.parseColor("#0DFFFFFF"), 8f)
                setPadding(0, G.u(10f), 0, G.u(10f))
            }.onTap { manageTab = k; render(); if (k == "transport") send(19) }, G.lp(G.MATCH, G.WRAP).apply { bottomMargin = G.u(6f) })
        }
        body.addView(nav, G.lp(0, G.MATCH, 0.18f))

        val main = G.vbox().apply { background = G.rect(Color.parseColor("#33000000"), 12f, Color.parseColor("#33FFFFFF")); setPadding(G.u(8f), G.u(8f), G.u(8f), G.u(8f)) }
        body.addView(main, G.lp(0, G.MATCH, 0.82f).apply { leftMargin = G.u(10f) })
        when (manageTab) {
            "participants" -> manageParticipants(main)
            "ranks" -> manageRanks(main)
            "transport" -> manageTransport(main)
        }
    }

    private fun manageParticipants(main: LinearLayout) {
        val split = G.hbox(Gravity.TOP)
        main.addView(split, G.lp(G.MATCH, G.MATCH))
        val weights = listOf(0.9f, 2f, 0.8f, 0.8f)
        val tbl = G.vbox()
        tbl.addView(W.header(listOf("#", "Member Name", "lvl", "Warnings"), weights))
        val list = G.vbox()
        for (i in 0 until members.length()) {
            val m = members.getJSONObject(i)
            val pid = m.optInt("id")
            list.addView(W.row(listOf(
                W.cell(pid.toString(), GlassColors.TEXT_DIM, 9.5f),
                W.nameCell(m.optString("n"), m.optString("r"), online = m.optInt("on") == 1),
                W.cell("${m.optInt("l")} lvl"),
                W.cell("${m.optInt("w")} / 3", GlassColors.TEXT_DIM),
            ), weights, pid == selectedPid).onTap { selectedPid = pid; render() }, G.lp(G.MATCH, G.WRAP).apply { bottomMargin = G.u(4f) })
        }
        tbl.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(list) }, G.lp(G.MATCH, 0, 1f))
        split.addView(tbl, G.lp(0, G.MATCH, 0.72f))

        val side = G.vbox(Gravity.CENTER_HORIZONTAL).apply { setPadding(G.u(10f), 0, 0, 0) }
        val sel = selected()
        if (sel != null) {
            val pid = sel.optInt("id")
            side.addView(G.text("About Member", 9.5f, GlassColors.TEXT_DIM))
            side.addView(G.ellipsize(G.title(sel.optString("n").uppercase(), 18f)))
            side.addView(G.text(sel.optString("r"), 10f, Color.parseColor("#FF5AD2FF")))
            side.addView(G.text("${sel.optInt("l")} LEVEL", 11f))
            side.addView(G.divider(), G.lp(G.MATCH, G.WRAP))
            side.addView(G.text("Actions", 11f, GlassColors.TEXT_DIM))
            fun act(label: String, color: Int, a: String) = side.addView(G.button(label, color) { send(11, "$a|$pid") },
                G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(5f) })
            act("Increase ↑", Color.parseColor("#FF1E8A3E"), "up")
            act("Decrease ↓", Color.parseColor("#FF8A1E30"), "down")
            act("Issue reprimand", Color.parseColor("#FF9A5426"), "warn")
            act("Remove reprimand", Color.parseColor("#FF1E8A3E"), "unwarn")
            side.addView(G.button("Kick from family", Color.parseColor("#FF2A2840")) {
                W.confirm(root, "Kick", "Remove ${sel.optString("n")} from the family?", "Kick") { send(11, "kick|$pid") }
            }, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(5f) })
            if (isOwner()) side.addView(G.button("↗  Transfer family", Color.TRANSPARENT, outline = true) {
                W.confirm(root, "Transfer family", "Make ${sel.optString("n")} the new family owner?", "Transfer") { send(11, "transfer|$pid") }
            }, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(5f) })
        }
        split.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(side) }, G.lp(0, G.MATCH, 0.28f))
    }

    private fun manageRanks(main: LinearLayout) {
        val weights = listOf(0.4f, 2f, 0.6f)
        main.addView(W.header(listOf("#", "Rank name", "Members"), weights))
        val ranks = data.optJSONArray("ranks") ?: JSONArray()
        val list = G.vbox()
        for (r in 0 until ranks.length()) {
            val rank = r + 1
            var count = 0
            for (i in 0 until members.length()) if (members.getJSONObject(i).optInt("rk") == rank) count++
            list.addView(W.row(listOf(
                W.cell(rank.toString(), GlassColors.TEXT_DIM),
                W.cell(ranks.optString(r), Color.parseColor("#FFE040E0"), 11.5f, true),
                W.cell(count.toString()),
            ), weights).onTap {
                if (isOwner()) W.prompt(root, "Edit rank $rank", ranks.optString(r), maxLen = 20, okLabel = "Save") { send(15, "$rank|$it") }
                else notice("Only the family owner can edit ranks", false)
            }, G.lp(G.MATCH, G.WRAP).apply { bottomMargin = G.u(4f) })
        }
        main.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(list) }, G.lp(G.MATCH, 0, 1f))
        main.addView(G.text("Tap a rank to rename it. Rank 8 (Criminal Lord) is the family owner.", 9.5f, GlassColors.TEXT_DIM))
    }

    private fun manageTransport(main: LinearLayout) {
        val list = G.vbox()
        if (cars.length() == 0) list.addView(G.text("The family has no vehicles. Buy them at the family house.", 11f, GlassColors.TEXT_DIM))
        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            val row = G.hbox().apply { background = G.tile(8f); setPadding(G.u(8f), G.u(4f), G.u(8f), G.u(4f)) }
            val iv = ImageView(ctx)
            row.addView(iv, G.lp(G.u(70f), G.u(44f)))
            W.vehicleSnap(c.optInt("m"), iv)
            row.addView(G.text(c.optString("n"), 12f, bold = true), G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(8f) })
            row.addView(G.text("ID ${c.optInt("v")}", 10f, GlassColors.TEXT_DIM))
            list.addView(row, G.lp(G.MATCH, G.WRAP).apply { bottomMargin = G.u(5f) })
        }
        main.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(list) }, G.lp(G.MATCH, 0, 1f))
        if (cars.length() > 0) main.addView(G.button("Tow all vehicles (₹5,000 each)", GlassColors.YELLOW_BTN, Color.parseColor("#2A1A00")) { send(20) },
            G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(6f) })
    }

    override fun onPacket(action: Int, json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { return }
        when (action) {
            1 -> { data = o; members = o.optJSONArray("members") ?: JSONArray(); render() }
            2 -> notice(o.optString("msg"), o.optInt("ok") == 1)
            3 -> { cars = o.optJSONArray("cars") ?: JSONArray(); if (page == "manage" && manageTab == "transport") render() }
        }
    }
}

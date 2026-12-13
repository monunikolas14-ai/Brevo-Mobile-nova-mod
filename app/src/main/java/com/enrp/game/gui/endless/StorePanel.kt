package com.enrp.game.gui.endless

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import com.enrp.game.R
import com.enrp.game.gui.endless.G.onTap
import org.json.JSONArray
import org.json.JSONObject

/**
 * Store: daily free crate, new skins, new vehicles, old donate services.
 *  server -> client 1: {"coins","cash","crate":{"left","play","need"},"skins":[{"id","n","p","own"}],"cars":[{"m","n","p"}],"rewards":[{"n","r","t","v"}]}
 *                   2: {"ok","msg"}   3: crate result {"i","msg"}
 *  client -> server 10 refresh, 11 buy skin "id", 12 buy car "model", 13 open crate, 14 old donate menu
 */
class StorePanel : GlassPanel(shellTitle = "Store") {

    private var data = JSONObject()
    private var tab = 0
    private var leftSec = 0L
    private var spinning = false
    private lateinit var coins: TextView
    private lateinit var content: FrameLayout
    private val tabViews = ArrayList<TextView>()
    private var countdown: TextView? = null
    private val tick = object : Runnable {
        override fun run() {
            if (root.parent == null) return
            if (leftSec > 0) leftSec--
            countdown?.text = crateStatus()
            root.postDelayed(this, 1000)
        }
    }

    companion object {
        val RARE_COLORS = listOf("#FF9AA3B5", "#FF4FA3FF", "#FFB35CFF", "#FFFF4FA0", "#FFFFC928")
        val RARE_NAMES = listOf("Common", "Rare", "Epic", "Legendary", "Jackpot")
    }

    override fun build(root: FrameLayout) {
        val page = G.vbox().apply { isClickable = true; setPadding(G.u(16f), G.u(10f), G.u(16f), G.u(10f)) }
        root.addView(page, G.flp(G.MATCH, G.MATCH))
        val top = G.hbox()
        top.addView(G.title("STORE", 28f), G.lp(0, G.WRAP, 1f))
        coins = G.text("0", 15f, bold = true)
        top.addView(G.text("EC ", 15f, GlassColors.GOLD, bold = true)); top.addView(coins)
        top.addView(G.circleButton(R.drawable.eui_close, 36f) { close() }.apply {
            background = G.oval(Color.WHITE); (getChildAt(0) as ImageView).setColorFilter(Color.parseColor("#1C1A2E"))
        }, LinearLayout.LayoutParams(G.u(36f), G.u(36f)).apply { leftMargin = G.u(14f) })
        page.addView(top)
        val tabs = G.hbox()
        listOf("🎁  Daily crate", "👕  Skins", "🏎  Vehicles", "💎  Services").forEachIndexed { i, l ->
            val t = G.text(l, 12f, bold = true, gravity = Gravity.CENTER).apply { setPadding(G.u(14f), G.u(8f), G.u(14f), G.u(8f)) }
            t.onTap { tab = i; render() }
            tabViews.add(t)
            tabs.addView(t, G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(6f) })
        }
        page.addView(tabs, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
        content = FrameLayout(ctx)
        page.addView(content, G.lp(G.MATCH, 0, 1f).apply { topMargin = G.u(8f) })
        root.post(tick)
        render()
    }

    private fun crate() = data.optJSONObject("crate") ?: JSONObject()
    private fun ready() = leftSec <= 0 && crate().optInt("play") >= crate().optInt("need", 60)

    private fun crateStatus(): String {
        val play = crate().optInt("play"); val need = crate().optInt("need", 60)
        return when {
            leftSec > 0 -> "Next crate in %02d:%02d:%02d".format(leftSec / 3600, leftSec / 60 % 60, leftSec % 60)
            play < need -> "Play ${need - play} more minutes to unlock"
            else -> "Your crate is ready!"
        }
    }

    private fun render() {
        tabViews.forEachIndexed { i, t -> t.background = if (i == tab) G.rect(Color.parseColor("#40FFFFFF"), 18f, Color.parseColor("#80FFFFFF")) else G.rect(Color.parseColor("#1AFFFFFF"), 18f) }
        coins.text = G.money(data.optLong("coins"))
        content.removeAllViews(); countdown = null
        when (tab) { 0 -> renderCrate(); 1 -> renderSkins(); 2 -> renderCars(); 3 -> renderServices() }
    }

    private fun renderCrate() {
        val col = G.vbox(Gravity.CENTER_HORIZONTAL)
        content.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(col) }, G.flp(G.MATCH, G.MATCH))
        col.addView(G.vbox(Gravity.CENTER).apply {
            background = G.gradient(Color.parseColor("#996A3CFF"), Color.parseColor("#99FF4FA0"), 18f)
            addView(G.text("🎁", 60f, gravity = Gravity.CENTER))
            addView(G.title("DAILY FREE CRATE", 22f))
        }, G.lp(G.u(220f), G.u(140f)))
        countdown = G.text(crateStatus(), 13f, if (ready()) GlassColors.GREEN else Color.WHITE, true, Gravity.CENTER)
        col.addView(countdown, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
        val play = crate().optInt("play"); val need = crate().optInt("need", 60)
        col.addView(ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = need; progress = play.coerceAtMost(need)
        }, G.lp(G.u(260f), G.u(10f)).apply { topMargin = G.u(6f) })
        col.addView(G.text("Played: ${play.coerceAtMost(need)} / $need min  •  one crate every 12 hours", 10f, GlassColors.TEXT_DIM, gravity = Gravity.CENTER),
            G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(4f) })
        col.addView(G.button(if (ready()) "OPEN CRATE" else "LOCKED", if (ready()) GlassColors.YELLOW_BTN else Color.parseColor("#55FFFFFF"), Color.parseColor("#2A1A00")) {
            if (spinning) return@button
            if (ready()) send(13) else notice(crateStatus(), false)
        }, G.lp(G.u(200f), G.WRAP).apply { topMargin = G.u(10f) })
        col.addView(G.text("Possible rewards", 11f, GlassColors.TEXT_DIM), G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(14f) })
        val row = G.hbox()
        val rw = data.optJSONArray("rewards") ?: JSONArray()
        for (i in 0 until rw.length()) row.addView(rewardCard(rw.getJSONObject(i)), G.lp(G.u(88f), G.u(70f)).apply { rightMargin = G.u(6f) })
        col.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(row) }, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(4f) })
    }

    private fun rewardIcon(o: JSONObject) = when (o.optInt("t")) { 0 -> "💵"; 1 -> "🪙"; 2 -> "👕"; else -> "🏎" }

    private fun rewardCard(o: JSONObject): View {
        val c = Color.parseColor(RARE_COLORS[o.optInt("r").coerceIn(0, 4)])
        return G.vbox(Gravity.CENTER).apply {
            background = G.rect(Color.parseColor("#33000000"), 10f, c, 2f)
            addView(G.text(rewardIcon(o), 22f, gravity = Gravity.CENTER))
            addView(G.ellipsize(G.text(o.optString("n"), 9f, gravity = Gravity.CENTER)), G.lp(G.MATCH, G.WRAP))
            addView(G.text(RARE_NAMES[o.optInt("r").coerceIn(0, 4)], 8f, c, gravity = Gravity.CENTER), G.lp(G.MATCH, G.WRAP))
        }
    }

    /** roulette: a strip of random rewards scrolls and stops on the won one */
    private fun spin(win: Int, msg: String) {
        val rw = data.optJSONArray("rewards") ?: JSONArray()
        if (rw.length() == 0) { notice(msg, true); return }
        spinning = true
        val cardW = G.u(88f) + G.u(6f)
        val strip = G.hbox()
        val total = 40; val stop = 34
        for (k in 0 until total) {
            val idx = if (k == stop) win else (Math.random() * rw.length()).toInt()
            strip.addView(rewardCard(rw.getJSONObject(idx)), G.lp(G.u(88f), G.u(70f)).apply { rightMargin = G.u(6f) })
        }
        W.overlay(root, "Opening crate...", 0.7f) { body, close ->
            val window = FrameLayout(ctx).apply { clipChildren = true }
            window.addView(strip, G.flp(cardW * total, G.u(70f)))
            window.addView(View(ctx).apply { setBackgroundColor(GlassColors.GOLD) }, G.flp(G.u(3f), G.MATCH, Gravity.CENTER_HORIZONTAL))
            body.addView(window, G.lp(G.MATCH, G.u(76f)))
            val result = G.text("", 13f, GlassColors.GOLD, true, Gravity.CENTER)
            body.addView(result, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
            window.post {
                val target = -(stop * cardW - window.width / 2 + cardW / 2).toFloat()
                strip.animate().translationX(target).setDuration(4200)
                    .setInterpolator(android.view.animation.DecelerateInterpolator(2.2f))
                    .withEndAction { spinning = false; result.text = msg; body.addView(G.button("Collect", GlassColors.YELLOW_BTN, Color.parseColor("#2A1A00")) { close() },
                        G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) }) }.start()
            }
        }
    }

    private fun grid(): GridLayout {
        val g = GridLayout(ctx).apply { columnCount = 4 }
        content.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(g) }, G.flp(G.MATCH, G.MATCH))
        return g
    }

    private fun shopCard(name: String, price: Int, owned: Boolean, snap: (ImageView) -> Unit, onBuy: () -> Unit): View {
        val iv = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            background = G.gradient(Color.parseColor("#33FFFFFF"), Color.parseColor("#0DFFFFFF"), 8f)
        }
        snap(iv)
        iv.onTap { preview(name, price, owned, snap, onBuy) }   // tap the picture = big preview
        return G.vbox(Gravity.CENTER_HORIZONTAL).apply {
            background = G.rect(Color.parseColor("#2EFFFFFF"), 10f, Color.parseColor("#4D0A84FF"))
            setPadding(G.u(6f), G.u(6f), G.u(6f), G.u(8f))
            addView(iv, G.lp(G.MATCH, G.u(150f)))
            addView(G.ellipsize(G.text(name, 11f, bold = true, gravity = Gravity.CENTER)), G.lp(G.MATCH, G.WRAP))
            addView(if (owned) G.text("Owned ✓", 11f, GlassColors.GREEN, true, Gravity.CENTER)
                    else G.button("EC $price", GlassColors.YELLOW_BTN, Color.parseColor("#2A1A00"), onClick = onBuy),
                G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(4f) })
        }
    }

    /** large picture of the item (rendered by the game from the installed model) */
    private fun preview(name: String, price: Int, owned: Boolean, snap: (ImageView) -> Unit, onBuy: () -> Unit) {
        W.overlay(root, name, 0.42f) { body, close ->
            val big = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER; background = G.gradient(Color.parseColor("#406A3CFF"), Color.parseColor("#1AFFFFFF"), 12f) }
            snap(big)
            body.addView(big, G.lp(G.MATCH, (hostH * 0.55f).toInt()))
            body.addView(if (owned) G.text("Owned ✓  (Inventory -> Clothes)", 12f, GlassColors.GREEN, true, Gravity.CENTER)
                else G.button("Buy for EC $price", GlassColors.YELLOW_BTN, Color.parseColor("#2A1A00")) { close(); onBuy() },
                G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(8f) })
        }
    }

    private fun cellLp() = GridLayout.LayoutParams().apply {
        width = ((hostW - G.u(60f)) / 4); setMargins(G.u(4f), G.u(4f), G.u(4f), G.u(4f))
    }

    private fun renderSkins() {
        val g = grid()
        val skins = data.optJSONArray("skins") ?: JSONArray()
        for (i in 0 until skins.length()) {
            val s = skins.getJSONObject(i)
            g.addView(shopCard(s.optString("n"), s.optInt("p"), s.optInt("own") == 1, { W.skinSnap(s.optInt("id"), it) }) {
                W.confirm(root, "Buy skin", "Buy ${s.optString("n")} for ${s.optInt("p")} EC?", "Buy") { send(11, s.optInt("id").toString()) }
            }, cellLp())
        }
    }

    private fun renderCars() {
        val g = grid()
        val cars = data.optJSONArray("cars") ?: JSONArray()
        for (i in 0 until cars.length()) {
            val c = cars.getJSONObject(i)
            g.addView(shopCard(c.optString("n"), c.optInt("p"), false, { W.vehicleSnap(c.optInt("m"), it) }) {
                W.confirm(root, "Buy vehicle", "Buy ${c.optString("n")} for ${c.optInt("p")} EC? It is delivered as your personal vehicle.", "Buy") { send(12, c.optInt("m").toString()) }
            }, cellLp())
        }
    }

    private fun renderServices() {
        val col = G.vbox(Gravity.CENTER_HORIZONTAL)
        content.addView(col, G.flp(G.MATCH, G.WRAP))
        col.addView(G.text("Your Brevo Coins: ${G.money(data.optLong("coins"))} EC", 14f, bold = true))
        col.addView(G.text("VIP, vehicle slots, name change and other services are in the donate menu.", 11f, GlassColors.TEXT_DIM, gravity = Gravity.CENTER),
            G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(6f) })
        col.addView(G.button("Open services", GlassColors.YELLOW_BTN, Color.parseColor("#2A1A00")) { send(14) }, G.lp(G.u(220f), G.WRAP).apply { topMargin = G.u(12f) })
    }

    override fun onPacket(action: Int, json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { return }
        when (action) {
            1 -> { data = o; leftSec = crate().optLong("left"); if (!spinning) render() }
            2 -> notice(o.optString("msg"), o.optInt("ok") == 1)
            3 -> spin(o.optInt("i"), o.optString("msg"))
        }
    }
}

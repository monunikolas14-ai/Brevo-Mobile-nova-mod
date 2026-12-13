package com.enrp.launcher.activities

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.enrp.launcher.endless.EndlessApi
import com.enrp.launcher.endless.EndlessConfig
import com.enrp.launcher.endless.Session
import com.enrp.launcher.ui.EndlessActivity
import com.enrp.launcher.ui.Ui
import com.enrp.launcher.ui.Ui.tap
import com.enrp.launcher.ui.UiIcon
import com.enrp.launcher.ui.ServerStatus
import com.enrp.launcher.ui.SignalBars
import kotlinx.coroutines.launch

/** ENDLESS: "CHOOSE YOUR CITY" – one row per server with bonus badge, region / ping, online bar and Join. */
class ChooseServerActivity : EndlessActivity() {

    private lateinit var session: Session
    private class Row(val bars: SignalBars, val region: TextView, val bar: ProgressBar, val count: TextView)
    private val rows = HashMap<Int, Row>()
    private var reportBadge: TextView? = null

    override fun build() {
        session = Session(this)
        val page = Ui.vbox(this)
        page.setPadding(Ui.u(18f), Ui.u(12f), Ui.u(18f), Ui.u(10f))

        val open = EndlessConfig.SERVERS.count { !it.comingSoon }
        val soon = EndlessConfig.SERVERS.size - open
        val top = Ui.hbox(this)
        top.addView(header("CHOOSE YOUR CITY", "$open ${if (open == 1) "city" else "cities"} open" + (if (soon > 0) " · $soon coming soon" else "")),
            Ui.lp(0, Ui.WRAP, 1f))
        top.addView(Ui.outline(this, "RULES", 11f, UiIcon.BOOK, italic = true) { go(RulesActivity::class.java) }, Ui.lp(Ui.WRAP, Ui.u(32f)))
        val rep = FrameLayout(this)
        val repBtn = Ui.hbox(this, Gravity.CENTER).apply { background = Ui.grad(5f); setPadding(Ui.u(12f), 0, Ui.u(12f), 0) }
        repBtn.addView(Ui.iconView(this, UiIcon.FLAG, Ui.TEXT), Ui.lp(Ui.u(12f), Ui.u(12f)))
        repBtn.addView(Ui.heading(this, "REPORTS", 11f), Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.u(6f) })
        repBtn.tap { go(ReportsActivity::class.java) }
        rep.addView(repBtn, Ui.flp(Ui.WRAP, Ui.u(32f), Gravity.BOTTOM))
        val badge = Ui.text(this, "", 8f, Ui.ACCENT, Ui.fBold).apply {
            gravity = Gravity.CENTER; background = Ui.oval(Color.WHITE); visibility = View.GONE
        }
        reportBadge = badge
        rep.addView(badge, Ui.flp(Ui.u(15f), Ui.u(15f), Gravity.TOP or Gravity.END).apply { rightMargin = -Ui.u(5f) })
        rep.clipChildren = false
        top.addView(rep, Ui.lp(Ui.WRAP, Ui.u(40f)).apply { leftMargin = Ui.u(8f) })
        page.addView(top, Ui.lp(Ui.MATCH, Ui.WRAP))
        // thin red line under the header
        page.addView(View(this).apply {
            background = android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Ui.ACCENT, Color.parseColor("#00A855F7")))
        }, Ui.lp(Ui.MATCH, Ui.u(1.5f)).apply { topMargin = Ui.u(8f) })

        val list = Ui.vbox(this)
        val selected = session.server().id
        for (s in EndlessConfig.SERVERS) list.addView(serverRow(s, s.id == selected), Ui.lp(Ui.MATCH, Ui.u(58f)).apply { topMargin = Ui.u(10f) })
        page.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(list) }, Ui.lp(Ui.MATCH, 0, 1f))
        content.addView(page, Ui.flp(Ui.MATCH, Ui.MATCH))
        (content.parent as? FrameLayout)?.clipChildren = false

        loadStatus()
        loadReportBadge()
    }

    private fun serverRow(s: EndlessConfig.Server, selected: Boolean): View {
        val row = Ui.hbox(this).apply {
            background = Ui.rect(Color.parseColor(if (selected) "#E0281A44" else "#D9160F24"), 6f,
                if (selected) Ui.ACCENT else Ui.STROKE, if (selected) 1.4f else 1f)
            setPadding(Ui.u(14f), 0, Ui.u(16f), 0)
            alpha = if (s.comingSoon) 0.75f else 1f
        }
        val left = Ui.vbox(this)
        val l1 = Ui.hbox(this)
        l1.addView(Ui.heading(this, s.name, 16f))
        when {
            s.comingSoon -> l1.addView(Ui.chip(this, "COMING SOON", Ui.ORANGE), Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.u(8f) })
            !s.bonus.isNullOrEmpty() -> l1.addView(Ui.chip(this, s.bonus, Ui.RED).apply { background = Ui.grad(3f) },
                Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.u(8f) })
        }
        left.addView(l1)
        val l2 = Ui.hbox(this)
        val bars = SignalBars(this)
        l2.addView(bars, Ui.lp(Ui.u(13f), Ui.u(9f)))
        val region = Ui.caps(this, if (s.comingSoon) "${s.region} · OPENING SOON" else "${s.region} · …", 8.5f, Ui.MUTED)
        l2.addView(region, Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.u(6f) })
        left.addView(l2, Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(5f) })
        row.addView(left, Ui.lp(0, Ui.WRAP, 1f))

        val mid = Ui.vbox(this)
        val m1 = Ui.hbox(this)
        m1.addView(Ui.text(this, "Online", 9.5f, Ui.MUTED), Ui.lp(0, Ui.WRAP, 1f))
        val count = Ui.text(this, if (s.comingSoon) "—" else "…", 9.5f, Ui.TEXT, Ui.fSemi)
        m1.addView(count)
        mid.addView(m1, Ui.lp(Ui.MATCH, Ui.WRAP))
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100; progress = 0
            progressDrawable = android.graphics.drawable.LayerDrawable(arrayOf(
                Ui.rect(Color.parseColor("#2E2345"), 2f),
                android.graphics.drawable.ClipDrawable(Ui.grad(2f, intArrayOf(Ui.CYAN, Color.parseColor("#22D3EE"))), Gravity.START,
                    android.graphics.drawable.ClipDrawable.HORIZONTAL)
            )).apply { setId(0, android.R.id.background); setId(1, android.R.id.progress) }
        }
        mid.addView(bar, Ui.lp(Ui.MATCH, Ui.u(4f)).apply { topMargin = Ui.u(5f) })
        row.addView(mid, Ui.lp(Ui.u(150f), Ui.WRAP).apply { rightMargin = Ui.u(26f) })

        if (s.comingSoon) {
            val soon = Ui.hbox(this)
            soon.addView(Ui.iconView(this, UiIcon.LOCK, Ui.MUTED), Ui.lp(Ui.u(11f), Ui.u(11f)))
            soon.addView(Ui.heading(this, "Soon", 13f, Ui.MUTED), Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.u(5f) })
            row.addView(soon, Ui.lp(Ui.u(70f), Ui.WRAP))
            row.tap { Ui.toast(content, "${s.name} opens soon – stay tuned!", false) }
        } else {
            row.addView(Ui.heading(this, "Join ›", 14f, Ui.ACCENT).apply { gravity = Gravity.END }, Ui.lp(Ui.u(70f), Ui.WRAP))
            row.tap {
                session.serverId = s.id
                go(CharacterActivity::class.java, finishThis = true)
            }
        }
        rows[s.id] = Row(bars, region, bar, count)
        return row
    }

    private fun loadStatus() {
        lifecycleScope.launch {
            val map = ServerStatus.loadSafe()
            for (s in EndlessConfig.SERVERS) {
                if (s.comingSoon) continue
                val r = rows[s.id] ?: continue
                val st = map[s.id] ?: continue
                r.bars.level = if (st.up) ServerStatus.pingLevel(st.pingMs) else 0
                r.bars.color = when { !st.up -> Ui.RED; st.pingMs >= 0 -> ServerStatus.pingColor(st.pingMs); else -> Ui.GREEN }
                val ping = if (st.pingMs >= 0) "${st.pingMs} MS" else if (st.up) "ONLINE" else "OFFLINE"
                r.region.text = "${s.region} · $ping"
                r.region.setTextColor(if (!st.up) Ui.RED else if (st.pingMs >= 0) ServerStatus.pingColor(st.pingMs) else Ui.GREEN)
                r.count.text = if (st.up) "${st.online} / ${st.max}" else "—"
                r.bar.progress = if (st.up && st.max > 0) (st.online * 100 / st.max).coerceIn(0, 100) else 0
            }
        }
    }

    /** number of the player's reports that got an answer (accepted / rejected) */
    private fun loadReportBadge() {
        val token = session.token ?: return
        lifecycleScope.launch {
            val n = try { EndlessApi.myReports(token).count { it.status != 0 } } catch (e: Exception) { 0 }
            reportBadge?.apply { text = if (n > 9) "9+" else n.toString(); visibility = if (n > 0) View.VISIBLE else View.GONE }
        }
    }
}

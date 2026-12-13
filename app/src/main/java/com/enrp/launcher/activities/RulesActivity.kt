package com.enrp.launcher.activities

import android.graphics.Color
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import com.enrp.launcher.ui.EndlessActivity
import com.enrp.launcher.ui.Ui
import com.enrp.launcher.ui.Ui.tap
import com.enrp.launcher.ui.UiIcon
import org.json.JSONObject

/**
 * ENDLESS: SERVER RULES – sections on the left, rule cards with punishments on the right, search on top.
 * Text: app/src/main/assets/endless/rules.json (edit it to change the rules – no code needed).
 * Every rule has a REPORT link that opens the report form with that rule selected.
 */
class RulesActivity : EndlessActivity() {

    private class Punish(val whenText: String, val what: String, val type: String)
    private class Rule(val num: String, val title: String, val text: String, val punish: List<Punish>)
    private class Section(val num: Int, val title: String, val rules: List<Rule>)

    private var sections = emptyList<Section>()
    private var notice = ""
    private var version = "1.0"
    private var subtitle = "Official Roleplay Regulations"
    private lateinit var side: LinearLayout
    private lateinit var body: LinearLayout
    private lateinit var bodyScroll: ScrollView
    private var current = -1   // -1 = important notice
    private val main = Handler(Looper.getMainLooper())

    override fun build() {
        load()
        val page = Ui.vbox(this)
        page.setPadding(Ui.u(18f), Ui.u(12f), Ui.u(18f), Ui.u(10f))

        val top = Ui.hbox(this)
        top.addView(header("SERVER RULES", "Version $version | $subtitle"), Ui.lp(0, Ui.WRAP, 1f))
        val (searchBox, search) = Ui.input(this, "Search: DM, green zone, ban…", UiIcon.SEARCH, maxLen = 40, size = 11.5f)
        top.addView(searchBox, Ui.lp(Ui.u(220f), Ui.WRAP))
        top.addView(Ui.primary(this, "REPORT", 11.5f) { go(ReportsActivity::class.java) }.apply {
            setCompoundDrawablesRelative(UiIcon(UiIcon.FLAG, Ui.TEXT).apply { setBounds(0, 0, Ui.u(12f), Ui.u(12f)) }, null, null, null)
            compoundDrawablePadding = Ui.u(6f)
            setPadding(Ui.u(14f), 0, Ui.u(14f), 0)
        }, Ui.lp(Ui.WRAP, Ui.u(34f)).apply { leftMargin = Ui.u(10f) })
        page.addView(top, Ui.lp(Ui.MATCH, Ui.WRAP))

        val row = Ui.hbox(this, Gravity.TOP)
        side = Ui.vbox(this)
        row.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(side) }, Ui.lp(Ui.u(175f), Ui.MATCH))
        body = Ui.vbox(this)
        bodyScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(body) }
        row.addView(bodyScroll, Ui.lp(0, Ui.MATCH, 1f).apply { leftMargin = Ui.u(12f) })
        page.addView(row, Ui.lp(Ui.MATCH, 0, 1f).apply { topMargin = Ui.u(12f) })
        content.addView(page, Ui.flp(Ui.MATCH, Ui.MATCH))

        search.addTextChangedListener(object : TextWatcher {
            private val run = Runnable { val q = search.text.toString().trim(); if (q.isEmpty()) showCurrent() else showSearch(q) }
            override fun afterTextChanged(s: Editable?) { main.removeCallbacks(run); main.postDelayed(run, 250) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })

        current = if (sections.isNotEmpty()) 0 else -1
        renderSide()
        showCurrent()
    }

    override fun onDestroy() { main.removeCallbacksAndMessages(null); super.onDestroy() }

    private fun load() {
        try {
            val o = JSONObject(assets.open("endless/rules.json").bufferedReader().use { it.readText() })
            version = o.optString("version", version)
            subtitle = o.optString("subtitle", subtitle)
            notice = o.optString("notice")
            val arr = o.getJSONArray("sections")
            sections = (0 until arr.length()).map { i ->
                val s = arr.getJSONObject(i)
                val rules = s.getJSONArray("rules")
                Section(i + 1, s.optString("title"), (0 until rules.length()).map { j ->
                    val r = rules.getJSONObject(j)
                    val pa = r.optJSONArray("punish")
                    Rule("${i + 1}.${j + 1}", r.optString("title"), r.optString("text"),
                        if (pa == null) emptyList() else (0 until pa.length()).map { k ->
                            val p = pa.getJSONObject(k); Punish(p.optString("when"), p.optString("what"), p.optString("type"))
                        })
                })
            }
        } catch (e: Exception) {
            notice = "The rules could not be loaded (assets/endless/rules.json)."
        }
    }

    // ---------------------------------------------------------------- sidebar
    private fun renderSide() {
        side.removeAllViews()
        side.addView(Ui.caps(this, "Start here", 8.5f, Ui.DIM), Ui.lp(Ui.WRAP, Ui.WRAP).apply { bottomMargin = Ui.u(6f) })
        side.addView(sideItem("!", "Important notice", null, current == -1) { current = -1; renderSide(); showCurrent() })
        side.addView(Ui.caps(this, "Server rules", 8.5f, Ui.DIM), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(12f); bottomMargin = Ui.u(6f) })
        for ((i, s) in sections.withIndex()) {
            side.addView(sideItem("%02d".format(s.num), s.title, s.rules.size, current == i) { current = i; renderSide(); showCurrent() },
                Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(5f) })
        }
    }

    private fun sideItem(num: String, title: String, count: Int?, on: Boolean, action: () -> Unit): View {
        val r = Ui.hbox(this).apply {
            background = Ui.rect(Color.parseColor(if (on) "#E02A1640" else "#B3160F24"), 4f, if (on) Ui.ACCENT else Ui.STROKE, 1f)
            setPadding(Ui.u(6f), Ui.u(6f), Ui.u(8f), Ui.u(6f))
        }
        r.addView(Ui.text(this, num, 8.5f, Ui.TEXT, Ui.fBold).apply {
            gravity = Gravity.CENTER; background = if (on || num == "!") Ui.grad(3f) else Ui.rect(Color.parseColor("#2E2345"), 3f)
        }, Ui.lp(Ui.u(20f), Ui.u(18f)))
        r.addView(Ui.ellipsize(Ui.text(this, title, 10f, if (on) Ui.TEXT else Color.parseColor("#D0FFFFFF"), Ui.fSemi)),
            Ui.lp(0, Ui.WRAP, 1f).apply { leftMargin = Ui.u(8f) })
        if (count != null) r.addView(Ui.text(this, count.toString(), 9f, Ui.MUTED, Ui.fSemi))
        return r.tap(action)
    }

    // ---------------------------------------------------------------- content
    private fun showCurrent() {
        body.removeAllViews()
        bodyScroll.scrollTo(0, 0)
        if (current < 0 || current >= sections.size) {
            body.addView(Ui.heading(this, "IMPORTANT NOTICE", 17f))
            body.addView(Ui.text(this, notice, 12f, Color.parseColor("#D9FFFFFF")).apply { setLineSpacing(0f, 1.35f) },
                Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(10f) })
            if (sections.isNotEmpty()) body.addView(Ui.primary(this, "READ THE RULES", 12f) { current = 0; renderSide(); showCurrent() },
                Ui.lp(Ui.WRAP, Ui.u(36f)).apply { topMargin = Ui.u(14f) })
            return
        }
        val s = sections[current]
        body.addView(Ui.heading(this, "%02d. %s".format(s.num, s.title.uppercase()), 16f))
        body.addView(Ui.text(this, "${s.rules.size} rules", 10f, Ui.MUTED), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(3f) })
        body.addView(legend(), Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(8f) })
        for (r in s.rules) body.addView(ruleCard(r), Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(10f) })
        body.addView(View(this), Ui.lp(Ui.MATCH, Ui.u(20f)))
    }

    private fun showSearch(q: String) {
        body.removeAllViews()
        bodyScroll.scrollTo(0, 0)
        val needle = q.lowercase()
        var found = 0
        body.addView(Ui.heading(this, "SEARCH: \"${q.uppercase()}\"", 15f))
        for (s in sections) for (r in s.rules) {
            val hay = (r.title + " " + r.text + " " + r.punish.joinToString(" ") { it.what }).lowercase()
            if (needle in hay || needle in s.title.lowercase()) {
                found++
                body.addView(Ui.caps(this, s.title, 8f, Ui.DIM), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(10f) })
                body.addView(ruleCard(r), Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(4f) })
            }
        }
        if (found == 0) body.addView(Ui.text(this, "Nothing found. Try another word.", 12f, Ui.MUTED), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(12f) })
    }

    private fun typeColor(type: String): Pair<Int, Int> = when (type) {
        "warn" -> Ui.YELLOW to Color.parseColor("#1A1405")
        "mute" -> Ui.CYAN to Color.parseColor("#04161C")
        "jail" -> Ui.ORANGE to Color.WHITE
        "ban" -> Ui.RED to Color.WHITE
        "perm" -> Color.parseColor("#9F1239") to Color.WHITE
        else -> Color.parseColor("#8B5CF6") to Color.WHITE
    }

    private fun legend(): View {
        val row = Ui.hbox(this)
        listOf("Warning" to "warn", "Mute" to "mute", "Jail" to "jail", "Ban" to "ban", "Permanent" to "perm", "Org / staff" to "org").forEach { (l, t) ->
            val (bg, fg) = typeColor(t)
            row.addView(Ui.chip(this, l, bg, fg, 8f), Ui.lp(Ui.WRAP, Ui.WRAP).apply { rightMargin = Ui.u(5f) })
        }
        return android.widget.HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(row) }
    }

    private fun ruleCard(r: Rule): View {
        val card = Ui.vbox(this).apply {
            background = Ui.rect(Color.parseColor("#D9160F24"), 6f, Ui.STROKE, 1f)
            setPadding(Ui.u(12f), Ui.u(10f), Ui.u(12f), Ui.u(10f))
        }
        val head = Ui.hbox(this)
        head.addView(Ui.text(this, r.num, 9f, Ui.TEXT, Ui.fBold).apply {
            gravity = Gravity.CENTER; background = Ui.grad(3f); setPadding(Ui.u(5f), Ui.u(2f), Ui.u(5f), Ui.u(2f))
        })
        head.addView(Ui.text(this, r.title, 12.5f, Ui.TEXT, Ui.fBold), Ui.lp(0, Ui.WRAP, 1f).apply { leftMargin = Ui.u(8f) })
        val rep = Ui.hbox(this)
        rep.addView(Ui.iconView(this, UiIcon.FLAG, Ui.RED), Ui.lp(Ui.u(10f), Ui.u(10f)))
        rep.addView(Ui.caps(this, "Report", 8.5f, Ui.RED), Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.u(4f) })
        rep.tap { go(ReportsActivity::class.java, extras = Bundle().apply { putString(ReportsActivity.EXTRA_RULE, r.title) }) }
        head.addView(rep)
        card.addView(head)
        card.addView(Ui.text(this, r.text, 11f, Color.parseColor("#C8FFFFFF")).apply { setLineSpacing(0f, 1.3f) },
            Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(7f) })
        if (r.punish.isNotEmpty()) {
            card.addView(Ui.caps(this, "Punishment", 8f, Ui.DIM), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(9f) })
            for (p in r.punish) {
                val (bg, fg) = typeColor(p.type)
                val pr = Ui.hbox(this)
                pr.addView(View(this).apply { background = Ui.oval(bg) }, Ui.lp(Ui.u(5f), Ui.u(5f)))
                pr.addView(Ui.text(this, p.whenText, 10.5f, Color.parseColor("#D0FFFFFF")), Ui.lp(Ui.u(130f), Ui.WRAP).apply { leftMargin = Ui.u(8f) })
                pr.addView(Ui.chip(this, p.what, bg, fg, 8.5f))
                card.addView(pr, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(5f) })
            }
        }
        return card
    }
}

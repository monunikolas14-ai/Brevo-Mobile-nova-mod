package com.enrp.launcher.activities

import android.graphics.Color
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.enrp.launcher.endless.EndlessApi
import com.enrp.launcher.endless.Session
import com.enrp.launcher.ui.EndlessActivity
import com.enrp.launcher.ui.Ui
import com.enrp.launcher.ui.Ui.tap
import com.enrp.launcher.ui.UiIcon
import com.enrp.launcher.utils.SystemUtils
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * ENDLESS: PLAYER REPORTS – report a rule breaker from the launcher.
 * Reports go to the database (endless_player_reports); admins see them in game (/lreports, /lreport,
 * /laccept, /lreject – force.pwn) and the player sees the status, punishment and answer here.
 */
class ReportsActivity : EndlessActivity() {

    companion object { const val EXTRA_RULE = "rule" }

    private val baseRules = listOf("DM - killing without reason", "Insults / harassment", "Cheats / hacks", "Bug abuse",
        "Non-RP behaviour", "Car ramming", "Green zone violation", "Metagaming", "Powergaming", "Leaving during RP", "Other")

    private lateinit var session: Session
    private lateinit var list: LinearLayout
    private lateinit var panel: LinearLayout
    private lateinit var panelScroll: ScrollView
    private var reports = emptyList<EndlessApi.Report>()
    private var myNames = emptyList<String>()
    private var openedId = 0   // 0 = new report form

    override fun build() {
        session = Session(this)
        if (session.token.isNullOrEmpty()) { finish(); return }
        val page = Ui.vbox(this)
        page.setPadding(Ui.u(18f), Ui.u(12f), Ui.u(18f), Ui.u(10f))

        val top = Ui.hbox(this)
        top.addView(header("PLAYER REPORTS", "Report a rule breaker on ${session.server().name}. Admins answer you here."), Ui.lp(0, Ui.WRAP, 1f))
        top.addView(Ui.iconButton(this, UiIcon.REFRESH, 34f) { reload() }, Ui.lp(Ui.u(34f), Ui.u(34f)))
        top.addView(Ui.primary(this, "NEW REPORT", 11.5f) { openedId = 0; showForm(); renderList() }.apply {
            setCompoundDrawablesRelative(UiIcon(UiIcon.FLAG, Ui.TEXT).apply { setBounds(0, 0, Ui.u(12f), Ui.u(12f)) }, null, null, null)
            compoundDrawablePadding = Ui.u(6f); setPadding(Ui.u(14f), 0, Ui.u(14f), 0)
        }, Ui.lp(Ui.WRAP, Ui.u(34f)).apply { leftMargin = Ui.u(8f) })
        page.addView(top, Ui.lp(Ui.MATCH, Ui.WRAP))

        val row = Ui.hbox(this, Gravity.TOP)
        val left = Ui.vbox(this)
        left.addView(Ui.caps(this, "My reports", 8.5f, Ui.DIM))
        list = Ui.vbox(this)
        left.addView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(list) }, Ui.lp(Ui.MATCH, 0, 1f).apply { topMargin = Ui.u(6f) })
        row.addView(left, Ui.lp(Ui.u(190f), Ui.MATCH))

        val card = Ui.vbox(this).apply { background = Ui.rect(Color.parseColor("#D9160F24"), 6f, Ui.STROKE, 1f) }
        panel = Ui.vbox(this).apply { setPadding(Ui.u(14f), Ui.u(12f), Ui.u(14f), Ui.u(14f)) }
        panelScroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(panel) }
        card.addView(panelScroll, Ui.lp(Ui.MATCH, Ui.MATCH))
        row.addView(card, Ui.lp(0, Ui.MATCH, 1f).apply { leftMargin = Ui.u(12f) })
        page.addView(row, Ui.lp(Ui.MATCH, 0, 1f).apply { topMargin = Ui.u(12f) })
        content.addView(page, Ui.flp(Ui.MATCH, Ui.MATCH))

        renderList()
        showForm()
        reload()
    }

    private fun reload() {
        val token = session.token ?: return
        EndlessApi.cachedCharacters(token)?.let { list -> myNames = list.map { it.name } }
        lifecycleScope.launch {
            // ENDLESS: both requests at the same time (before: one after the other); names come from the cache when fresh
            val names = async { try { EndlessApi.characters(token).map { it.name } } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null } }
            try {
                reports = EndlessApi.myReports(token)
            } catch (e: kotlinx.coroutines.CancellationException) { throw e
            } catch (e: Exception) { Ui.toast(content, e.message ?: "Could not load your reports", false) }
            names.await()?.let { myNames = it }
            renderList()
            if (openedId == 0) showForm() else reports.firstOrNull { it.id == openedId }?.let { showReport(it) }
        }
    }

    // ---------------------------------------------------------------- list
    private fun statusOf(r: EndlessApi.Report): Triple<String, Int, Int> = when (r.status) {
        1 -> Triple("ACCEPTED", Ui.GREEN, Color.parseColor("#04140A"))
        2 -> Triple("REJECTED", Ui.RED, Color.WHITE)
        else -> Triple("PENDING", Ui.YELLOW, Color.parseColor("#1A1405"))
    }

    private fun renderList() {
        list.removeAllViews()
        if (reports.isEmpty()) {
            list.addView(Ui.text(this, "No reports yet.\nSaw someone break the rules? Fill in the form.", 10.5f, Ui.MUTED).apply { setLineSpacing(0f, 1.3f) })
            return
        }
        for (r in reports) {
            val (label, color, fg) = statusOf(r)
            val on = r.id == openedId
            val item = Ui.vbox(this).apply {
                background = Ui.rect(Color.parseColor(if (on) "#E02A1640" else "#B3160F24"), 5f, if (on) Ui.ACCENT else Ui.STROKE, 1f)
                setPadding(Ui.u(9f), Ui.u(7f), Ui.u(9f), Ui.u(7f))
            }
            val l1 = Ui.hbox(this)
            l1.addView(View(this).apply { background = Ui.oval(color) }, Ui.lp(Ui.u(6f), Ui.u(6f)))
            l1.addView(Ui.ellipsize(Ui.text(this, "#${r.id} · ${r.violator}", 11f, Ui.TEXT, Ui.fBold)), Ui.lp(0, Ui.WRAP, 1f).apply { leftMargin = Ui.u(6f) })
            l1.addView(Ui.chip(this, label, color, fg, 7.5f))
            item.addView(l1)
            val sub = r.rule + if (r.status == 1 && r.punishment.isNotBlank()) " · ${r.punishment}" else ""
            item.addView(Ui.ellipsize(Ui.text(this, sub, 9.5f, Ui.MUTED)), Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(3f); leftMargin = Ui.u(12f) })
            item.tap { openedId = r.id; renderList(); showReport(r) }
            list.addView(item, Ui.lp(Ui.MATCH, Ui.WRAP).apply { bottomMargin = Ui.u(6f) })
        }
    }

    // ---------------------------------------------------------------- one report
    private fun showReport(r: EndlessApi.Report) {
        panel.removeAllViews(); panelScroll.scrollTo(0, 0)
        val (label, color, fg) = statusOf(r)
        val head = Ui.hbox(this)
        head.addView(Ui.heading(this, "REPORT #${r.id}", 17f), Ui.lp(0, Ui.WRAP, 1f))
        head.addView(Ui.chip(this, label, color, fg, 9f))
        panel.addView(head)
        val date = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault()).format(Date(r.createdAt * 1000L))
        panel.addView(Ui.text(this, "Sent $date by ${r.reporter}", 10f, Ui.MUTED), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(3f) })
        fun field(title: String, value: String, valueColor: Int = Ui.TEXT) {
            panel.addView(Ui.caps(this, title, 8f, Ui.DIM), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(10f) })
            panel.addView(Ui.text(this, value.ifBlank { "—" }, 12f, valueColor).apply { setLineSpacing(0f, 1.25f) }, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(3f) })
        }
        field("Violator", r.violator)
        field("Rule violated", r.rule)
        if (r.status == 1) field("Punishment", r.punishment, Ui.ORANGE)
        if (r.status != 0) field("Admin answer" + if (r.admin.isNotBlank()) " (${r.admin})" else "", r.answer, Ui.CYAN)
        else field("Status", "Waiting for an admin. You get the answer here.", Ui.YELLOW)
        field("Description", r.description)
        if (r.proof.isNotBlank()) {
            panel.addView(Ui.caps(this, "Proof", 8f, Ui.DIM), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(10f) })
            panel.addView(Ui.text(this, r.proof, 12f, Ui.CYAN).tap {
                if (r.proof.startsWith("http")) SystemUtils.openWebPage(this, r.proof)
            }, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(3f) })
        }
    }

    // ---------------------------------------------------------------- new report form
    private fun showForm() {
        panel.removeAllViews(); panelScroll.scrollTo(0, 0)
        panel.addView(Ui.heading(this, "NEW REPORT", 17f))
        panel.addView(Ui.text(this, "Goes straight to the admins. False reports can get you punished.", 10f, Ui.MUTED),
            Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(3f) })

        fun label(n: Int, t: String) = Ui.caps(this, "$n · $t", 8.5f, Ui.MUTED)

        // 1 + 2 side by side
        val two = Ui.hbox(this, Gravity.TOP)
        val c1 = Ui.vbox(this); val c2 = Ui.vbox(this)
        c1.addView(label(1, "Your name"))
        val (nameBox, name) = Ui.input(this, "Name_Surname", UiIcon.USER, maxLen = 24, size = 12f)
        val nameOk = Ui.iconView(this, UiIcon.CHECK, Ui.GREEN).apply { visibility = View.GONE }
        nameBox.addView(nameOk, Ui.flp(Ui.u(14f), Ui.u(14f), Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = Ui.u(10f) })
        c1.addView(nameBox, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(5f) })
        val chips = Ui.hbox(this)
        for (n in myNames) chips.addView(Ui.chip(this, n, Color.parseColor("#2E2345"), Ui.TEXT, 8.5f).tap { name.setText(n); name.setSelection(n.length) },
            Ui.lp(Ui.WRAP, Ui.WRAP).apply { rightMargin = Ui.u(5f) })
        c1.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(chips) }, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(5f) })

        c2.addView(label(2, "Violator name"))
        val (vioBox, vio) = Ui.input(this, "Name_Surname", UiIcon.TARGET, maxLen = 24, size = 12f)
        c2.addView(vioBox, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(5f) })
        c2.addView(Ui.text(this, "Exactly as shown in game, e.g. Rohan_Mehra", 9f, Ui.DIM), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(5f) })
        two.addView(c1, Ui.lp(0, Ui.WRAP, 1f))
        two.addView(c2, Ui.lp(0, Ui.WRAP, 1f).apply { leftMargin = Ui.u(12f) })
        panel.addView(two, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(12f) })

        val initialName = session.characterName?.takeIf { it in myNames } ?: myNames.firstOrNull() ?: ""
        name.setText(initialName)
        fun checkName() { nameOk.visibility = if (myNames.any { it.equals(name.text.toString().trim(), true) }) View.VISIBLE else View.GONE }
        name.addTextChangedListener(watch { checkName() })
        checkName()

        // 3 rule
        panel.addView(label(3, "Rule violated"), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(12f) })
        val preset = intent.getStringExtra(EXTRA_RULE)
        val rules = if (preset != null && baseRules.none { it.equals(preset, true) }) listOf(preset) + baseRules else baseRules
        var rule = preset?.let { p -> rules.firstOrNull { it.equals(p, true) } } ?: ""
        val ruleRow = FlowRow()
        val ruleViews = ArrayList<TextView>()
        fun paintRules() = ruleViews.forEach { v ->
            val on = v.text.toString() == rule
            v.background = if (on) Ui.grad(4f) else Ui.rect(Color.parseColor("#221838"), 4f, Ui.STROKE, 1f)
        }
        for (r in rules) {
            val v = Ui.text(this, r, 10.5f, Ui.TEXT, Ui.fSemi).apply { setPadding(Ui.u(9f), Ui.u(6f), Ui.u(9f), Ui.u(6f)) }
            v.tap { rule = r; paintRules() }
            ruleViews += v
            ruleRow.addView(v)
        }
        paintRules()
        panel.addView(ruleRow, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(6f) })

        // 4 description
        val descHead = Ui.hbox(this)
        descHead.addView(label(4, "Description"), Ui.lp(0, Ui.WRAP, 1f))
        val counter = Ui.text(this, "0 / 1500 · at least 30", 9f, Ui.DIM)
        descHead.addView(counter)
        panel.addView(descHead, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(12f) })
        val (descBox, desc) = Ui.input(this, "What happened, where and when? Example: At the bank around 20:15 he shot me 3 times without any role-play.", 0, maxLen = 1500, size = 11.5f)
        desc.isSingleLine = false
        desc.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
        desc.minLines = 3; desc.maxLines = 6; desc.gravity = Gravity.TOP or Gravity.START
        desc.addTextChangedListener(watch {
            val n = desc.text.length
            counter.text = "$n / 1500 · at least 30"
            counter.setTextColor(if (n >= 30) Ui.GREEN else Ui.DIM)
        })
        panel.addView(descBox, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(5f) })

        // 5 proof
        panel.addView(label(5, "Screenshot or video link"), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(12f) })
        val (proofBox, proof) = Ui.input(this, "https://… (imgur, YouTube, Discord, Google Drive)", 0, maxLen = 250, size = 11.5f)
        proof.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        panel.addView(proofBox, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(5f) })

        val error = Ui.text(this, "", 10.5f, Ui.RED, Ui.fSemi).apply { visibility = View.GONE }
        panel.addView(error, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(8f) })
        var send: TextView? = null
        send = Ui.primary(this, "SEND REPORT", 14f) {
            val btn = send ?: return@primary
            fun fail(m: String) { error.text = m; error.visibility = View.VISIBLE }
            val me = name.text.toString().trim()
            val bad = vio.text.toString().trim()
            val text = desc.text.toString().trim()
            val link = proof.text.toString().trim()
            val mine = myNames.firstOrNull { it.equals(me, true) }
            if (mine == null) { fail("\"Your name\" must be one of your characters."); return@primary }
            if (!Regex("^[A-Za-z]{2,16}_[A-Za-z]{2,16}$").matches(bad)) { fail("Write the violator's name as Name_Surname."); return@primary }
            if (bad.equals(mine, true)) { fail("You can't report yourself."); return@primary }
            if (rule.isBlank()) { fail("Pick the rule that was broken."); return@primary }
            if (text.length < 30) { fail("Describe what happened (at least 30 characters)."); return@primary }
            if (!link.startsWith("http://") && !link.startsWith("https://")) { fail("Add a link to a screenshot or video as proof."); return@primary }
            error.visibility = View.GONE
            Ui.hideKeyboard(panel)
            btn.isEnabled = false; btn.text = "SENDING…"
            val token = session.token ?: return@primary
            lifecycleScope.launch {
                try {
                    val id = EndlessApi.createReport(token, session.server().id, mine, bad, rule, text, link)
                    Ui.toast(content, "Report #$id sent. Admins will answer here.")
                    openedId = id
                    reload()
                } catch (e: kotlinx.coroutines.CancellationException) { throw e
                } catch (e: Exception) {
                    fail(e.message ?: "Could not send the report.")
                    btn.isEnabled = true; btn.text = "SEND REPORT"
                }
            }
        }
        panel.addView(send, Ui.lp(Ui.MATCH, Ui.u(42f)).apply { topMargin = Ui.u(6f) })
    }

    private fun watch(after: () -> Unit) = object : TextWatcher {
        override fun afterTextChanged(s: Editable?) = after()
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
    }

    /** simple wrapping row for the rule chips */
    private inner class FlowRow : android.view.ViewGroup(this@ReportsActivity) {
        private val gap = Ui.u(6f)
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val maxW = MeasureSpec.getSize(widthMeasureSpec)
            var x = 0; var y = 0; var lineH = 0
            for (i in 0 until childCount) {
                val c = getChildAt(i)
                c.measure(MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
                if (x > 0 && x + c.measuredWidth > maxW) { x = 0; y += lineH + gap; lineH = 0 }
                x += c.measuredWidth + gap
                lineH = maxOf(lineH, c.measuredHeight)
            }
            setMeasuredDimension(maxW, y + lineH)
        }
        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val maxW = r - l
            var x = 0; var y = 0; var lineH = 0
            for (i in 0 until childCount) {
                val c = getChildAt(i)
                if (x > 0 && x + c.measuredWidth > maxW) { x = 0; y += lineH + gap; lineH = 0 }
                c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
                x += c.measuredWidth + gap
                lineH = maxOf(lineH, c.measuredHeight)
            }
        }
    }
}

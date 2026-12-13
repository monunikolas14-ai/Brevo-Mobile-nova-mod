package com.enrp.launcher.activities

import android.graphics.Color
import android.graphics.drawable.ClipDrawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.LayerDrawable
import android.text.Editable
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextWatcher
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.lifecycle.lifecycleScope
import com.enrp.launcher.endless.EndlessApi
import com.enrp.launcher.endless.EndlessConfig
import com.enrp.launcher.endless.Session
import com.enrp.launcher.ui.Barcode
import com.enrp.launcher.ui.EndlessActivity
import com.enrp.launcher.ui.LogoMark
import com.enrp.launcher.ui.SuitFigure
import com.enrp.launcher.ui.Ui
import com.enrp.launcher.ui.Ui.tap
import com.enrp.launcher.ui.UiIcon
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.random.Random

/**
 * YOUR CHARACTERS – up to 3 cards. Tap = select, hold = delete, empty card = create.
 * PLAY AS … → spawn point screen → loading → game.
 */
class CharacterActivity : EndlessActivity() {

    private lateinit var session: Session
    private var characters: List<EndlessApi.Character> = emptyList()
    private var selected: String? = null
    private lateinit var cards: LinearLayout
    private lateinit var playBtn: TextView
    private var loading: TextView? = null

    private val maleFirst = listOf("Arjun", "Rohan", "Alex", "Max", "Daniel", "Victor", "Leon", "Kabir", "Vikram", "Oscar", "Shadow", "Aryan")
    private val femaleFirst = listOf("Meera", "Anna", "Sofia", "Priya", "Alice", "Diana", "Kiara", "Mila", "Kate", "Lina", "Isha", "Zara")
    private val lastNames = listOf("Rathore", "Mehra", "Kapoor", "Stone", "Carter", "Miller", "Grant", "Hayes", "Malhotra", "King", "Woods", "Verma")

    override fun build() {
        session = Session(this)
        selected = session.characterName
        val page = Ui.vbox(this)
        page.setPadding(Ui.u(18f), Ui.u(12f), Ui.u(18f), Ui.u(10f))

        val top = Ui.hbox(this)
        top.addView(header("YOUR CHARACTERS"), Ui.lp(0, Ui.WRAP, 1f))
        top.addView(Ui.text(this, "Server: ${session.server().name}", 11.5f, Ui.ACCENT, Ui.fBold).apply { letterSpacing = 0.06f }
            .tap { go(ChooseServerActivity::class.java, finishThis = true) })
        page.addView(top, Ui.lp(Ui.MATCH, Ui.WRAP))

        val area = FrameLayout(this)
        cards = Ui.hbox(this, Gravity.CENTER)
        area.addView(cards, Ui.flp(Ui.MATCH, Ui.MATCH))
        val wait = Ui.text(this, "Loading your characters…", 12f, Ui.MUTED, Ui.fSemi).apply {
            background = Ui.rect(Color.parseColor("#E6160F24"), 6f, Ui.STROKE, 1f)
            setPadding(Ui.u(14f), Ui.u(9f), Ui.u(14f), Ui.u(9f)); visibility = View.GONE
        }
        loading = wait
        area.addView(wait, Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.CENTER))
        page.addView(area, Ui.lp(Ui.MATCH, 0, 1f).apply { topMargin = Ui.u(10f); leftMargin = Ui.u(20f); rightMargin = Ui.u(20f) })

        val bottom = Ui.hbox(this)
        bottom.addView(Ui.text(this, "Hold a card to delete the character", 10.5f, Ui.DIM), Ui.lp(0, Ui.WRAP, 1f))
        playBtn = Ui.primary(this, "CREATE OR SELECT A CHARACTER", 14f) { play() }
        bottom.addView(playBtn, Ui.lp(Ui.u(250f), Ui.u(44f)))
        page.addView(bottom, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(10f) })
        content.addView(page, Ui.flp(Ui.MATCH, Ui.MATCH))

        // ENDLESS: draw the last known list at once (usually prefetched on the home screen), refresh behind it
        session.token?.let { t -> EndlessApi.cachedCharacters(t)?.let { applyList(it) } }
        renderCards()
        loadCharacters()
    }

    // ================================================================== list
    private var loadJob: kotlinx.coroutines.Job? = null

    private fun applyList(list: List<EndlessApi.Character>, select: String? = null) {
        characters = list
        if (select != null) selected = select
        if (characters.none { it.name == selected }) selected = if (characters.size == 1) characters[0].name else null
        selected?.let { EndlessApi.prefetchSpawnOptions(session.token, it) }
    }

    private fun loadCharacters(select: String? = null, justCreated: EndlessApi.Character? = null) {
        val token = session.token ?: run { finish(); return }
        if (loadJob?.isActive == true) return          // ENDLESS: one request at a time
        // the spinner only when there is nothing to show yet
        loading?.visibility = if (characters.isEmpty() && EndlessApi.cachedCharacters(token) == null) View.VISIBLE else View.GONE
        loadJob = lifecycleScope.launch {
            try {
                var list = EndlessApi.characters(token)
                // a character created a moment ago is shown even if the list does not contain it yet
                if (justCreated != null && list.none { it.name.equals(justCreated.name, true) }) list = list + justCreated
                applyList(list, select)
                renderCards()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                renderCards()
                Ui.message(this@CharacterActivity, root, "CONNECTION ERROR", e.message ?: "Try again later.")
            } finally {
                loading?.visibility = View.GONE
            }
        }
    }

    private fun renderCards() {
        cards.removeAllViews()
        // like before: a single character stands in the middle
        val order: List<EndlessApi.Character?> = when (characters.size) {
            0 -> listOf(null, null, null)
            1 -> listOf(null, characters[0], null)
            2 -> listOf(characters[0], characters[1], null)
            else -> characters.take(EndlessConfig.MAX_CHARACTERS)
        }
        order.forEachIndexed { i, c ->
            cards.addView(if (c == null) emptyCard() else characterCard(c),
                Ui.lp(0, Ui.MATCH, 1f).apply { if (i > 0) leftMargin = Ui.u(14f) })
        }
        val sel = characters.firstOrNull { it.name == selected }
        if (sel != null) { playBtn.text = "PLAY AS ${sel.name.uppercase()}"; Ui.setPrimaryEnabled(playBtn, true) }
        else { playBtn.text = "CREATE OR SELECT A CHARACTER"; Ui.setPrimaryEnabled(playBtn, false) }
    }

    private fun cardFrame(on: Boolean) = FrameLayout(this).apply {
        background = if (on) LayerDrawable(arrayOf(
            GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#B33A0E1E"), Color.parseColor("#D9120B14"))).apply { cornerRadius = Ui.uf(6f) },
            Ui.rect(Color.TRANSPARENT, 6f, Ui.ACCENT, 1.6f)))
        else Ui.rect(Color.parseColor("#9916141D"), 6f, Color.parseColor("#4DFFFFFF"), 1f)
        clipToOutline = true
    }

    private fun emptyCard(): View {
        val card = cardFrame(false)
        card.addView(SuitFigure(this).apply { active = false; alpha = 0.55f }, Ui.flp(Ui.MATCH, Ui.MATCH).apply { topMargin = Ui.u(14f); bottomMargin = Ui.u(30f) })
        val mid = Ui.vbox(this, Gravity.CENTER_HORIZONTAL)
        val plus = FrameLayout(this).apply { background = Ui.rect(Color.parseColor("#CC120B1E"), 3f, Ui.ACCENT, 1.2f) }
        plus.addView(Ui.iconView(this, UiIcon.PLUS, Ui.ACCENT), Ui.flp(Ui.u(16f), Ui.u(16f), Gravity.CENTER))
        mid.addView(plus, Ui.lp(Ui.u(36f), Ui.u(36f)))
        mid.addView(Ui.heading(this, "NEW\nCHARACTER", 13f, spacing = 0.14f).apply { gravity = Gravity.CENTER; paint.textSkewX = 0f },
            Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(10f) })
        card.addView(mid, Ui.flp(Ui.WRAP, Ui.WRAP, Gravity.CENTER).apply { topMargin = Ui.u(30f) })
        return card.tap {
            if (characters.size >= EndlessConfig.MAX_CHARACTERS) Ui.toast(content, "You already have ${EndlessConfig.MAX_CHARACTERS} characters.", false)
            else showCreate()
        }
    }

    private fun characterCard(c: EndlessApi.Character): View {
        val on = c.name == selected
        val card = cardFrame(on)
        card.addView(SuitFigure(this).apply { active = true; female = c.sex == 2; alpha = if (on) 1f else 0.8f },
            Ui.flp(Ui.MATCH, Ui.MATCH).apply { topMargin = Ui.u(10f); bottomMargin = Ui.u(52f) })
        val info = Ui.vbox(this, Gravity.CENTER_HORIZONTAL).apply { setPadding(Ui.u(6f), Ui.u(8f), Ui.u(6f), Ui.u(10f)) }
        info.addView(Ui.ellipsize(Ui.text(this, c.name, 14f, Ui.TEXT, Ui.fBlack)))
        val parts = mutableListOf(if (c.sex == 2) "Female" else "Male", c.age.toString())
        if (c.origin > 0) parts += EndlessApi.originName(c.origin)
        val line = parts.joinToString(" · ") + (if (on) "  ·  Selected" else "")
        info.addView(Ui.ellipsize(Ui.text(this, line, 10f, if (on) Ui.ACCENT else Ui.MUTED, Ui.fBold)), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(3f) })
        info.addView(Ui.text(this, "Level ${c.level} · ${com.enrp.game.gui.endless.Money.inr(c.cash)}", 9f, Ui.DIM), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(3f) })
        card.addView(info, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM))
        card.tap {
            if (selected == c.name) play() else {
                selected = c.name; renderCards()
                EndlessApi.prefetchSpawnOptions(session.token, c.name)   // spawn screen opens ready
            }
        }
        card.setOnLongClickListener { confirmDelete(c); true }
        return card
    }

    private fun confirmDelete(c: EndlessApi.Character) {
        Ui.confirm(this, root, "DELETE ${c.name.uppercase()}?",
            "The character is removed from your account. Its game progress stays on the server, so the name stays reserved and cannot be used again.",
            "DELETE", danger = true) {
            val token = session.token ?: return@confirm
            lifecycleScope.launch {
                try {
                    EndlessApi.deleteCharacter(token, c.name)
                    if (selected == c.name) { selected = null; session.characterName = null }
                    Ui.toast(content, "${c.name} was deleted.")
                    // ENDLESS: the cache was updated by deleteCharacter – no second request needed
                    applyList(EndlessApi.cachedCharacters(token) ?: characters.filterNot { it.name == c.name })
                    renderCards()
                } catch (e: kotlinx.coroutines.CancellationException) { throw e
                } catch (e: Exception) { Ui.message(this@CharacterActivity, root, "COULD NOT DELETE", e.message ?: "Try again later.") }
            }
        }
    }

    private var leaving = false

    private fun play() {
        if (leaving) return                          // ENDLESS: double tap on the card / PLAY button
        val c = characters.firstOrNull { it.name == selected } ?: return
        leaving = true
        session.characterName = c.name
        EndlessApi.prefetchSpawnOptions(session.token, c.name)
        session.spawnChoice = 0
        go(LoadGameActivity::class.java, finishThis = true)   // BREVO: the gamemode picks the spawn
    }

    // ================================================================== create
    private fun showCreate() {
        val (_, col, close) = Ui.overlay(this, root, 720f)
        col.setPadding(Ui.u(16f), Ui.u(16f), Ui.u(16f), Ui.u(16f))
        val row = Ui.hbox(this, Gravity.TOP)
        col.addView(row, Ui.lp(Ui.MATCH, Ui.WRAP))

        var sex = 1
        var age = 21
        var origin = 0
        val idNo = "END-%06d".format(Random.nextInt(0, 1_000_000))

        // ---------- left: citizen ID preview
        val left = Ui.vbox(this)
        // ENDLESS: big character stage – switches between the male and the female figure, with a coloured glow
        val stage = FrameLayout(this).apply { clipToOutline = true }
        val stageFigure = SuitFigure(this).apply { active = true; glow = true }
        stage.addView(stageFigure, Ui.flp(Ui.MATCH, Ui.MATCH).apply { setMargins(0, Ui.u(10f), 0, Ui.u(26f)) })
        val stageLabel = Ui.heading(this, "MALE", 13f).apply { gravity = Gravity.CENTER; letterSpacing = 0.2f }
        stage.addView(stageLabel, Ui.flp(Ui.MATCH, Ui.WRAP, Gravity.BOTTOM).apply { bottomMargin = Ui.u(6f) })
        left.addView(stage, Ui.lp(Ui.MATCH, Ui.u(150f)))
        left.addView(Ui.caps(this, "Citizen ID preview", 9.5f, Color.parseColor("#CCFFFFFF")), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(10f) })
        val id = Ui.vbox(this).apply { background = Ui.rect(Color.parseColor("#1A1822"), 7f, Color.parseColor("#33FFFFFF"), 1f); clipToOutline = true }
        val idHead = Ui.hbox(this).apply { background = Ui.grad(0f); setPadding(Ui.u(8f), Ui.u(6f), Ui.u(8f), Ui.u(6f)) }
        idHead.addView(LogoMark(this), Ui.lp(Ui.u(18f), Ui.u(18f)))
        idHead.addView(Ui.heading(this, "${EndlessConfig.BRAND} ${EndlessConfig.BRAND_SUB}", 10.5f), Ui.lp(0, Ui.WRAP, 1f).apply { leftMargin = Ui.u(5f) })
        idHead.addView(Ui.caps(this, "Citizen ID", 7.5f, Ui.TEXT))
        id.addView(idHead)
        val idBody = Ui.hbox(this, Gravity.TOP).apply { setPadding(Ui.u(9f), Ui.u(9f), Ui.u(9f), Ui.u(4f)) }
        val photo = FrameLayout(this).apply { background = Ui.rect(Color.parseColor("#2A2030"), 5f, Color.parseColor("#33FFFFFF"), 1f) }
        val figure = SuitFigure(this).apply { active = true; glow = false }
        photo.addView(figure, Ui.flp(Ui.MATCH, Ui.MATCH).apply { setMargins(Ui.u(4f), Ui.u(4f), Ui.u(4f), Ui.u(4f)) })
        idBody.addView(photo, Ui.lp(Ui.u(50f), Ui.u(66f)))
        val facts = Ui.vbox(this)
        facts.addView(Ui.caps(this, "Name", 7.5f))
        val idName = Ui.ellipsize(Ui.text(this, "Name_Surname", 12.5f, Ui.TEXT, Ui.fBlack))
        facts.addView(idName, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(2f) })
        facts.addView(Ui.caps(this, "Age · Origin", 7.5f), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(5f) })
        val idAge = Ui.text(this, "21 · —", 11.5f, Ui.TEXT, Ui.fSemi)
        facts.addView(idAge, Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(2f) })
        facts.addView(Ui.caps(this, "ID No.", 7.5f), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(5f) })
        facts.addView(Ui.text(this, idNo, 11f, Ui.CYAN, Ui.fMono), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(2f) })
        idBody.addView(facts, Ui.lp(0, Ui.WRAP, 1f).apply { leftMargin = Ui.u(9f) })
        id.addView(idBody)
        id.addView(Barcode(this).apply { seed = idNo.hashCode().toLong() }, Ui.lp(Ui.MATCH, Ui.u(18f)).apply { setMargins(Ui.u(9f), Ui.u(4f), Ui.u(9f), 0) })
        id.addView(Ui.text(this, "ISSUED  " + SimpleDateFormat("dd.MM.yyyy", Locale.US).format(Date()), 8.5f, Ui.MUTED, Ui.fMono),
            Ui.lp(Ui.WRAP, Ui.WRAP).apply { setMargins(Ui.u(9f), Ui.u(4f), Ui.u(9f), Ui.u(8f)) })
        left.addView(id, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(6f) })
        left.addView(Ui.text(this, "English letters only, 2 to 16 for each part (max 24 in total). Example: Arjun_Rathore.", 9.5f, Ui.MUTED)
            .apply { setLineSpacing(0f, 1.25f) }, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(8f) })
        row.addView(left, Ui.lp(Ui.u(215f), Ui.WRAP))

        // ---------- right: form
        val form = Ui.vbox(this)
        form.addView(Ui.heading(this, "CREATE CHARACTER", 18f))
        val names = Ui.hbox(this)
        val (firstBox, first) = Ui.input(this, "First name", maxLen = 16, size = 12.5f)
        val (lastBox, last) = Ui.input(this, "Last name", maxLen = 16, size = 12.5f)
        names.addView(firstBox, Ui.lp(0, Ui.WRAP, 1f))
        names.addView(lastBox, Ui.lp(0, Ui.WRAP, 1f).apply { leftMargin = Ui.u(8f) })
        names.addView(Ui.iconButton(this, UiIcon.DICE, 38f) {
            val f = (if (sex == 2) femaleFirst else maleFirst).random()
            first.setText(f); last.setText(lastNames.filter { it != f }.random())
        }, Ui.lp(Ui.u(38f), Ui.u(38f)).apply { leftMargin = Ui.u(8f) })
        form.addView(names, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(10f) })
        val nameInfo = Ui.text(this, "", 10f, Ui.MUTED, Ui.fSemi)
        form.addView(nameInfo, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(4f) })

        // gender
        form.addView(Ui.caps(this, "Gender", 9f), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(10f) })
        val genders = Ui.hbox(this)
        fun genderBtn(icon: Int, label: String) = Ui.hbox(this, Gravity.CENTER_VERTICAL).apply {
            setPadding(Ui.u(12f), 0, Ui.u(12f), 0)
            addView(Ui.iconView(this@CharacterActivity, icon, Ui.TEXT), Ui.lp(Ui.u(16f), Ui.u(16f)))
            addView(Ui.text(this@CharacterActivity, label, 14.5f, Ui.TEXT, Ui.fBold).apply { gravity = Gravity.CENTER }, Ui.lp(0, Ui.WRAP, 1f))
        }
        val male = genderBtn(UiIcon.MALE, "Male")
        val female = genderBtn(UiIcon.FEMALE, "Female")
        genders.addView(male, Ui.lp(0, Ui.u(44f), 1f))
        genders.addView(female, Ui.lp(0, Ui.u(44f), 1f).apply { leftMargin = Ui.u(8f) })
        form.addView(genders, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(5f) })

        // age
        val ageHead = Ui.hbox(this)
        ageHead.addView(Ui.caps(this, "Age", 9f), Ui.lp(0, Ui.WRAP, 1f))
        val ageValue = Ui.heading(this, "21", 15f, Ui.ACCENT2)
        val born = Ui.text(this, "", 10.5f, Ui.MUTED)
        ageHead.addView(ageValue); ageHead.addView(born, Ui.lp(Ui.WRAP, Ui.WRAP).apply { leftMargin = Ui.u(5f) })
        form.addView(ageHead, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(10f) })
        val slider = SeekBar(this).apply {
            max = 80 - 18; progress = age - 18
            progressDrawable = LayerDrawable(arrayOf(
                Ui.rect(Color.parseColor("#2E2345"), 2f),
                ClipDrawable(Ui.grad(2f), Gravity.START, ClipDrawable.HORIZONTAL)
            )).apply {
                setId(0, android.R.id.background); setId(1, android.R.id.progress)
                for (i in 0..1) { setLayerHeight(i, Ui.u(4f)); setLayerGravity(i, Gravity.CENTER_VERTICAL or Gravity.FILL_HORIZONTAL) }
            }
            thumb = GradientDrawable().apply {
                shape = GradientDrawable.OVAL; setColor(Ui.ACCENT2); setStroke(Ui.u(2f), Color.parseColor("#33FFFFFF"))
                setSize(Ui.u(14f), Ui.u(14f))
            }
            splitTrack = false
        }
        form.addView(slider, Ui.lp(Ui.MATCH, Ui.u(22f)).apply { topMargin = Ui.u(2f) })

        // origin
        form.addView(Ui.caps(this, "Origin", 9f), Ui.lp(Ui.WRAP, Ui.WRAP).apply { topMargin = Ui.u(6f) })
        val originRow = Ui.hbox(this)
        val originViews = EndlessApi.ORIGINS.mapIndexed { i, o ->
            Ui.text(this, o, 11.5f, Ui.TEXT, Ui.fBold).apply { setPadding(Ui.u(11f), Ui.u(7f), Ui.u(11f), Ui.u(7f)) }
                .also { v -> originRow.addView(v, Ui.lp(Ui.WRAP, Ui.WRAP).apply { if (i > 0) leftMargin = Ui.u(6f) }) }
        }
        form.addView(HorizontalScrollView(this).apply { isHorizontalScrollBarEnabled = false; addView(originRow) },
            Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(5f) })

        // ENDLESS: what the new character gets (real values from EndlessConfig)
        form.addView(Ui.text(this, "Start money: ${com.enrp.game.gui.endless.Money.inr(EndlessConfig.START_CASH)}  ·  starter skin is given at random",
            10.5f, Ui.MUTED, Ui.fSemi).apply {
            background = Ui.rect(Color.parseColor("#661A1426"), 5f, Ui.STROKE, 1f)
            setPadding(Ui.u(10f), Ui.u(7f), Ui.u(10f), Ui.u(7f))
        }, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(10f) })

        // rules
        val agreeText = SpannableStringBuilder("I agree to the ")
        val a = agreeText.length
        agreeText.append("server rules")
        agreeText.setSpan(object : ClickableSpan() {
            override fun onClick(widget: View) = go(RulesActivity::class.java)
            override fun updateDrawState(ds: android.text.TextPaint) { ds.color = Ui.CYAN; ds.isUnderlineText = false }
        }, a, agreeText.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val agree = Ui.check(this, agreeText, 11.5f)
        (agree.row.getChildAt(1) as? TextView)?.movementMethod = LinkMovementMethod.getInstance()
        form.addView(agree.row, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(10f) })

        val error = Ui.text(this, "", 10.5f, Ui.RED, Ui.fSemi).apply { visibility = View.GONE }
        form.addView(error, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(6f) })

        val buttons = Ui.hbox(this)
        buttons.addView(Ui.outline(this, "CANCEL", 13f, italic = true) { close() }, Ui.lp(0, Ui.u(42f), 1f))
        var create: TextView? = null
        create = Ui.primary(this, "CREATE CHARACTER", 13.5f) {
            val btn = create ?: return@primary
            val f = cap(first.text.toString().trim()); val l = cap(last.text.toString().trim())
            val nameRx = Regex("^[A-Za-z]{2,16}$")
            fun fail(m: String) { error.text = m; error.visibility = View.VISIBLE }
            if (!nameRx.matches(f) || !nameRx.matches(l)) { fail("First and last name: English letters only, 2 to 16 each."); return@primary }
            val full = "${f}_$l"
            if (full.length > 24) { fail("The full name is ${full.length} characters – the game allows 24. Use a shorter name."); return@primary }
            if (origin == 0) { fail("Pick an origin."); return@primary }
            if (!agree.checked) { fail("Please agree to the server rules."); return@primary }
            val token = session.token ?: return@primary
            error.visibility = View.GONE
            Ui.hideKeyboard(form)
            btn.isEnabled = false; btn.text = "CREATING…"
            val pool = if (sex == 1) EndlessConfig.MALE_SKINS else EndlessConfig.FEMALE_SKINS
            val skin = pool.random()
            lifecycleScope.launch {
                try {
                    EndlessApi.createCharacter(token, full, sex, skin, age, origin)
                    val created = EndlessApi.Character(full, sex, skin, 1, EndlessConfig.START_CASH, false, age, origin)
                    close()
                    Ui.toast(content, "$full was created!")
                    // ENDLESS: the new character is known exactly – shown at once, no reload request
                    applyList(characters.filterNot { it.name.equals(full, true) } + created, select = full)
                    renderCards()
                } catch (e: kotlinx.coroutines.CancellationException) { throw e
                } catch (e: Exception) {
                    fail(e.message ?: "Could not create the character.")
                    btn.isEnabled = true; btn.text = "CREATE CHARACTER"
                }
            }
        }
        buttons.addView(create, Ui.lp(0, Ui.u(42f), 2f).apply { leftMargin = Ui.u(10f) })
        form.addView(buttons, Ui.lp(Ui.MATCH, Ui.WRAP).apply { topMargin = Ui.u(8f) })
        row.addView(form, Ui.lp(0, Ui.WRAP, 1f).apply { leftMargin = Ui.u(18f) })

        // ---------- live preview
        fun refresh() {
            val f = cap(first.text.toString().trim()); val l = cap(last.text.toString().trim())
            idName.text = if (f.isEmpty() && l.isEmpty()) "Name_Surname" else "${f.ifEmpty { "Name" }}_${l.ifEmpty { "Surname" }}"
            idAge.text = "$age · ${if (origin > 0) EndlessApi.originName(origin) else "—"}"
            ageValue.text = age.toString()
            born.text = "born ${Calendar.getInstance().get(Calendar.YEAR) - age}"
            figure.female = sex == 2
            stageFigure.female = sex == 2
            stageLabel.text = if (sex == 2) "FEMALE" else "MALE"
            stage.background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(
                Color.parseColor(if (sex == 2) "#66E04BF0" else "#66A855F7"), Color.parseColor("#E6120B1E"))).apply {
                cornerRadius = Ui.uf(7f); setStroke(Ui.u(1f), if (sex == 2) Ui.ACCENT2 else Ui.ACCENT)
            }
            val fullLen = f.length + 1 + l.length
            nameInfo.text = when {
                f.isEmpty() && l.isEmpty() -> "Name_Surname · max 24 characters"
                fullLen > 24 -> "${f}_$l · $fullLen/24 – too long"
                else -> "${f.ifEmpty { "Name" }}_${l.ifEmpty { "Surname" }} · $fullLen/24"
            }
            nameInfo.setTextColor(if (fullLen > 24) Ui.RED else Ui.MUTED)
            male.background = if (sex == 1) Ui.grad(5f) else Ui.rect(Color.parseColor("#221838"), 5f, Ui.STROKE, 1f)
            female.background = if (sex == 2) Ui.grad(5f) else Ui.rect(Color.parseColor("#221838"), 5f, Ui.STROKE, 1f)
            originViews.forEachIndexed { i, v ->
                v.background = if (origin == i + 1) Ui.grad(5f) else Ui.rect(Color.parseColor("#221838"), 5f, Ui.STROKE, 1f)
            }
            val ok = f.length >= 2 && l.length >= 2 && origin > 0 && agree.checked
            create?.let { Ui.setPrimaryEnabled(it, ok); it.isEnabled = true }   // stays tappable: shows what is missing
        }
        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = refresh()
            override fun beforeTextChanged(s: CharSequence?, a2: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a2: Int, b: Int, c: Int) {}
        }
        first.addTextChangedListener(watcher); last.addTextChangedListener(watcher)
        male.tap { sex = 1; refresh() }
        female.tap { sex = 2; refresh() }
        originViews.forEachIndexed { i, v -> v.tap { origin = i + 1; refresh() } }
        agree.onChange = { refresh() }
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { age = 18 + p; refresh() }
            override fun onStartTrackingTouch(s: SeekBar?) {}
            override fun onStopTrackingTouch(s: SeekBar?) {}
        })
        refresh()
    }

    /** "shADOW" -> "Shadow" */
    private fun cap(s: String): String = if (s.isEmpty()) s else s.substring(0, 1).uppercase() + s.substring(1).lowercase()
}

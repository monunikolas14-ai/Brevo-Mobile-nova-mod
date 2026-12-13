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
 * "Available actions" opened by a long press on a player or a vehicle (native SelectEntity.cpp asks the
 * server, the server decides what is allowed and sends the menu).
 *
 *  server -> client 1: {"title","sub","back":0/1,"items":[{"k":key,"t":title,"e":emojiKey,"m":1 = submenu,
 *                       "in":"input hint" (optional), "n":1 numeric input}]}
 *  server -> client 2: {"ok","msg"}  result banner
 *  client -> server 10: "<key>"  or  "<key>|<input>"
 */
class InteractionMenu : GlassPanel(dimBackground = false) {

    private lateinit var titleView: TextView
    private lateinit var subView: TextView
    private lateinit var list: LinearLayout
    private lateinit var inputBox: LinearLayout
    private lateinit var inputField: EditText
    private lateinit var inputTitle: TextView
    private var inputKey = ""

    override fun build(root: FrameLayout) {
        // the game stays usable around the menu: only the column and the close button take touches
        root.isClickable = false
        root.isFocusable = false

        val col = G.vbox(Gravity.END).apply { setPadding(0, G.u(12f), G.u(14f), G.u(12f)) }
        val w = (ctx.resources.displayMetrics.widthPixels * 0.33f).toInt()
        root.addView(col, G.flp(w, G.MATCH, Gravity.END))

        titleView = G.title("AVAILABLE ACTIONS", 30f).apply { setShadowLayer(G.uf(4f), 0f, G.uf(1f), Color.parseColor("#99000000")) }
        subView = G.ellipsize(G.text("", 11f, Color.parseColor("#E6FFFFFF")).apply {
            setShadowLayer(G.uf(3f), 0f, G.uf(1f), Color.parseColor("#99000000"))
        })
        col.addView(titleView, G.lp(G.WRAP, G.WRAP))
        col.addView(subView, G.lp(G.WRAP, G.WRAP).apply { bottomMargin = G.u(8f) })

        list = G.vbox()
        col.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(list) }, G.lp(G.MATCH, 0, 1f))

        // inline input (price / amount / reason)
        inputBox = G.vbox().apply {
            background = G.rect(Color.parseColor("#F2FFFFFF"), 10f)
            setPadding(G.u(12f), G.u(10f), G.u(12f), G.u(10f))
            visibility = View.GONE
            isClickable = true
        }
        inputTitle = G.text("", 12f, Color.parseColor("#1C1A2E"), bold = true)
        inputField = G.input("", maxLen = 64).apply {
            setTextColor(Color.parseColor("#1C1A2E")); setHintTextColor(Color.parseColor("#80000000"))
            background = G.rect(Color.parseColor("#1A000000"), 8f)
        }
        val row = G.hbox(Gravity.END)
        row.addView(G.button("Cancel", Color.TRANSPARENT, Color.parseColor("#1C1A2E")) { inputBox.visibility = View.GONE; G.hideKeyboard(inputField) })
        row.addView(G.button("OK", Color.parseColor("#1C1A2E")) { submitInput() }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(6f) })
        inputBox.addView(inputTitle)
        inputBox.addView(inputField, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(6f) })
        inputBox.addView(row, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(6f) })
        col.addView(inputBox, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(6f) })

        // close button (bottom centre, white)
        val closeBtn = FrameLayout(ctx).apply {
            background = G.oval(Color.parseColor("#F2FFFFFF"))
            elevation = G.uf(4f)
            addView(android.widget.ImageView(ctx).apply {
                setImageResource(R.drawable.eui_close); setColorFilter(Color.parseColor("#1C1A2E"))
            }, G.flp(G.u(24f), G.u(24f), Gravity.CENTER))
        }.onTap { close() }
        root.addView(closeBtn, G.flp(G.u(46f), G.u(46f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = G.u(12f) })

        col.translationX = w.toFloat()
        col.animate().translationX(0f).setDuration(200).start()
    }

    private fun item(o: JSONObject): View {
        val more = o.optInt("m") == 1
        val isBack = o.optString("k") == "back"
        val btn = G.hbox().apply {
            // ENDLESS: white glass buttons
            background = G.rect(if (isBack) Color.parseColor("#D9E8E6F5") else Color.parseColor("#F2FFFFFF"), 10f)
            elevation = G.uf(2f)
            setPadding(G.u(14f), G.u(9f), G.u(14f), G.u(9f))
        }
        val emo = EMOJI[o.optString("e")] ?: ""
        btn.addView(G.text(emo, 18f, Color.parseColor("#1C1A2E"), gravity = Gravity.CENTER), G.lp(G.u(28f), G.WRAP))
        btn.addView(G.ellipsize(G.title(o.optString("t").uppercase(), 21f, Color.parseColor("#1C1A2E"))),
            G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(10f) })
        if (more) btn.addView(G.text("→", 18f, Color.parseColor("#80000000"), bold = true))
        btn.onTap {
            val key = o.optString("k")
            if (o.has("in")) {
                inputKey = key
                inputTitle.text = o.optString("t")
                inputField.hint = o.optString("in")
                inputField.inputType = if (o.optInt("n") == 1) android.text.InputType.TYPE_CLASS_NUMBER else android.text.InputType.TYPE_CLASS_TEXT
                inputField.setText("")
                inputBox.visibility = View.VISIBLE
                inputField.requestFocus()
            } else send(10, key)
        }
        return btn
    }

    private fun submitInput() {
        val v = G.clean(inputField.text.toString())
        if (v.isEmpty()) { notice("Field is empty", false); return }
        G.hideKeyboard(inputField)
        inputBox.visibility = View.GONE
        send(10, "$inputKey|${Emoji.toCodes(v)}")
    }

    override fun onPacket(action: Int, json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { return }
        when (action) {
            1 -> {
                titleView.text = o.optString("title", "AVAILABLE ACTIONS")
                subView.text = o.optString("sub")
                inputBox.visibility = View.GONE
                list.removeAllViews()
                val items = o.optJSONArray("items") ?: return
                for (i in 0 until items.length()) {
                    val v = item(items.getJSONObject(i))
                    list.addView(v, G.lp(G.MATCH, G.WRAP).apply { bottomMargin = G.u(7f) })
                    v.alpha = 0f; v.translationX = G.uf(30f)
                    v.animate().alpha(1f).translationX(0f).setStartDelay(i * 25L).setDuration(160).start()
                }
            }
            2 -> notice(o.optString("msg"), o.optInt("ok") == 1)
        }
    }

    companion object {
        /** icon keys used by the server -> emoji (drawn as Fluent 3D) */
        val EMOJI = mapOf(
            "family" to "👨‍👩‍👧", "property" to "🏠", "offer" to "🤝", "documents" to "📄", "org" to "🏢",
            "police" to "🛡️", "back" to "⬅️", "cuff" to "⛓️", "uncuff" to "🔓", "escort" to "🚶", "frisk" to "🔍",
            "arrest" to "🚓", "wanted" to "🚨", "invite" to "➕", "kick" to "🚪", "promote" to "⬆️", "demote" to "⬇️",
            "skin" to "👕", "hands" to "🤝", "hug" to "🤗", "kiss" to "💋", "grab" to "✋", "five" to "🙌", "scare" to "😱",
            "car" to "🚗", "lock" to "🔒", "unlock" to "🔓", "repair" to "🔧", "license" to "📱", "pass" to "🪪",
            "med" to "🩺", "military" to "🎖️", "money" to "💵", "house" to "🏡", "mute" to "🔇", "engine" to "🔑",
            "fuel" to "⛽", "info" to "ℹ️",
        )
    }
}

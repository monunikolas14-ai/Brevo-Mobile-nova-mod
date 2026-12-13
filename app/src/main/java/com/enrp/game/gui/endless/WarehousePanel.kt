package com.enrp.game.gui.endless

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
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
 * BREVO MOBILE RP: faction weapons warehouse. UI 112 over packet 254.
 *  server -> client 1 {"n","mats","items":[{"w","n","t","c","a","x"}]}, 2 {"ok","msg"}
 *  client -> server 11 "take|weaponId|ammo"
 */
class WarehousePanel : UiPanel {
    companion object { const val UI = 112 }

    private val act = Samp.activity
    private var root: FrameLayout? = null
    private var data = JSONObject()
    private var sel = 0
    private var ammo = 0
    private var sh = 0

    private val GOLD = c("#F5B54A")
    private val GREEN = c("#5FD3A6")
    private fun c(s: String) = Color.parseColor(s)
    private fun px(f: Float) = (sh * f).toInt()
    private fun pxf(f: Float) = sh * f

    init {
        val dm = act.resources.displayMetrics
        sh = minOf(dm.widthPixels, dm.heightPixels)
    }

    override fun receivePacket(actionId: Int, json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { JSONObject() }
        when (actionId) {
            1 -> { val first = root == null; data = o; ensureRoot(); if (first) { sel = 0; ammo = item(0)?.optInt("a") ?: 1 }; render() }
            2 -> G.toast(o.optString("msg"))
        }
    }

    override fun destroy() { val r = root ?: return; root = null; (r.parent as? ViewGroup)?.removeView(r) }
    override fun toggle(show: Boolean) { root?.visibility = if (show) View.VISIBLE else View.GONE }

    private fun close() {
        NewUiList.forget(this)
        val r = root ?: return
        root = null
        r.animate().alpha(0f).setDuration(120).withEndAction { (r.parent as? ViewGroup)?.removeView(r) }.start()
    }

    private fun items(): JSONArray = data.optJSONArray("items") ?: JSONArray()
    private fun item(i: Int): JSONObject? = items().optJSONObject(i)
    private fun mats() = data.optInt("mats")

    private fun tv(s: String, size: Float, color: Int = Color.WHITE, bold: Boolean = true) = TextView(act).apply {
        text = s; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_PX, pxf(size)); includeFontPadding = false
        typeface = if (bold) G.fontBold else G.fontRegular
    }

    private fun ensureRoot() {
        if (root != null) return
        val r = FrameLayout(act).apply { setBackgroundColor(c("#99000000")); isClickable = true; alpha = 0f }
        r.setOnClickListener { close() }
        root = r
        act.findViewById<FrameLayout>(R.id.ui_layout)?.addView(r, FrameLayout.LayoutParams(G.MATCH, G.MATCH))
        r.animate().alpha(1f).setDuration(160).start()
    }

    private fun render() {
        val r = root ?: return
        r.removeAllViews()
        val panel = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL; isClickable = true
            background = GradientDrawable().apply { setColor(c("#F2171410")); cornerRadius = pxf(0.04f); setStroke(maxOf(1, px(0.003f)), c("#806A4A24")) }
            setPadding(px(0.04f), px(0.035f), px(0.04f), px(0.035f))
        }
        // header
        val head = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(FrameLayout(act).apply {
            background = GradientDrawable().apply { setColor(GOLD); cornerRadius = pxf(0.022f) }
            addView(ImageView(act).apply { setImageResource(R.drawable.nova_sp_apartment); setColorFilter(c("#2A1A08")) }, FrameLayout.LayoutParams(px(0.055f), px(0.055f), Gravity.CENTER))
        }, LinearLayout.LayoutParams(px(0.1f), px(0.1f)))
        head.addView(LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            addView(tv("WAREHOUSE", 0.05f).apply { letterSpacing = 0.06f })
            addView(tv(data.optString("n"), 0.03f, GOLD, false), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.008f) })
        }, LinearLayout.LayoutParams(0, G.WRAP, 1f).apply { leftMargin = px(0.03f) })
        head.addView(LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.END
            addView(tv("Materials", 0.03f, c("#CCFFFFFF"), false))
            addView(tv("${mats()}", 0.05f, GOLD), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.006f) })
        })
        head.addView(FrameLayout(act).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(c("#22FFFFFF")) }
            addView(ImageView(act).apply { setImageResource(R.drawable.nova_pm_close); setColorFilter(Color.WHITE) }, FrameLayout.LayoutParams(px(0.035f), px(0.035f), Gravity.CENTER))
        }.onTap { close() }, LinearLayout.LayoutParams(px(0.07f), px(0.07f)).apply { leftMargin = px(0.03f) })
        panel.addView(head)

        // grid
        val grid = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val list = items()
        var i = 0
        while (i < list.length()) {
            val row = LinearLayout(act).apply { orientation = LinearLayout.HORIZONTAL }
            for (k in 0..1) {
                val idx = i + k
                if (idx < list.length()) row.addView(card(idx), LinearLayout.LayoutParams(0, G.WRAP, 1f).apply { if (k == 1) leftMargin = px(0.022f) })
                else row.addView(View(act), LinearLayout.LayoutParams(0, 1, 1f).apply { leftMargin = px(0.022f) })
            }
            grid.addView(row, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.022f) })
            i += 2
        }
        panel.addView(ScrollView(act).apply { isVerticalScrollBarEnabled = false; addView(grid) }, LinearLayout.LayoutParams(G.MATCH, 0, 1f).apply { topMargin = px(0.01f) })

        // selected weapon: ammo slider and cost
        val it = item(sel)
        if (it != null) {
            val c = it.optInt("c"); val mx = maxOf(1, it.optInt("x")); val a = it.optInt("a")
            if (ammo < 1 || ammo > mx) ammo = minOf(a, mx)
            val box = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                background = GradientDrawable().apply { setColor(c("#2A2218")); cornerRadius = pxf(0.025f) }
                setPadding(px(0.03f), px(0.025f), px(0.03f), px(0.025f))
            }
            val ammoTv = tv(if (mx > 1) "$ammo" else "1", 0.034f, GOLD)
            val costTv = tv("${c * ammo} materials", 0.032f, GOLD)
            box.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                addView(tv(it.optString("n"), 0.036f), LinearLayout.LayoutParams(0, G.WRAP, 1f))
                addView(tv(if (mx > 1) "Ammo: " else "Amount: ", 0.032f, c("#E6FFFFFF"), false))
                addView(ammoTv)
            })
            if (mx > 1) box.addView(SeekBar(act).apply {
                max = mx - 1; progress = ammo - 1
                progressTintList = android.content.res.ColorStateList.valueOf(GOLD)
                progressBackgroundTintList = android.content.res.ColorStateList.valueOf(c("#44FFFFFF"))
                thumbTintList = android.content.res.ColorStateList.valueOf(c("#2A2A2A"))
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(s: SeekBar?, p: Int, u: Boolean) { ammo = p + 1; ammoTv.text = "$ammo"; costTv.text = "${c * ammo} materials" }
                    override fun onStartTrackingTouch(s: SeekBar?) {}
                    override fun onStopTrackingTouch(s: SeekBar?) {}
                })
            }, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.02f) })
            box.addView(LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(tv("Cost", 0.032f, c("#E6FFFFFF"), false), LinearLayout.LayoutParams(0, G.WRAP, 1f))
                addView(costTv)
            }, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.015f) })
            panel.addView(box, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.025f) })
            val enough = mats() >= c * ammo
            panel.addView(tv(if (enough) "Take weapon" else "Not enough materials", 0.034f, if (enough) Color.WHITE else c("#99FFFFFF")).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply { cornerRadius = pxf(0.02f); setColor(c("#14FFFFFF")); setStroke(maxOf(1, px(0.0025f)), c("#55FFFFFF")) }
            }.onTap { if (enough) try { NativeGui.nativeSendPacket(UI, 11, "take|${it.optInt("w")}|$ammo") } catch (e: Throwable) { } else G.toast("Not enough materials") },
                LinearLayout.LayoutParams(G.MATCH, px(0.1f)).apply { topMargin = px(0.022f) })
        }
        r.addView(panel, FrameLayout.LayoutParams(px(0.95f), px(0.94f), Gravity.CENTER))
    }

    private fun card(idx: Int): View {
        val it = item(idx) ?: return View(act)
        val per = it.optInt("c") * maxOf(1, it.optInt("a"))
        val stock = if (per > 0) mats() / per else 0
        val on = idx == sel
        return LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = pxf(0.022f); setColor(if (on) c("#2E2618") else c("#14100C"))
                setStroke(maxOf(1, px(if (on) 0.004f else 0.0022f)), if (on) GOLD else c("#33FFFFFF"))
            }
            setPadding(px(0.03f), px(0.022f), px(0.03f), px(0.022f))
            addView(tv(it.optString("n"), 0.036f))
            addView(tv(it.optString("t"), 0.028f, c("#B3FFFFFF"), false), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.008f) })
            addView(tv("In stock: $stock", 0.028f, if (stock > 0) GREEN else c("#FF6B6B"), false), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.014f) })
        }.onTap { sel = idx; ammo = it.optInt("a"); render() }
    }
}

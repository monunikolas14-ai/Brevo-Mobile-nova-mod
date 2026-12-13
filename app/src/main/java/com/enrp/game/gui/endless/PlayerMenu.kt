package com.enrp.game.gui.endless

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.enrp.game.R
import com.enrp.game.core.Samp
import com.enrp.game.gui.endless.G.onTap
import com.enrp.game.gui.hud.Chat
import com.enrp.launcher.storage.Storage1

/**
 * BREVO MOBILE RP: Player Menu (9-dots HUD button) and its Settings screen.
 * Client-side only: tiles send the matching server command, settings go to the native side.
 */
object PlayerMenu {

    private var outer: FrameLayout? = null
    private var sw = 0
    private var sh = 0

    private fun px(f: Float): Int = (sh * f).toInt()
    private fun pxf(f: Float): Float = sh * f
    private fun c(s: String) = Color.parseColor(s)

    private val BG_TOP = c("#FF8A4A1C")
    private val BG_BOT = c("#FF3A1A08")
    private val ORANGE = c("#FFF29A4A")
    private val YELLOW = c("#FFF5C542")

    fun isOpen() = outer != null

    fun open() {
        Handler(Looper.getMainLooper()).post {
            if (outer != null) return@post
            val act = Samp.activity
            val dm = act.resources.displayMetrics
            sw = maxOf(dm.widthPixels, dm.heightPixels); sh = minOf(dm.widthPixels, dm.heightPixels)
            val o = FrameLayout(act).apply {
                isClickable = true; isFocusable = true
                background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(c("#FF4A2410"), c("#FFB0662C"), c("#FF3A1A08")))
                alpha = 0f
            }
            outer = o
            act.findViewById<FrameLayout>(R.id.ui_layout)?.addView(o, FrameLayout.LayoutParams(G.MATCH, G.MATCH))
            showMenu()
            o.animate().alpha(1f).setDuration(160).start()
        }
    }

    fun close() {
        val o = outer ?: return
        outer = null
        o.animate().alpha(0f).setDuration(120).withEndAction { (o.parent as? ViewGroup)?.removeView(o) }.start()
    }

    // ---------------------------------------------------------------- helpers
    private fun tv(s: String, size: Float, color: Int, bold: Boolean = true) = TextView(Samp.activity).apply {
        text = s; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_PX, pxf(size))
        typeface = if (bold) G.fontBold else G.fontRegular; includeFontPadding = false
    }

    private fun closeButton(onClick: () -> Unit) = FrameLayout(Samp.activity).apply {
        background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }
        elevation = pxf(0.015f)
        addView(ImageView(context).apply { setImageResource(R.drawable.nova_pm_close); setColorFilter(c("#FF222222")) },
            FrameLayout.LayoutParams(px(0.06f), px(0.06f), Gravity.CENTER))
    }.onTap(onClick)

    private fun send(cmd: String) { close(); try { Chat.sendCommand(cmd) } catch (e: Throwable) { } }

    // ---------------------------------------------------------------- player menu
    private class Tile(val title: String, val sub: String, val color: String, val icon: Int, val weight: Float, val action: () -> Unit)

    private fun showMenu() {
        val o = outer ?: return
        o.removeAllViews()
        val ctx = Samp.activity
        val sideM = (sw * 0.135f).toInt()
        o.addView(tv("PLAYER MENU", 0.075f, Color.WHITE).apply { typeface = G.fontBold },
            FrameLayout.LayoutParams(G.WRAP, G.WRAP).apply { leftMargin = sideM; topMargin = px(0.07f) })
        o.addView(closeButton { close() }, FrameLayout.LayoutParams(px(0.105f), px(0.105f), Gravity.TOP or Gravity.END).apply {
            topMargin = px(0.07f); rightMargin = sideM - px(0.02f)
        })
        val rows = listOf(
            listOf(
                Tile("CHARACTER", "Your character\nstatistics", "#FFE5DC6A", R.drawable.nova_pm_person, 1.6f) { send("/stats") },
                Tile("FAMILY", "", "#FF8CD65A", R.drawable.nova_pm_family, 1.25f) { send("/mm") },
                Tile("ANIMATIONS", "", "#FFF07563", R.drawable.nova_pm_run, 1.6f) { send("/anim") },
                Tile("PROMO CODE", "", "#FF62A8EC", R.drawable.nova_pm_gift, 1.25f) { send("/promo") },
                Tile("FACTION", "Your organisation", "#FFF5C542", R.drawable.nova_fm_shield, 1.25f) { close(); FactionMenu.request() },
                Tile("REPORT", "Ask the admins", "#FFFFFFFF", R.drawable.nova_pm_help, 1.25f) { send("/report") }
            ),
            listOf(
                Tile("TRANSPORT", "", "#FFF0A55C", R.drawable.nova_pm_car, 2f) { send("/car") },
                Tile("NAVIGATOR", "", "#FF6ED0C4", R.drawable.nova_pm_compass, 1.25f) { send("/gps") },
                Tile("INVENTORY", "Store your items\nhere", "#FFD08A5C", R.drawable.nova_pm_bag, 2f) { send("/inv") },
                Tile("DONATE", "", "#FFCDEB5C", R.drawable.nova_pm_money, 1.25f) { send("/donate") },
                Tile("SETTINGS", "", "#FF7A86F0", R.drawable.nova_pm_gear, 1.25f) { showSettings(0) }
            )
        )
        val grid = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val gap = px(0.03f)
        rows.forEachIndexed { ri, row ->
            val line = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            row.forEachIndexed { i, t ->
                line.addView(tileView(t), LinearLayout.LayoutParams(0, G.MATCH, t.weight).apply { if (i > 0) leftMargin = gap })
            }
            grid.addView(line, LinearLayout.LayoutParams(G.MATCH, 0, 1f).apply { if (ri > 0) topMargin = gap })
        }
        o.addView(grid, FrameLayout.LayoutParams(G.MATCH, G.MATCH).apply {
            leftMargin = sideM; rightMargin = sideM; topMargin = px(0.19f); bottomMargin = px(0.09f)
        })
    }

    private fun tileView(t: Tile): View {
        val ctx = Samp.activity
        val col = c(t.color)
        val fill = Color.argb(70, Color.red(col), Color.green(col), Color.blue(col))
        return FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(fill, Color.argb(40, 20, 10, 5))).apply { cornerRadius = pxf(0.012f); setStroke(maxOf(1, px(0.0028f)), col) }
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
            val wide = t.weight >= 1.5f
            addView(ImageView(ctx).apply { setImageResource(t.icon); setColorFilter(col); scaleType = ImageView.ScaleType.FIT_END },
                FrameLayout.LayoutParams(px(if (wide) 0.28f else 0.2f), px(if (wide) 0.28f else 0.2f),
                    if (wide) Gravity.BOTTOM or Gravity.END else Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                    bottomMargin = -px(0.03f); if (wide) rightMargin = -px(0.02f)
                })
            val head = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                gravity = if (wide) Gravity.START else Gravity.CENTER_HORIZONTAL
                addView(tv(t.title, 0.036f, col).apply { maxLines = 1; gravity = if (wide) Gravity.START or Gravity.CENTER_VERTICAL else Gravity.CENTER; androidx.core.widget.TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(this, px(0.018f), px(0.036f), 1, android.util.TypedValue.COMPLEX_UNIT_PX) }, LinearLayout.LayoutParams(G.MATCH, px(0.042f)))
                if (t.sub.isNotEmpty()) addView(tv(t.sub, 0.026f, Color.WHITE, bold = false).apply {
                    if (!wide) gravity = Gravity.CENTER_HORIZONTAL
                }, LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.012f) })
            }
            addView(head, FrameLayout.LayoutParams(G.MATCH, G.WRAP, Gravity.TOP).apply {
                leftMargin = px(0.026f); rightMargin = px(0.02f); topMargin = px(0.026f)
            })
        }.onTap(t.action)
    }

    // ---------------------------------------------------------------- settings
    private var tab = 0
    private var content: LinearLayout? = null
    private val tabViews = ArrayList<View>()

    private fun showSettings(startTab: Int) {
        val o = outer ?: return
        o.removeAllViews(); tabViews.clear()
        val ctx = Samp.activity
        val sideM = (sw * 0.11f).toInt()
        val head = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.BOTTOM
            addView(tv("SETTINGS", 0.062f, Color.WHITE))
            addView(tv("/ PLAYER SYSTEM PREFERENCES", 0.026f, c("#E6FFFFFF"), bold = false), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply {
                leftMargin = px(0.03f); bottomMargin = px(0.008f)
            })
        }
        o.addView(head, FrameLayout.LayoutParams(G.WRAP, G.WRAP).apply { leftMargin = sideM; topMargin = px(0.045f) })
        o.addView(closeButton { showMenu() }, FrameLayout.LayoutParams(px(0.09f), px(0.09f), Gravity.TOP or Gravity.END).apply {
            topMargin = px(0.025f); rightMargin = (sw * 0.2f).toInt()
        })

        val body = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        // left: tabs + presets
        val left = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = panelBg()
            setPadding(0, px(0.015f), 0, px(0.025f))
        }
        val tabs = listOf("GRAPHICS" to R.drawable.nova_pm_monitor, "AUDIO" to R.drawable.nova_pm_volume,
            "CONTROLS" to R.drawable.nova_pm_pad, "INTERFACE" to R.drawable.nova_pm_grid)
        tabs.forEachIndexed { i, (name, icon) ->
            val row = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
                setPadding(px(0.05f), 0, px(0.02f), 0)
                addView(ImageView(ctx).apply { setImageResource(icon); setColorFilter(c("#E6FFFFFF")) }, LinearLayout.LayoutParams(px(0.05f), px(0.05f)))
                addView(tv(name, 0.034f, Color.WHITE), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { leftMargin = px(0.04f) })
            }.onTap { selectTab(i) }
            tabViews.add(row)
            left.addView(row, LinearLayout.LayoutParams(G.MATCH, px(0.105f)).apply { topMargin = px(0.006f) })
        }
        left.addView(View(ctx), LinearLayout.LayoutParams(G.MATCH, 0, 1f))
        left.addView(View(ctx).apply { setBackgroundColor(c("#33FFFFFF")) }, LinearLayout.LayoutParams(G.MATCH, maxOf(1, px(0.002f))).apply {
            leftMargin = px(0.03f); rightMargin = px(0.03f)
        })
        left.addView(tv("PERFORMANCE PRESET", 0.024f, c("#E6FFFFFF")), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply {
            leftMargin = px(0.03f); topMargin = px(0.03f); bottomMargin = px(0.018f)
        })
        val presets = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        listOf("FPS", "BALANCE", "ULTRA").forEachIndexed { i, p ->
            val sel = NovaNative.saved("preset", -1) == i
            presets.addView(tv(p, 0.024f, Color.WHITE).apply {
                gravity = Gravity.CENTER
                background = GradientDrawable().apply { setColor(c("#40000000")); cornerRadius = pxf(0.008f); setStroke(maxOf(1, px(0.003f)), if (sel) YELLOW else c("#40FFFFFF")) }
            }.onTap { applyPreset(i) }, LinearLayout.LayoutParams(0, px(0.085f), 1f).apply { if (i > 0) leftMargin = px(0.016f) })
        }
        left.addView(presets, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { leftMargin = px(0.03f); rightMargin = px(0.03f) })
        body.addView(left, LinearLayout.LayoutParams(0, G.MATCH, 1f))

        // right: content
        val right = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL; background = panelBg()
            setPadding(px(0.05f), px(0.04f), px(0.05f), px(0.03f))
        }
        val cont = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        content = cont
        right.addView(android.widget.ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(cont) }, LinearLayout.LayoutParams(G.MATCH, 0, 1f))
        right.addView(View(ctx).apply { setBackgroundColor(c("#33FFFFFF")) }, LinearLayout.LayoutParams(G.MATCH, maxOf(1, px(0.002f))))
        val bottom = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        bottom.addView(tv("RESET DEFAULTS", 0.026f, Color.WHITE).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(c("#22FFFFFF")); cornerRadius = pxf(0.008f); setStroke(maxOf(1, px(0.0025f)), c("#55FFFFFF")) }
        }.onTap { resetDefaults() }, LinearLayout.LayoutParams(px(0.33f), px(0.09f)))
        bottom.addView(View(ctx), LinearLayout.LayoutParams(0, 1, 1f))
        bottom.addView(tv("APPLIED", 0.026f, c("#B3FFFFFF")).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(c("#80C0702C")); cornerRadius = pxf(0.008f); setStroke(maxOf(1, px(0.0025f)), c("#66F29A4A")) }
        }, LinearLayout.LayoutParams(px(0.22f), px(0.09f)))
        right.addView(bottom, LinearLayout.LayoutParams(G.MATCH, G.WRAP).apply { topMargin = px(0.022f) })
        body.addView(right, LinearLayout.LayoutParams(0, G.MATCH, 2.75f).apply { leftMargin = px(0.032f) })

        o.addView(body, FrameLayout.LayoutParams(G.MATCH, G.MATCH).apply {
            leftMargin = sideM; rightMargin = (sw * 0.06f).toInt(); topMargin = px(0.135f); bottomMargin = px(0.03f)
        })
        selectTab(startTab)
    }

    private fun panelBg() = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(c("#8C5A2A10"), c("#B32A1206"))).apply {
        cornerRadius = pxf(0.016f); setStroke(maxOf(1, px(0.002f)), c("#40FFFFFF"))
    }

    private fun selectTab(i: Int) {
        tab = i
        tabViews.forEachIndexed { k, v ->
            v.background = if (k == i) android.graphics.drawable.LayerDrawable(arrayOf(
                GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, intArrayOf(c("#66F29A4A"), c("#10F29A4A"))),
                GradientDrawable().apply { setColor(YELLOW) })).apply { setLayerWidth(1, maxOf(2, px(0.008f))) } else null
        }
        val cont = content ?: return
        cont.removeAllViews()
        when (i) {
            0 -> buildGraphics(cont)
            1 -> buildAudio(cont)
            2 -> buildControls(cont)
            else -> buildInterface(cont)
        }
    }

    private fun section(cont: LinearLayout, title: String, sub: String) {
        cont.addView(tv(title, 0.036f, YELLOW))
        cont.addView(tv(sub, 0.026f, c("#E6FFFFFF"), bold = false), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.012f) })
        cont.addView(View(Samp.activity).apply { setBackgroundColor(c("#33FFFFFF")) }, LinearLayout.LayoutParams(G.MATCH, maxOf(1, px(0.002f))).apply { topMargin = px(0.03f) })
    }

    /** one settings row: label + description on the left, control on the right */
    private fun row(cont: LinearLayout, label: String, desc: String, control: View, controlW: Int) {
        val ctx = Samp.activity
        val r = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(0, px(0.03f), 0, px(0.03f))
        }
        val txt = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(tv(label, 0.031f, Color.WHITE))
            if (desc.isNotEmpty()) addView(tv(desc, 0.025f, c("#CCFFFFFF"), bold = false), LinearLayout.LayoutParams(G.WRAP, G.WRAP).apply { topMargin = px(0.01f) })
        }
        r.addView(txt, LinearLayout.LayoutParams(0, G.WRAP, 1f))
        r.addView(control, LinearLayout.LayoutParams(controlW, G.WRAP).apply { leftMargin = px(0.03f) })
        cont.addView(r)
        cont.addView(View(ctx).apply { setBackgroundColor(c("#22FFFFFF")) }, LinearLayout.LayoutParams(G.MATCH, maxOf(1, px(0.002f))))
    }

    private fun segmented(options: List<String>, selected: Int, enabled: (Int) -> Boolean, onPick: (Int) -> Unit): View {
        val ctx = Samp.activity
        val box = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            background = GradientDrawable().apply { setColor(c("#66200C04")); cornerRadius = pxf(0.01f); setStroke(maxOf(1, px(0.002f)), c("#40FFFFFF")) }
            setPadding(px(0.008f), px(0.008f), px(0.008f), px(0.008f))
        }
        fun paint() {
            for (k in 0 until box.childCount) {
                val v = box.getChildAt(k) as TextView
                val sel = v.tag == true
                v.background = if (sel) GradientDrawable().apply { setColor(ORANGE); cornerRadius = pxf(0.008f) } else null
                v.alpha = if (enabled(k)) 1f else 0.35f
            }
        }
        options.forEachIndexed { k, s ->
            box.addView(tv(s, 0.027f, Color.WHITE).apply {
                gravity = Gravity.CENTER; tag = (k == selected)
            }.onTap {
                if (!enabled(k)) { G.toast("Your screen does not support this"); return@onTap }
                for (q in 0 until box.childCount) box.getChildAt(q).tag = (q == k)
                paint(); onPick(k)
            }, LinearLayout.LayoutParams(0, px(0.08f), 1f))
        }
        paint()
        return box
    }

    private fun slider(value: Int, onChange: (Int) -> Unit): View {
        val ctx = Samp.activity
        val box = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val label = tv("$value%", 0.028f, YELLOW).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply { setColor(c("#33200C04")); cornerRadius = pxf(0.008f); setStroke(maxOf(1, px(0.002f)), c("#80F5C542")) }
        }
        val sb = SeekBar(ctx).apply {
            max = 100; progress = value
            progressTintList = android.content.res.ColorStateList.valueOf(ORANGE)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(c("#55FFFFFF"))
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, fromUser: Boolean) { label.text = "$p%" }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) { onChange(s?.progress ?: 0) }
            })
        }
        box.addView(sb, LinearLayout.LayoutParams(0, G.WRAP, 1f))
        box.addView(label, LinearLayout.LayoutParams(px(0.15f), px(0.075f)).apply { leftMargin = px(0.015f) })
        return box
    }

    private fun toggle(on: Boolean, onChange: (Boolean) -> Unit): View {
        val ctx = Samp.activity
        val w = px(0.15f); val h = px(0.085f)
        val track = FrameLayout(ctx)
        val knob = View(ctx).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) } }
        track.addView(knob, FrameLayout.LayoutParams(h - px(0.016f), h - px(0.016f), Gravity.CENTER_VERTICAL).apply { leftMargin = px(0.008f) })
        var state = on
        fun paint(anim: Boolean) {
            track.background = GradientDrawable().apply { setColor(if (state) ORANGE else c("#55FFFFFF")); cornerRadius = h / 2f }
            val tx = if (state) (w - h).toFloat() else 0f
            if (anim) knob.animate().translationX(tx).setDuration(120).start() else knob.translationX = tx
        }
        paint(false)
        track.onTap { state = !state; paint(true); onChange(state) }
        return FrameLayout(ctx).apply { addView(track, FrameLayout.LayoutParams(w, h, Gravity.END)) }
    }

    // ---- tabs
    private val FPS_OPTS = listOf(30, 60, 90, 120)
    private fun maxFps(): Float = try { Samp.maxFps.let { if (it < 30f) 60f else it } } catch (e: Throwable) { 60f }

    private fun buildGraphics(cont: LinearLayout) {
        section(cont, "GRAPHICS SETTINGS", "Tune visual quality and frame rate to match your phone")
        val cur = try { NovaNative.getFps() } catch (e: Throwable) { 60 }
        val sel = FPS_OPTS.indexOfFirst { it >= cur }.let { if (it < 0) 1 else it }
        row(cont, "Frame rate limit (FPS)", "Lower values save battery and keep the phone cooler",
            segmented(FPS_OPTS.map { "$it" }, sel, { k -> FPS_OPTS[k] <= maxFps() + 1f }) { k ->
                try { NovaNative.setFps(FPS_OPTS[k]) } catch (e: Throwable) { }
            }, px(0.62f))
        row(cont, "Draw distance", "How far you can see. Lower = more FPS",
            slider(NovaNative.saved("draw", 100)) { p -> NovaNative.save("draw", p); NovaNative.applyDrawDistance(p) }, px(0.62f))
        row(cont, "Dynamic shadows", "Real-time shadows of players and vehicles",
            toggle(NovaNative.saved("shadows", 1) == 1) { b -> NovaNative.save("shadows", if (b) 1 else 0); NovaNative.applyShadows(b) }, px(0.3f))
    }

    private fun buildAudio(cont: LinearLayout) {
        section(cont, "AUDIO SETTINGS", "Volume of the game sounds and the car radio")
        row(cont, "Sound effects", "Footsteps, engines, weapons, the city",
            slider(NovaNative.saved("sfx", 100)) { p -> NovaNative.save("sfx", p); try { NovaNative.setSfxVolume(p) } catch (e: Throwable) { } }, px(0.62f))
        row(cont, "Radio and music", "Car radio and background music",
            slider(NovaNative.saved("music", 100)) { p -> NovaNative.save("music", p); try { NovaNative.setMusicVolume(p) } catch (e: Throwable) { } }, px(0.62f))
    }

    private fun buildControls(cont: LinearLayout) {
        section(cont, "CONTROLS", "Keyboard and input preferences")
        row(cont, "Android keyboard", "Use the phone keyboard for chat and dialogs",
            toggle(try { Storage1.getBoolean("isAndroidKeyboard") } catch (e: Throwable) { false }) { b ->
                try { Storage1.setBoolean("isAndroidKeyboard", b) } catch (e: Throwable) { }
            }, px(0.3f))
        row(cont, "Damage informer", "Show the damage you deal and receive",
            flagToggle(NovaNative.FLAG_DAMAGE), px(0.3f))
    }

    private fun buildInterface(cont: LinearLayout) {
        section(cont, "INTERFACE", "What you see on the screen")
        row(cont, "FPS counter", "Show the current frame rate", flagToggle(NovaNative.FLAG_FPS_COUNTER), px(0.3f))
        row(cont, "Health and armour numbers", "Numbers on the health and armour bars", flagToggle(NovaNative.FLAG_HP_TEXT), px(0.3f))
        row(cont, "Hide nicknames and 3D texts", "Cleaner screen, slightly more FPS", flagToggle(NovaNative.FLAG_HIDE_TEXTS), px(0.3f))
        row(cont, "3D texts inside vehicles", "Show labels while driving", flagToggle(NovaNative.FLAG_3D_IN_CAR), px(0.3f))
    }

    private fun flagToggle(which: Int): View =
        toggle(try { NovaNative.getFlag(which) } catch (e: Throwable) { false }) { b -> try { NovaNative.setFlag(which, b) } catch (e: Throwable) { } }

    // ---- presets / defaults
    private fun applyPreset(i: Int) {
        val top = maxFps()
        val fps = when (i) { 0 -> if (top >= 90f) 90 else 60; 1 -> 60; else -> FPS_OPTS.last { it <= top + 1f } }
        val draw = when (i) { 0 -> 35; 1 -> 70; else -> 100 }
        val shadows = i == 2
        try { NovaNative.setFps(fps) } catch (e: Throwable) { }
        NovaNative.save("draw", draw); NovaNative.applyDrawDistance(draw)
        NovaNative.save("shadows", if (shadows) 1 else 0); NovaNative.applyShadows(shadows)
        NovaNative.save("preset", i)
        G.toast(listOf("FPS", "BALANCE", "ULTRA")[i] + " preset applied")
        showSettings(0)
    }

    private fun resetDefaults() {
        when (tab) {
            0 -> { try { NovaNative.setFps(60) } catch (e: Throwable) { }
                   NovaNative.save("draw", 100); NovaNative.applyDrawDistance(100)
                   NovaNative.save("shadows", 1); NovaNative.applyShadows(true); NovaNative.save("preset", -1) }
            1 -> { NovaNative.save("sfx", 100); NovaNative.save("music", 100)
                   try { NovaNative.setSfxVolume(100); NovaNative.setMusicVolume(100) } catch (e: Throwable) { } }
            2 -> { try { Storage1.setBoolean("isAndroidKeyboard", false); NovaNative.setFlag(NovaNative.FLAG_DAMAGE, true) } catch (e: Throwable) { } }
            else -> try {
                NovaNative.setFlag(NovaNative.FLAG_FPS_COUNTER, false); NovaNative.setFlag(NovaNative.FLAG_HP_TEXT, true)
                NovaNative.setFlag(NovaNative.FLAG_HIDE_TEXTS, false); NovaNative.setFlag(NovaNative.FLAG_3D_IN_CAR, true)
            } catch (e: Throwable) { }
        }
        selectTab(tab)
    }
}

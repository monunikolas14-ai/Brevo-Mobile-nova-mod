package com.enrp.game.gui.endless

import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.enrp.game.R
import com.enrp.game.data.skins.Skins
import com.enrp.game.gui.endless.G.onTap
import org.json.JSONArray
import org.json.JSONObject

/**
 * Inventory: Clothes (wardrobe), Accessories (6 worn slots), Weapons, Items.
 *  server -> client 1: {"skin","wear","duty","cash","coins","skins":[..],"acs":[6 models],"weap":[{"w","a"}],"items":[{"k","n","c","u"}]}
 *  server -> client 2: {"ok","msg"}
 *  client -> server 10 refresh, 11 wear skin "id", 12 take off accessory "slot", 13 use item "key"
 */
class InventoryPanel : GlassPanel(shellTitle = "Inventory") {

    private var data = JSONObject()
    private var tab = 0
    private lateinit var preview: ImageView
    private lateinit var slots: LinearLayout
    private lateinit var grid: GridLayout
    private lateinit var coins: TextView
    private val tabViews = ArrayList<View>()
    private var lastPreviewSkin = -1

    companion object {
        val SLOT_NAMES = listOf("HEAD", "GLASSES", "WATCH", "BANDANA", "HEADPHONES", "BAG")
        /** weapon id -> world model (for the 3D snapshot) */
        val WEAPON_MODEL = mapOf(1 to 331, 2 to 333, 3 to 334, 4 to 335, 5 to 336, 6 to 337, 7 to 338, 8 to 339, 9 to 341,
            10 to 321, 11 to 322, 12 to 323, 13 to 324, 14 to 325, 15 to 326, 16 to 342, 17 to 343, 18 to 344, 22 to 346,
            23 to 347, 24 to 348, 25 to 349, 26 to 350, 27 to 351, 28 to 352, 29 to 353, 30 to 355, 31 to 356, 32 to 372,
            33 to 357, 34 to 358, 35 to 359, 36 to 360, 37 to 361, 38 to 362, 39 to 363, 40 to 364, 41 to 365, 42 to 366,
            43 to 367, 44 to 368, 45 to 369, 46 to 371)
        val WEAPON_NAME = mapOf(1 to "Brass knuckles", 2 to "Golf club", 3 to "Nightstick", 4 to "Knife", 5 to "Bat", 6 to "Shovel",
            7 to "Pool cue", 8 to "Katana", 9 to "Chainsaw", 14 to "Flowers", 15 to "Cane", 16 to "Grenade", 17 to "Tear gas",
            18 to "Molotov", 22 to "Pistol", 23 to "Silenced pistol", 24 to "Desert Eagle", 25 to "Shotgun", 26 to "Sawn-off",
            27 to "Combat shotgun", 28 to "Micro Uzi", 29 to "MP5", 30 to "AK-47", 31 to "M4", 32 to "Tec-9", 33 to "Rifle",
            34 to "Sniper rifle", 41 to "Spray can", 42 to "Extinguisher", 43 to "Camera", 46 to "Parachute")
        val ITEM_EMOJI = mapOf("mask" to "🎭", "heal" to "🩹", "rope" to "🪢", "mats" to "🔩", "phone" to "📱", "boombox" to "📻")
    }

    override fun build(root: FrameLayout) {
        val page = G.vbox().apply { isClickable = true; setPadding(G.u(14f), G.u(8f), G.u(14f), G.u(8f)) }
        root.addView(page, G.flp(G.MATCH, G.MATCH))

        val top = G.hbox()
        top.addView(G.circleButton(R.drawable.eui_left, 32f, Color.TRANSPARENT) { close() }.apply { background = G.oval(Color.TRANSPARENT, Color.WHITE) })
        top.addView(G.title("INVENTORY", 26f), G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(14f) })
        coins = G.text("0", 16f, bold = true)
        top.addView(G.text("EC ", 16f, GlassColors.GOLD, bold = true))
        top.addView(coins)
        page.addView(top)

        val body = G.hbox(Gravity.TOP)
        page.addView(body, G.lp(G.MATCH, 0, 1f).apply { topMargin = G.u(8f) })

        // tabs
        val tabs = G.vbox(Gravity.CENTER_HORIZONTAL).apply { background = G.rect(Color.parseColor("#33000000"), 12f); setPadding(G.u(6f), G.u(6f), G.u(6f), G.u(6f)) }
        listOf("👕" to "Clothes", "🎒" to "Accessories", "🔫" to "Weapons", "📦" to "Items").forEachIndexed { i, (e, l) ->
            val t = G.vbox(Gravity.CENTER).apply {
                setPadding(G.u(6f), G.u(8f), G.u(6f), G.u(8f))
                addView(G.text(e, 20f, gravity = Gravity.CENTER))
                addView(G.text(l, 9f, gravity = Gravity.CENTER))
            }.onTap { tab = i; render() }
            tabViews.add(t)
            tabs.addView(t, G.lp(G.u(76f), G.WRAP).apply { bottomMargin = G.u(6f) })
        }
        body.addView(tabs, G.lp(G.WRAP, G.MATCH))

        // character preview
        preview = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        body.addView(preview, G.lp(0, G.MATCH, 0.9f))

        // slots column
        slots = G.vbox().apply { background = G.rect(Color.parseColor("#33000000"), 12f); setPadding(G.u(6f), G.u(6f), G.u(6f), G.u(6f)) }
        body.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(slots) }, G.lp(G.u(150f), G.MATCH).apply { leftMargin = G.u(8f) })

        // item grid
        grid = GridLayout(ctx).apply { columnCount = 4 }
        val gridWrap = G.vbox().apply { background = G.rect(Color.parseColor("#33000000"), 12f); setPadding(G.u(8f), G.u(8f), G.u(8f), G.u(8f)) }
        gridWrap.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(grid) }, G.lp(G.MATCH, G.MATCH))
        body.addView(gridWrap, G.lp(0, G.MATCH, 1.6f).apply { leftMargin = G.u(8f) })
        render()
    }

    private val cellW get() = ((hostW * 0.42f) / 4f).toInt()

    private fun card(label: String, sub: String = "", equipped: Boolean = false, accent: Int = GlassColors.PURPLE_ACC, onClick: (() -> Unit)? = null): Pair<LinearLayout, ImageView> {
        val iv = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        val c = G.vbox(Gravity.CENTER_HORIZONTAL).apply {
            background = G.rect(Color.parseColor("#2EFFFFFF"), 8f, if (equipped) GlassColors.GOLD else Color.parseColor("#4D0A84FF"), if (equipped) 2f else 1f)
            setPadding(G.u(4f), G.u(4f), G.u(4f), G.u(4f))
            addView(View(ctx).apply { setBackgroundColor(accent) }, G.lp(G.u(30f), G.u(2f)))
            addView(iv, G.lp(G.MATCH, G.u(64f)).apply { topMargin = G.u(4f) })
            addView(G.ellipsize(G.text(label, 8.5f, gravity = Gravity.CENTER)), G.lp(G.MATCH, G.WRAP))
            if (sub.isNotEmpty()) addView(G.ellipsize(G.text(sub, 8f, GlassColors.TEXT_DIM, gravity = Gravity.CENTER)), G.lp(G.MATCH, G.WRAP))
            if (equipped) addView(G.text("Equipped", 8f, Color.parseColor("#2A1A00"), true, Gravity.CENTER).apply { background = G.rect(GlassColors.YELLOW_BTN, 3f) },
                G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(2f) })
        }
        if (onClick != null) c.onTap(onClick)
        return c to iv
    }

    private fun addToGrid(v: View) {
        grid.addView(v, GridLayout.LayoutParams().apply { width = cellW - G.u(8f); height = GridLayout.LayoutParams.WRAP_CONTENT; setMargins(G.u(3f), G.u(3f), G.u(3f), G.u(3f)) })
    }

    private fun slotBox(label: String, model: Int, onClick: (() -> Unit)?): View {
        val iv = ImageView(ctx)
        val box = G.vbox(Gravity.CENTER).apply {
            background = G.rect(Color.parseColor("#2EFFFFFF"), 8f, Color.parseColor("#4D0A84FF"))
            setPadding(G.u(4f), G.u(6f), G.u(4f), G.u(6f))
            if (model > 0) { addView(iv, G.lp(G.u(46f), G.u(40f))); W.objectSnap(model, iv) }
            else addView(G.text("+", 20f, GlassColors.TEXT_DIM, gravity = Gravity.CENTER))
            addView(G.text(label, 9f, gravity = Gravity.CENTER))
        }
        if (onClick != null) box.onTap(onClick)
        return box
    }

    private fun render() {
        tabViews.forEachIndexed { i, v -> v.background = if (i == tab) G.rect(Color.parseColor("#33FFFFFF"), 10f, Color.parseColor("#FF64B5FF"), 1.5f) else null }
        coins.text = G.money(data.optLong("coins"))
        val skin = data.optInt("skin", -1)
        if (skin >= 0 && skin != lastPreviewSkin) { lastPreviewSkin = skin; W.skinSnap(skin, preview) }
        slots.removeAllViews()
        grid.removeAllViews()
        when (tab) {
            0 -> renderClothes()
            1 -> renderAccessories()
            2 -> renderWeapons()
            3 -> renderItems()
        }
        if (grid.childCount == 0) grid.addView(G.text("Empty", 11f, GlassColors.TEXT_DIM), GridLayout.LayoutParams().apply { setMargins(G.u(10f), G.u(10f), 0, 0) })
    }

    private fun renderClothes() {
        val skin = data.optInt("skin")
        val (suit, iv) = card("SUIT", "Skin $skin", accent = GlassColors.GREEN)
        W.skinSnap(skin, iv)
        slots.addView(suit, G.lp(G.MATCH, G.WRAP))
        if (data.optInt("duty") == 1) slots.addView(G.text("You are on duty (uniform). Finish the work day to change clothes.", 9f, GlassColors.GOLD),
            G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(6f) })
        val skins = data.optJSONArray("skins") ?: JSONArray()
        val wear = data.optInt("wear")
        for (i in 0 until skins.length()) {
            val s = skins.getInt(i)
            val name = try { Skins.getName(s) } catch (e: Exception) { "" }
            val (c, img) = card(if (name.isNotEmpty()) name else "SKIN (ID: $s)", if (name.isNotEmpty()) "ID: $s" else "", s == wear) {
                if (s != wear) send(11, s.toString())
            }
            W.skinSnap(s, img)
            addToGrid(c)
        }
    }

    private fun renderAccessories() {
        val acs = data.optJSONArray("acs") ?: JSONArray()
        val two = G.vbox()
        for (r in 0 until 3) {
            val line = G.hbox()
            for (c in 0 until 2) {
                val s = r * 2 + c
                val model = acs.optInt(s)
                line.addView(slotBox(SLOT_NAMES[s], model) {
                    if (model > 0) W.confirm(root, "Take off", "Take off the ${SLOT_NAMES[s].lowercase()} accessory?", "Take off") { send(12, s.toString()) }
                    else notice("Buy accessories in the accessory shop", false)
                }, G.lp(0, G.WRAP, 1f).apply { setMargins(G.u(2f), G.u(2f), G.u(2f), G.u(2f)) })
            }
            two.addView(line, G.lp(G.MATCH, G.WRAP))
        }
        slots.addView(two)
        for (s in 0 until 6) {
            val model = acs.optInt(s)
            if (model <= 0) continue
            val (c, iv) = card(SLOT_NAMES[s], "Model $model", true) {
                W.confirm(root, "Take off", "Take off this accessory?", "Take off") { send(12, s.toString()) }
            }
            W.objectSnap(model, iv)
            addToGrid(c)
        }
    }

    private fun renderWeapons() {
        slots.addView(G.text("Weapons you carry right now. They are removed on death or arrest.", 9.5f, GlassColors.TEXT_DIM))
        val w = data.optJSONArray("weap") ?: JSONArray()
        for (i in 0 until w.length()) {
            val o = w.getJSONObject(i)
            val id = o.optInt("w")
            val (c, iv) = card(WEAPON_NAME[id] ?: "Weapon $id", if (id >= 16) "Ammo: ${o.optInt("a")}" else "", accent = GlassColors.RED)
            WEAPON_MODEL[id]?.let { W.objectSnap(it, iv, 0f, 90f) }
            addToGrid(c)
        }
    }

    private fun renderItems() {
        slots.addView(G.text("Cash", 9.5f, GlassColors.TEXT_DIM))
        slots.addView(G.title("${G.inr(data.optLong("cash"))}", 18f, GlassColors.GREEN))
        val items = data.optJSONArray("items") ?: JSONArray()
        for (i in 0 until items.length()) {
            val o = items.getJSONObject(i)
            val key = o.optString("k")
            val usable = o.optInt("u") == 1
            val box = G.vbox(Gravity.CENTER_HORIZONTAL).apply {
                background = G.rect(Color.parseColor("#2EFFFFFF"), 8f, Color.parseColor("#4D0A84FF"))
                setPadding(G.u(4f), G.u(8f), G.u(4f), G.u(6f))
                addView(G.text(ITEM_EMOJI[key] ?: (if (key.startsWith("drug")) "💊" else "📦"), 28f, gravity = Gravity.CENTER))
                addView(G.ellipsize(G.text(o.optString("n"), 9f, gravity = Gravity.CENTER)), G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(4f) })
                addView(G.text("x${o.optInt("c")}", 9f, GlassColors.TEXT_DIM, gravity = Gravity.CENTER), G.lp(G.MATCH, G.WRAP))
                if (usable) addView(G.text("Use", 9f, Color.parseColor("#2A1A00"), true, Gravity.CENTER).apply { background = G.rect(GlassColors.YELLOW_BTN, 4f); setPadding(0, G.u(3f), 0, G.u(3f)) },
                    G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(4f) })
            }
            if (usable) box.onTap { send(13, key) }
            addToGrid(box)
        }
    }

    override fun onPacket(action: Int, json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { return }
        when (action) {
            1 -> { data = o; render() }
            2 -> notice(o.optString("msg"), o.optInt("ok") == 1)
        }
    }
}

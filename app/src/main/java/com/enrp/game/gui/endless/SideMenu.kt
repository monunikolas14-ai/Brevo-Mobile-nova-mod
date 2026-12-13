package com.enrp.game.gui.endless

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.enrp.game.EntitySnaps
import com.enrp.game.R
import com.enrp.game.SnapShot
import com.enrp.game.core.LocalPlayerInfo
import com.enrp.game.data.skins.Skins
import com.enrp.game.gui.endless.G.onTap
import org.json.JSONObject

/**
 * ENDLESS: full-screen main menu opened by the 4-squares HUD button (/menu on the server).
 * Layout: Brevo Mobile RP artwork in the background, season banner + yellow button in the middle,
 * a row of 8 glass tiles and a dark bottom bar with 7 shortcuts.
 *
 *  server -> client  1: {"name","id","lvl","money","coins","skin","org":0/1,"fam":0/1}
 *  server -> client  2: {"msg","ok"}  (small notice)
 *  client -> server 10: "<key>"  (tile pressed, see EUI_SideMenuClick in endless_ui.pwn)
 *
 * Keys sent: events, stats, donate, settings, family, org, job, house,
 *            tasks, battlepass, pets, clubs, achievements, report, referral
 */
class SideMenu : GlassPanel(dimBackground = false) {

    private lateinit var moneyText: TextView
    private lateinit var coinsText: TextView
    private lateinit var nameText: TextView
    private lateinit var levelText: TextView
    private lateinit var avatar: ImageView
    private var lastSkin = -1

    override fun build(root: FrameLayout) {
        val w = hostW; val h = hostH
        root.setBackgroundColor(Color.BLACK)

        // ----- background: Brevo Mobile RP artwork (logo is part of the image) -----
        root.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.endless_bg)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }, G.flp(G.MATCH, G.MATCH))
        // soft shading so the tiles stay readable
        root.addView(View(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#59000000"), Color.TRANSPARENT, Color.TRANSPARENT, Color.parseColor("#99000000")))
        }, G.flp(G.MATCH, G.MATCH))

        // ----- top left: player card -----
        val player = G.hbox().apply {
            background = G.rect(Color.parseColor("#8C0E0E14"), 10f, Color.parseColor("#26FFFFFF"))
            setPadding(G.u(6f), G.u(5f), G.u(12f), G.u(5f))
        }
        avatar = ImageView(ctx).apply {
            background = G.rect(Color.parseColor("#33FFFFFF"), 8f)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }
        player.addView(avatar, G.lp(G.u(36f), G.u(36f)))
        val info = G.vbox().apply { setPadding(G.u(8f), 0, 0, 0) }
        nameText = G.ellipsize(G.text("Player", 12f, GlassColors.GOLD, bold = true))
        levelText = G.text("Level 1", 9.5f, GlassColors.TEXT_DIM)
        val bal = G.hbox()
        moneyText = G.text("0", 10.5f, Color.WHITE, bold = true)
        coinsText = G.text("0", 10.5f, Color.WHITE, bold = true)
        bal.addView(G.text("₹ ", 10.5f, GlassColors.GREEN, bold = true)); bal.addView(moneyText)
        bal.addView(G.text("   EC ", 10.5f, GlassColors.GOLD, bold = true)); bal.addView(coinsText)
        coinsText.onTap { click("donate") }
        info.addView(nameText, G.lp(G.u(150f), G.WRAP))
        info.addView(levelText, G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(2f) })
        info.addView(bal, G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(3f) })
        player.addView(info)
        player.onTap { click("stats") }
        root.addView(player, G.flp(G.WRAP, G.WRAP, Gravity.TOP or Gravity.START).apply {
            leftMargin = G.u(14f); topMargin = G.u(12f)
        })

        // ----- top right: close -----
        val closeBtn = FrameLayout(ctx).apply {
            background = G.rect(Color.parseColor("#59FFFFFF"), 6f, Color.parseColor("#40FFFFFF"))
            addView(ImageView(ctx).apply { setImageResource(R.drawable.eui_close); setColorFilter(Color.WHITE) },
                G.flp(G.u(16f), G.u(16f), Gravity.CENTER))
        }.onTap { close() }
        root.addView(G.text("CLOSE", 10f, Color.parseColor("#CCFFFFFF"), bold = true),
            G.flp(G.WRAP, G.WRAP, Gravity.TOP or Gravity.END).apply { topMargin = G.u(22f); rightMargin = G.u(52f) })
        root.addView(closeBtn, G.flp(G.u(30f), G.u(30f), Gravity.TOP or Gravity.END).apply {
            topMargin = G.u(14f); rightMargin = G.u(14f)
        })

        // ----- centre: season tag above the logo, yellow button below it -----
        val tag = G.title("NEW SEASON", 17f, Color.WHITE).apply {
            background = G.rect(Color.parseColor("#FFF07A1A"), 4f)
            setPadding(G.u(12f), G.u(3f), G.u(12f), G.u(2f))
            elevation = G.uf(4f)
        }
        root.addView(tag, G.flp(G.WRAP, G.WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = (h * 0.16f).toInt()
        })
        val openBtn = G.text("OPEN BATTLEPASS", 12.5f, Color.parseColor("#FF1A1A1A"), bold = true, gravity = Gravity.CENTER).apply {
            background = G.rect(Color.parseColor("#FFF2DF1C"), 2f)
            setPadding(G.u(28f), 0, G.u(28f), 0)
            elevation = G.uf(6f)
        }.onTap { click("battlepass") }
        root.addView(openBtn, G.flp(G.WRAP, (h * 0.075f).toInt(), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = (h * 0.635f).toInt()
        })

        // ----- row of 8 glass tiles -----
        val barH = (h * 0.095f).toInt()
        val tileH = (h * 0.165f).toInt()
        val tiles = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
        listOf(
            Triple(R.drawable.eui_events, "EVENTS", "events"),
            Triple(R.drawable.eui_stats, "STATISTICS", "stats"),
            Triple(R.drawable.eui_cart, "SHOP", "donate"),
            Triple(R.drawable.eui_settings, "SETTINGS", "settings"),
            Triple(R.drawable.eui_family, "FAMILY", "family"),
            Triple(R.drawable.eui_org, "ORGANIZATION", "org"),
            Triple(R.drawable.eui_job, "MY JOB", "job"),
            Triple(R.drawable.eui_home, "REAL ESTATE", "house"),
        ).forEachIndexed { i, (ic, label, key) ->
            tiles.addView(glassTile(ic, label, key, crown = key == "donate"), G.lp(0, G.MATCH, 1f).apply {
                if (i > 0) leftMargin = G.u(2f)
            })
        }
        root.addView(tiles, G.flp(G.MATCH, tileH, Gravity.BOTTOM).apply { bottomMargin = barH + G.u(3f) })

        // ----- bottom bar of 7 shortcuts -----
        val bar = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(G.u(3f), G.u(3f), G.u(3f), G.u(3f))
            setBackgroundColor(Color.parseColor("#B3100E18"))
        }
        listOf<View>(
            barTile("DAILY\nTASKS", R.drawable.eui_tasks, "tasks"),
            passTile(),
            barTile("MY\nPETS", R.drawable.eui_paw, "pets"),
            barTile("CLUBS\nOF INTEREST", R.drawable.eui_club, "clubs"),
            barTile("ACHIEVEMENTS", R.drawable.eui_star, "achievements"),
            barTile("CONTACT\nADMINISTRATION", R.drawable.eui_help, "report"),
            barTile("REFERRAL\nSYSTEM", R.drawable.eui_group, "referral"),
        ).forEachIndexed { i, v ->
            bar.addView(v, G.lp(0, G.MATCH, 1f).apply { if (i > 0) leftMargin = G.u(3f) })
        }
        root.addView(bar, G.flp(G.MATCH, barH, Gravity.BOTTOM))

        // back button / tap on empty art does nothing; entrance animation
        tiles.translationY = tileH * 0.25f; tiles.alpha = 0f
        tiles.animate().translationY(0f).alpha(1f).setDuration(240).start()
        bar.translationY = barH.toFloat()
        bar.animate().translationY(0f).setDuration(220).start()
        openBtn.scaleX = 0.9f; openBtn.scaleY = 0.9f
        openBtn.animate().scaleX(1f).scaleY(1f).setDuration(260).start()
    }

    /** tall frosted tile: icon in the middle, label under it */
    private fun glassTile(icon: Int, label: String, key: String, crown: Boolean = false): View {
        val f = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.parseColor("#14FFFFFF"), Color.parseColor("#47FFFFFF"))).apply {
                setStroke(G.u(1f).coerceAtLeast(1), Color.parseColor("#1AFFFFFF"))
            }
        }
        val col = G.vbox(Gravity.CENTER_HORIZONTAL)
        if (crown) col.addView(ImageView(ctx).apply { setImageResource(R.drawable.eui_crown) }, G.lp(G.u(12f), G.u(12f)))
        else col.addView(G.space(h = 12f))
        col.addView(G.icon(icon, 22f), G.lp(G.u(22f), G.u(22f)))
        col.addView(G.ellipsize(G.text(label, 9f, Color.WHITE, bold = true, gravity = Gravity.CENTER)).apply {
            letterSpacing = 0.06f
            setShadowLayer(G.uf(2f), 0f, G.uf(1f), Color.parseColor("#80000000"))
        }, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(9f) })
        f.addView(col, G.flp(G.MATCH, G.WRAP, Gravity.CENTER_VERTICAL))
        return f.onTap { click(key) }
    }

    /** dark bottom-bar button: two-line label on the left, outline icon on the right */
    private fun barTile(label: String, icon: Int, key: String): View {
        val row = G.hbox(Gravity.CENTER).apply {
            background = G.rect(Color.parseColor("#E6241C33"), 2f, Color.parseColor("#1FFFFFFF"))
            setPadding(G.u(6f), 0, G.u(6f), 0)
        }
        row.addView(G.text(label, 8.5f, Color.WHITE, bold = true, gravity = Gravity.CENTER).apply {
            maxLines = 2; letterSpacing = 0.04f
        }, G.lp(G.WRAP, G.WRAP))
        row.addView(G.icon(icon, 15f), G.lp(G.u(15f), G.u(15f)).apply { leftMargin = G.u(7f) })
        return row.onTap { click(key) }
    }

    /** battlepass shortcut with artwork */
    private fun passTile(): View {
        val f = FrameLayout(ctx).apply {
            background = G.rect(Color.parseColor("#E6241C33"), 2f)
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        }
        f.addView(ImageView(ctx).apply {
            setImageResource(R.drawable.endless_bg)
            scaleType = ImageView.ScaleType.CENTER_CROP
        }, G.flp(G.MATCH, G.MATCH))
        f.addView(View(ctx).apply { setBackgroundColor(Color.parseColor("#59000000")) }, G.flp(G.MATCH, G.MATCH))
        f.addView(G.title("BATTLEPASS", 14f, Color.parseColor("#FFF5A623")).apply {
            setShadowLayer(G.uf(3f), 0f, G.uf(1f), Color.BLACK)
        }, G.flp(G.WRAP, G.WRAP, Gravity.CENTER))
        return f.onTap { click("battlepass") }
    }

    private fun click(key: String) = send(10, key)

    /** first key that holds a number (also accepts numbers sent as text, e.g. "2" or "12,500") */
    private fun pickLong(o: JSONObject, vararg keys: String): Long? {
        for (k in keys) {
            if (!o.has(k) || o.isNull(k)) continue
            val v = o.opt(k)
            when (v) {
                is Number -> return v.toLong()
                is String -> v.replace(",", "").replace("₹", "").replace("\$", "").trim().toDoubleOrNull()?.let { return it.toLong() }
            }
        }
        return null
    }

    override fun onPacket(action: Int, json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { return }
        if (action == 2) { notice(o.optString("msg"), o.optInt("ok") == 1); return }
        if (action != 1) return
        // ENDLESS: the server value is used when it has one; otherwise the game's own value
        // (the same cash the HUD shows, and the in-game player ID), so the menu no longer shows 0.
        val serverMoney = pickLong(o, "money", "cash", "Money", "Cash", "pCash")
        val localMoney = LocalPlayerInfo.money().toLong()
        moneyText.text = G.money(if (serverMoney != null && serverMoney != 0L) serverMoney else localMoney)
        coinsText.text = G.money(pickLong(o, "coins", "ec", "donate", "Coins") ?: 0L)
        nameText.text = o.optString("name", "Player")
        val localId = LocalPlayerInfo.playerId()
        val shownId = if (localId in 0 until 1000) localId.toLong()
                      else pickLong(o, "id", "playerid", "pid", "ID") ?: 0L
        levelText.text = "Level ${pickLong(o, "lvl", "level", "Level")?.toInt() ?: 1}  •  ID $shownId"
        val skin = o.optInt("skin", -1)
        if (skin >= 0 && skin != lastSkin) {
            lastSkin = skin
            val snap = try { Skins.getSnap(skin) } catch (e: Exception) { SnapShot(EntitySnaps.TYPE_PED, skin, 0f, 180f, 0f, 0f, 0f, 0f) }
            try { EntitySnaps.loadEntitySnapToImageView(snap, avatar) } catch (e: UnsatisfiedLinkError) { }
        }
    }
}

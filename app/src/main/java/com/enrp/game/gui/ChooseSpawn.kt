package com.enrp.game.gui

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.annotation.Keep
import com.enrp.game.R
import com.enrp.game.core.Samp.Companion.activity
import com.enrp.game.databinding.ChoosespawnBinding
import com.enrp.game.gui.endless.G

/**
 * BREVO MOBILE RP: spawn point menu after login.
 * Server -> packet 253, rpc 2: toggle, then 6 flags (faction, station, exit, apartment, house, family).
 * Client -> nativeSendClick(id): 1 faction, 2 station, 3 exit point, 4 apartment, 5 house, 6 family.
 * Tapping an open card spawns there right away. If the screen cannot be built, the station is sent.
 */
@Keep
class ChooseSpawn : NativeGui<ChoosespawnBinding>(ChoosespawnBinding::class) {

    private class Place(val id: Int, val title: String, val icon: Int)

    // same order as on the screen
    private val places = listOf(
        Place(3, "EXIT\nPOINT", R.drawable.ic_spawn_exit),
        Place(2, "RAILWAY\nSTATION", R.drawable.ic_spawn_station),
        Place(4, "APARTMENT", R.drawable.nova_sp_apartment),
        Place(5, "HOUSE", R.drawable.ic_spawn_house),
        Place(6, "FAMILY", R.drawable.nova_pm_family),
        Place(1, "FACTION", R.drawable.nova_fm_shield),
    )

    private val available = BooleanArray(7)
    @Volatile private var sent = false
    private var built = false
    private var row: LinearLayout? = null
    private var hint: TextView? = null
    private var sh = 0

    private external fun nativeSendClick(spawnId: Int)

    init {
        activity.runOnUiThread {
            if (!isUiReady) { sendChoice(2); return@runOnUiThread }
            safeUi { build() }
        }
    }

    private fun px(f: Float) = (sh * f).toInt()
    private fun pxf(f: Float) = sh * f
    private fun c(s: String) = Color.parseColor(s)

    private fun tv(s: String, size: Float, color: Int, bold: Boolean = true) = TextView(activity).apply {
        text = s; setTextColor(color); setTextSize(TypedValue.COMPLEX_UNIT_PX, pxf(size)); includeFontPadding = false
        typeface = if (bold) G.fontBold else G.fontRegular
    }

    private fun build() {
        val dm = activity.resources.displayMetrics
        sh = minOf(dm.widthPixels, dm.heightPixels)
        val root = binding.root as FrameLayout
        root.removeAllViews()
        // dark violet wash over the city picture
        root.addView(View(activity).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(c("#D9140C2E"), c("#99201246"), c("#E6100A24")))
        }, FrameLayout.LayoutParams(G.MATCH, G.MATCH))

        // header: back, title, server rules
        val head = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        head.addView(FrameLayout(activity).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(maxOf(2, px(0.004f)), Color.WHITE) }
            addView(TextView(activity).apply { text = "←"; setTextColor(Color.WHITE); setTextSize(TypedValue.COMPLEX_UNIT_PX, pxf(0.045f)); gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(G.MATCH, G.MATCH))
            setOnClickListener { pick(2) }
        }, LinearLayout.LayoutParams(px(0.085f), px(0.085f)))
        head.addView(tv("SPAWN POINT", 0.042f, Color.WHITE), LinearLayout.LayoutParams(0, G.WRAP, 1f).apply { leftMargin = px(0.045f) })
        head.addView(tv("SERVER RULES", 0.03f, c("#F5C542")).apply {
            paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
            setOnClickListener { try { G.toast("Respect other players. No cheats. Follow the RP rules.") } catch (e: Exception) { } }
        })
        root.addView(head, FrameLayout.LayoutParams(G.MATCH, G.WRAP, Gravity.TOP).apply {
            leftMargin = px(0.07f); rightMargin = px(0.07f); topMargin = px(0.05f)
        })

        // cards
        val r = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; clipChildren = false; clipToPadding = false }
        row = r
        root.addView(r, FrameLayout.LayoutParams(G.MATCH, px(0.5f), Gravity.CENTER_VERTICAL).apply {
            leftMargin = px(0.12f); rightMargin = px(0.12f); topMargin = px(0.06f)
        })
        val h = tv("Choose where you want to start", 0.03f, c("#CCFFFFFF"), false).apply { gravity = Gravity.CENTER }
        hint = h
        root.addView(h, FrameLayout.LayoutParams(G.MATCH, G.WRAP, Gravity.BOTTOM).apply { bottomMargin = px(0.09f) })
        built = true
        refresh()
    }

    private fun cardView(p: Place, open: Boolean, index: Int): View {
        val card = FrameLayout(activity).apply {
            background = GradientDrawable().apply {
                cornerRadius = pxf(0.035f)
                setColor(if (open) c("#B31A1430") else c("#40140F2A"))
                setStroke(maxOf(2, px(0.003f)), if (open) c("#99FFFFFF") else c("#40FFFFFF"))
            }
            alpha = 0f; translationY = pxf(0.06f)
            animate().alpha(if (open) 1f else 0.6f).translationY(0f).setStartDelay(60L * index).setDuration(320).setInterpolator(DecelerateInterpolator(1.6f)).start()
        }
        val icon = FrameLayout(activity)
        icon.addView(ImageView(activity).apply { setImageResource(p.icon); setColorFilter(if (open) Color.WHITE else c("#B3FFFFFF")) },
            FrameLayout.LayoutParams(px(0.13f), px(0.13f), Gravity.CENTER))
        if (!open) icon.addView(ImageView(activity).apply { setImageResource(R.drawable.nova_sp_lock); setColorFilter(Color.WHITE) },
            FrameLayout.LayoutParams(px(0.06f), px(0.06f), Gravity.CENTER).apply { topMargin = px(0.035f); leftMargin = -px(0.015f) })
        card.addView(icon, FrameLayout.LayoutParams(G.MATCH, px(0.2f), Gravity.TOP).apply { topMargin = px(0.07f) })
        card.addView(tv(p.title, 0.03f, if (open) Color.WHITE else c("#B3FFFFFF"), open), FrameLayout.LayoutParams(G.WRAP, G.WRAP, Gravity.BOTTOM or Gravity.START).apply {
            leftMargin = px(0.03f); bottomMargin = px(0.035f)
        })
        card.setOnClickListener { v ->
            if (sent) return@setOnClickListener
            if (!open) {
                v.animate().translationX(-pxf(0.015f)).setDuration(60).withEndAction { v.animate().translationX(pxf(0.015f)).setDuration(60).withEndAction { v.animate().translationX(0f).setDuration(60).start() }.start() }.start()
                hint?.text = when (p.id) {
                    1 -> "You are not in a faction"
                    3 -> "No saved exit point yet"
                    4 -> "You don't have an apartment"
                    5 -> "You don't have a house"
                    6 -> "Your family has no house"
                    else -> "Not available"
                }
                return@setOnClickListener
            }
            v.animate().scaleX(1.06f).scaleY(1.06f).setDuration(120).start()
            pick(p.id)
        }
        return card
    }

    private fun refresh() {
        val r = row ?: return
        r.removeAllViews()
        places.forEachIndexed { i, p ->
            r.addView(cardView(p, available[p.id], i), LinearLayout.LayoutParams(0, G.MATCH, 1f).apply { if (i > 0) leftMargin = px(0.025f) })
        }
        hint?.text = "Choose where you want to start"
    }

    private fun pick(id: Int) {
        if (!available[id]) return
        sendChoice(id)
    }

    private fun sendChoice(id: Int) {
        if (sent || id !in 1..6) return
        sent = true
        try { nativeSendClick(id) } catch (e: Throwable) { e.printStackTrace(); sent = false }
    }

    // called from C++ (CChooseSpawn::Update) when the server opens the menu
    @Keep
    fun update(faction: Boolean, station: Boolean, exit: Boolean, apartment: Boolean, house: Boolean, family: Boolean) {
        activity.runOnUiThread {
            available[1] = faction; available[2] = true; available[3] = exit
            available[4] = apartment; available[5] = house; available[6] = family
            sent = false
            if (!isUiReady) { sendChoice(2); return@runOnUiThread }
            safeUi { if (!built) build() else refresh() }
        }
    }

    override fun receivePacket(actionId: Int, json: String) {
        // not used: this menu talks to the server through nativeSendClick / packet 253
    }
}

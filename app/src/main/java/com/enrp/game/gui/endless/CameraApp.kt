package com.enrp.game.gui.endless

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.media.MediaActionSound
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.enrp.game.R
import com.enrp.game.core.Samp
import com.enrp.game.gui.endless.G.onTap

/**
 * ENDLESS CAMERA – full-screen in-game camera (tablet app).
 * The game stays visible and playable (move / turn the camera as usual); the photo is the game picture only, without HUD.
 * Selfie mode asks the server to put the camera in front of the player (gamemode: phone app keys cam_selfie / cam_left / cam_right / cam_normal).
 */
object CameraApp {

    private val main = Handler(Looper.getMainLooper())
    private var overlay: FrameLayout? = null
    private var onClosed: (() -> Unit)? = null
    private var toServer: ((String) -> Unit)? = null
    private var selfie = false
    private var grid = false
    private var timer = 0
    private var busy = false
    private val shutterSound by lazy { MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) } }

    private val ctx get() = Samp.activity
    private val layer: FrameLayout? get() = Samp.activity.findViewById(R.id.ui_layout)

    private fun t(s: String, size: Float, color: Int = Color.WHITE, bold: Boolean = true): TextView =
        G.text(s, size, color, bold).apply { setShadowLayer(4f, 0f, 1f, Color.argb(160, 0, 0, 0)) }

    private fun pill(s: String, active: Boolean = false, onClick: () -> Unit): TextView = t(s, 10.5f, if (active) Color.BLACK else Color.WHITE).apply {
        setShadowLayer(0f, 0f, 0f, 0)
        background = GradientDrawable().apply { cornerRadius = G.uf(14f); setColor(if (active) Color.parseColor("#FFD60A") else Color.argb(120, 0, 0, 0)) }
        setPadding(G.u(11f), G.u(5f), G.u(11f), G.u(5f)); gravity = Gravity.CENTER
    }.onTap(onClick)

    /** phone app key straight to the server (selfie camera) */
    private val phoneKey: (String) -> Unit = { key ->
        try { com.enrp.game.gui.NativeGui.nativeSendPacket(EndlessIds.PHONE, 19, key) } catch (e: Throwable) { }
    }

    /** [closed] = show the tablet again */
    fun open(closed: () -> Unit = {}) {
        if (overlay != null) return
        toServer = phoneKey; onClosed = closed
        selfie = false; busy = false
        buildViewfinder()
    }

    fun close() {
        if (selfie) { toServer?.invoke("cam_normal"); selfie = false }
        main.removeCallbacksAndMessages(null)
        overlay?.let { (it.parent as? FrameLayout)?.removeView(it) }
        overlay = null
        onClosed?.invoke(); onClosed = null
    }

    // ------------------------------------------------------------------ viewfinder
    private fun buildViewfinder() {
        val l = layer ?: run { onClosed?.invoke(); return }
        overlay?.let { l.removeView(it) }
        val o = FrameLayout(ctx)   // not clickable: touches on empty space still move the game camera
        overlay = o

        if (grid) o.addView(GridView(), FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        // top: close + mode switches
        val top = G.hbox().apply { setPadding(G.u(14f), G.u(12f), G.u(14f), 0) }
        top.addView(pill("✕  Close") { close() })
        top.addView(View(ctx), G.lp(0, 1, 1f))
        top.addView(pill(if (grid) "Grid on" else "Grid off", grid) { grid = !grid; buildViewfinder() }, G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(6f) })
        top.addView(pill(if (timer == 0) "Timer off" else "Timer ${timer}s", timer > 0) { timer = when (timer) { 0 -> 3; 3 -> 10; else -> 0 }; buildViewfinder() },
            G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(6f) })
        top.addView(pill(if (selfie) "🤳 Selfie" else "📷 Photo", selfie) { toggleSelfie() })
        o.addView(top, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP))

        // right side: selfie angle + last photo + shutter
        val side = G.vbox(Gravity.CENTER_HORIZONTAL).apply { setPadding(0, 0, G.u(18f), 0) }
        if (selfie) {
            val turn = G.hbox()
            turn.addView(pill("⟲") { toServer?.invoke("cam_left") }, G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(6f) })
            turn.addView(pill("⟳") { toServer?.invoke("cam_right") })
            side.addView(turn, G.lp(G.WRAP, G.WRAP).apply { bottomMargin = G.u(14f) })
        }
        val shutter = FrameLayout(ctx).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.TRANSPARENT); setStroke(G.u(4f), Color.WHITE) }
            addView(View(ctx).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) } },
                FrameLayout.LayoutParams(G.u(48f), G.u(48f), Gravity.CENTER))
        }.onTap { shoot() }
        side.addView(shutter, G.lp(G.u(62f), G.u(62f)))
        val last = GalleryStore.list().firstOrNull()
        val thumb = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply { cornerRadius = G.uf(8f); setColor(Color.argb(120, 0, 0, 0)); setStroke(G.u(2f), Color.WHITE) }
            clipToOutline = true
            if (last != null) setImageBitmap(GalleryStore.thumb(last))
        }.onTap { close(); GalleryPanel.open() }
        side.addView(thumb, G.lp(G.u(44f), G.u(44f)).apply { topMargin = G.u(14f) })
        side.addView(t("Gallery", 9f), G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(3f) })
        o.addView(side, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.END or Gravity.CENTER_VERTICAL))

        o.addView(t(if (selfie) "Selfie: use ⟲ ⟳ to turn the camera around you" else "Move and turn the camera as usual, then tap the button", 10f, Color.WHITE, false),
            FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = G.u(14f) })
        l.addView(o, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    private fun toggleSelfie() {
        selfie = !selfie
        toServer?.invoke(if (selfie) "cam_selfie" else "cam_normal")
        buildViewfinder()
    }

    private fun shoot() {
        if (busy) return
        busy = true
        if (timer > 0) countdown(timer) else capture()
    }

    private fun countdown(n: Int) {
        val o = overlay ?: return
        val big = t(n.toString(), 46f)
        o.addView(big, FrameLayout.LayoutParams(FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        main.postDelayed({ o.removeView(big); if (n > 1) countdown(n - 1) else capture() }, 1000)
    }

    private fun capture() {
        val o = overlay ?: return
        o.visibility = View.INVISIBLE
        main.postDelayed({
            InfiniaApi.capture({ err -> busy = false; o.visibility = View.VISIBLE; G.toast(err) }) { bmp ->
                try { shutterSound.play(MediaActionSound.SHUTTER_CLICK) } catch (e: Exception) { }
                o.visibility = View.VISIBLE
                flash()
                review(bmp)
            }
        }, 60)
    }

    private fun flash() {
        val l = layer ?: return
        val f = View(ctx).apply { setBackgroundColor(Color.WHITE); alpha = 0.85f }
        l.addView(f, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        f.animate().alpha(0f).setDuration(260).withEndAction { l.removeView(f) }.start()
    }

    // ------------------------------------------------------------------ review: filters, save, share
    private fun review(original: Bitmap) {
        val l = layer ?: return
        overlay?.let { l.removeView(it) }
        var filter = "Normal"
        val o = FrameLayout(ctx).apply { setBackgroundColor(Color.BLACK); isClickable = true }
        overlay = o
        val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER; setImageBitmap(original) }
        o.addView(img, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))

        val chips = G.hbox().apply { setPadding(G.u(10f), 0, G.u(10f), 0) }
        fun drawChips() {
            chips.removeAllViews()
            for (f in GalleryStore.FILTERS) chips.addView(pill(f, f == filter) {
                filter = f; img.colorFilter = GalleryStore.colorFilter(f); drawChips()
            }, G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(6f) })
        }
        drawChips()
        val bottom = G.vbox(Gravity.CENTER_HORIZONTAL).apply { setPadding(0, 0, 0, G.u(12f)) }
        bottom.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(chips) })
        val actions = G.hbox(Gravity.CENTER).apply { setPadding(0, G.u(10f), 0, 0) }
        actions.addView(pill("↺  Retake") { busy = false; buildViewfinder() }, G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(8f) })
        actions.addView(pill("✓  Save to Gallery", true) {
            val out = GalleryStore.applyFilter(original, filter)
            GalleryStore.save(out); G.toast("Saved to Gallery"); busy = false; buildViewfinder()
        }, G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(8f) })
        actions.addView(pill("∞  Post on Infinia") {
            val out = GalleryStore.applyFilter(original, filter)
            GalleryStore.save(out); busy = false
            close(); InfiniaPanel.openWithPhoto(out)
        })
        bottom.addView(actions)
        o.addView(bottom, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        l.addView(o, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
    }

    /** rule-of-thirds lines */
    private class GridView : View(Samp.activity) {
        private val p = Paint().apply { color = Color.argb(110, 255, 255, 255); strokeWidth = 2f }
        override fun onDraw(c: Canvas) {
            val w = width.toFloat(); val h = height.toFloat()
            for (i in 1..2) { c.drawLine(w * i / 3, 0f, w * i / 3, h, p); c.drawLine(0f, h * i / 3, w, h * i / 3, p) }
        }
    }
}

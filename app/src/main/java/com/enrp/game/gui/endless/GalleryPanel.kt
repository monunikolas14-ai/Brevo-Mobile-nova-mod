package com.enrp.game.gui.endless

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.enrp.game.gui.endless.G.onTap
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/** ENDLESS GALLERY – the photos taken with the Camera app (stored on the phone, inside the game's own folder). */
class GalleryPanel : GlassPanel(shellTitle = "Gallery") {

    companion object {
        @JvmStatic fun open() { GalleryPanel() }
        private val pool = Executors.newFixedThreadPool(2)
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var area: FrameLayout
    private var files: List<File> = emptyList()
    private var gone = false

    private fun t(s: String, size: Float, color: Int = Color.WHITE, bold: Boolean = false): TextView = G.text(s, size, color, bold)

    private fun action(label: String, color: Int = Color.WHITE, onClick: () -> Unit): TextView = t(label, 10.5f, color, true).apply {
        gravity = Gravity.CENTER
        background = GradientDrawable().apply { cornerRadius = G.uf(10f); setColor(Color.argb(60, 255, 255, 255)) }
        setPadding(G.u(12f), G.u(7f), G.u(12f), G.u(7f))
    }.onTap(onClick)

    override fun build(root: FrameLayout) {
        area = FrameLayout(ctx)
        root.addView(area, G.flp(G.MATCH, G.MATCH))
        showGrid()
    }

    override fun onPacket(action: Int, json: String) {}
    override fun onClosing() { gone = true }

    // ------------------------------------------------------------------ grid
    private fun showGrid() {
        area.removeAllViews()
        files = GalleryStore.list()
        val wrap = G.vbox()
        val head = G.hbox().apply { setPadding(G.u(14f), G.u(10f), G.u(14f), G.u(8f)) }
        head.addView(t("${files.size} photos", 12f, Color.WHITE, true), G.lp(0, G.WRAP, 1f))
        head.addView(action("📷  Camera") { close(); CameraApp.open() })
        wrap.addView(head, G.lp(G.MATCH, G.WRAP))
        if (files.isEmpty()) {
            wrap.addView(t("No photos yet.\nOpen the Camera app on your tablet and take your first shot.", 11.5f, Color.argb(180, 255, 255, 255)).apply {
                gravity = Gravity.CENTER; setPadding(G.u(20f), G.u(40f), G.u(20f), G.u(40f))
            }, G.lp(G.MATCH, G.WRAP))
            area.addView(wrap, G.flp(G.MATCH, G.MATCH)); return
        }
        val col = G.vbox().apply { setPadding(G.u(8f), 0, G.u(8f), G.u(8f)) }
        val cols = 5
        var row: LinearLayout? = null
        val df = SimpleDateFormat("d MMMM yyyy", Locale.ENGLISH)
        var lastDay = ""
        var inRow = 0
        files.forEachIndexed { i, f ->
            val day = df.format(Date(f.lastModified()))
            if (day != lastDay) {
                if (row != null && inRow in 1 until cols) for (k in inRow until cols) row!!.addView(View(ctx), G.lp(0, 1, 1f))
                col.addView(t(day, 10f, Color.argb(200, 255, 255, 255), true), G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(8f); bottomMargin = G.u(4f) })
                lastDay = day; inRow = 0; row = null
            }
            if (row == null || inRow == cols) { val r = G.hbox(); row = r; col.addView(r, G.lp(G.MATCH, G.WRAP).apply { bottomMargin = G.u(3f) }); inRow = 0 }
            val img = object : ImageView(ctx) {
                override fun onMeasure(w: Int, h: Int) { val s = View.MeasureSpec.getSize(w); setMeasuredDimension(s, s) }
            }.apply {
                scaleType = ImageView.ScaleType.CENTER_CROP
                setBackgroundColor(Color.argb(40, 255, 255, 255))
                tag = f.path
            }
            pool.execute {
                val b = GalleryStore.thumb(f)
                main.post { if (!gone && img.tag == f.path && b != null) img.setImageBitmap(b) }
            }
            img.setOnClickListener { showPhoto(i) }
            row!!.addView(img, G.lp(0, G.WRAP, 1f).apply { rightMargin = G.u(3f) })
            inRow++
        }
        if (row != null && inRow in 1 until cols) for (k in inRow until cols) row!!.addView(View(ctx), G.lp(0, 1, 1f).apply { rightMargin = G.u(3f) })
        wrap.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(col) }, G.lp(G.MATCH, 0, 1f))
        area.addView(wrap, G.flp(G.MATCH, G.MATCH))
    }

    // ------------------------------------------------------------------ one photo
    private fun showPhoto(index: Int) {
        if (index < 0 || index >= files.size) { showGrid(); return }
        val f = files[index]
        area.removeAllViews()
        val box = FrameLayout(ctx).apply { setBackgroundColor(Color.BLACK); isClickable = true }
        val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        box.addView(img, G.flp(G.MATCH, G.MATCH))
        var full: Bitmap? = null
        var filter = "Normal"
        pool.execute {
            val b = GalleryStore.load(f, 1920)
            main.post { if (!gone && b != null) { full = b; img.setImageBitmap(b) } }
        }

        val top = G.hbox().apply { setPadding(G.u(12f), G.u(10f), G.u(12f), 0) }
        top.addView(action("‹  All photos") { showGrid() })
        top.addView(View(ctx), G.lp(0, 1, 1f))
        top.addView(t(SimpleDateFormat("d MMM yyyy, HH:mm", Locale.ENGLISH).format(Date(f.lastModified())) + "   ${index + 1} / ${files.size}", 10f))
        box.addView(top, G.flp(G.MATCH, G.WRAP, Gravity.TOP))

        if (index > 0) box.addView(action("‹") { showPhoto(index - 1) }, G.flp(G.WRAP, G.WRAP, Gravity.START or Gravity.CENTER_VERTICAL).apply { leftMargin = G.u(10f) })
        if (index < files.size - 1) box.addView(action("›") { showPhoto(index + 1) }, G.flp(G.WRAP, G.WRAP, Gravity.END or Gravity.CENTER_VERTICAL).apply { rightMargin = G.u(10f) })

        val bottom = G.vbox(Gravity.CENTER_HORIZONTAL).apply { setPadding(G.u(10f), 0, G.u(10f), G.u(10f)) }
        val chips = G.hbox()
        fun drawChips() {
            chips.removeAllViews()
            for (name in GalleryStore.FILTERS) chips.addView(t(name, 10f, if (name == filter) Color.BLACK else Color.WHITE, true).apply {
                background = GradientDrawable().apply { cornerRadius = G.uf(12f); setColor(if (name == filter) Color.parseColor("#FFD60A") else Color.argb(70, 255, 255, 255)) }
                setPadding(G.u(10f), G.u(4f), G.u(10f), G.u(4f))
            }.onTap { filter = name; img.colorFilter = GalleryStore.colorFilter(name); drawChips() }, G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(5f) })
        }
        drawChips()
        bottom.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(chips) })

        val acts = G.hbox(Gravity.CENTER).apply { setPadding(0, G.u(8f), 0, 0) }
        acts.addView(action("∞  Post on Infinia") {
            val b = full ?: return@action
            close(); InfiniaPanel.openWithPhoto(GalleryStore.applyFilter(b, filter))
        }, G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(6f) })
        acts.addView(action("Save copy with filter") {
            val b = full ?: return@action
            if (filter == "Normal") { notice("Choose a filter first", false); return@action }
            GalleryStore.save(GalleryStore.applyFilter(b, filter)); notice("Saved a copy", true)
            files = GalleryStore.list()
        }, G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(6f) })
        acts.addView(action("⬇  Save to phone") {
            if (GalleryStore.exportToPhone(f)) notice("Saved to Pictures / Brevo Mobile RP", true)
            else notice("Saving to the phone needs Android 10 or newer", false)
        }, G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(6f) })
        acts.addView(action("🗑  Delete", Color.parseColor("#FF8A80")) {
            W.confirm(root, "Delete photo?", "This photo will be removed from your Gallery.", "Delete") {
                GalleryStore.delete(f); files = GalleryStore.list()
                if (files.isEmpty()) showGrid() else showPhoto(minOf(index, files.size - 1))
            }
        })
        bottom.addView(acts)
        box.addView(bottom, G.flp(G.MATCH, G.WRAP, Gravity.BOTTOM))
        area.addView(box, G.flp(G.MATCH, G.MATCH))
    }
}

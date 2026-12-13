package com.enrp.game.gui.endless

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.BatteryManager
import android.util.TypedValue
import android.view.GestureDetector
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.enrp.game.R
import com.enrp.game.gui.endless.G.onTap
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/**
 * ENDLESS phone v2 – frosted glass phone with an "APPS" home screen
 * (Store tile, Statistics widget, 5 x 2 app grid, dock: Phone / Contacts / Apps / Settings / Messages).
 *
 * The layout is measured from the reference design (525 x 586 px phone): every position below is in those
 * "design pixels" and scaled with [s] to the real phone size, so it looks the same on every screen.
 *
 *  server -> client 1: {"num","bal","bank","airplane","call","lvl","exp","expn","tt","ty","tw","hours","warns","lic",
 *                       "house","car","biz","org","rank","contacts":[{"n","num"}],"threads":[{"num","n","t","ts"}]}
 *                   2: {"ok","msg"}  3: thread {"num","n","msgs":[{"me","t","ts"}]}  4: live sms {"num","n","t","me","ts"}
 *  client -> server 10 refresh, 11 call "num", 12 hang up, 13 answer, 14 open thread "num", 15 sms "num|text",
 *                   16 add contact "name|num", 17 delete contact "num", 18 airplane, 19 app "key"
 */
class PhonePanel : GlassPanel(dimBackground = false) {

    private var data = JSONObject()
    private var app = "home"
    private var homePage = 0
    private var thread: JSONObject? = null
    private var threadOpen = false
    private var selContact = -1
    private val dial = StringBuilder()

    private var s = 1f                        // real px per design px
    private lateinit var frame: FrameLayout
    private lateinit var home: FrameLayout
    private lateinit var dock: FrameLayout
    private lateinit var page: FrameLayout
    private lateinit var clock: TextView
    private lateinit var title: TextView
    private lateinit var status: PhoneStatusView
    private lateinit var indicator: View
    private val prefs by lazy { ctx.getSharedPreferences("endless_phone", Context.MODE_PRIVATE) }

    private val ticker = object : Runnable {
        var n = 0
        override fun run() {
            if (root.parent == null) return
            updateStatus()
            if (++n % 3 == 0 && app == "home") send(10) // statistics refresh every minute
            root.postDelayed(this, 20000)
        }
    }

    private data class App(val key: String, val label: String, val glyph: Int = 0)
    private val PAGE1 = listOf(
        App("gps", "GPS"), App("vehicles", "Vehicles"), App("home", "Home"), App("vacancies", "Vacancies"), App("business", "Business"),
        App("family", "Family"), App("workbook", "Work Book"), App("garage", "Garage"), App("music", "Music"), App("auction", "Auction"),
    )
    private val PAGE2 = listOf(
        App("infinia", "Infinia", R.drawable.eui_infinia), App("pay", "Brevo Pay", R.drawable.eui_wallet), App("bank", "Bank", R.drawable.eui_bank), App("org", "Organization", R.drawable.eui_org), App("inv", "Inventory", R.drawable.eui_cart),
        App("licenses", "Licenses", R.drawable.eui_ticket), App("services", "Services", R.drawable.eui_support),
        App("report", "Report", R.drawable.eui_report), App("stats", "Statistics", R.drawable.eui_stats), App("donate", "Store", R.drawable.eui_gift),
        App("camera", "Camera", R.drawable.eui_camera), App("gallery", "Gallery", R.drawable.eui_gallery),
    )
    private val DOCK = listOf(App("phone", ""), App("contacts", ""), App("apps", ""), App("settings", ""), App("messages", ""))
    private val COLS = floatArrayOf(60f, 161f, 262f, 363f, 464f)

    // ------------------------------------------------------------------ helpers (design px)
    private fun px(v: Float) = (v * s + 0.5f).toInt()

    private fun FrameLayout.at(v: View, x: Float, y: Float, w: Float, h: Float): View {
        addView(v, FrameLayout.LayoutParams(px(w), px(h)).apply { leftMargin = px(x); topMargin = px(y) }); return v
    }

    /** text centred on (cx, cy) */
    private fun FrameLayout.textAt(v: TextView, cx: Float, cy: Float, w: Float = 130f, h: Float = 26f) =
        at(v.apply { gravity = Gravity.CENTER }, cx - w / 2, cy - h / 2, w, h)

    private fun t(text: CharSequence, size: Float, bold: Boolean = false, color: Int = Color.WHITE, shadow: Boolean = true): TextView =
        G.text(text, 10f, color, bold).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, size * s)
            maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END
            if (shadow) setShadowLayer(3f * s, 0f, 1f * s, Color.argb(110, 0, 0, 0))
        }

    private fun round(fill: Int, radius: Float, stroke: Int = 0, strokeW: Float = 1.5f) = GradientDrawable().apply {
        setColor(fill); cornerRadius = radius * s; if (stroke != 0) setStroke(px(strokeW).coerceAtLeast(1), stroke)
    }

    // ------------------------------------------------------------------ build
    @SuppressLint("ClickableViewAccessibility")
    override fun build(root: FrameLayout) {
        val dm = ctx.resources.displayMetrics
        val sw = maxOf(dm.widthPixels, dm.heightPixels); val sh = minOf(dm.widthPixels, dm.heightPixels)
        var fh = sh * 0.814f
        var fw = fh * 525f / 586f
        if (fw > sw * 0.9f) { fw = sw * 0.9f; fh = fw * 586f / 525f }
        s = fw / 525f

        // swipe between the two app pages (seen before the icons get the touch)
        val swipe = GestureDetector(ctx, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onFling(e1: MotionEvent?, e2: MotionEvent, vx: Float, vy: Float): Boolean {
                if (app != "home" || e1 == null || abs(e2.x - e1.x) < px(60f) || abs(vx) < abs(vy)) return false
                val p = if (e2.x < e1.x) 1 else 0
                if (p != homePage) { homePage = p; render() }
                return true
            }
        })
        frame = object : FrameLayout(ctx) {
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean { swipe.onTouchEvent(ev); return super.dispatchTouchEvent(ev) }
        }.apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Color.argb(92, 235, 235, 240), Color.argb(70, 210, 210, 218))).apply {
                cornerRadius = 30f * s; setStroke(px(1.5f).coerceAtLeast(1), Color.argb(90, 255, 255, 255))
            }
            isClickable = true
            clipChildren = true
        }
        root.addView(frame, G.flp(fw.toInt(), fh.toInt(), Gravity.CENTER))

        // status bar
        clock = t("", 17f); frame.at(clock.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL }, 30f, 30f, 120f, 26f)
        title = t("APPS", 19f); frame.at(title.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL }, 238f, 29f, 160f, 28f)
        status = PhoneStatusView(ctx); frame.at(status, 443f, 36f, 55f, 12f)

        home = FrameLayout(ctx); frame.addView(home, G.flp(G.MATCH, G.MATCH))
        page = FrameLayout(ctx).apply { visibility = View.GONE; isClickable = true; background = round(Color.argb(235, 24, 24, 27), 26f) }
        frame.at(page, 12f, 62f, 501f, 512f)

        dock = FrameLayout(ctx); frame.addView(dock, G.flp(G.MATCH, G.MATCH))
        DOCK.forEachIndexed { i, a ->
            dock.at(AppIconView(ctx, a.key).onTap { openApp(a.key) }, COLS[i] + 3f - 36f, 529f - 36f, 72f, 72f)
        }
        indicator = View(ctx).apply { background = round(Color.WHITE, 2f) }
        dock.at(indicator, 263f - 14f, 569f, 28f, 4f)

        // red close button (top right of the screen)
        val cb = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(Color.parseColor("#FFFF6060"), Color.parseColor("#FFE53935"))).apply {
                cornerRadius = sh * 0.026f
            }
            elevation = sh * 0.01f
            addView(View(ctx).apply { background = CloseGlyph() }, G.flp((sh * 0.04f).toInt(), (sh * 0.04f).toInt(), Gravity.CENTER))
        }.onTap { close() }
        root.addView(cb, G.flp((sh * 0.108f).toInt(), (sh * 0.108f).toInt(), Gravity.TOP or Gravity.END).apply {
            topMargin = (sh * 0.061f).toInt(); rightMargin = (sh * 0.068f).toInt()
        })
        root.setOnClickListener { close() }

        root.post(ticker)
        frame.translationY = 50f * s; frame.alpha = 0f; frame.scaleX = 0.96f; frame.scaleY = 0.96f
        frame.animate().translationY(0f).alpha(1f).scaleX(1f).scaleY(1f).setDuration(220).start()
        render()
    }

    /** white X for the close button */
    private class CloseGlyph : android.graphics.drawable.Drawable() {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; style = android.graphics.Paint.Style.STROKE; strokeCap = android.graphics.Paint.Cap.ROUND
        }
        override fun draw(c: android.graphics.Canvas) {
            val b = bounds; p.strokeWidth = b.width() * 0.13f
            val i = b.width() * 0.12f
            c.drawLine(b.left + i, b.top + i, b.right - i, b.bottom - i, p)
            c.drawLine(b.right - i, b.top + i, b.left + i, b.bottom - i, p)
        }
        override fun setAlpha(a: Int) { p.alpha = a }
        override fun setColorFilter(cf: android.graphics.ColorFilter?) { p.colorFilter = cf }
        @Deprecated("Deprecated in Java")
        override fun getOpacity() = android.graphics.PixelFormat.TRANSLUCENT
    }

    private fun updateStatus() {
        clock.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        status.airplane = data.optInt("airplane") == 1
        status.battery = try {
            val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val l = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1; val sc = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            if (l >= 0) l * 100 / sc else 100
        } catch (e: Exception) { 100 }
    }

    // ------------------------------------------------------------------ navigation
    private fun render() {
        updateStatus()
        Music.listener = null
        if (app != "music") Music.leaveApp()
        if (app == "home") {
            page.visibility = View.GONE; page.removeAllViews()
            home.visibility = View.VISIBLE; dock.visibility = View.VISIBLE
            title.text = "APPS"
            renderHome()
        } else {
            home.visibility = View.GONE; dock.visibility = View.GONE
            page.visibility = View.VISIBLE; page.removeAllViews()
            when (app) {
                "phone" -> renderDialer()
                "messages" -> renderMessages()
                "contacts" -> renderContacts()
                "settings" -> renderSettings()
                "services" -> renderServices()
                "workbook" -> renderWorkBook()
                "music" -> renderMusic()
            }
        }
    }

    private fun goHome() { app = "home"; thread = null; threadOpen = false; selContact = -1; render() }

    private fun openApp(key: String) {
        when (key) {
            "apps" -> { if (app == "home") { homePage = 1 - homePage; render() } else goHome() }
            "phone", "messages", "contacts", "settings", "services", "workbook" -> {
                app = key; thread = null; threadOpen = false; selContact = -1; render()
                if (key == "messages" || key == "contacts") send(10)
            }
            "music" -> { app = "music"; plCache.clear(); plErr.clear(); plOpen = null; radioResults = null; radioMsg = ""; radioQuery = ""; thread = null; threadOpen = false; render() } // playlists refresh on every open
            "garage" -> W.confirm(root, "Garage", "Mark your vehicle on the map for ₹300?", "Mark") { send(19, "garage") }
            "infinia" -> InfiniaPanel.open()   // INFINIA: client-side app, talks to server/infinia-api
            "camera" -> { toggle(false); CameraApp.open { toggle(true) } }   // CAMERA: tablet hidden while shooting
            "gallery" -> GalleryPanel.open()
            "pay" -> { EndlessPayPanel.pending = true; send(19, "bank") }   // ENDLESS PAY: bank data, Brevo Pay screen
            else -> send(19, key) // gps / vehicles / home / vacancies / business / family / music / auction / bank / org / ...
        }
    }

    // ------------------------------------------------------------------ home ("APPS")
    private fun renderHome() {
        home.removeAllViews()
        if (homePage == 0) {
            // Store tile
            val store = StoreTileView(ctx).apply { elevation = 4f * s }.onTap { send(19, "donate") }
            home.at(store, 26f, 81f, 170f, 170f)
            home.textAt(t("Store", 15f), 111f, 265f)

            // Statistics widget
            val w = FrameLayout(ctx).apply { background = round(Color.argb(232, 46, 46, 49), 40f); elevation = 4f * s }.onTap { send(19, "stats") }
            home.at(w, 226f, 81f, 272f, 172f)
            val lvl = data.optInt("lvl", 1); val exp = data.optInt("exp"); val need = data.optInt("expn", (lvl + 1) * 4).coerceAtLeast(1)
            w.at(LevelRingView(ctx).apply { progress = exp.toFloat() / need }, 13f, 28f, 128f, 128f)
            w.textAt(t("Your Level", 13f, shadow = false), 77f, 63f, 110f, 18f)
            w.textAt(t(lvl.toString(), 41f, bold = true, shadow = false), 77f, 95f, 110f, 46f)
            w.textAt(t("$exp/$need exp", 15f, shadow = false), 77f, 140f, 120f, 20f)
            fun col(label: String, value: String, y: Float) {
                w.textAt(t(label, 15f, bold = true, shadow = false), 210f, y, 120f, 20f)
                w.textAt(t(value, 13.5f, shadow = false), 210f, y + 22f, 120f, 18f)
            }
            col("Time in game", hm(data.optInt("tt")), 29f)
            col("Yesterday", hm(data.optInt("ty")), 78f)
            col("This week", dhm(data.optInt("tw")), 126f)
            home.textAt(t("Statistics", 15f), 362f, 266f)

            PAGE1.forEachIndexed { i, a -> appCell(a, COLS[i % 5], if (i < 5) 318f else 418f) }
        } else {
            PAGE2.forEachIndexed { i, a -> appCell(a, COLS[i % 5], 140f + (i / 5) * 112f) }
            home.textAt(t("Swipe right for the main screen", 12f, color = Color.argb(200, 255, 255, 255)), 262f, 474f, 400f, 20f)
        }
    }

    private fun appCell(a: App, cx: Float, cy: Float) {
        home.at(AppIconView(ctx, a.key, a.glyph).apply { elevation = 3f * s }.onTap { openApp(a.key) }, cx - 33f, cy - 33f, 66f, 66f)
        home.textAt(t(a.label, 14f), cx, cy + 47f, 100f, 20f)
    }

    private fun hm(min: Int) = "${min / 60}h ${min % 60}m"
    private fun dhm(min: Int) = "${min / 1440}d ${(min % 1440) / 60}h ${min % 60}m"

    // ------------------------------------------------------------------ inner pages
    /** page header: back + title (+ optional action on the right); returns the content column */
    private fun pageShell(name: String, onBack: () -> Unit = { goHome() }, action: Pair<String, () -> Unit>? = null, scroll: Boolean = true): LinearLayout {
        title.text = name.uppercase()
        val col = G.vbox()
        val head = FrameLayout(ctx)
        head.addView(t("‹  Back", 15f, color = Color.parseColor("#FF0A84FF"), shadow = false).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(px(14f), 0, px(14f), 0)
        }.onTap(onBack), G.flp(G.WRAP, G.MATCH, Gravity.START))
        head.addView(t(name, 17f, bold = true, shadow = false), G.flp(G.WRAP, G.WRAP, Gravity.CENTER))
        if (action != null) head.addView(t(action.first, 20f, color = Color.parseColor("#FF0A84FF"), shadow = false).apply {
            gravity = Gravity.CENTER; setPadding(px(14f), 0, px(14f), 0)
        }.onTap(action.second), G.flp(G.WRAP, G.MATCH, Gravity.END))
        val outer = G.vbox()
        outer.addView(head, G.lp(G.MATCH, px(44f)))
        val body = G.vbox().apply { setPadding(px(14f), px(4f), px(14f), px(12f)) }
        if (scroll) outer.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(body) }, G.lp(G.MATCH, 0, 1f))
        else outer.addView(body, G.lp(G.MATCH, 0, 1f))
        // home indicator
        val bar = FrameLayout(ctx).onTap { goHome() }
        bar.addView(View(ctx).apply { background = round(Color.argb(200, 255, 255, 255), 2f) }, G.flp(px(110f), px(4f), Gravity.CENTER))
        outer.addView(bar, G.lp(G.MATCH, px(22f)))
        page.addView(outer, G.flp(G.MATCH, G.MATCH))
        col.layoutParams = LinearLayout.LayoutParams(G.MATCH, G.WRAP)
        body.addView(col)
        if (!scroll) (col.layoutParams as LinearLayout.LayoutParams).apply { height = 0; weight = 1f }
        return col
    }

    private fun card() = G.vbox().apply { background = round(Color.argb(255, 38, 38, 42), 16f); setPadding(px(14f), px(10f), px(14f), px(10f)) }
    private fun lpm(top: Float = 8f) = G.lp(G.MATCH, G.WRAP).apply { topMargin = px(top) }

    // ---- dialer
    private fun renderDialer() {
        val col = pageShell("Phone")
        col.gravity = Gravity.CENTER_HORIZONTAL
        val display = t(if (dial.isEmpty()) "Enter a number" else dial.toString(), if (dial.isEmpty()) 15f else 30f, bold = dial.isNotEmpty(),
            color = if (dial.isEmpty()) Color.argb(140, 255, 255, 255) else Color.WHITE, shadow = false).apply { gravity = Gravity.CENTER }
        col.addView(display, G.lp(G.MATCH, px(44f)))
        val num = data.optInt("num")
        col.addView(t(if (num > 0) "My number: $num" else "No SIM card – buy one at a 24/7", 12f, color = Color.argb(150, 255, 255, 255), shadow = false)
            .apply { gravity = Gravity.CENTER }, G.lp(G.MATCH, G.WRAP))
        val keys = GridLayout(ctx).apply { columnCount = 3 }
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "*", "0", "#").forEach { k ->
            keys.addView(t(k, 26f, shadow = false).apply { gravity = Gravity.CENTER; background = round(Color.argb(60, 255, 255, 255), 32f) }.onTap {
                if (k[0].isDigit() && dial.length < 9) { dial.append(k); render() }
            }, GridLayout.LayoutParams().apply { width = px(64f); height = px(64f); setMargins(px(12f), px(6f), px(12f), px(6f)) })
        }
        col.addView(keys, G.lp(G.WRAP, G.WRAP).apply { topMargin = px(6f); gravity = Gravity.CENTER_HORIZONTAL })
        val row = G.hbox(Gravity.CENTER)
        val inCall = data.optInt("call") == 1
        row.addView(AppIconView(ctx, "report", R.drawable.eui_close).apply { background = null }.onTap { send(12) }, G.lp(px(58f), px(58f)))
        row.addView(AppIconView(ctx, "phone").onTap { if (inCall) send(13) else if (dial.isNotEmpty()) send(11, dial.toString()) },
            G.lp(px(64f), px(64f)).apply { leftMargin = px(26f); rightMargin = px(26f) })
        row.addView(t("⌫", 26f, shadow = false).apply { gravity = Gravity.CENTER }.onTap {
            if (dial.isNotEmpty()) { dial.setLength(dial.length - 1); render() }
        }, G.lp(px(58f), px(58f)))
        col.addView(row, G.lp(G.WRAP, G.WRAP).apply { topMargin = px(8f); gravity = Gravity.CENTER_HORIZONTAL })
        col.addView(t(if (inCall) "Green: answer   •   Red: hang up" else "Green: call   •   Red: hang up", 11f, color = Color.argb(130, 255, 255, 255), shadow = false)
            .apply { gravity = Gravity.CENTER }, lpm(8f))
    }

    // ---- messages
    private fun contactName(num: Int): String? {
        val c = data.optJSONArray("contacts") ?: return null
        for (i in 0 until c.length()) if (c.getJSONObject(i).optInt("num") == num) return c.getJSONObject(i).optString("n")
        return null
    }

    private fun avatar(name: String, size: Float) = t(name.take(1).uppercase().ifEmpty { "#" }, size * 0.45f, bold = true, shadow = false).apply {
        gravity = Gravity.CENTER
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#FF9AA3AE"), Color.parseColor("#FF5E6670"))).apply { shape = GradientDrawable.OVAL }
    }

    private fun renderMessages() {
        val th = thread
        if (threadOpen && th != null) { renderThread(th); return }
        val col = pageShell("Messages", action = "✎" to {
            W.prompt(root, "New message", "Phone number", numeric = true, maxLen = 9, okLabel = "Open") { threadOpen = true; send(14, it) }
        })
        val threads = data.optJSONArray("threads") ?: JSONArray()
        if (threads.length() == 0) col.addView(t("No conversations yet", 14f, color = Color.argb(140, 255, 255, 255), shadow = false).apply { gravity = Gravity.CENTER }, lpm(40f))
        for (i in 0 until threads.length()) {
            val o = threads.getJSONObject(i)
            val num = o.optInt("num")
            val name = contactName(num) ?: o.optString("n").ifEmpty { num.toString() }
            val row = G.hbox().apply { setPadding(0, px(8f), 0, px(8f)) }
            row.addView(avatar(name, 44f), G.lp(px(44f), px(44f)))
            val txt = G.vbox()
            val top = G.hbox()
            top.addView(t(name, 15f, bold = true, shadow = false), G.lp(0, G.WRAP, 1f))
            top.addView(t(W.dateOf(o.optLong("ts")), 11f, color = Color.argb(140, 255, 255, 255), shadow = false))
            txt.addView(top, G.lp(G.MATCH, G.WRAP))
            txt.addView(t(o.optString("t"), 13f, color = Color.argb(160, 255, 255, 255), shadow = false), lpm(3f))
            row.addView(txt, G.lp(0, G.WRAP, 1f).apply { leftMargin = px(12f) })
            col.addView(row.onTap { threadOpen = true; send(14, num.toString()) }, G.lp(G.MATCH, G.WRAP))
            col.addView(View(ctx).apply { setBackgroundColor(Color.argb(40, 255, 255, 255)) }, G.lp(G.MATCH, 1).apply { leftMargin = px(56f) })
        }
    }

    private fun renderThread(th: JSONObject) {
        val num = th.optInt("num")
        val col = pageShell(contactName(num) ?: th.optString("n").ifEmpty { num.toString() }, onBack = { threadOpen = false; thread = null; render() }, scroll = false)
        val msgs = G.vbox().apply { setPadding(0, 0, 0, px(6f)) }
        val arr = th.optJSONArray("msgs") ?: JSONArray()
        if (arr.length() == 0) msgs.addView(t("No messages yet", 13f, color = Color.argb(140, 255, 255, 255), shadow = false).apply { gravity = Gravity.CENTER }, lpm(30f))
        for (i in 0 until arr.length()) {
            val m = arr.getJSONObject(i)
            val me = m.optInt("me") == 1
            val bubble = G.vbox().apply {
                background = round(if (me) Color.parseColor("#FF0A84FF") else Color.parseColor("#FF3A3A3C"), 16f)
                setPadding(px(12f), px(7f), px(12f), px(7f))
                addView(G.text(m.optString("t"), 10f).apply { setTextSize(TypedValue.COMPLEX_UNIT_PX, 14f * s); maxWidth = px(330f) })
                addView(t(W.dateOf(m.optLong("ts")), 10f, color = Color.argb(180, 255, 255, 255), shadow = false).apply { gravity = Gravity.END }, G.lp(G.MATCH, G.WRAP))
            }
            msgs.addView(bubble, G.lp(G.WRAP, G.WRAP).apply { topMargin = px(6f); gravity = if (me) Gravity.END else Gravity.START })
        }
        val sc = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(msgs) }
        col.addView(sc, G.lp(G.MATCH, 0, 1f))
        sc.post { sc.fullScroll(View.FOCUS_DOWN) }
        val input: EditText = G.input("Message", maxLen = 90).apply {
            background = round(Color.argb(255, 44, 44, 48), 18f); setTextSize(TypedValue.COMPLEX_UNIT_PX, 14f * s)
        }
        val row = G.hbox()
        row.addView(input, G.lp(0, G.WRAP, 1f))
        row.addView(t("➤", 24f, color = Color.parseColor("#FF0A84FF"), shadow = false).apply { gravity = Gravity.CENTER }.onTap {
            val tx = G.clean(input.text.toString())
            if (tx.isNotEmpty()) { send(15, "$num|${Emoji.toCodes(tx)}"); input.setText(""); G.hideKeyboard(input) }
        }, G.lp(px(48f), px(40f)))
        col.addView(row, lpm(6f))
    }

    // ---- contacts
    private fun addContact(number: String) {
        W.overlay(root, "New contact", 0.42f) { body, close ->
            val name = G.input("Name", maxLen = 20)
            val num = G.input("Number", numeric = true, maxLen = 9).apply { setText(number) }
            body.addView(name, G.lp(G.MATCH, G.WRAP))
            body.addView(num, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(6f) })
            body.addView(G.button("Save", Color.parseColor("#FF0A84FF")) {
                val n = G.clean(name.text.toString()); val nb = num.text.toString().trim()
                if (n.isNotEmpty() && nb.isNotEmpty()) { close(); send(16, "$n|$nb") }
            }, G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(10f) })
        }
    }

    private fun renderContacts() {
        val contacts = data.optJSONArray("contacts") ?: JSONArray()
        if (selContact in 0 until contacts.length()) { renderContact(contacts.getJSONObject(selContact)); return }
        val col = pageShell("Contacts", action = "+" to { addContact("") })
        if (contacts.length() == 0) col.addView(t("No contacts yet – tap + to add one", 14f, color = Color.argb(140, 255, 255, 255), shadow = false).apply { gravity = Gravity.CENTER }, lpm(40f))
        var letter = ' '
        for (i in 0 until contacts.length()) {
            val c = contacts.getJSONObject(i)
            val name = c.optString("n")
            val first = name.firstOrNull()?.uppercaseChar() ?: '#'
            if (first != letter) { letter = first; col.addView(t(first.toString(), 12f, bold = true, color = Color.argb(150, 255, 255, 255), shadow = false), lpm(10f)) }
            val row = G.hbox().apply { setPadding(0, px(7f), 0, px(7f)) }
            row.addView(avatar(name, 36f), G.lp(px(36f), px(36f)))
            row.addView(t(name, 15f, bold = true, shadow = false), G.lp(0, G.WRAP, 1f).apply { leftMargin = px(12f) })
            row.addView(t("›", 20f, color = Color.argb(120, 255, 255, 255), shadow = false))
            col.addView(row.onTap { selContact = i; render() }, G.lp(G.MATCH, G.WRAP))
        }
    }

    private fun renderContact(c: JSONObject) {
        val num = c.optInt("num"); val name = c.optString("n")
        val col = pageShell("Contact", onBack = { selContact = -1; render() })
        col.gravity = Gravity.CENTER_HORIZONTAL
        col.addView(avatar(name, 84f), G.lp(px(84f), px(84f)).apply { topMargin = px(10f); gravity = Gravity.CENTER_HORIZONTAL })
        col.addView(t(name, 20f, bold = true, shadow = false).apply { gravity = Gravity.CENTER }, lpm(10f))
        col.addView(t(num.toString(), 14f, color = Color.argb(150, 255, 255, 255), shadow = false).apply { gravity = Gravity.CENTER }, lpm(2f))
        val acts = G.hbox(Gravity.CENTER)
        fun act(kind: String, label: String, glyph: Int, onClick: () -> Unit) {
            val v = G.vbox(Gravity.CENTER_HORIZONTAL)
            v.addView(AppIconView(ctx, kind, glyph), G.lp(px(56f), px(56f)))
            v.addView(t(label, 12f, shadow = false).apply { gravity = Gravity.CENTER }, lpm(4f))
            acts.addView(v.onTap(onClick), G.lp(px(90f), G.WRAP))
        }
        act("messages", "Message", 0) { app = "messages"; threadOpen = true; send(14, num.toString()) }
        act("phone", "Call", 0) { send(11, num.toString()) }
        act("report", "Delete", R.drawable.eui_close) {
            W.confirm(root, "Delete contact", "Delete $name?", "Delete") { selContact = -1; send(17, num.toString()) }
        }
        col.addView(acts, lpm(18f))
    }

    // ---- settings
    private fun renderSettings() {
        val col = pageShell("Settings")
        fun row(kind: String, glyph: Int, label: String, right: View?) = G.hbox().apply {
            setPadding(0, px(6f), 0, px(6f))
            addView(AppIconView(ctx, kind, glyph), G.lp(px(34f), px(34f)))
            addView(t(label, 15f, bold = true, shadow = false), G.lp(0, G.WRAP, 1f).apply { leftMargin = px(12f) })
            if (right != null) addView(right)
        }
        val c1 = card()
        c1.addView(row("services", 0, "Airplane mode", W.Switch(data.optInt("airplane") == 1) { send(18) }))
        c1.addView(row("report", R.drawable.eui_info, "Message notifications", W.Switch(!prefs.getBoolean("mute", false)) { prefs.edit().putBoolean("mute", !it).apply() }))
        col.addView(c1, lpm(4f))
        val c2 = card()
        val num = data.optInt("num")
        fun info(l: String, v: String) = G.hbox().apply {
            setPadding(0, px(6f), 0, px(6f))
            addView(t(l, 14f, shadow = false), G.lp(0, G.WRAP, 1f))
            addView(t(v, 14f, color = Color.argb(160, 255, 255, 255), shadow = false))
        }
        c2.addView(info("Phone number", if (num > 0) num.toString() else "No SIM"))
        c2.addView(info("Mobile balance", "${G.inr(data.optLong("bal"))}"))
        c2.addView(info("Bank account", "${G.inr(data.optLong("bank"))}"))
        col.addView(c2, lpm(12f))
        col.addView(t("Top up the mobile balance in the Bank app or at an ATM.", 12f, color = Color.argb(130, 255, 255, 255), shadow = false), lpm(8f))
    }

    // ---- services
    private fun renderServices() {
        val col = pageShell("Services")
        listOf(Triple("🚕", "Call a taxi", 0), Triple("🚑", "Call medical help", 1), Triple("🔧", "Call a mechanic", 2), Triple("🚓", "Call the police", 3)).forEach { (e, l, i) ->
            val row = G.hbox().apply { background = round(Color.argb(255, 38, 38, 42), 14f); setPadding(px(14f), px(12f), px(14f), px(12f)) }
            row.addView(t(e, 22f, shadow = false))
            row.addView(t(l, 15f, bold = true, shadow = false), G.lp(0, G.WRAP, 1f).apply { leftMargin = px(12f) })
            row.addView(t("›", 20f, color = Color.argb(120, 255, 255, 255), shadow = false))
            col.addView(row.onTap { send(19, "svc$i") }, lpm(8f))
        }
    }

    // ---- work book
    private fun renderWorkBook() {
        val col = pageShell("Work Book")
        val head = G.hbox().apply { background = round(Color.parseColor("#FFFFC21A"), 16f); setPadding(px(14f), px(12f), px(14f), px(12f)) }
        head.addView(AppIconView(ctx, "workbook"), G.lp(px(46f), px(46f)))
        val hv = G.vbox()
        hv.addView(t(data.optString("org", "Unemployed"), 17f, bold = true, color = Color.parseColor("#FF2A1A00"), shadow = false))
        hv.addView(t("Rank: " + data.optString("rank", "-"), 13f, color = Color.parseColor("#CC2A1A00"), shadow = false), lpm(3f))
        head.addView(hv, G.lp(0, G.WRAP, 1f).apply { leftMargin = px(12f) })
        col.addView(head, lpm(4f))
        val c = card()
        fun info(l: String, v: String, color: Int = Color.argb(170, 255, 255, 255)) = c.addView(G.hbox().apply {
            setPadding(0, px(6f), 0, px(6f))
            addView(t(l, 14f, shadow = false), G.lp(0, G.WRAP, 1f))
            addView(t(v, 14f, bold = true, color = color, shadow = false))
        })
        info("Level", "${data.optInt("lvl", 1)}  (${data.optInt("exp")}/${data.optInt("expn")} exp)")
        info("Hours in game", data.optInt("hours").toString())
        info("Warnings", "${data.optInt("warns")}/3", if (data.optInt("warns") > 0) Color.parseColor("#FFFF6B6B") else Color.argb(170, 255, 255, 255))
        info("House", if (data.optInt("house") == 1) "Yes" else "No")
        info("Vehicle", if (data.optInt("car") == 1) "Yes" else "No")
        info("Business", if (data.optInt("biz") == 1) "Yes" else "No")
        col.addView(c, lpm(10f))
        col.addView(t("Licenses", 13f, bold = true, color = Color.argb(150, 255, 255, 255), shadow = false), lpm(12f))
        val lic = data.optString("lic", "00000")
        val names = listOf("Driver's license", "Air transport", "Water transport", "Fishing", "Weapons")
        val c2 = card()
        names.forEachIndexed { i, n ->
            val ok = lic.getOrNull(i) == '1'
            c2.addView(G.hbox().apply {
                setPadding(0, px(6f), 0, px(6f))
                addView(t(n, 14f, shadow = false), G.lp(0, G.WRAP, 1f))
                addView(t(if (ok) "✔ Yes" else "✖ No", 14f, bold = true, color = if (ok) Color.parseColor("#FF34C759") else Color.parseColor("#FFFF6B6B"), shadow = false))
            })
        }
        col.addView(c2, lpm(6f))
    }


    // ------------------------------------------------------------------ music (in-game audio player: songs + radio)
    private var musicTab = "search"
    private var searchQuery = ""
    private var searchResults: List<Track>? = null
    private var searchMsg = ""
    private var plOpen: String? = null
    private val plCache = HashMap<String, List<Track>>()
    private val plErr = HashMap<String, String>()
    private var radioQuery = ""
    private var radioResults: List<Station>? = null
    private var radioMsg = ""
    private lateinit var npArt: FrameLayout
    private lateinit var npTitle: TextView
    private lateinit var npAuthor: TextView
    private lateinit var npTime: TextView
    private lateinit var npPlay: TextView
    private lateinit var npLike: TextView
    private lateinit var npSeek: android.widget.SeekBar
    private lateinit var listBox: LinearLayout
    private var seeking = false
    private val DIM = Color.argb(150, 255, 255, 255)
    private val BLUE = Color.parseColor("#FF0A84FF")

    private fun renderMusic() {
        Music.enterApp()
        val col = pageShell("Music", scroll = false)
        val top = G.hbox(Gravity.TOP)
        npArt = FrameLayout(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(Color.parseColor("#FF3A3A40"), Color.parseColor("#FF1C1C20"))).apply { cornerRadius = 16f * s }
            clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        }
        top.addView(npArt, G.lp(px(128f), px(128f)))
        val info = G.vbox()
        npTitle = t("", 16f, bold = true, shadow = false).apply { maxLines = 2 }
        npAuthor = t("", 12.5f, color = DIM, shadow = false)
        npSeek = android.widget.SeekBar(ctx).apply {
            max = 1000; setPadding(0, px(6f), 0, px(6f))
            progressTintList = android.content.res.ColorStateList.valueOf(BLUE)
            thumbTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(Color.argb(80, 255, 255, 255))
            setOnSeekBarChangeListener(object : android.widget.SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(sb: android.widget.SeekBar, v: Int, fromUser: Boolean) {
                    if (fromUser) npTime.text = "${Music.time(v / 1000L)} / ${Music.time(Music.dur / 1000)}"
                }
                override fun onStartTrackingTouch(sb: android.widget.SeekBar) { seeking = true }
                override fun onStopTrackingTouch(sb: android.widget.SeekBar) { seeking = false; Music.seek(sb.progress.toLong()) }
            })
        }
        npTime = t("", 11.5f, color = DIM, shadow = false)
        info.addView(npTitle, G.lp(G.MATCH, G.WRAP))
        info.addView(npAuthor, lpm(3f))
        info.addView(npSeek, G.lp(G.MATCH, G.WRAP).apply { topMargin = px(4f) })
        info.addView(npTime, G.lp(G.MATCH, G.WRAP))
        val ctl = G.hbox()
        fun cbtn(s: String, size: Float, onClick: () -> Unit) = t(s, size, shadow = false).apply { gravity = Gravity.CENTER }.onTap(onClick)
            .also { ctl.addView(it, G.lp(px(46f), px(42f))) }
        cbtn("⏮", 22f) { Music.prev() }
        npPlay = cbtn("▶", 26f) { Music.toggle() }
        cbtn("⏭", 22f) { Music.next() }
        npLike = cbtn("🤍", 21f) { Music.current?.let { tr -> notice(if (Music.toggleMy(tr)) "Added to My Playlist" else "Removed from My Playlist", true); updateNowPlaying(); if (musicTab == "my") renderMusicList() } }
        cbtn("⏹", 20f) { Music.stop() }
        info.addView(ctl, lpm(2f))
        top.addView(info, G.lp(0, G.WRAP, 1f).apply { leftMargin = px(14f) })
        col.addView(top, G.lp(G.MATCH, G.WRAP))

        val tabs = G.hbox()
        listOf("search" to "🔎 Search", "playlists" to "🎧 Playlists", "my" to "❤️ My Playlist", "radio" to "📻 Radio").forEach { (k, l) ->
            tabs.addView(t(l, 12f, bold = true, shadow = false).apply {
                gravity = Gravity.CENTER; setPadding(px(9f), px(7f), px(9f), px(7f))
                background = round(if (k == musicTab) BLUE else Color.argb(40, 255, 255, 255), 16f)
            }.onTap { musicTab = k; if (k != "playlists") plOpen = null; render() }, G.lp(G.WRAP, G.WRAP).apply { rightMargin = px(6f) })
        }
        col.addView(tabs, lpm(10f))
        listBox = G.vbox()
        col.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(listBox) }, G.lp(G.MATCH, 0, 1f).apply { topMargin = px(8f) })
        renderMusicList()
        Music.listener = { updateNowPlaying() }
        updateNowPlaying()
    }

    /** cover of the song / logo of the station */
    private fun showArt() {
        npArt.removeAllViews()
        val st = Music.station; val tr = Music.current
        npArt.addView(t(if (st != null) "📻" else "🎵", 44f, shadow = false).apply { gravity = Gravity.CENTER }, G.flp(G.MATCH, G.MATCH))
        val url = st?.logo ?: tr?.art ?: ""
        if (url.isNotEmpty()) {
            val iv = android.widget.ImageView(ctx).apply { scaleType = if (st != null) android.widget.ImageView.ScaleType.FIT_CENTER else android.widget.ImageView.ScaleType.CENTER_CROP }
            npArt.addView(iv, G.flp(G.MATCH, G.MATCH))
            try { com.bumptech.glide.Glide.with(ctx).load(url).into(iv) } catch (e: Exception) { }
        }
        if (st != null) npArt.addView(t("LIVE", 11f, bold = true, shadow = false).apply {
            setPadding(px(8f), px(3f), px(8f), px(3f)); background = round(Color.parseColor("#FFFF453A"), 8f)
        }, G.flp(G.WRAP, G.WRAP, Gravity.TOP or Gravity.START).apply { setMargins(px(8f), px(8f), 0, 0) })
        npArt.tag = st?.id ?: tr?.id ?: ""
    }

    private fun updateNowPlaying() {
        if (app != "music" || !::npTitle.isInitialized) return
        val st = Music.station; val tr = Music.current
        if (npArt.tag != (st?.id ?: tr?.id ?: "")) showArt()
        val stateText = when (Music.state) { "connecting" -> "Connecting…"; "paused" -> "Paused"; "error" -> "Not available – try another"; else -> "" }
        if (st != null) {
            npTitle.text = st.name
            npAuthor.text = st.info.ifEmpty { "Internet radio" }
            npSeek.isEnabled = false; npSeek.max = 1; npSeek.progress = if (Music.state == "playing") 1 else 0
            npTime.text = Emoji.process(stateText.ifEmpty { "🔴 LIVE" })
            npLike.text = ""
        } else {
            npTitle.text = tr?.title ?: "Nothing playing"
            npAuthor.text = tr?.author ?: "Search a song or open a playlist"
            npSeek.isEnabled = tr != null && Music.dur > 0
            if (!seeking) { npSeek.max = Music.dur.toInt().coerceAtLeast(1); npSeek.progress = Music.pos.toInt() }
            npTime.text = if (tr == null) "" else stateText.ifEmpty { "${Music.time(Music.pos / 1000)} / ${Music.time(Music.dur / 1000)}" }
            val liked = tr != null && Music.inMy(tr.id)
            npLike.text = Emoji.process(if (tr == null) "" else if (liked) "❤️" else "🤍")
        }
        npPlay.text = Emoji.process(if (Music.playing) "⏸" else "▶")
    }

    private fun playFrom(list: List<Track>, i: Int) { Music.play(list, i); renderMusicList() }

    private fun msg(text: String) = listBox.addView(t(text, 13f, color = DIM, shadow = false).apply { gravity = Gravity.CENTER; maxLines = 3 }, lpm(24f))

    private fun searchRow(hint: String, value: String, onGo: (String) -> Unit) {
        val row = G.hbox()
        val input: EditText = G.input(hint, maxLen = 80).apply {
            setText(value); background = round(Color.argb(255, 44, 44, 48), 16f); setTextSize(TypedValue.COMPLEX_UNIT_PX, 14f * s)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH or android.view.inputmethod.EditorInfo.IME_FLAG_NO_EXTRACT_UI
        }
        val go = { G.hideKeyboard(input); onGo(input.text.toString().trim()) }
        input.setOnEditorActionListener { _, _, _ -> go(); true }
        row.addView(input, G.lp(0, G.WRAP, 1f))
        row.addView(t("Search", 13f, bold = true, shadow = false).apply {
            gravity = Gravity.CENTER; setPadding(px(14f), px(9f), px(14f), px(9f)); background = round(BLUE, 16f)
        }.onTap { go() }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = px(8f) })
        listBox.addView(row, G.lp(G.MATCH, G.WRAP).apply { bottomMargin = px(6f) })
    }

    private fun trackRow(list: List<Track>, i: Int): View {
        val tr = list[i]
        val row = G.hbox().apply {
            setPadding(px(6f), px(6f), px(6f), px(6f))
            if (Music.current?.id == tr.id) background = round(Color.argb(60, 10, 132, 255), 12f)
        }
        val thumb = android.widget.ImageView(ctx).apply {
            scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
            background = round(Color.argb(60, 255, 255, 255), 8f); clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
        }
        if (tr.art.isNotEmpty()) try { com.bumptech.glide.Glide.with(ctx).load(tr.art).centerCrop().into(thumb) } catch (e: Exception) { }
        row.addView(thumb, G.lp(px(44f), px(44f)))
        val tx = G.vbox()
        tx.addView(t(tr.title, 13.5f, bold = true, shadow = false), G.lp(G.MATCH, G.WRAP))
        tx.addView(t("${tr.author}  •  ${tr.duration}", 11.5f, color = DIM, shadow = false), lpm(3f))
        row.addView(tx, G.lp(0, G.WRAP, 1f).apply { leftMargin = px(10f) })
        row.addView(t(if (Music.inMy(tr.id)) "❤️" else "🤍", 19f, shadow = false).apply { gravity = Gravity.CENTER }.onTap {
            notice(if (Music.toggleMy(tr)) "Added to My Playlist" else "Removed from My Playlist", true)
            renderMusicList(); updateNowPlaying()
        }, G.lp(px(40f), px(40f)))
        return row.onTap { playFrom(list, i) }
    }

    private fun playAll(label: String, list: List<Track>) = listBox.addView(G.hbox().apply {
        addView(t(label, 14f, bold = true, shadow = false), G.lp(0, G.WRAP, 1f))
        addView(t("▶ Play all", 13f, bold = true, shadow = false).apply {
            gravity = Gravity.CENTER; setPadding(px(12f), px(6f), px(12f), px(6f)); background = round(BLUE, 14f)
        }.onTap { playFrom(list, 0) })
    }, G.lp(G.MATCH, G.WRAP).apply { bottomMargin = px(6f) })

    private fun renderMusicList() {
        if (!::listBox.isInitialized) return
        listBox.removeAllViews()
        when (musicTab) {
            "search" -> {
                searchRow("Song or artist", searchQuery) { q ->
                    if (q.isEmpty()) return@searchRow
                    searchQuery = q; searchResults = null; searchMsg = "Searching…"; renderMusicList()
                    Songs.search(q) { list, err ->
                        if (q != searchQuery) return@search
                        searchResults = list ?: emptyList()
                        searchMsg = if (list == null) "Music server is not answering ($err).\nTry again in a moment." else if (list.isEmpty()) "Nothing found" else ""
                        if (app == "music" && musicTab == "search") renderMusicList()
                    }
                }
                val res = searchResults
                if (searchMsg.isNotEmpty()) msg(searchMsg)
                else if (res == null) msg("Type a song or artist and press Search.\nSongs play inside the game – no video.")
                else res.indices.forEach { listBox.addView(trackRow(res, it), G.lp(G.MATCH, G.WRAP)) }
            }
            "playlists" -> {
                val open = plOpen
                if (open == null) {
                    val grid = GridLayout(ctx).apply { columnCount = 2 }
                    val colors = listOf("#FFFF5E5E", "#FFFF9F0A", "#FF7F45F0", "#FF20B2C6", "#FF1FB44E", "#FF5A63E8", "#FFE0408A", "#FF3A4452")
                    com.enrp.launcher.endless.EndlessConfig.MUSIC_PLAYLISTS.forEachIndexed { i, (name, _) ->
                        val card = t(name, 14f, bold = true).apply {
                            gravity = Gravity.CENTER
                            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                                intArrayOf(Color.parseColor(colors[i % colors.size]), Color.argb(255, 30, 30, 34))).apply { cornerRadius = 14f * s }
                        }.onTap { plOpen = name; renderMusicList() }
                        grid.addView(card, GridLayout.LayoutParams().apply { width = px(226f); height = px(62f); setMargins(px(3f), px(4f), px(3f), px(4f)) })
                    }
                    listBox.addView(grid)
                    listBox.addView(t("Playlists are refreshed every time you open Music.", 11f, color = DIM, shadow = false).apply { gravity = Gravity.CENTER }, lpm(8f))
                } else {
                    listBox.addView(t("‹ All playlists", 13f, color = BLUE, shadow = false).onTap { plOpen = null; renderMusicList() },
                        G.lp(G.WRAP, G.WRAP).apply { bottomMargin = px(6f) })
                    val cached = plCache[open]
                    when {
                        cached != null && cached.isNotEmpty() -> { playAll(open, cached); cached.indices.forEach { listBox.addView(trackRow(cached, it), G.lp(G.MATCH, G.WRAP)) } }
                        plErr[open] != null -> msg(plErr[open]!!)
                        else -> {
                            msg("Loading $open…")
                            val source = com.enrp.launcher.endless.EndlessConfig.MUSIC_PLAYLISTS.firstOrNull { it.first == open }?.second ?: "search:$open"
                            Songs.load(source) { list, err ->
                                if (list.isNullOrEmpty()) plErr[open] = if (list == null) "Music server is not answering ($err)." else "Nothing found"
                                else { plCache[open] = list; plErr.remove(open) }
                                if (app == "music" && musicTab == "playlists" && plOpen == open) renderMusicList()
                            }
                        }
                    }
                }
            }
            "radio" -> {
                fun load(q: String) {
                    radioQuery = q; radioResults = null; radioMsg = if (q.isEmpty()) "Loading top stations…" else "Searching…"
                    renderMusicList()
                    val done: (List<Station>?, String?) -> Unit = { list, err ->
                        if (q == radioQuery) {
                            radioResults = list ?: emptyList()
                            radioMsg = if (list == null) "Radio directory is not answering ($err)." else if (list.isEmpty()) "No stations found" else ""
                            if (app == "music" && musicTab == "radio") renderMusicList()
                        }
                    }
                    if (q.isEmpty()) RadioBrowser.top(done) else RadioBrowser.search(q, done)
                }
                searchRow("Station, genre or country", radioQuery) { q -> load(q) }
                val res = radioResults
                if (res == null && radioMsg.isEmpty()) { load(radioQuery); return }
                if (radioMsg.isNotEmpty()) msg(radioMsg)
                else if (res != null) res.forEachIndexed { i, st ->
                    val r = G.hbox().apply {
                        setPadding(px(6f), px(6f), px(6f), px(6f))
                        if (Music.station?.id == st.id) background = round(Color.argb(60, 10, 132, 255), 12f)
                    }
                    val logo = android.widget.ImageView(ctx).apply {
                        scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                        background = round(Color.argb(40, 255, 255, 255), 10f); clipToOutline = true; outlineProvider = android.view.ViewOutlineProvider.BACKGROUND
                    }
                    if (st.logo.isNotEmpty()) try { com.bumptech.glide.Glide.with(ctx).load(st.logo).into(logo) } catch (e: Exception) { }
                    r.addView(logo, G.lp(px(44f), px(44f)))
                    val tx = G.vbox()
                    tx.addView(t(st.name, 13.5f, bold = true, shadow = false), G.lp(G.MATCH, G.WRAP))
                    tx.addView(t(st.info.ifEmpty { "Internet radio" }, 11.5f, color = DIM, shadow = false), lpm(3f))
                    r.addView(tx, G.lp(0, G.WRAP, 1f).apply { leftMargin = px(10f) })
                    listBox.addView(r.onTap { Music.playRadio(res, i); renderMusicList() }, G.lp(G.MATCH, G.WRAP))
                }
            }
            "my" -> {
                val my = Music.myList()
                if (my.isEmpty()) msg("Your playlist is empty.\nTap 🤍 next to a song to add it.")
                else { playAll("My Playlist (${my.size})", my); my.indices.forEach { listBox.addView(trackRow(my, it), G.lp(G.MATCH, G.WRAP)) } }
            }
        }
        listBox.addView(t("Music keeps playing when you close the phone.", 11f, color = DIM, shadow = false).apply { gravity = Gravity.CENTER }, lpm(12f))
    }

    // ------------------------------------------------------------------ packets
    override fun onPacket(action: Int, json: String) {
        val o = try { JSONObject(json) } catch (e: Exception) { return }
        when (action) {
            1 -> { data = o; if (!(app == "messages" && threadOpen) && app != "music") render() else updateStatus() }
            2 -> notice(o.optString("msg"), o.optInt("ok") == 1)
            3 -> { thread = o; app = "messages"; threadOpen = true; render() }
            4 -> {
                val num = o.optInt("num")
                val th = thread
                if (app == "messages" && threadOpen && th != null && th.optInt("num") == num) {
                    val arr = th.optJSONArray("msgs") ?: JSONArray().also { th.put("msgs", it) }
                    arr.put(JSONObject().put("me", o.optInt("me")).put("t", o.optString("t")).put("ts", o.optLong("ts")))
                    render()
                } else if (o.optInt("me") == 0 && !prefs.getBoolean("mute", false)) {
                    notice("💬 ${contactName(num) ?: o.optString("n")}: ${o.optString("t")}", true)
                }
                send(10)
            }
        }
    }

    override fun onClosing() {
        Music.listener = null
        Music.leaveApp() // music keeps playing, the glass pill controls it
    }

    override fun destroy() {
        if (::frame.isInitialized) root.removeCallbacks(ticker)
        super.destroy()
    }
}

package com.enrp.game.gui.endless

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.enrp.game.R
import com.enrp.game.core.Samp
import com.enrp.game.gui.endless.G.onTap
import org.json.JSONArray
import org.json.JSONObject

/**
 * INFINIA – the in-game social app (tablet). Talks to server/infinia-api over HTTPS, not to the game server.
 * Feed, stories (24 h), posts with captions, likes, comments, profiles, follow / unfollow, search,
 * direct messages, activity, block / report, admin reports. Photos are taken with the in-game camera.
 */
class InfiniaPanel : GlassPanel(shellTitle = "Infinia") {

    companion object {
        @JvmStatic fun open() { InfiniaPanel() }

        /** open Infinia with a photo ready to post (from the Camera / Gallery apps) */
        @JvmStatic fun openWithPhoto(bmp: Bitmap) { InfiniaPanel().pendingPhoto = bmp }

        private val BG = Color.WHITE
        private val INK = Color.parseColor("#111111")
        private val SUB = Color.parseColor("#8E8E8E")
        private val LINE = Color.parseColor("#EFEFEF")
        private val BLUE = Color.parseColor("#0A84FF")
        private val RED = Color.parseColor("#ED4956")
        private val SOFT = Color.parseColor("#F2F2F2")
        private val RING = intArrayOf(Color.parseColor("#22D3EE"), Color.parseColor("#8B5CF6"), Color.parseColor("#EC4899"))
    }

    private val main = Handler(Looper.getMainLooper())
    private var meInfo = JSONObject()
    private lateinit var screen: LinearLayout
    private lateinit var content: FrameLayout
    private lateinit var topTitle: TextView
    private lateinit var badge: TextView
    private val history = ArrayList<() -> Unit>()
    private var current: (() -> Unit)? = null
    private var tab = "home"
    private var chatUser = ""
    private var chatLast = 0
    private var chatBox: LinearLayout? = null
    private var chatScroll: ScrollView? = null
    private var gone = false
    private var pendingPhoto: Bitmap? = null

    // ================================================================== helpers
    private fun t(s: CharSequence, size: Float, color: Int = INK, bold: Boolean = false) =
        G.text(s, size, color, bold).apply { setShadowLayer(0f, 0f, 0f, 0) }

    private fun rr(fill: Int, r: Float, stroke: Int = 0) = GradientDrawable().apply {
        setColor(fill); cornerRadius = G.uf(r); if (stroke != 0) setStroke(G.u(1f).coerceAtLeast(1), stroke)
    }

    private fun btn(label: String, primary: Boolean, onClick: () -> Unit) =
        t(label, 10.5f, if (primary) Color.WHITE else INK, true).apply {
            gravity = Gravity.CENTER
            background = rr(if (primary) BLUE else SOFT, 8f)
            setPadding(G.u(12f), G.u(6f), G.u(12f), G.u(6f))
        }.onTap(onClick)

    private fun field(hint: String, maxLen: Int, multi: Boolean = false): EditText = G.input(hint, false, maxLen).apply {
        setTextColor(INK); setHintTextColor(Color.parseColor("#A0A0A0"))
        background = rr(Color.parseColor("#FAFAFA"), 8f, Color.parseColor("#DBDBDB"))
        if (multi) { setSingleLine(false); maxLines = 4; inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES }
        else inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
    }

    private fun handle(user: String) = user.lowercase()
    private fun ago(ts: Long): String {
        val d = System.currentTimeMillis() / 1000 - ts
        return when { d < 60 -> "now"; d < 3600 -> "${d / 60}m"; d < 86400 -> "${d / 3600}h"; d < 604800 -> "${d / 86400}d"; else -> "${d / 604800}w" }
    }

    private fun photo(id: Int, ratio: Float): ImageView = object : ImageView(ctx) {
        override fun onMeasure(w: Int, h: Int) {
            val width = View.MeasureSpec.getSize(w)
            setMeasuredDimension(width, (width * ratio).toInt())
        }
    }.apply {
        scaleType = ImageView.ScaleType.CENTER_CROP
        setBackgroundColor(SOFT)
        InfiniaApi.load(id, this)
    }

    /** round avatar; ring = has a story (grey when already seen) */
    private fun avatar(photoId: Int, sizeU: Float, ring: Boolean = false, seen: Boolean = false): FrameLayout {
        val f = FrameLayout(ctx)
        if (ring) f.background = if (seen) GradientDrawable().apply { shape = GradientDrawable.OVAL; setStroke(G.u(1.5f).coerceAtLeast(1), Color.parseColor("#C7C7C7")) }
            else GradientDrawable(GradientDrawable.Orientation.TL_BR, RING).apply { shape = GradientDrawable.OVAL }
        val pad = if (ring) G.u(2.5f) else 0
        val inner = FrameLayout(ctx).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE) }; setPadding(G.u(1.5f), G.u(1.5f), G.u(1.5f), G.u(1.5f)) }
        val iv = ImageView(ctx).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.parseColor("#DADADA")) }
            outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) { o.setOval(0, 0, v.width, v.height) } }
            clipToOutline = true
            if (photoId > 0) InfiniaApi.load(photoId, this, 256) else setImageResource(R.drawable.eui_mask)
        }
        inner.addView(iv, G.flp(G.MATCH, G.MATCH))
        f.addView(inner, G.flp(G.MATCH, G.MATCH).apply { setMargins(pad, pad, pad, pad) })
        f.layoutParams = LinearLayout.LayoutParams(G.u(sizeU), G.u(sizeU))
        return f
    }

    private fun divider() = View(ctx).apply { setBackgroundColor(LINE) }
    private fun lp(top: Float = 0f) = G.lp(G.MATCH, G.WRAP).apply { topMargin = G.u(top) }

    private fun api(action: String, params: Map<String, Any?> = emptyMap(), onOk: (Any?) -> Unit) =
        InfiniaApi.call(action, params, { err -> if (!gone) notice(err, false) }) { r -> if (!gone) onOk(r) }

    // ================================================================== frame
    override fun build(root: FrameLayout) {
        screen = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(BG); cornerRadius = G.uf(14f) }
            clipToOutline = true; isClickable = true
        }
        root.addView(screen, G.flp(G.MATCH, G.MATCH))

        // top bar: logo / title + activity + messages
        val top = FrameLayout(ctx).apply { setPadding(G.u(14f), G.u(6f), G.u(10f), G.u(6f)) }
        topTitle = t("Infinia", 19f, INK, true).apply { typeface = G.fontTitle }
        top.addView(topTitle, G.flp(G.WRAP, G.WRAP, Gravity.START or Gravity.CENTER_VERTICAL))
        val icons = G.hbox()
        icons.addView(t("❤️", 15f).onTap { go { activityScreen() } }, G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(14f) })
        val dm = FrameLayout(ctx)
        dm.addView(t("💬", 15f))
        badge = t("", 7.5f, Color.WHITE, true).apply {
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(RED) }; gravity = Gravity.CENTER; visibility = View.GONE
        }
        dm.addView(badge, G.flp(G.u(13f), G.u(13f), Gravity.TOP or Gravity.END))
        dm.onTap { go { inbox() } }
        icons.addView(dm)
        top.addView(icons, G.flp(G.WRAP, G.WRAP, Gravity.END or Gravity.CENTER_VERTICAL))
        screen.addView(top, G.lp(G.MATCH, G.WRAP))
        screen.addView(divider(), G.lp(G.MATCH, 1))

        content = FrameLayout(ctx)
        screen.addView(content, G.lp(G.MATCH, 0, 1f))

        // bottom navigation
        screen.addView(divider(), G.lp(G.MATCH, 1))
        val nav = G.hbox().apply { setPadding(0, G.u(5f), 0, G.u(5f)) }
        listOf("home" to "🏠", "search" to "🔍", "create" to "➕", "profile" to "👤").forEach { (key, ic) ->
            nav.addView(t(ic, 15f).apply { gravity = Gravity.CENTER }.onTap {
                when (key) {
                    "home" -> { history.clear(); tab = key; go(false) { home() } }
                    "search" -> { history.clear(); tab = key; go(false) { search("") } }
                    "create" -> startCapture("post")
                    "profile" -> { history.clear(); tab = key; go(false) { profile(InfiniaApi.me) } }
                }
            }, G.lp(0, G.WRAP, 1f))
        }
        screen.addView(nav, G.lp(G.MATCH, G.WRAP))

        if (InfiniaApi.me.isEmpty()) {
            content.addView(t("Start the game from the launcher to use Infinia.", 12f, SUB).apply { gravity = Gravity.CENTER }, G.flp(G.MATCH, G.MATCH))
            return
        }
        refreshMe()
        go(false) { home() }
        pendingPhoto?.let { bmp -> pendingPhoto = null; go { preview(bmp, "post") } }
    }

    override fun onPacket(action: Int, json: String) {}

    override fun onClosing() { gone = true; main.removeCallbacksAndMessages(null); removeCaptureOverlay() }

    private fun refreshMe() = api("me") { r ->
        meInfo = r as? JSONObject ?: JSONObject()
        val n = meInfo.optInt("unread")
        badge.text = if (n > 9) "9+" else n.toString()
        badge.visibility = if (n > 0) View.VISIBLE else View.GONE
    }

    /** show a screen; push = remember the current one for "back" */
    private fun go(push: Boolean = true, render: () -> Unit) {
        main.removeCallbacksAndMessages(null)   // stops chat polling / story timer
        chatBox = null
        if (push) current?.let { history.add(it) }
        current = render
        content.removeAllViews()
        render()
    }

    private fun back() {
        if (history.isEmpty()) { go(false) { home() }; return }
        val prev = history.removeAt(history.size - 1)
        main.removeCallbacksAndMessages(null); chatBox = null
        current = prev; content.removeAllViews(); prev()
    }

    private fun page(title: String? = null, withBack: Boolean = true): LinearLayout {
        val wrap = G.vbox()
        if (title != null) {
            val bar = G.hbox().apply { setPadding(G.u(10f), G.u(6f), G.u(10f), G.u(6f)) }
            if (withBack) bar.addView(t("‹", 20f, INK, true).onTap { back() }, G.lp(G.u(24f), G.WRAP))
            bar.addView(t(title, 12.5f, INK, true))
            wrap.addView(bar, G.lp(G.MATCH, G.WRAP))
            wrap.addView(divider(), G.lp(G.MATCH, 1))
        }
        val col = G.vbox()
        wrap.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(col) }, G.lp(G.MATCH, 0, 1f))
        content.addView(wrap, G.flp(G.MATCH, G.MATCH))
        return col
    }

    private fun loading(col: LinearLayout) = t("Loading…", 10f, SUB).apply { gravity = Gravity.CENTER; setPadding(0, G.u(20f), 0, G.u(20f)) }.also { col.addView(it, lp()) }
    private fun empty(col: LinearLayout, text: String) = col.addView(t(text, 10.5f, SUB).apply { gravity = Gravity.CENTER; setPadding(G.u(16f), G.u(24f), G.u(16f), G.u(24f)) }, lp())

    // ================================================================== home: stories + feed
    private fun home() {
        val col = page()
        val storyRow = G.hbox(Gravity.TOP).apply { setPadding(G.u(8f), G.u(8f), G.u(8f), G.u(6f)) }
        col.addView(android.widget.HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(storyRow) }, lp())
        col.addView(divider(), G.lp(G.MATCH, 1))
        val feed = G.vbox(); col.addView(feed, lp())
        val wait = loading(feed)

        api("stories") { r ->
            val list = r as? JSONArray ?: JSONArray()
            var mineHas = false
            for (i in 0 until list.length()) if (list.getJSONObject(i).optString("user") == InfiniaApi.me) mineHas = true
            if (!mineHas) storyRow.addView(storyBubble(meInfo.optInt("avatar"), "Your story", ring = false, seen = false, plus = true) { startCapture("story") })
            for (i in 0 until list.length()) {
                val o = list.getJSONObject(i); val u = o.optString("user")
                val label = if (u == InfiniaApi.me) "Your story" else handle(u)
                storyRow.addView(storyBubble(o.optInt("avatar"), label, ring = true, seen = o.optBoolean("seen")) { openStories(list, i) })
            }
        }
        loadFeed(feed, wait, 0)
    }

    private fun storyBubble(av: Int, label: String, ring: Boolean, seen: Boolean, plus: Boolean = false, action: () -> Unit): View {
        val c = G.vbox(Gravity.CENTER_HORIZONTAL).apply { setPadding(G.u(5f), 0, G.u(5f), 0) }
        val a = avatar(av, 52f, ring, seen)
        if (plus) a.addView(t("+", 10f, Color.WHITE, true).apply {
            gravity = Gravity.CENTER; background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(BLUE); setStroke(G.u(1.5f), Color.WHITE) }
        }, G.flp(G.u(17f), G.u(17f), Gravity.BOTTOM or Gravity.END))
        c.addView(a)
        c.addView(G.ellipsize(t(label, 8.5f, INK)).apply { maxWidth = G.u(58f) }, G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(3f) })
        return c.onTap(action)
    }

    private fun loadFeed(feed: LinearLayout, wait: View, before: Int) {
        api("feed", mapOf("before" to before)) { r ->
            feed.removeView(wait)
            val list = r as? JSONArray ?: JSONArray()
            if (list.length() == 0 && before == 0) {
                empty(feed, "Welcome to Infinia!\nFollow players to see their posts here.\nFind them with 🔍, or share your first photo with ➕.")
                return@api
            }
            var last = 0
            for (i in 0 until list.length()) { val o = list.getJSONObject(i); feed.addView(postView(o), lp()); last = o.optInt("id") }
            if (list.length() >= 12) {
                val more = t("Load more", 10.5f, BLUE, true).apply { gravity = Gravity.CENTER; setPadding(0, G.u(12f), 0, G.u(16f)) }
                more.onTap { feed.removeView(more); val w = loading(feed); loadFeed(feed, w, last) }
                feed.addView(more, lp())
            }
        }
    }

    // ================================================================== one post (feed card)
    private fun postView(o: JSONObject, detail: Boolean = false): View {
        val card = G.vbox()
        val user = o.optString("user")
        val head = G.hbox().apply { setPadding(G.u(10f), G.u(7f), G.u(8f), G.u(7f)) }
        head.addView(avatar(o.optInt("avatar"), 28f).onTap { go { profile(user) } })
        head.addView(t(handle(user), 10.5f, INK, true).onTap { go { profile(user) } }, G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(8f) })
        head.addView(t("•••", 10f, INK, true).onTap { postMenu(o) })
        card.addView(head, lp())

        val img = photo(o.optInt("photo"), 9f / 16f)
        val heart = t("❤️", 30f).apply { alpha = 0f; gravity = Gravity.CENTER }
        val imgBox = FrameLayout(ctx)
        imgBox.addView(img, G.flp(G.MATCH, G.WRAP))
        imgBox.addView(heart, G.flp(G.WRAP, G.WRAP, Gravity.CENTER))
        card.addView(imgBox, lp())

        var liked = o.optBoolean("liked"); var likes = o.optInt("likes")
        val actions = G.hbox().apply { setPadding(G.u(10f), G.u(6f), G.u(10f), G.u(2f)) }
        val likeBtn = t(if (liked) "❤️" else "🤍", 15f)
        val likesText = t("", 10.5f, INK, true)
        fun showLikes() { likesText.text = if (likes == 1) "1 like" else "$likes likes"; likesText.visibility = if (likes > 0) View.VISIBLE else View.GONE }
        fun toggleLike() {
            liked = !liked; likes += if (liked) 1 else -1
            likeBtn.text = Emoji.process(if (liked) "❤️" else "🤍"); showLikes()
            api(if (liked) "like" else "unlike", mapOf("id" to o.optInt("id"))) { }
        }
        likeBtn.onTap { toggleLike() }
        // double tap on the photo = like
        var lastTap = 0L
        img.setOnClickListener {
            val nowMs = System.currentTimeMillis()
            if (nowMs - lastTap < 300) {
                if (!liked) toggleLike()
                heart.alpha = 1f; heart.scaleX = 0.6f; heart.scaleY = 0.6f
                heart.animate().scaleX(1.2f).scaleY(1.2f).setDuration(180).withEndAction { heart.animate().alpha(0f).setStartDelay(350).setDuration(250).start() }.start()
            }
            lastTap = nowMs
        }
        actions.addView(likeBtn, G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(14f) })
        actions.addView(t("💬", 15f).onTap { if (!detail) go { postDetail(o.optInt("id")) } }, G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(14f) })
        actions.addView(t("📤", 15f).onTap { go { sharePicker(o) } })
        card.addView(actions, lp())

        val info = G.vbox().apply { setPadding(G.u(10f), 0, G.u(10f), G.u(8f)) }
        showLikes(); info.addView(likesText)
        val cap = o.optString("caption")
        if (cap.isNotEmpty()) info.addView(t(android.text.Html.fromHtml("<b>${android.text.Html.escapeHtml(handle(user))}</b> ${android.text.Html.escapeHtml(cap)}", 0), 10.5f, INK), lp(2f))
        val nc = o.optInt("comments")
        if (!detail && nc > 0) info.addView(t(if (nc == 1) "View 1 comment" else "View all $nc comments", 10f, SUB).onTap { go { postDetail(o.optInt("id")) } }, lp(2f))
        info.addView(t(ago(o.optLong("t")).let { if (it == "now") "just now" else "$it ago" }, 8.5f, SUB), lp(2f))
        card.addView(info, lp())
        return card
    }

    private fun postMenu(o: JSONObject) {
        val mine = o.optString("user") == InfiniaApi.me
        W.overlay(root, "Post", 0.42f) { body, close ->
            if (mine || meInfo.optBoolean("admin")) body.addView(G.button("Delete post", RED) {
                close(); api("delete_post", mapOf("id" to o.optInt("id"))) { notice("Post deleted", true); go(false) { if (tab == "profile") profile(InfiniaApi.me) else home() } }
            }, lp(4f))
            if (!mine) body.addView(G.button("Report post", Color.parseColor("#3A3A3C")) { close(); report("post", o.optString("user"), "post #" + o.optInt("id")) }, lp(6f))
            body.addView(G.button("Go to profile", Color.parseColor("#3A3A3C")) { close(); go { profile(o.optString("user")) } }, lp(6f))
        }
    }

    private fun report(kind: String, target: String, what: String) {
        W.overlay(root, "Report", 0.5f) { body, close ->
            body.addView(G.text("Why are you reporting this?", 11f))
            listOf("Spam", "Nudity or sexual content", "Hate or harassment", "Violence or threats", "Scam", "Other").forEach { reason ->
                body.addView(G.button(reason, Color.parseColor("#3A3A3C")) {
                    close(); api("report", mapOf("kind" to kind, "target" to target, "reason" to "$reason ($what)")) { notice("Thanks. Our team will review it.", true) }
                }, lp(5f))
            }
        }
    }

    // ================================================================== post detail + comments
    private fun postDetail(id: Int) {
        val col = page("Post")
        val w = loading(col)
        api("post", mapOf("id" to id)) { r ->
            col.removeView(w)
            val o = r as? JSONObject ?: return@api
            col.addView(postView(o, detail = true), lp())
            col.addView(divider(), G.lp(G.MATCH, 1))
            val list = G.vbox().apply { setPadding(G.u(10f), G.u(6f), G.u(10f), G.u(6f)) }
            col.addView(list, lp())
            val input = G.hbox().apply { setPadding(G.u(10f), G.u(6f), G.u(10f), G.u(10f)) }
            val box = field("Add a comment…", 300)
            input.addView(box, G.lp(0, G.WRAP, 1f))
            input.addView(t("Post", 11f, BLUE, true).onTap {
                val text = box.text.toString().trim()
                if (text.isNotEmpty()) api("comment", mapOf("id" to id, "text" to text)) { box.setText(""); G.hideKeyboard(box); loadComments(list, o) }
            }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(10f) })
            col.addView(input, lp())
            loadComments(list, o)
        }
    }

    private fun loadComments(list: LinearLayout, post: JSONObject) {
        api("comments", mapOf("id" to post.optInt("id"))) { r ->
            list.removeAllViews()
            val arr = r as? JSONArray ?: JSONArray()
            if (arr.length() == 0) { list.addView(t("No comments yet. Start the conversation.", 10f, SUB)); return@api }
            for (i in 0 until arr.length()) {
                val c = arr.getJSONObject(i); val u = c.optString("user")
                val row = G.hbox(Gravity.TOP).apply { setPadding(0, G.u(5f), 0, G.u(5f)) }
                row.addView(avatar(c.optInt("avatar"), 26f).onTap { go { profile(u) } })
                val txt = G.vbox()
                txt.addView(t(android.text.Html.fromHtml("<b>${android.text.Html.escapeHtml(handle(u))}</b> ${android.text.Html.escapeHtml(c.optString("text"))}", 0), 10.5f, INK))
                txt.addView(t(ago(c.optLong("t")), 8.5f, SUB))
                row.addView(txt, G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(8f) })
                val canDelete = u == InfiniaApi.me || post.optString("user") == InfiniaApi.me || meInfo.optBoolean("admin")
                if (canDelete) row.addView(t("✕", 10f, SUB).onTap { api("delete_comment", mapOf("id" to c.optInt("id"))) { loadComments(list, post) } })
                else row.addView(t("⚑", 10f, SUB).onTap { report("comment", u, "comment: " + c.optString("text").take(60)) })
                list.addView(row, lp())
            }
        }
    }

    /** send a post to someone in direct messages */
    private fun sharePicker(o: JSONObject) {
        val col = page("Send to")
        val w = loading(col)
        api("following", mapOf("user" to InfiniaApi.me)) { r ->
            col.removeView(w)
            val arr = r as? JSONArray ?: JSONArray()
            if (arr.length() == 0) { empty(col, "Follow someone to share posts with them."); return@api }
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
                col.addView(userRow(p, action = "Send") {
                    api("send_message", mapOf("user" to p.optString("user"), "text" to "📷 Shared a post by @${handle(o.optString("user"))}: infinia://post/${o.optInt("id")}")) { notice("Sent", true) }
                }, lp())
            }
        }
    }

    private fun userRow(p: JSONObject, action: String? = null, onAction: (() -> Unit)? = null): View {
        val u = p.optString("user")
        val row = G.hbox().apply { setPadding(G.u(12f), G.u(7f), G.u(12f), G.u(7f)) }
        row.addView(avatar(p.optInt("avatar"), 34f))
        val names = G.vbox()
        names.addView(t(handle(u), 10.5f, INK, true))
        names.addView(t(p.optString("display"), 9.5f, SUB))
        row.addView(names, G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(10f) })
        if (action != null && onAction != null) row.addView(btn(action, true, onAction))
        row.onTap { go { profile(u) } }
        return row
    }

    // ================================================================== search / explore
    private fun search(initial: String) {
        val wrap = G.vbox()
        val bar = G.hbox().apply { setPadding(G.u(10f), G.u(7f), G.u(10f), G.u(7f)) }
        val box = field("🔍  Search players", 24).apply { setText(initial); imeOptions = EditorInfo.IME_ACTION_SEARCH }
        bar.addView(box, G.lp(0, G.WRAP, 1f))
        wrap.addView(bar, G.lp(G.MATCH, G.WRAP))
        val col = G.vbox()
        wrap.addView(ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(col) }, G.lp(G.MATCH, 0, 1f))
        content.addView(wrap, G.flp(G.MATCH, G.MATCH))

        fun explore() {
            col.removeAllViews(); val w = loading(col)
            api("explore") { r ->
                col.removeView(w)
                val arr = r as? JSONArray ?: JSONArray()
                if (arr.length() == 0) { empty(col, "No posts yet. Be the first to share a photo!"); return@api }
                grid(col, arr) { id -> go { postDetail(id) } }
            }
        }
        fun runSearch(q: String) {
            if (q.isBlank()) { explore(); return }
            col.removeAllViews(); val w = loading(col)
            api("search", mapOf("q" to q.trim())) { r ->
                col.removeView(w)
                val arr = r as? JSONArray ?: JSONArray()
                if (arr.length() == 0) { empty(col, "No accounts found."); return@api }
                for (i in 0 until arr.length()) col.addView(userRow(arr.getJSONObject(i)), lp())
            }
        }
        box.setOnEditorActionListener { _, _, _ -> G.hideKeyboard(box); runSearch(box.text.toString()); true }
        box.addTextChangedListener(object : android.text.TextWatcher {
            private val r = Runnable { runSearch(box.text.toString()) }
            override fun afterTextChanged(s: android.text.Editable?) { main.removeCallbacks(r); main.postDelayed(r, 450) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        runSearch(initial)
    }

    /** 3-column photo grid; items need "id" and "photo" */
    private fun grid(col: LinearLayout, arr: JSONArray, open: (Int) -> Unit) {
        var row: LinearLayout? = null
        for (i in 0 until arr.length()) {
            if (i % 3 == 0) { val r = G.hbox(); row = r; col.addView(r, G.lp(G.MATCH, G.WRAP).apply { bottomMargin = G.u(2f) }) }
            val o = arr.getJSONObject(i)
            val img = photo(o.optInt("photo"), 1f).apply { setOnClickListener { open(o.optInt("id")) } }
            row!!.addView(img, G.lp(0, G.WRAP, 1f).apply { if (i % 3 != 2) rightMargin = G.u(2f) })
        }
        val rest = arr.length() % 3
        if (rest != 0) for (k in rest until 3) row!!.addView(View(ctx), G.lp(0, 1, 1f).apply { if (k != 2) rightMargin = G.u(2f) })
    }

    // ================================================================== profile
    private fun profile(user: String) {
        val mine = user == InfiniaApi.me
        val col = page(if (mine) null else handle(user), withBack = !mine)
        val w = loading(col)
        api("profile", mapOf("user" to user)) { r ->
            col.removeView(w)
            val p = r as? JSONObject ?: return@api
            if (mine) { meInfo.put("avatar", p.optInt("avatar")); meInfo.put("display", p.optString("display")); meInfo.put("bio", p.optString("bio")) }
            val head = G.hbox().apply { setPadding(G.u(14f), G.u(12f), G.u(14f), G.u(6f)) }
            val av = avatar(p.optInt("avatar"), 66f, p.optBoolean("has_story"))
            if (p.optBoolean("has_story")) av.onTap { openStories(JSONArray().put(JSONObject().put("user", user).put("avatar", p.optInt("avatar"))), 0) }
            head.addView(av)
            fun stat(n: Int, label: String, action: (() -> Unit)?): LinearLayout {
                val box = G.vbox(Gravity.CENTER_HORIZONTAL)
                box.addView(t(n.toString(), 13f, INK, true)); box.addView(t(label, 9.5f, INK))
                if (action != null) box.onTap(action)
                return box
            }
            head.addView(stat(p.optInt("posts"), "posts", null), G.lp(0, G.WRAP, 1f))
            head.addView(stat(p.optInt("followers"), "followers") { go { followList(user, true) } }, G.lp(0, G.WRAP, 1f))
            head.addView(stat(p.optInt("following"), "following") { go { followList(user, false) } }, G.lp(0, G.WRAP, 1f))
            col.addView(head, lp())

            val info = G.vbox().apply { setPadding(G.u(14f), 0, G.u(14f), G.u(8f)) }
            info.addView(t(p.optString("display"), 11f, INK, true))
            info.addView(t("@" + handle(user), 9.5f, SUB))
            if (p.optString("bio").isNotEmpty()) info.addView(t(p.optString("bio"), 10.5f, INK), lp(3f))
            if (p.optBoolean("follows_me") && !mine) info.addView(t("Follows you", 9f, SUB), lp(3f))
            col.addView(info, lp())

            val buttons = G.hbox().apply { setPadding(G.u(14f), 0, G.u(14f), G.u(10f)) }
            if (mine) {
                buttons.addView(btn("Edit profile", false) { go { editProfile() } }, G.lp(0, G.WRAP, 1f))
                buttons.addView(btn("Add story", false) { startCapture("story") }, G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(6f) })
                if (meInfo.optBoolean("admin")) buttons.addView(btn("Reports", false) { go { reports() } }, G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(6f) })
            } else if (p.optBoolean("i_blocked")) {
                buttons.addView(btn("Unblock", true) { api("unblock", mapOf("user" to user)) { go(false) { profile(user) } } }, G.lp(0, G.WRAP, 1f))
            } else {
                val follow = p.optBoolean("i_follow")
                buttons.addView(btn(if (follow) "Following" else if (p.optBoolean("follows_me")) "Follow back" else "Follow", !follow) {
                    api(if (follow) "unfollow" else "follow", mapOf("user" to user)) { go(false) { profile(user) } }
                }, G.lp(0, G.WRAP, 1f))
                buttons.addView(btn("Message", false) { go { chat(user) } }, G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(6f) })
                buttons.addView(btn("•••", false) { profileMenu(user) }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(6f) })
            }
            col.addView(buttons, lp())
            col.addView(divider(), G.lp(G.MATCH, 1))
            val gridArr = p.optJSONArray("grid") ?: JSONArray()
            if (gridArr.length() == 0) empty(col, if (mine) "Share your first photo with ➕" else "No posts yet.")
            else { col.addView(G.space(h = 2f)); grid(col, gridArr) { id -> go { postDetail(id) } } }
        }
    }

    private fun profileMenu(user: String) {
        W.overlay(root, "@" + handle(user), 0.42f) { body, close ->
            body.addView(G.button("Block", RED) {
                close(); W.confirm(root, "Block @${handle(user)}?", "They won't be able to find your profile, see your posts or message you.", "Block") {
                    api("block", mapOf("user" to user)) { notice("Blocked", true); go(false) { profile(user) } }
                }
            }, lp(4f))
            body.addView(G.button("Report account", Color.parseColor("#3A3A3C")) { close(); report("user", user, "profile") }, lp(6f))
            if (meInfo.optBoolean("admin")) body.addView(G.button("Admin: clear name, bio and photo", Color.parseColor("#3A3A3C")) {
                close(); api("admin_clear_profile", mapOf("user" to user)) { notice("Profile cleared", true); go(false) { profile(user) } }
            }, lp(6f))
        }
    }

    private fun followList(user: String, followers: Boolean) {
        val col = page(if (followers) "Followers" else "Following")
        val w = loading(col)
        api(if (followers) "followers" else "following", mapOf("user" to user)) { r ->
            col.removeView(w)
            val arr = r as? JSONArray ?: JSONArray()
            if (arr.length() == 0) { empty(col, if (followers) "No followers yet." else "Not following anyone yet."); return@api }
            for (i in 0 until arr.length()) col.addView(userRow(arr.getJSONObject(i)), lp())
        }
    }

    private fun editProfile() {
        val col = page("Edit profile")
        val body = G.vbox().apply { setPadding(G.u(14f), G.u(12f), G.u(14f), G.u(12f)) }
        col.addView(body, lp())
        val avRow = G.vbox(Gravity.CENTER_HORIZONTAL)
        avRow.addView(avatar(meInfo.optInt("avatar"), 70f))
        avRow.addView(t("Change profile photo", 10.5f, BLUE, true).onTap { startCapture("avatar") }, G.lp(G.WRAP, G.WRAP).apply { topMargin = G.u(6f) })
        body.addView(avRow, lp())
        body.addView(t("Name", 9.5f, SUB), lp(12f))
        val name = field("Name", 30).apply { setText(meInfo.optString("display")) }
        body.addView(name, lp(3f))
        body.addView(t("Bio", 9.5f, SUB), lp(10f))
        val bio = field("Write something about you", 150, multi = true).apply { setText(meInfo.optString("bio")) }
        body.addView(bio, lp(3f))
        body.addView(t("Username: @${handle(InfiniaApi.me)} (your character name)", 9f, SUB), lp(8f))
        body.addView(btn("Save", true) {
            G.hideKeyboard(bio)
            api("edit_profile", mapOf("display" to name.text.toString(), "bio" to bio.text.toString())) { notice("Profile updated", true); refreshMe(); back() }
        }, lp(14f))
    }

    // ================================================================== stories
    private fun openStories(users: JSONArray, startIndex: Int) {
        val viewer = FrameLayout(ctx).apply { setBackgroundColor(Color.BLACK); isClickable = true }
        content.addView(viewer, G.flp(G.MATCH, G.MATCH))
        var ui = startIndex
        var items = JSONArray()
        var si = 0
        val img = ImageView(ctx).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        viewer.addView(img, G.flp(G.MATCH, G.MATCH))
        val bars = G.hbox().apply { setPadding(G.u(8f), G.u(6f), G.u(8f), 0) }
        viewer.addView(bars, G.flp(G.MATCH, G.WRAP, Gravity.TOP))
        val head = G.hbox().apply { setPadding(G.u(10f), G.u(14f), G.u(10f), 0) }
        viewer.addView(head, G.flp(G.MATCH, G.WRAP, Gravity.TOP))
        val foot = G.hbox(Gravity.CENTER).apply { setPadding(0, 0, 0, G.u(10f)) }
        viewer.addView(foot, G.flp(G.MATCH, G.WRAP, Gravity.BOTTOM))
        val tick = object : Runnable { override fun run() { next() } }

        fun close() { main.removeCallbacks(tick); content.removeView(viewer); if (current != null) { /* refresh rings */ go(false, current!!) } }

        fun show() {
            main.removeCallbacks(tick)
            if (si >= items.length()) { next(); return }
            val s = items.getJSONObject(si)
            InfiniaApi.load(s.optInt("photo"), img)
            bars.removeAllViews()
            for (k in 0 until items.length()) bars.addView(View(ctx).apply {
                background = rr(if (k <= si) Color.WHITE else Color.parseColor("#66FFFFFF"), 2f)
            }, G.lp(0, G.u(2.5f), 1f).apply { if (k > 0) leftMargin = G.u(3f) })
            val u = users.getJSONObject(ui).optString("user")
            head.removeAllViews()
            head.addView(avatar(users.getJSONObject(ui).optInt("avatar"), 26f))
            head.addView(t(handle(u) + "   " + ago(s.optLong("t")), 10f, Color.WHITE, true), G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(8f) })
            head.addView(t("✕", 13f, Color.WHITE, true).onTap { close() })
            foot.removeAllViews()
            if (u == InfiniaApi.me) {
                foot.addView(t("👁 ${s.optInt("views")} views", 10f, Color.WHITE, true))
                foot.addView(t("   Delete", 10f, Color.parseColor("#FF8080"), true).onTap {
                    api("delete_story", mapOf("id" to s.optInt("id"))) { notice("Story deleted", true); close() }
                })
            } else {
                foot.addView(t("Reply…", 10f, Color.WHITE, true).apply { background = rr(Color.TRANSPARENT, 16f, Color.WHITE); setPadding(G.u(14f), G.u(5f), G.u(14f), G.u(5f)) }
                    .onTap { main.removeCallbacks(tick); content.removeView(viewer); go { chat(u) } })
                foot.addView(t("   ⚑ Report", 10f, Color.WHITE).onTap { report("story", u, "story #" + s.optInt("id")) })
                api("view_story", mapOf("id" to s.optInt("id"))) { }
            }
            main.postDelayed(tick, 5000)
        }

        fun loadUser() {
            if (ui >= users.length()) { close(); return }
            si = 0
            api("story_list", mapOf("user" to users.getJSONObject(ui).optString("user"))) { r ->
                items = r as? JSONArray ?: JSONArray()
                if (items.length() == 0) { ui++; loadUser() } else show()
            }
        }

        // tap left = back, tap right = next
        viewer.setOnTouchListener { v, e ->
            if (e.action == android.view.MotionEvent.ACTION_UP) {
                if (e.x < v.width * 0.3f) { if (si > 0) { si--; show() } else if (ui > 0) { ui--; loadUser() } }
                else next()
            }
            true
        }
        loadUser()
        // "next" needs show/loadUser, defined through the local function below
        nextStory = {
            if (si + 1 < items.length()) { si++; show() } else { ui++; loadUser() }
        }
    }
    private var nextStory: (() -> Unit)? = null
    private fun next() { nextStory?.invoke() }

    // ================================================================== direct messages
    private fun inbox() {
        val col = page("Messages")
        val w = loading(col)
        val shown = current
        inboxLoad(col, w, shown)
    }

    private fun inboxLoad(col: LinearLayout, w: View?, shown: (() -> Unit)?) {
        InfiniaApi.call("inbox", emptyMap(), { err ->
            if (gone || current !== shown) return@call
            if (w != null) notice(err, false)
            main.postDelayed({ if (!gone && current === shown && col.isAttachedToWindow) inboxLoad(col, null, shown) }, 8000)
        }) { r ->
            if (gone || current !== shown || !col.isAttachedToWindow) return@call
            col.removeAllViews()
            refreshMe()
            // ENDLESS: refresh the list (new messages, unread dots) every 5 s while it is open
            main.postDelayed({ if (!gone && current === shown && col.isAttachedToWindow) inboxLoad(col, null, shown) }, 5000)
            val arr = r as? JSONArray ?: JSONArray()
            if (arr.length() == 0) { empty(col, "No messages yet.\nOpen a profile and tap Message to start a chat."); return@call }
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i); val u = o.optString("user")
                val row = G.hbox().apply { setPadding(G.u(12f), G.u(8f), G.u(12f), G.u(8f)) }
                row.addView(avatar(o.optInt("avatar"), 40f))
                val txt = G.vbox()
                val unread = o.optInt("unread")
                txt.addView(t(handle(u), 10.5f, INK, true))
                txt.addView(G.ellipsize(t((if (o.optBoolean("mine")) "You: " else "") + o.optString("last") + " · " + ago(o.optLong("t")), 9.5f, if (unread > 0) INK else SUB, unread > 0)))
                row.addView(txt, G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(10f) })
                if (unread > 0) row.addView(View(ctx).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(BLUE) } }, G.lp(G.u(8f), G.u(8f)))
                row.onTap { go { chat(u) } }
                col.addView(row, lp())
            }
        }
    }

    // ENDLESS FIX (Infinia chat slow / messages not appearing at once):
    //  - your message shows IMMEDIATELY (faded while sending, normal when the server has it, "tap to retry" on error)
    //  - the open chat checks for new messages every 1.5 s (was 3 s), right after sending, and never runs two
    //    checks at the same time (before, overlapping checks could show the same message twice)
    //  - the inbox list and the unread badge refresh by themselves while they are open
    private var chatBusy = false
    private var chatAgain = false
    private val chatSeen = HashSet<Int>()
    private val chatPending = ArrayDeque<Pair<String, TextView>>()
    private var chatHint: View? = null
    private val CHAT_POLL_MS = 1500L

    private fun chatBubble(list: LinearLayout, text: String, mine: Boolean): TextView {
        val bubble = t(text, 10.5f, if (mine) Color.WHITE else INK).apply {
            background = rr(if (mine) BLUE else SOFT, 14f)
            setPadding(G.u(11f), G.u(7f), G.u(11f), G.u(7f)); maxWidth = (hostW * 0.6f).toInt()
        }
        val row = G.hbox(if (mine) Gravity.END else Gravity.START)
        row.addView(bubble)
        list.addView(row, lp(4f))
        chatHint?.let { list.removeView(it); chatHint = null }
        return bubble
    }

    private fun chatSend(list: LinearLayout, user: String, text: String, bubble: TextView? = null) {
        val b = bubble ?: chatBubble(list, text, true)
        b.alpha = 0.55f
        b.text = Emoji.process(text)
        b.setOnClickListener(null)
        chatScroll?.post { chatScroll?.fullScroll(View.FOCUS_DOWN) }
        val entry = Pair(text, b)
        chatPending.addLast(entry)
        InfiniaApi.call("send_message", mapOf("user" to user, "text" to text), { err ->
            chatPending.remove(entry)
            if (gone || chatBox !== list) return@call
            b.alpha = 1f
            b.text = Emoji.process("$text\n⚠ not sent - tap to retry")
            b.onTap { if (chatBox === list) chatSend(list, user, text, b) }
            notice(err, false)
        }) {
            if (gone || chatBox !== list) return@call
            b.alpha = 1f
            pollChat()            // fetch at once (also shows the other person's answer, if any)
        }
    }

    private fun chat(user: String) {
        chatUser = user; chatLast = 0
        chatSeen.clear(); chatPending.clear(); chatHint = null; chatBusy = false; chatAgain = false
        val wrap = G.vbox()
        val bar = G.hbox().apply { setPadding(G.u(10f), G.u(6f), G.u(10f), G.u(6f)) }
        bar.addView(t("‹", 20f, INK, true).onTap { back(); refreshMe() }, G.lp(G.u(24f), G.WRAP))
        bar.addView(t(handle(user), 12f, INK, true).onTap { go { profile(user) } })
        wrap.addView(bar, G.lp(G.MATCH, G.WRAP))
        wrap.addView(divider(), G.lp(G.MATCH, 1))
        val list = G.vbox().apply { setPadding(G.u(10f), G.u(6f), G.u(10f), G.u(6f)) }
        val scroll = ScrollView(ctx).apply { isVerticalScrollBarEnabled = false; addView(list) }
        wrap.addView(scroll, G.lp(G.MATCH, 0, 1f))
        val input = G.hbox().apply { setPadding(G.u(10f), G.u(6f), G.u(10f), G.u(8f)) }
        val box = field("Message…", 500)
        input.addView(box, G.lp(0, G.WRAP, 1f))
        input.addView(t("Send", 11f, BLUE, true).onTap {
            val text = box.text.toString().trim()
            if (text.isNotEmpty() && chatBox === list) { box.setText(""); chatSend(list, user, text) }
        }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(10f) })
        wrap.addView(input, G.lp(G.MATCH, G.WRAP))
        content.addView(wrap, G.flp(G.MATCH, G.MATCH))
        chatBox = list; chatScroll = scroll
        pollChat()
    }

    private val poll = object : Runnable { override fun run() { pollChat() } }

    private fun pollChat() {
        val list = chatBox ?: return
        if (chatBusy) { chatAgain = true; return }   // one check at a time; run again right after this one
        main.removeCallbacks(poll)
        chatBusy = true; chatAgain = false
        val user = chatUser
        InfiniaApi.call("chat", mapOf("user" to user, "after" to chatLast), { _ ->
            chatBusy = false
            if (!gone && chatBox === list) main.postDelayed(poll, 4000)
        }) { r ->
            chatBusy = false
            if (gone || chatBox !== list || user != chatUser) return@call
            val arr = r as? JSONArray ?: JSONArray()
            if (chatLast == 0 && arr.length() == 0 && chatHint == null && list.childCount == 0) {
                val hint = t("Say hi to @${handle(user)} 👋", 10f, SUB).apply { gravity = Gravity.CENTER }
                chatHint = hint
                list.addView(hint, lp(10f))
            }
            var added = false
            for (i in 0 until arr.length()) {
                val m = arr.getJSONObject(i)
                val id = m.optInt("id")
                chatLast = maxOf(chatLast, id)
                if (!chatSeen.add(id)) continue                        // already shown
                val mine = m.optBoolean("mine")
                val text = m.optString("text")
                if (mine) {
                    // my own message that is already on screen (sent from this phone)
                    val p = chatPending.firstOrNull { it.first == text }
                    if (p != null) { chatPending.remove(p); p.second.alpha = 1f; continue }
                }
                chatBubble(list, text, mine); added = true
            }
            if (added) chatScroll?.post { chatScroll?.fullScroll(View.FOCUS_DOWN) }
            if (chatAgain) pollChat() else main.postDelayed(poll, CHAT_POLL_MS)
        }
    }

    // ================================================================== activity
    private fun activityScreen() {
        val col = page("Activity")
        val w = loading(col)
        api("activity") { r ->
            col.removeView(w)
            val arr = r as? JSONArray ?: JSONArray()
            if (arr.length() == 0) { empty(col, "When people like or comment on your posts, or follow you, you'll see it here."); return@api }
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i); val u = o.optString("user")
                val row = G.hbox().apply { setPadding(G.u(12f), G.u(7f), G.u(12f), G.u(7f)) }
                row.addView(avatar(o.optInt("avatar"), 34f).onTap { go { profile(u) } })
                val what = when (o.optString("k")) {
                    "like" -> "liked your post."
                    "comment" -> "commented: " + o.optString("text")
                    else -> "started following you."
                }
                row.addView(t(android.text.Html.fromHtml("<b>${android.text.Html.escapeHtml(handle(u))}</b> ${android.text.Html.escapeHtml(what)} <font color='#8E8E8E'>${ago(o.optLong("t"))}</font>", 0), 10f, INK),
                    G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(10f); rightMargin = G.u(8f) })
                if (o.optInt("post") > 0) {
                    row.addView(photo(o.optInt("photo"), 1f).apply { setOnClickListener { go { postDetail(o.optInt("post")) } } }, G.lp(G.u(38f), G.WRAP))
                } else {
                    row.addView(btn("View", false) { go { profile(u) } })
                }
                col.addView(row, lp())
            }
        }
    }

    // ================================================================== admin reports
    private fun reports() {
        val col = page("Reports")
        val w = loading(col)
        api("reports") { r ->
            col.removeView(w)
            val arr = r as? JSONArray ?: JSONArray()
            if (arr.length() == 0) { empty(col, "No open reports."); return@api }
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val c = G.vbox().apply { setPadding(G.u(12f), G.u(8f), G.u(12f), G.u(8f)) }
                c.addView(t("${o.optString("kind").uppercase()} · @${handle(o.optString("target"))}", 10.5f, INK, true))
                c.addView(t(o.optString("reason") + "\nby @" + handle(o.optString("reporter")) + " · " + ago(o.optLong("t")), 9.5f, SUB))
                val b = G.hbox()
                b.addView(btn("Open profile", false) { go { profile(o.optString("target")) } })
                b.addView(btn("Done", true) { api("report_done", mapOf("id" to o.optInt("id"))) { go(false) { reports() } } }, G.lp(G.WRAP, G.WRAP).apply { leftMargin = G.u(6f) })
                c.addView(b, lp(5f))
                col.addView(c, lp())
                col.addView(divider(), G.lp(G.MATCH, 1))
            }
        }
    }

    // ================================================================== in-game camera
    private var capOverlay: View? = null
    private val uiLayer: FrameLayout? get() = Samp.activity.findViewById(R.id.ui_layout)

    private fun removeCaptureOverlay() { capOverlay?.let { (it.parent as? FrameLayout)?.removeView(it) }; capOverlay = null }

    /** new photo: take one now with the in-game camera, or pick one from the Gallery app */
    private fun startCapture(purpose: String) {
        val have = GalleryStore.count() > 0
        W.overlay(root, when (purpose) { "story" -> "New story"; "avatar" -> "Profile photo"; else -> "New post" }, 0.42f) { body, close ->
            body.addView(G.button("📷  Take a photo now", BLUE) { close(); cameraCapture(purpose) }, lp(4f))
            body.addView(G.button(if (have) "🖼  Choose from Gallery" else "🖼  Gallery is empty", Color.parseColor("#3A3A3C")) {
                if (have) { close(); go { galleryPicker(purpose) } }
            }, lp(6f))
        }
    }

    private fun galleryPicker(purpose: String) {
        val col = page("Choose a photo")
        val list = GalleryStore.list()
        var row: LinearLayout? = null
        list.forEachIndexed { i, f ->
            if (i % 4 == 0) { val r = G.hbox(); row = r; col.addView(r, G.lp(G.MATCH, G.WRAP).apply { bottomMargin = G.u(2f) }) }
            val img = object : ImageView(ctx) {
                override fun onMeasure(w: Int, h: Int) { val sz = View.MeasureSpec.getSize(w); setMeasuredDimension(sz, sz) }
            }.apply { scaleType = ImageView.ScaleType.CENTER_CROP; setBackgroundColor(SOFT); tag = f.path }
            Thread { val b = GalleryStore.thumb(f); main.post { if (!gone && img.tag == f.path && b != null) img.setImageBitmap(b) } }.start()
            img.setOnClickListener {
                val full = GalleryStore.load(f, 1920)
                if (full == null) notice("Could not open the photo", false) else go { preview(full, purpose) }
            }
            row!!.addView(img, G.lp(0, G.WRAP, 1f).apply { if (i % 4 != 3) rightMargin = G.u(2f) })
        }
        val rest = list.size % 4
        if (rest != 0) for (k in rest until 4) row!!.addView(View(ctx), G.lp(0, 1, 1f).apply { if (k != 3) rightMargin = G.u(2f) })
    }

    /** hide Infinia, let the player frame the shot, take an in-game photo */
    private fun cameraCapture(purpose: String) {
        val layer = uiLayer ?: run { notice("Camera is not available", false); return }
        toggle(false)
        val o = FrameLayout(ctx)
        val bar = G.vbox(Gravity.CENTER_HORIZONTAL).apply { setPadding(G.u(14f), G.u(10f), G.u(14f), G.u(10f)); background = rr(Color.parseColor("#B3000000"), 18f) }
        bar.addView(G.text(when (purpose) { "story" -> "New story"; "avatar" -> "Profile photo"; else -> "New post" } + "  ·  move the camera, then tap the button", 10.5f, Color.WHITE, true))
        val row = G.hbox(Gravity.CENTER)
        row.addView(G.text("Cancel", 11f, Color.WHITE, true).onTap { removeCaptureOverlay(); toggle(true) }, G.lp(G.WRAP, G.WRAP).apply { rightMargin = G.u(18f) })
        val shutter = View(ctx).apply { background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(Color.WHITE); setStroke(G.u(4f), Color.parseColor("#88FFFFFF")) } }
        shutter.onTap {
            removeCaptureOverlay()
            main.postDelayed({
                InfiniaApi.capture({ err -> toggle(true); notice(err, false) }) { bmp ->
                    toggle(true)
                    try { GalleryStore.save(bmp) } catch (e: Exception) { }   // every photo is kept in the Gallery app too
                    go { preview(bmp, purpose) }
                }
            }, 150)
        }
        row.addView(shutter, G.lp(G.u(46f), G.u(46f)))
        bar.addView(row, lp(8f))
        o.addView(bar, G.flp(G.WRAP, G.WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = G.u(18f) })
        layer.addView(o, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        capOverlay = o
    }

    private fun preview(bmp: Bitmap, purpose: String) {
        val col = page(when (purpose) { "story" -> "New story"; "avatar" -> "Profile photo"; else -> "New post" })
        val square = purpose == "avatar"
        val img = object : ImageView(ctx) {
            override fun onMeasure(w: Int, h: Int) { val width = View.MeasureSpec.getSize(w); setMeasuredDimension(width, (width * (if (square) 1f else 9f / 16f)).toInt()) }
        }.apply { scaleType = ImageView.ScaleType.CENTER_CROP; setImageBitmap(bmp) }
        col.addView(img, lp())
        val body = G.vbox().apply { setPadding(G.u(12f), G.u(10f), G.u(12f), G.u(12f)) }
        col.addView(body, lp())
        var busy = false
        fun upload(then: (Int) -> Unit) {
            if (busy) return; busy = true
            notice("Uploading…", true)
            InfiniaApi.upload(bmp, square, { err -> busy = false; if (!gone) notice(err, false) }) { id -> if (!gone) then(id) }
        }
        when (purpose) {
            "post" -> {
                val cap = field("Write a caption…", 500, multi = true)
                body.addView(cap, lp())
                val b = G.hbox()
                b.addView(btn("Share", true) {
                    G.hideKeyboard(cap)
                    upload { id -> api("create_post", mapOf("photo" to id, "caption" to cap.text.toString())) { notice("Posted!", true); history.clear(); tab = "home"; go(false) { home() } } }
                }, G.lp(0, G.WRAP, 1f))
                b.addView(btn("Add to story", false) {
                    upload { id -> api("post_story", mapOf("photo" to id)) { notice("Added to your story", true); history.clear(); go(false) { home() } } }
                }, G.lp(0, G.WRAP, 1f).apply { leftMargin = G.u(6f) })
                body.addView(b, lp(10f))
            }
            "story" -> body.addView(btn("Add to your story", true) {
                upload { id -> api("post_story", mapOf("photo" to id)) { notice("Added to your story", true); history.clear(); go(false) { home() } } }
            }, lp())
            "avatar" -> body.addView(btn("Use as profile photo", true) {
                upload { id ->
                    api("edit_profile", mapOf("display" to meInfo.optString("display"), "bio" to meInfo.optString("bio"), "avatar" to id)) {
                        notice("Profile photo updated", true); refreshMe(); history.clear(); tab = "profile"; go(false) { profile(InfiniaApi.me) }
                    }
                }
            }, lp())
        }
        body.addView(btn("Retake", false) { back(); startCapture(purpose) }, lp(8f))
        body.addView(t("Photos are taken in the game. Please follow the server rules – reported posts are reviewed by admins.", 8.5f, SUB), lp(10f))
    }
}

package com.enrp.game.gui.endless

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ReplacementSpan
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.EditText
import android.widget.TextView

/**
 * ENDLESS: Fluent 3D emoji (Microsoft fluentui-emoji, MIT licence) everywhere in the app.
 *
 * Images live in assets/fluent3d/<codepoints>.png (lower-case hex joined with '_', without FE0F),
 * names in assets/fluent3d/index.txt ("<codepoints>\t<name>"). Both are produced by
 * tools/fluent3d_convert.py. Without the assets the system emoji are shown (nothing breaks).
 *
 * ONLINE MODE (no assets in the APK): the same Fluent 3D pictures are downloaded once from a CDN
 * (@lobehub/fluent-emoji-3d, made from Microsoft Fluent Emoji) and kept in files/fluent3d_cache.
 * Until a picture is there the normal emoji is drawn, then the text redraws by itself.
 *
 * The SA-MP server only carries windows-1251 text, so emoji travel as :name: codes:
 *  - toCodes()  before sending (chat, panels)    "hi 🔥" -> "hi :fire:"
 *  - process()  when showing text                "hi :fire:" / "hi 🔥" -> image span
 */
object Emoji {
    private const val DIR = "fluent3d"
    @Volatile private var keys: Set<String> = emptySet()
    @Volatile private var nameToKey: Map<String, String> = emptyMap()
    @Volatile private var keyToName: Map<String, String> = emptyMap()
    @Volatile var ready = false
        private set
    /** true when the pictures are not in the APK and are downloaded on demand */
    @Volatile var online = false
        private set
    private lateinit var app: Context
    private val cache = object : LruCache<String, Bitmap>(6 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val codeRegex = Regex(":([a-z0-9_+\\-]{2,40}):")

    /** call once (launcher and game activity); loads the index in the background */
    @JvmStatic
    fun init(ctx: Context) {
        if (ctx is Activity) ctx.window?.decorView?.let { roots.add(java.lang.ref.WeakReference(it)) }
        if (::app.isInitialized) return
        app = ctx.applicationContext
        Thread {
            try {
                val files = app.assets.list(DIR)?.filter { it.endsWith(".png") }?.map { it.removeSuffix(".png") }?.toHashSet() ?: hashSetOf()
                val n2k = HashMap<String, String>()
                val k2n = HashMap<String, String>()
                try {
                    app.assets.open("$DIR/index.txt").bufferedReader().useLines { lines ->
                        lines.forEach { l ->
                            val p = l.split('\t')
                            if (p.size >= 2 && p[0] in files) { n2k[p[1]] = p[0]; if (p[0] !in k2n) k2n[p[0]] = p[1] }
                        }
                    }
                } catch (e: Exception) { }
                keys = files; nameToKey = n2k; keyToName = k2n
                online = files.isEmpty()
                ready = true
                if (online) prefetch(PICKER + KEYBOARD[0].second) // the other pages download when they are opened
            } catch (e: Exception) { online = true; ready = true }
        }.start()
    }

    // ---------------------------------------------------------------- online pictures
    private val exec = java.util.concurrent.Executors.newFixedThreadPool(3)
    private val pending = java.util.Collections.synchronizedSet(HashSet<String>())
    private val failed = java.util.Collections.synchronizedSet(HashSet<String>())
    private val roots = java.util.concurrent.CopyOnWriteArrayList<java.lang.ref.WeakReference<View>>()
    private val main = android.os.Handler(android.os.Looper.getMainLooper())
    private var refreshQueued = false
    /** set by Samp.onCreate; the launcher must never touch the Samp class itself */
    @JvmStatic @Volatile var gameActivity: java.lang.ref.WeakReference<android.app.Activity>? = null
    private fun cacheFile(key: String) = java.io.File(java.io.File(app.filesDir, "fluent3d_cache").apply { mkdirs() }, "$key.img")

    private fun urls(key: String, original: String): List<String> {
        val orig = original.codePoints().toArray().joinToString("-") { Integer.toHexString(it) }
        val bare = key.replace('_', '-')
        val names = LinkedHashSet<String>().apply {
            add(orig); add(bare)
            if (!bare.contains('-')) add("$bare-fe0f")
            else add(bare.replaceFirst("-", "-fe0f-"))
        }
        val out = ArrayList<String>()
        for (n in names) {
            out.add("https://cdn.jsdelivr.net/npm/@lobehub/fluent-emoji-3d/assets/$n.webp")
            out.add("https://registry.npmmirror.com/@lobehub/fluent-emoji-3d/latest/files/assets/$n.webp")
        }
        return out
    }

    private fun request(key: String, original: String) {
        if (!online || key in failed || !pending.add(key)) return
        exec.execute {
            var ok = false
            for (u in urls(key, original)) {
                try {
                    val c = java.net.URL(u).openConnection() as java.net.HttpURLConnection
                    c.connectTimeout = 7000; c.readTimeout = 10000; c.setRequestProperty("User-Agent", "EndlessMobile")
                    if (c.responseCode == 200) {
                        val bytes = c.inputStream.use { it.readBytes() }
                        val bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                        if (bmp != null) {
                            cacheFile(key).writeBytes(bytes); cache.put(key, bmp); ok = true
                        }
                    }
                    c.disconnect()
                    if (ok) break
                } catch (e: Exception) { }
            }
            pending.remove(key)
            if (ok) queueRefresh() else failed.add(key)
        }
    }

    /** downloads the pictures of these emoji in the background (keyboard / picker) */
    fun prefetch(list: List<String>) {
        if (!online) return
        for (e in list) { val m = matchAt(e, 0) ?: continue; if (bitmap(m.first) == null) request(m.first, e.substring(0, m.second)) }
    }

    /** redraw the texts once new pictures arrived */
    private fun queueRefresh() {
        if (refreshQueued) return
        refreshQueued = true
        main.postDelayed({
            refreshQueued = false
            roots.forEach { r -> r.get()?.let { invalidateTree(it) } }
            // ENRP FIX: was `Samp.activity...` - touching the Samp class from the launcher home screen ran GTASA's
            // static block and loaded the whole game engine (libGTASA/libSCAnd/libmultiplayer) into the launcher.
            // Crash 2026-11-14 15:52 (HomeActivity, Emoji.queueRefresh -> GTASA.<clinit> -> SIGILL in libSCAnd).
            try { gameActivity?.get()?.window?.decorView?.let { invalidateTree(it) } } catch (e: Throwable) { }
        }, 300)
    }

    private fun invalidateTree(v: View) {
        if (v is TextView) { v.invalidate(); return }
        if (v is ViewGroup) for (i in 0 until v.childCount) invalidateTree(v.getChildAt(i))
    }

    // ---------------------------------------------------------------- emoji detection
    private fun isEmojiStart(cp: Int) = cp in 0x1F000..0x1FAFF || cp in 0x2600..0x27BF || cp in 0x2300..0x23FF || cp in 0x25AA..0x25FE ||
        cp in 0x2B00..0x2BFF || cp in 0x2190..0x21FF || cp in 0x3030..0x303D || cp == 0x00A9 || cp == 0x00AE ||
        cp == 0x203C || cp == 0x2049 || cp == 0x2122 || cp == 0x2139 || cp == 0x3297 || cp == 0x3299
    private fun isModifier(cp: Int) = cp == 0xFE0F || cp == 0x20E3 || cp in 0x1F3FB..0x1F3FF || cp in 0xE0020..0xE007F

    /** returns (key found in assets, length in chars) of the emoji starting at [i], or null */
    private fun matchAt(s: CharSequence, i: Int): Pair<String, Int>? {
        val first = Character.codePointAt(s, i)
        val keycap = (first in 0x30..0x39 || first == 0x23 || first == 0x2A)
        if (!isEmojiStart(first) && !keycap) return null
        val cps = ArrayList<Int>(); val ends = ArrayList<Int>()
        var j = i
        var cp = first
        cps.add(cp); j += Character.charCount(cp); ends.add(j)
        // regional indicator pair (flags)
        if (cp in 0x1F1E6..0x1F1FF && j < s.length) {
            val n = Character.codePointAt(s, j)
            if (n in 0x1F1E6..0x1F1FF) { cps.add(n); j += Character.charCount(n); ends.add(j) }
        }
        while (j < s.length) {
            cp = Character.codePointAt(s, j)
            if (isModifier(cp)) { cps.add(cp); j += Character.charCount(cp); ends.add(j); continue }
            if (cp == 0x200D && j + 1 < s.length) { // ZWJ sequence
                val n = Character.codePointAt(s, j + 1)
                cps.add(cp); cps.add(n); j += 1 + Character.charCount(n); ends.add(j); continue
            }
            break
        }
        if (keycap && (cps.size < 2 || !cps.contains(0x20E3))) return null
        if (online) {
            // plain arrows / symbols without the emoji selector stay text (they are letters in many fonts)
            if (cps.size == 1 && first in 0x2190..0x21FF) return null
            val key = cps.filter { it != 0xFE0F }.joinToString("_") { Integer.toHexString(it) }
            return key to (j - i)
        }
        // longest sequence that exists in the assets
        for (k in cps.size downTo 1) {
            val key = cps.subList(0, k).filter { it != 0xFE0F }.joinToString("_") { Integer.toHexString(it) }
            if (key in keys) {
                val endIdx = cps.subList(0, k).fold(i) { acc, c -> acc + Character.charCount(c) }
                return key to (endIdx - i)
            }
        }
        return null
    }

    private fun keyToString(key: String) = buildString { key.split('_').forEach { appendCodePoint(it.toInt(16)) } }

    // ---------------------------------------------------------------- public API
    /** "🔥" -> ":fire:" (codes are sent to the server instead of emoji) */
    @JvmStatic
    fun toCodes(text: String): String {
        if (!ready) return text
        val sb = StringBuilder()
        var i = 0
        while (i < text.length) {
            val m = matchAt(text, i)
            if (m != null) {
                sb.append(':').append(keyToName[m.first] ?: "u" + m.first).append(':')
                i += m.second
            } else { sb.append(text[i]); i++ }
        }
        return sb.toString()
    }

    /** text with :codes: and emoji characters replaced by Fluent 3D images */
    @JvmStatic
    fun process(raw: CharSequence?): CharSequence {
        val text = Money.localize(raw)   // ENDLESS: "$" from the server -> "₹" (Indian format)
        if (text.isEmpty() || !ready) return text
        if (!mayContainEmoji(text)) return text
        val out = SpannableStringBuilder(text)
        // 1) :codes: -> emoji characters
        val codes = codeRegex.findAll(out.toString()).toList().asReversed()
        for (m in codes) {
            val name = m.groupValues[1]
            val key = nameToKey[name] ?: name.removePrefix("u").takeIf { name.startsWith("u") && (it in keys || (online && Regex("[0-9a-f]{2,6}(_[0-9a-f]{2,6}){0,9}").matches(it))) }
            if (key != null) out.replace(m.range.first, m.range.last + 1, keyToString(key))
        }
        // 2) emoji characters -> image spans
        var i = 0
        while (i < out.length) {
            val m = matchAt(out, i)
            if (m != null) {
                out.setSpan(EmojiSpan(m.first), i, i + m.second, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                i += m.second
            } else i++
        }
        return out
    }

    private fun mayContainEmoji(t: CharSequence): Boolean {
        for (c in t) if (Character.isSurrogate(c) || c.code in 0x2190..0x2BFF || c == ':' || c.code == 0xA9 || c.code == 0xAE || c.code == 0x20E3) return true
        return false
    }

    /** deletes the last character, or the whole emoji if the text ends with one (chat backspace) */
    @JvmStatic
    fun deleteLast(sb: StringBuilder) {
        if (sb.isEmpty()) return
        if (ready) {
            var i = 0; var lastStart = -1; var lastLen = 0
            while (i < sb.length) {
                val m = matchAt(sb, i)
                if (m != null) { lastStart = i; lastLen = m.second; i += m.second } else i++
            }
            if (lastStart >= 0 && lastStart + lastLen == sb.length) { sb.setLength(lastStart); return }
        }
        val cut = if (sb.length >= 2 && Character.isLowSurrogate(sb[sb.length - 1])) 2 else 1
        sb.setLength(sb.length - cut)
    }

    /** emoji for the chat picker (only the ones found in the assets) */
    @JvmStatic
    fun pickerList(): List<String> = if (online) PICKER else PICKER.filter { s -> matchAt(s, 0) != null }

    /** emoji keyboard pages (GameKeyboard): category icon to emoji */
    @JvmStatic
    fun keyboardPages(): List<Pair<String, List<String>>> =
        if (online) KEYBOARD else KEYBOARD.map { (k, l) -> k to l.filter { s -> matchAt(s, 0) != null } }.filter { it.second.isNotEmpty() }

    private val KEYBOARD: List<Pair<String, List<String>>> = listOf(
        "😀" to "😀 😃 😄 😁 😆 😅 🤣 😂 🙂 🙃 😉 😊 😇 🥰 😍 🤩 😘 😗 😚 😋 😛 😜 🤪 😝 🤑 🤗 🤭 🤫 🤔 🤐 🤨 😐 😑 😶 😏 😒 🙄 😬 😌 😔 😪 🤤 😴 😷 🤒 🤕 🤢 🤮 🥵 🥶 🥴 😵 🤯 🤠 🥳 😎 🤓 🧐 😕 😟 🙁 😮 😯 😲 😳 🥺 😦 😧 😨 😰 😥 😢 😭 😱 😖 😣 😞 😓 😩 😫 🥱 😤 😡 😠 🤬 😈 👿 💀 ☠️ 💩 🤡 👹 👺 👻 👽 🤖 😺 😸 😹 😻 😼 😽 🙀 😿 😾".split(' '),
        "👍" to "👋 🤚 ✋ 🖖 👌 🤌 🤏 ✌️ 🤞 🤟 🤘 🤙 👈 👉 👆 👇 ☝️ 👍 👎 ✊ 👊 🤛 🤜 👏 🙌 👐 🤲 🤝 🙏 💪 🦾 👀 👁️ 👅 👄 💋 🧠 🫀 👶 🧒 👦 👧 🧑 👨 👩 🧔 👴 👵 🙋 🙅 🙆 🤷 🤦 💁 🙇 👮 🕵️ 💂 👷 🤴 👸 🥷 🦸 🦹 🧙 🧛 🧟 💃 🕺 🏃 🚶".split(' '),
        "❤️" to "❤️ 🧡 💛 💚 💙 💜 🖤 🤍 🤎 💔 ❣️ 💕 💞 💓 💗 💖 💘 💝 💟 💯 💢 💥 💫 💦 💨 🔥 ⭐ 🌟 ✨ ⚡ 🌈 ☀️ 🌙 ☁️ ❄️ 🌊 💤 ✅ ❌ ❓ ❗ ⚠️ 🚫 🔞 🆗 🆒 🆕 🆓 🔝".split(' '),
        "🐶" to "🐶 🐱 🐭 🐹 🐰 🦊 🐻 🐼 🐨 🐯 🦁 🐮 🐷 🐸 🐵 🙈 🙉 🙊 🐔 🐧 🐦 🦅 🦉 🐺 🐴 🦄 🐝 🦋 🐌 🐞 🐢 🐍 🦖 🐙 🦈 🐬 🐳 🐊 🐘 🦒 🐪 🐎 🐕 🐈 🌵 🌲 🌳 🌴 🍀 🍁 🌹 🌻 🌸 🌷".split(' '),
        "🍕" to "🍏 🍎 🍐 🍊 🍋 🍌 🍉 🍇 🍓 🍒 🍑 🥭 🍍 🥥 🥝 🍅 🥑 🌶️ 🌽 🥕 🥔 🍞 🧀 🥚 🍳 🥓 🍗 🍖 🌭 🍔 🍟 🍕 🥪 🌮 🌯 🍝 🍜 🍣 🍱 🍤 🍩 🍪 🎂 🍰 🍫 🍬 🍭 🍿 🥤 🧃 ☕ 🍵 🍺 🍻 🥂 🍷 🥃 🍸 🍹 🧊".split(' '),
        "⚽" to "⚽ 🏀 🏈 ⚾ 🎾 🏐 🏉 🎱 🏓 🥊 🥋 ⛳ 🎣 🏆 🥇 🥈 🥉 🏅 🎖️ 🎮 🕹️ 🎲 🎯 🎳 🎰 🧩 🎨 🎤 🎧 🎸 🎹 🥁 🎷 🎺 🎻 🎬 🎉 🎊 🎁 🎈 🎀 🪅".split(' '),
        "🚗" to "🚗 🚕 🚙 🚌 🚎 🏎️ 🚓 🚑 🚒 🚐 🛻 🚚 🚛 🚜 🏍️ 🛵 🚲 🛴 🚨 🚔 🚍 🚘 🚖 ✈️ 🛩️ 🚁 🚀 🛸 ⛵ 🚤 🛥️ 🚢 ⚓ ⛽ 🚦 🗺️ 🏠 🏡 🏢 🏬 🏦 🏥 🏨 🏪 🏫 🏰 🗽 🗼 🌆 🌃 🏙️".split(' '),
        "💰" to "📱 💻 ⌚ 📷 🎥 📺 📻 ☎️ 🔋 💡 🔦 💸 💵 💴 💶 💷 💰 💳 💎 ⚖️ 🔧 🔨 🛠️ ⛏️ 🔩 🔫 💣 🔪 🗡️ ⚔️ 🛡️ 🚬 💊 💉 🔑 🗝️ 🚪 🛏️ 🛋️ 🎁 📦 ✉️ 📝 📌 📎 🔒 🔓 👑 💍 👓 🕶️ 👔 👕 👖 👗 👟 👠 🎒 🧢".split(' '),
    )

    private val PICKER = listOf(
        "😀","😂","🤣","😊","😍","😘","😎","🤔","😏","😢","😭","😡","🤬","😱","🥶","🥵","🤡","💀","👻","🎃",
        "👍","👎","👌","✌️","🤝","🙏","💪","👋","🙌","👏","❤️","💔","🔥","💯","⭐","⚡","💰","💸","💎","🎁",
        "🚗","🏎️","🚓","🚑","🏍️","✈️","🏠","🔫","🍕","🍺","☕","🎉","🏆","👑","🎮","📱","💣","🚨","❓","✅"
    )

    private fun bitmap(key: String): Bitmap? {
        cache.get(key)?.let { return it }
        if (online) return try {
            val f = cacheFile(key)
            if (f.exists()) BitmapFactory.decodeFile(f.path)?.also { cache.put(key, it) } else null
        } catch (e: Exception) { null }
        return try {
            app.assets.open("$DIR/$key.png").use { BitmapFactory.decodeStream(it) }?.also { cache.put(key, it) }
        } catch (e: Exception) { null }
    }

    /** draws the emoji picture at the text size */
    private class EmojiSpan(private val key: String) : ReplacementSpan() {
        private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
        private val rect = RectF()
        override fun getSize(p: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
            val size = (p.textSize * 1.18f).toInt()
            if (fm != null) {
                val pfm = p.fontMetricsInt
                fm.ascent = pfm.ascent; fm.descent = pfm.descent; fm.top = pfm.top; fm.bottom = pfm.bottom
            }
            return size
        }
        override fun draw(c: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, p: Paint) {
            val bmp = bitmap(key)
            if (bmp == null) {
                // picture not downloaded yet: normal emoji for now, the 3D one replaces it when it arrives
                if (text != null) { request(key, text.subSequence(start, end).toString()); c.drawText(text, start, end, x, y.toFloat(), p) }
                return
            }
            val size = p.textSize * 1.18f
            val fm = p.fontMetrics
            val centerY = y + (fm.ascent + fm.descent) / 2f
            rect.set(x, centerY - size / 2f, x + size, centerY + size / 2f)
            c.drawBitmap(bmp, null, rect, paint)
        }
    }

    // ---------------------------------------------------------------- "everywhere": whole activities
    /**
     * Applies Fluent emoji to every TextView of an activity (launcher screens, dialogs inside it),
     * also when the text changes later. Edit fields are left alone.
     */
    @JvmStatic
    fun install(activity: Activity) {
        init(activity)
        installView(activity.window?.decorView ?: return)
    }

    /** same for a dialog / popup window: Emoji.installView(dialog.window!!.decorView) */
    @JvmStatic
    fun installView(root: View) {
        init(root.context)
        roots.add(java.lang.ref.WeakReference(root))
        val listener = ViewTreeObserver.OnGlobalLayoutListener { if (ready) applyTree(root) }
        root.viewTreeObserver.addOnGlobalLayoutListener(listener)
    }

    private val TAG_KEY = "endless_emoji".hashCode()

    @JvmStatic
    fun applyTree(v: View) {
        when (v) {
            is EditText -> return
            is TextView -> {
                val t = v.text
                if (t != null && v.getTag(TAG_KEY) !== t && t.isNotEmpty()) {
                    val p = process(t)
                    v.setTag(TAG_KEY, if (p !== t) { v.text = p; v.text } else t)
                }
            }
            is ViewGroup -> for (i in 0 until v.childCount) applyTree(v.getChildAt(i))
        }
    }
}

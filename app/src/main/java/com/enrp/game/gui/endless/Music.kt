package com.enrp.game.gui.endless

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.enrp.game.R
import com.enrp.game.core.Samp
import com.enrp.game.gui.endless.G.onTap
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.Executors

/** one song */
data class Track(val id: String, val title: String, val author: String, val lengthMs: Long, val art: String) {
    fun json(): JSONObject = JSONObject().put("id", id).put("t", title).put("a", author).put("l", lengthMs).put("art", art)
    val duration: String get() = if (lengthMs <= 0) "LIVE" else Music.time(lengthMs / 1000)
    companion object {
        fun of(o: JSONObject) = Track(o.optString("id"), o.optString("t"), o.optString("a"), o.optLong("l"), o.optString("art"))
    }
}

/** one internet radio station (played by the in-game audio player, no video) */
data class Station(val id: String, val name: String, val url: String, val logo: String, val info: String)

/** Radio Browser (radio-browser.info): free, open directory of ~50 000 internet radio stations */
object RadioBrowser {
    private val exec = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private val SERVERS = listOf("de1", "de2", "fi1", "nl1").map { "https://$it.api.radio-browser.info" }

    fun top(cb: (List<Station>?, String?) -> Unit) = run("/json/stations/topclick/60?hidebroken=true", cb)

    fun search(q: String, cb: (List<Station>?, String?) -> Unit) {
        val e = URLEncoder.encode(q.trim(), "UTF-8")
        run("/json/stations/search?name=$e&limit=60&hidebroken=true&order=clickcount&reverse=true") { list, err ->
            if (!list.isNullOrEmpty()) cb(list, null)
            else run("/json/stations/search?tag=$e&limit=60&hidebroken=true&order=clickcount&reverse=true") { l2, e2 ->
                if (!l2.isNullOrEmpty()) cb(l2, null)
                else run("/json/stations/search?country=$e&limit=60&hidebroken=true&order=clickcount&reverse=true", cb)
            }
        }
    }

    private fun run(path: String, cb: (List<Station>?, String?) -> Unit) {
        exec.execute {
            var err: String? = null
            for (srv in SERVERS) {
                try {
                    val c = URL(srv + path).openConnection() as HttpURLConnection
                    c.connectTimeout = 7000; c.readTimeout = 10000; c.setRequestProperty("User-Agent", "EndlessMobile/1.0")
                    if (c.responseCode != 200) { err = "error ${c.responseCode}"; c.disconnect(); continue }
                    val a = JSONArray(c.inputStream.bufferedReader().readText()); c.disconnect()
                    val out = ArrayList<Station>()
                    for (i in 0 until a.length()) {
                        val o = a.optJSONObject(i) ?: continue
                        val url = o.optString("url_resolved").ifEmpty { o.optString("url") }
                        if (url.isEmpty()) continue
                        val tags = o.optString("tags").split(',').filter { it.isNotBlank() }.take(2).joinToString(", ")
                        val info = listOf(o.optString("country"), tags, if (o.optInt("bitrate") > 0) "${o.optInt("bitrate")} kbps" else "")
                            .filter { it.isNotBlank() }.joinToString("  •  ")
                        out.add(Station(o.optString("stationuuid"), o.optString("name").trim().ifEmpty { "Radio" }, url, o.optString("favicon"), info))
                    }
                    main.post { cb(out, null) }; return@execute
                } catch (e: Exception) { err = e.message }
            }
            main.post { cb(null, err ?: "no answer") }
        }
    }
}

/**
 * Songs: Audius (audius.co), an open music network whose API gives a direct audio stream for every track,
 * so the song plays as pure audio in the game (no video, nothing to rip).
 * Hosts are picked from https://api.audius.co (list of discovery nodes).
 */
object Songs {
    private val exec = Executors.newFixedThreadPool(2)
    private val main = Handler(Looper.getMainLooper())
    private const val APP = "EndlessMobile"
    @Volatile var host = "https://discoveryprovider.audius.co"; private set
    @Volatile private var hosts: List<String> = emptyList()

    fun streamUrl(id: String) = "$host/v1/tracks/$id/stream?app_name=$APP"

    fun search(q: String, cb: (List<Track>?, String?) -> Unit) =
        run("/v1/tracks/search?query=" + URLEncoder.encode(q.trim(), "UTF-8") + "&limit=50", cb)

    /** playlist source from EndlessConfig.MUSIC_PLAYLISTS: "trending:<genre>" (empty genre = all) or "search:<text>" */
    fun load(source: String, cb: (List<Track>?, String?) -> Unit) {
        if (source.startsWith("trending:")) {
            val g = source.removePrefix("trending:")
            run("/v1/tracks/trending?time=week" + if (g.isNotEmpty()) "&genre=" + URLEncoder.encode(g, "UTF-8") else "", cb)
        } else search(source.removePrefix("search:"), cb)
    }

    private fun get(url: String): String {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 8000; c.readTimeout = 12000; c.setRequestProperty("User-Agent", "EndlessMobile/1.0")
            if (c.responseCode != 200) throw java.io.IOException("error ${c.responseCode}")
            return c.inputStream.bufferedReader().readText()
        } finally { c.disconnect() }
    }

    private fun pickHosts() {
        if (hosts.isNotEmpty()) return
        try {
            val a = JSONObject(get("https://api.audius.co")).optJSONArray("data") ?: JSONArray()
            hosts = (0 until a.length()).map { a.getString(it) }.shuffled()
            if (hosts.isNotEmpty()) host = hosts[0]
        } catch (e: Exception) { }
    }

    private fun run(path: String, cb: (List<Track>?, String?) -> Unit) {
        exec.execute {
            pickHosts()
            var err: String? = null
            val tryHosts = (listOf(host) + hosts.filter { it != host }).take(3)
            for (h in tryHosts) {
                try {
                    val o = JSONObject(get(h + path + (if (path.contains('?')) "&" else "?") + "app_name=$APP"))
                    val a = o.optJSONArray("data") ?: JSONArray()
                    val out = ArrayList<Track>()
                    for (i in 0 until a.length()) {
                        val t = a.optJSONObject(i) ?: continue
                        if (t.has("is_streamable") && !t.optBoolean("is_streamable")) continue
                        val art = t.optJSONObject("artwork")
                        out.add(Track(t.optString("id"), t.optString("title"), t.optJSONObject("user")?.optString("name") ?: "",
                            t.optLong("duration") * 1000, art?.optString("480x480")?.ifEmpty { null } ?: art?.optString("150x150") ?: ""))
                    }
                    host = h
                    main.post { cb(out, null) }; return@execute
                } catch (e: Exception) { err = e.message }
            }
            main.post { cb(null, err ?: "no answer") }
        }
    }
}

/**
 * In-game audio player (Android MediaPlayer): songs and radio, no video.
 * Keeps playing when the phone is closed; a small glass pill on the screen controls it.
 */
@SuppressLint("StaticFieldLeak")
object Music {
    /** "song" or "radio" */
    var mode = "song"; private set
    var queue: List<Track> = emptyList(); private set
    var index = -1; private set
    val current: Track? get() = if (mode == "song") queue.getOrNull(index) else null
    var radioList: List<Station> = emptyList(); private set
    var radioIndex = -1; private set
    val station: Station? get() = if (mode == "radio") radioList.getOrNull(radioIndex) else null
    /** "", "connecting", "playing", "paused", "error" */
    var state = ""; private set
    val playing: Boolean get() = state == "playing" || state == "connecting"
    var pos = 0L; private set      // ms
    var dur = 0L; private set      // ms
    /** UI listener (the Music app); called on the main thread */
    var listener: (() -> Unit)? = null

    private val main = Handler(Looper.getMainLooper())
    private var mp: MediaPlayer? = null
    private var errorsInRow = 0
    private var pill: FrameLayout? = null
    private var pillIcon: TextView? = null
    private var pillTitle: TextView? = null
    private var pillPlay: TextView? = null
    private val ctx: Context get() = Samp.activity
    private val prefs by lazy { ctx.getSharedPreferences("endless_music", Context.MODE_PRIVATE) }

    fun time(sec: Long) = "%d:%02d".format(sec / 60, sec % 60)

    // ------------------------------------------------------------------ saved playlist ("My Playlist")
    fun myList(): List<Track> = try {
        val a = JSONArray(prefs.getString("my_audio", "[]")); (0 until a.length()).map { Track.of(a.getJSONObject(it)) }
    } catch (e: Exception) { emptyList() }
    fun inMy(id: String) = myList().any { it.id == id }
    fun toggleMy(t: Track): Boolean {
        val l = myList().toMutableList()
        val had = l.removeAll { it.id == t.id }
        if (!had) l.add(0, t)
        prefs.edit().putString("my_audio", JSONArray().apply { l.take(300).forEach { put(it.json()) } }.toString()).apply()
        return !had
    }

    // ------------------------------------------------------------------ playback
    fun play(list: List<Track>, i: Int) {
        if (list.isEmpty()) return
        mode = "song"; queue = list.toList(); index = i.coerceIn(0, list.size - 1); errorsInRow = 0
        startSong()
    }

    fun playRadio(list: List<Station>, i: Int) {
        if (list.isEmpty()) return
        mode = "radio"; radioList = list.toList(); radioIndex = i.coerceIn(0, list.size - 1)
        station?.let { pos = 0; dur = 0; startUrl(it.url) }
    }

    private fun startSong() {
        val t = current ?: return
        pos = 0; dur = t.lengthMs
        startUrl(Songs.streamUrl(t.id))
    }

    private fun startUrl(url: String) {
        release()
        state = "connecting"; changed()
        try {
            val p = MediaPlayer()
            p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            p.setDataSource(url)
            p.setOnPreparedListener {
                if (mp !== it) return@setOnPreparedListener
                it.start(); state = "playing"; errorsInRow = 0
                if (mode == "song" && it.duration > 0) dur = it.duration.toLong()
                changed(); tick()
            }
            p.setOnErrorListener { pl, _, _ ->
                if (mp === pl) {
                    state = "error"; changed()
                    if (mode == "song" && ++errorsInRow < 5 && queue.size > 1) main.postDelayed({ next() }, 800) // song not available: skip
                }
                true
            }
            p.setOnCompletionListener { if (mp === it) { if (mode == "song") next() else { state = "error"; changed() } } }
            mp = p
            p.prepareAsync()
        } catch (e: Exception) { state = "error"; changed() }
    }

    private val ticker = Runnable { tick() }
    private fun tick() {
        main.removeCallbacks(ticker)
        val p = mp ?: return
        if (state == "playing") { try { pos = p.currentPosition.toLong() } catch (e: Exception) { }; changed() }
        if (state == "playing" || state == "paused" || state == "connecting") main.postDelayed(ticker, 1000)
    }

    private fun release() {
        main.removeCallbacks(ticker)
        mp?.let { try { it.reset(); it.release() } catch (e: Exception) { } }
        mp = null
    }

    fun toggle() {
        val p = mp
        when {
            state == "playing" && p != null -> { p.pause(); state = "paused" }
            state == "paused" && p != null -> { p.start(); state = "playing"; tick() }
            mode == "song" && current != null -> startSong()
            mode == "radio" && station != null -> startUrl(station!!.url)
            else -> return
        }
        changed()
    }

    fun next() {
        if (mode == "radio") { if (radioList.isNotEmpty()) { radioIndex = (radioIndex + 1) % radioList.size; startUrl(station!!.url) }; return }
        if (queue.isEmpty()) return
        index = (index + 1) % queue.size; startSong()
    }

    fun prev() {
        if (mode == "radio") { if (radioList.isNotEmpty()) { radioIndex = (radioIndex - 1 + radioList.size) % radioList.size; startUrl(station!!.url) }; return }
        if (queue.isEmpty()) return
        if (pos < 4000) index = (index - 1 + queue.size) % queue.size
        startSong()
    }

    fun seek(ms: Long) {
        val p = mp ?: return
        if (mode == "song" && (state == "playing" || state == "paused")) { try { p.seekTo(ms.toInt()); pos = ms; changed() } catch (e: Exception) { } }
    }

    fun stop() {
        release(); state = ""; queue = emptyList(); index = -1; radioList = emptyList(); radioIndex = -1; pos = 0; dur = 0
        hidePill(); changed()
    }

    private fun changed() { listener?.invoke(); updatePill() }

    // ------------------------------------------------------------------ the Music app / the pill
    /** the Music app is visible: no pill */
    fun enterApp() = hidePill()

    /** the Music app closed: music keeps playing, the pill controls it */
    fun leaveApp() { if (state.isNotEmpty() && (current != null || station != null)) showPill() }

    private fun showPill() {
        val ui = Samp.activity.findViewById<FrameLayout>(R.id.ui_layout) ?: return
        val dm = ctx.resources.displayMetrics
        val sh = minOf(dm.widthPixels, dm.heightPixels)
        val pl = pill ?: FrameLayout(ctx).apply {
            val rim = GradientDrawable().apply { setColor(Color.argb(92, 235, 235, 240)); cornerRadius = sh * 0.05f; setStroke(2, Color.argb(90, 255, 255, 255)) }
            val glass = GradientDrawable().apply { setColor(Color.argb(240, 24, 24, 27)); cornerRadius = sh * 0.045f }
            background = android.graphics.drawable.LayerDrawable(arrayOf(rim, glass)).apply { val i = (sh * 0.005f).toInt(); setLayerInset(1, i, i, i, i) }
            elevation = sh * 0.02f
            val row = G.hbox().apply { setPadding((sh * 0.025f).toInt(), (sh * 0.012f).toInt(), (sh * 0.012f).toInt(), (sh * 0.012f).toInt()) }
            val icon = G.text("", 10f).apply { setTextSize(TypedValue.COMPLEX_UNIT_PX, sh * 0.04f) }
            row.addView(icon)
            val title = G.ellipsize(G.text("", 10f, bold = true)).apply { setTextSize(TypedValue.COMPLEX_UNIT_PX, sh * 0.026f); maxWidth = (sh * 0.5f).toInt() }
            row.addView(title, G.lp(G.WRAP, G.WRAP).apply { leftMargin = (sh * 0.015f).toInt(); rightMargin = (sh * 0.01f).toInt() })
            fun btn(s: String, onClick: () -> Unit) = G.text(s, 10f, gravity = Gravity.CENTER).apply {
                setTextSize(TypedValue.COMPLEX_UNIT_PX, sh * 0.036f)
            }.onTap(onClick).also { row.addView(it, G.lp((sh * 0.07f).toInt(), (sh * 0.07f).toInt())) }
            btn("⏮") { prev() }
            pillPlay = btn("⏸") { toggle() }
            btn("⏭") { next() }
            btn("✖") { stop() }
            addView(row)
            pillIcon = icon; pillTitle = title
            var dx = 0f; var dy = 0f
            setOnTouchListener { v, e ->
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> { dx = v.x - e.rawX; dy = v.y - e.rawY }
                    MotionEvent.ACTION_MOVE -> {
                        val par = v.parent as? View
                        v.x = (e.rawX + dx).coerceIn(0f, ((par?.width ?: 0) - v.width).toFloat().coerceAtLeast(0f))
                        v.y = (e.rawY + dy).coerceIn(0f, ((par?.height ?: 0) - v.height).toFloat().coerceAtLeast(0f))
                    }
                }
                true
            }
            x = dm.widthPixels * 0.02f; y = dm.heightPixels * 0.24f
        }
        pill = pl
        if (pl.parent == null) ui.addView(pl, FrameLayout.LayoutParams(G.WRAP, G.WRAP))
        pl.bringToFront()
        updatePill()
    }

    private fun hidePill() { pill?.let { (it.parent as? ViewGroup)?.removeView(it) } }

    private fun updatePill() {
        if (pill?.parent == null) return
        pillIcon?.text = Emoji.process(if (mode == "radio") "📻" else "🎵")
        pillTitle?.text = Emoji.process(station?.name ?: current?.let { "${it.title} – ${it.author}" } ?: "")
        pillPlay?.text = Emoji.process(if (playing) "⏸" else "▶")
    }
}

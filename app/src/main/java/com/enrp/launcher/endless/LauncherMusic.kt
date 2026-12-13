package com.enrp.launcher.endless

import android.app.Activity
import android.app.Application
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * ENRP launcher (lobby) music.
 *  - plays res/raw/launcher_music (.ogg or .mp3) on every launcher screen until the player has joined the server
 *  - optional loop window EndlessConfig.MUSIC_LOOP_START_MS .. MUSIC_LOOP_END_MS (0 / 0 = whole file).
 *    Loop points outside the track are ignored, so a short track can never end in silence.
 *  - fades in / out, pauses in the background, can be muted (saved), requests audio focus
 *  - every MediaPlayer call is guarded: music problems can never crash the launcher
 *
 * FIX (no sound): the old version had no res/raw/launcher_music file at all, and its loop window
 * (87 s .. 128 s) started past the end of shorter tracks, so nothing was ever heard.
 */
object LauncherMusic {

    private const val TAG = "LauncherMusic"
    private val main = Handler(Looper.getMainLooper())
    private var player: MediaPlayer? = null
    private var app: Context? = null
    private var started = 0
    private var finished = false
    private var volume = 0f
    private var target = 0f
    private var registered = false
    private var loopStart = 0
    private var loopEnd = 0
    private var focusRequest: AudioFocusRequest? = null

    private const val PREFS = "endless_session"
    private const val KEY_MUTED = "music_muted"
    private const val KEY_VOLUME = "music_volume"

    private val attrs: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()

    var muted: Boolean
        get() = app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getBoolean(KEY_MUTED, false) ?: false
        set(v) {
            app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putBoolean(KEY_MUTED, v)?.apply()
            if (v) fadeTo(0f, pauseAfter = true) else { ensurePlayer(); resume() }
        }

    /** ENRP: music volume set in Settings, 0..100 % of EndlessConfig.MUSIC_VOLUME (applied at once). */
    var volumePercent: Int
        get() = (app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.getInt(KEY_VOLUME, 100) ?: 100).coerceIn(0, 100)
        set(v) {
            app?.getSharedPreferences(PREFS, Context.MODE_PRIVATE)?.edit()?.putInt(KEY_VOLUME, v.coerceIn(0, 100))?.apply()
            val p = player
            if (!muted && !finished && p != null) try { if (p.isPlaying) fadeTo(targetVolume()) } catch (e: Exception) { }
        }

    private fun targetVolume(): Float = EndlessConfig.MUSIC_VOLUME * volumePercent / 100f

    /** call from every launcher screen (safe to call many times) */
    fun start(ctx: Context) {
        if (finished) return
        val a = ctx.applicationContext
        app = a
        if (!registered && a is Application) {
            registered = true
            a.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
                override fun onActivityStarted(act: Activity) { started++; if (started == 1) resume() }
                override fun onActivityStopped(act: Activity) {
                    started = maxOf(0, started - 1)
                    if (started == 0) fadeTo(0f, pauseAfter = true)
                }
                override fun onActivityCreated(act: Activity, b: Bundle?) {}
                override fun onActivityResumed(act: Activity) {}
                override fun onActivityPaused(act: Activity) {}
                override fun onActivitySaveInstanceState(act: Activity, b: Bundle) {}
                override fun onActivityDestroyed(act: Activity) {}
            })
            // the calling screen is in onCreate: its onStart comes next and starts the music
        }
        ensurePlayer()
        resume()
    }

    /** the player has joined the server: fade out and free the player (may be called from any thread) */
    @JvmStatic
    fun finish() {
        main.post {
            if (finished) return@post
            finished = true
            main.removeCallbacks(loopCheck)
            fadeTo(0f, pauseAfter = false) { releasePlayer() }
        }
    }

    private fun releasePlayer() {
        try { player?.release() } catch (e: Exception) { }
        player = null
        abandonFocus()
    }

    private fun ensurePlayer() {
        if (player != null || finished) return
        val c = app ?: return
        val res = c.resources.getIdentifier("launcher_music", "raw", c.packageName)
        if (res == 0) { Log.w(TAG, "res/raw/launcher_music is missing – no lobby music"); return }
        player = try {
            MediaPlayer.create(c, res, attrs, AudioManager.AUDIO_SESSION_ID_GENERATE)?.apply {
                val dur = try { duration } catch (e: Exception) { -1 }
                // use the loop window only when it really fits inside the track
                val s = EndlessConfig.MUSIC_LOOP_START_MS
                val e = EndlessConfig.MUSIC_LOOP_END_MS
                if (e > 0 && dur > 0 && s in 0 until e && e <= dur) { loopStart = s; loopEnd = e } else { loopStart = 0; loopEnd = 0 }
                isLooping = loopEnd <= 0
                setVolume(0f, 0f)
                volume = 0f
                if (loopStart > 0) seekTo(loopStart)
                setOnErrorListener { _, what, extra ->
                    Log.e(TAG, "MediaPlayer error $what/$extra – recreating")
                    main.post { releasePlayer(); if (!finished) { ensurePlayer(); resume() } }
                    true
                }
                setOnCompletionListener {   // safety net: never stay silent
                    if (!finished) try { seekTo(loopStart); start() } catch (e: Exception) { }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "could not create the music player", e); null
        }
    }

    private fun requestFocus() {
        val c = app ?: return
        try {
            val am = c.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener { change ->
                    when (change) {
                        AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> fadeTo(0f, pauseAfter = true)
                        AudioManager.AUDIOFOCUS_GAIN -> resume()
                    }
                }
                .build().also { focusRequest = it }
            am.requestAudioFocus(req)
        } catch (e: Exception) { }
    }

    private fun abandonFocus() {
        val c = app ?: return
        try {
            val am = c.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
            focusRequest?.let { am.abandonAudioFocusRequest(it) }
        } catch (e: Exception) { }
    }

    private fun resume() {
        if (finished || muted || started == 0) return
        ensurePlayer()
        val p = player ?: return
        requestFocus()
        try { if (!p.isPlaying) p.start() } catch (e: Exception) { Log.e(TAG, "start failed", e); return }
        fadeTo(targetVolume())
        main.removeCallbacks(loopCheck)
        if (loopEnd > 0) main.post(loopCheck)
    }

    /** jumps back to the loop start just before the loop end */
    private val loopCheck = object : Runnable {
        override fun run() {
            val p = player ?: return
            try {
                if (loopEnd > 0 && p.isPlaying && p.currentPosition >= loopEnd) p.seekTo(loopStart)
            } catch (e: Exception) { return }
            main.postDelayed(this, 50)
        }
    }

    private var fading: Runnable? = null
    private fun fadeTo(to: Float, pauseAfter: Boolean = false, done: (() -> Unit)? = null) {
        val p = player ?: run { done?.invoke(); return }
        target = to
        fading?.let { main.removeCallbacks(it) }
        val step = object : Runnable {
            override fun run() {
                if (player !== p) { done?.invoke(); return }   // player was released / replaced
                volume = if (volume < target) minOf(target, volume + 0.04f) else maxOf(target, volume - 0.06f)
                try { p.setVolume(volume, volume) } catch (e: Exception) { }
                if (volume != target) main.postDelayed(this, 40)
                else {
                    if (pauseAfter && target == 0f) try { if (p.isPlaying) p.pause() } catch (e: Exception) { }
                    done?.invoke()
                }
            }
        }
        fading = step
        main.post(step)
    }
}

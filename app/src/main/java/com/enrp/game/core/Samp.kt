package com.enrp.game.core

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.SoundPool
import android.net.Uri
import android.os.Bundle
import android.os.Vibrator
import android.util.Base64
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.view.ViewParent
import android.view.ViewStub
import android.view.WindowManager
import android.view.animation.AnimationUtils
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import com.google.firebase.crashlytics.FirebaseCrashlytics
import com.enrp.game.R
import com.enrp.game.gui.hud.HudManager
import com.enrp.launcher.tack.CacheChecker.getInvalidFilesList
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale

class Samp : GTASA() {
    private var mDialogClientSettings: DialogClientSettings? = null

    private external fun initSAMP(maxFps: Float, directory: String)

    override fun onCreate(bundle: Bundle?) {

        activity = this
        loadScreenShownAt = android.os.SystemClock.elapsedRealtime()   // ENDLESS: "Loading the map…" starts now
        com.enrp.game.gui.endless.Emoji.gameActivity = java.lang.ref.WeakReference(this)
        com.enrp.launcher.utils.CrashLogger.install(this)   // ENRP: Java crashes in the game -> java_crash.txt

        val display = Companion.windowManager.defaultDisplay
        maxFps = display.refreshRate

        val internalDir = File(filesDir, "AudioConfig")
        clearDir(internalDir)
        copyFromAssets(internalDir)

        initSAMP(maxFps, filesDir.toString())
        super.onCreate(bundle)
        init()
    }
    private fun clearDir(dir: File) {
        try {
            if (dir.exists()) {
                dir.deleteRecursively()
                Log.d("AudioConfig", "Audio directory cleared: ${dir.absolutePath}")
            }
        } catch (e: IOException) {
            Log.e("AudioConfig", "Failed to clear audio dir: ${e.message}")
        }
    }

    private fun copyFromAssets(dir: File) {
        try {
            if (!dir.exists()) {
                dir.mkdirs()
            }

            val assetFiles = assets.list("AudioConfig") ?: return

            assetFiles.forEach { filename ->
                assets.open("AudioConfig/$filename").use { inputStream ->
                    File(dir, filename).outputStream().use { outputStream ->
                        inputStream.copyTo(outputStream)
                        Log.d("AudioConfig", "Copied audio: $filename → ${dir.absolutePath}")
                    }
                }
            }

        } catch (e: IOException) {
            Log.e("ShaderManager", "Failed to copy shaders: ${e.message}")
        }
    }

    fun init() {
        com.enrp.game.gui.endless.Emoji.init(this) // ENDLESS: Fluent 3D emoji
        HudManager()

//        new Thread(() -> {
//            while (true) {
//        FrameLayout ui_layout = activity.findViewById(R.id.ui_layout);
//                int totalChildren = countAllChildren(ui_layout);
//                Log.d("df", "Total children count: " + totalChildren);
//
//                try {
//                    Thread.sleep(1000);
//                } catch (InterruptedException e) {
//                    throw new RuntimeException(e);
//                }
//            }
//        }).start();
    }

    fun countAllChildren(viewParent: ViewParent?): Int {
        if (viewParent == null || viewParent !is ViewGroup) {
            return 0
        }
        val childCount = viewParent.childCount
        var totalCount = childCount
        for (i in 0 until childCount) {
            val childView = viewParent.getChildAt(i)
            if (childView is ViewGroup) {
                totalCount += countAllChildren(childView)
            }
        }
        return totalCount
    }

    /**
     * ENRP FIX: "This character belongs to an ENDLESS account. Start the game from the ENDLESS launcher."
     * The launcher opened the server's auto-login window (EndlessApi.play) BEFORE "Loading Map". force.pwn accepts
     * the join until launch_until + 120 s grace = 3 + 2 = 5 minutes after PLAY. Slow first loads can take longer,
     * so the window is opened again here, right before the client connects.
     *
     * ENDLESS (performance): this runs on the GAME thread (native main.cpp -> hideLoadingScreen) and used to block it
     * for up to 8 s on every start (the old play() first waited for three public-IP lookups). Now:
     *  - ticket opened less than 150 s ago (the normal case): nothing to do, the game connects at once
     *  - older: refreshed with one quick API call, waiting at most 4 s
     */
    private fun refreshLaunchWindow() {
        val s = try { com.enrp.launcher.endless.Session(this) } catch (e: Throwable) { return }
        val token = s.token
        val name = s.characterName
        if (token.isNullOrEmpty() || name.isNullOrEmpty()) return
        // exact time from this process first; the saved one only if the process was restarted in between
        val age = com.enrp.launcher.endless.EndlessApi.ticketAgeMs(name).takeIf { it != Long.MAX_VALUE }
            ?: if (s.launchTicketName == name && s.launchTicketAt > 0) System.currentTimeMillis() - s.launchTicketAt else Long.MAX_VALUE
        if (age in 0 until 150_000L) {
            Log.i("EndlessApi", "launch window still open (${age / 1000} s old) – no refresh needed")
            return
        }
        val serverId = s.server().id
        val spawn = s.spawnChoice
        val t = Thread {
            try {
                kotlinx.coroutines.runBlocking {
                    com.enrp.launcher.endless.EndlessApi.play(token, name, serverId, spawn)
                }
                try { s.launchTicketName = name; s.launchTicketAt = System.currentTimeMillis() } catch (_: Throwable) { }
                Log.i("EndlessApi", "launch window refreshed for $name")
            } catch (e: Throwable) {
                Log.w("EndlessApi", "could not refresh the launch window: ${e.message}")
            }
        }
        t.isDaemon = true
        t.start()
        try { t.join(4000) } catch (_: InterruptedException) { }
    }

    fun hideLoadingScreen() {
        refreshLaunchWindow()   // ENRP FIX: must run before the client connects (see above)
        com.enrp.launcher.endless.LauncherMusic.finish()   // ENDLESS: joined the server -> launcher music fades out
        // ENDLESS (CityRazX style): "Loading the map…" stays at least MIN_MAP_SCREEN_MS on screen, then
        // "Connecting to the server…" while the client joins, then the screen is removed.
        // Only the TEXT waits – the game thread is never blocked here, so the real connect starts at once.
        val shownFor = android.os.SystemClock.elapsedRealtime() - loadScreenShownAt
        val wait = (MIN_MAP_SCREEN_MS - shownFor).coerceIn(0L, MIN_MAP_SCREEN_MS)
        val main = android.os.Handler(android.os.Looper.getMainLooper())
        main.postDelayed({
            if (activity.isFinishing || novaLoadScreenGone) return@postDelayed
            activity.findViewById<android.widget.TextView>(R.id.game_status)?.text = "Connecting to the server…"
            // BREVO: the screen now stays while the server logs in and spawns the player behind it
            main.postDelayed({
                if (!novaLoadScreenGone) activity.findViewById<android.widget.TextView>(R.id.game_status)?.text = "Preparing your character…"
            }, CONNECT_SCREEN_MS)
            main.postDelayed({ removeLoadScreen() }, 60_000L)   // safety: never stay forever
        }, wait)
    }

    /** BREVO: called by the native client right after the local player spawned */
    fun novaSpawned() {
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ removeLoadScreen() }, 3000L)  // a moment for the world to stream in + the station teleport
    }

    @Volatile private var novaLoadScreenGone = false
    private fun removeLoadScreen() {
        if (novaLoadScreenGone || activity.isFinishing) return
        novaLoadScreenGone = true
        val gameLoadScreen = activity.findViewById<ConstraintLayout>(R.id.game_load_screen) ?: return
        gameLoadScreen.animate().alpha(0f).setDuration(350L).withEndAction {
            (gameLoadScreen.parent as? ViewGroup)?.removeView(gameLoadScreen)
        }.start()
    }

    /** ENDLESS: when the load screen appeared (set in onCreate) – used for the 4 s "Loading the map…" minimum */
    private var loadScreenShownAt = 0L
    private val MIN_MAP_SCREEN_MS = 4000L
    private val CONNECT_SCREEN_MS = 2500L

    fun exitGame() {
        FirebaseCrashlytics.getInstance().deleteUnsentReports()
        FirebaseCrashlytics.getInstance().setCrashlyticsCollectionEnabled(false)
        finishAndRemoveTask()
        System.exit(0)
    }

    fun goVibrate(milliseconds: Int) {
        if (vibrator.hasVibrator()) {
            vibrator.vibrate(milliseconds.toLong())
        }
    }

    private fun openUrl(url: String) {
        runOnUiThread {
            val address = Uri.parse(url)
            val openlink = Intent(Intent.ACTION_VIEW, address)
            startActivity(openlink)
        }
    }

    private fun copyTextToBuffer(string: String) {
        runOnUiThread {
            val clipboardManager = this.getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
            val clipData = ClipData.newPlainText("text", string)
            clipboardManager.setPrimaryClip(clipData)

            Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        @JvmStatic
        lateinit var activity: AppCompatActivity

        @JvmStatic
        val vibrator by lazy { activity.getSystemService(VIBRATOR_SERVICE) as Vibrator }

        @JvmStatic
        var maxFps = 0f

        val windowManager by lazy { activity.getSystemService(WINDOW_SERVICE) as WindowManager }

        // ENDLESS: Indian grouping 12,50,000 (ICU supports the lakh/crore pattern)
        val formatter = android.icu.text.DecimalFormat("#,##,##0.###", android.icu.text.DecimalFormatSymbols(java.util.Locale("en", "IN")))

        const val INVALID_PLAYER_ID = 65535

        val soundPool = SoundPool.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()

        @JvmStatic
        val clickAnim by lazy { AnimationUtils.loadAnimation(activity, R.anim.button_click) }

        // func
        external fun sendCommand(command: String?)
        external fun playUrlSound(url: String?)
        external fun gameFilesChecked(ok: Boolean)

        fun deInflatedViewStud(inflated: View?, id: Int, layout: Int) {
            activity.runOnUiThread {
                if (inflated == null) {
                    return@runOnUiThread
                }
                val parentContainer = inflated.parent as ViewGroup ?: return@runOnUiThread
                val index = parentContainer.indexOfChild(inflated)
                if (index == -1) {
                    return@runOnUiThread
                }
                parentContainer.removeViewAt(index)
                val viewStub = ViewStub(activity)
                viewStub.layoutResource = layout
                viewStub.id = id
                parentContainer.addView(viewStub, index)
            }
        }

        @JvmStatic
        private fun requestGameFilesCheck() {
            Thread {
                // ENDLESS: an exception here (unreadable file, missing list) used to kill the whole game
                val ok = try { isGameCacheValid(activity) } catch (e: Throwable) { e.printStackTrace(); true }
                activity.runOnUiThread {
                    try { gameFilesChecked(ok) } catch (e: Throwable) { e.printStackTrace() }
                }
            }.start()
        }

        @JvmStatic
        fun isGameCacheValid(activity: Activity): Boolean {
            return getInvalidFilesList(activity).isEmpty()
        }

        @JvmStatic
        private fun getSignature(): String {
            var apkSignature: String? = null
            try {
                val packageInfo = activity.packageManager.getPackageInfo(
                    activity.packageName,
                    PackageManager.GET_SIGNATURES
                )
                for (signature in packageInfo.signatures!!) {
                    val md = MessageDigest.getInstance("SHA")
                    md.update(signature.toByteArray())
                    apkSignature = Base64.encodeToString(md.digest(), Base64.DEFAULT)
                }
            } catch (ignored: Exception) {
            }
            return apkSignature.toString()
        }

        val isTablet: Boolean
            get() = activity.resources.getBoolean(R.bool.is_tablet)
    }

    fun showClientSettings() {
        runOnUiThread {
            if (mDialogClientSettings != null) {
                mDialogClientSettings = null
            }
            mDialogClientSettings = DialogClientSettings()
            mDialogClientSettings?.show(supportFragmentManager, "test")
        }
    }
}
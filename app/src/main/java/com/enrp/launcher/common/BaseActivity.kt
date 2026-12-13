package com.enrp.launcher.common

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.LayoutInflater
import androidx.appcompat.app.AppCompatActivity
import androidx.viewbinding.ViewBinding
import com.enrp.launcher.utils.SystemUtils
import com.enrp.launcher.endless.LauncherMusic
import com.enrp.game.R

abstract class BaseActivity<T : ViewBinding>(
    private val bindingInflater: (LayoutInflater) -> T,
    private var enableBackNavigation: Boolean = false
) : AppCompatActivity() {

    private var _binding: T? = null
    protected val binding: T
        get() = _binding ?: throw IllegalStateException("Binding not initialized")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)   // ENDLESS: AppCompat must be created before setContentView
        com.enrp.launcher.utils.CrashLogger.install(this)   // ENRP: Java crashes -> java_crash.txt (Settings -> Download log)
        _binding = bindingInflater.invoke(layoutInflater)
        setContentView(binding.root)

        // ENDLESS: Android 16 (target 36) no longer calls onBackPressed() - use the back dispatcher
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = onBack()
        })

        try {
            SystemUtils.hideSystemUI(window)
            window.addFlags(128) 
        } catch (e: Exception) {
            e.printStackTrace()
        }

        window.decorView.post {
            onViewCreated()
        }

        LauncherMusic.start(this)   // ENDLESS: launcher music (res/raw/launcher_music)
        // ENDLESS: Fluent 3D emoji on every launcher screen
        com.enrp.game.gui.endless.Emoji.install(this)
    }

    protected open fun onViewCreated() {
        // famozik
    }

    inline fun <reified A : Activity> replaceActivity(
        targetActivity: Class<A>,
        extras: Bundle? = null
    ) {
        try {
            val intent = Intent(this, targetActivity)
            extras?.let { intent.putExtras(it) }
            startActivity(intent)
            overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    /** Back button / back gesture. Screens can override it (default: close the screen if allowed). */
    protected open fun onBack() {
        if (enableBackNavigation) {
            finish()
            overridePendingTransition(R.anim.fade_in, R.anim.fade_out)
        }
    }

    // ENRP FIX: _binding is NOT cleared in onDestroy any more. A network call that finished after the screen
    // was closed (e.g. back pressed while characters were loading) touched `binding` and crashed with
    // "Binding not initialized". The binding lives exactly as long as the activity, so nothing leaks.
}

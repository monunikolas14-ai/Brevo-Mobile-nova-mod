package com.enrp.launcher.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.view.Window
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

object SystemUtils {

    fun hideSystemUI(window: Window) {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.hide(WindowInsetsCompat.Type.systemBars())
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
    }

    fun openWebPage(context: Context, url: String) {
        // ENRP FIX: ActivityNotFoundException when no browser is installed / enabled
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            android.widget.Toast.makeText(context, "No app found to open this link.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
}
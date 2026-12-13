package com.enrp.launcher.endless

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.text.SpannableString
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.ScrollView
import android.widget.TextView

/** EULA / Privacy Policy / Server Rules shipped inside the APK (assets/endless/eula.txt, privacy.txt, rules.txt). */
object EndlessDocs {

    const val EULA = "eula.txt"
    const val PRIVACY = "privacy.txt"
    const val RULES = "rules.txt"
    const val LICENSES = "licenses.txt"   // ENDLESS: Font Awesome (CC BY 4.0) + OFL font credits

    fun read(context: Context, file: String): String = try {
        context.assets.open("${EndlessConfig.ASSET_DIR}/$file").bufferedReader(Charsets.UTF_8).use { it.readText() }
    } catch (e: Exception) {
        "This document is not available yet."
    }

    /** ENDLESS: dark document viewer (title, scrolling text, OK) */
    fun show(activity: Activity, title: String, file: String) {
        if (activity.isFinishing || activity.isDestroyed) return
        val R = com.enrp.launcher.ui.Ui
        R.init(activity)
        val d = android.app.Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen)
        val dim = android.widget.FrameLayout(activity).apply { setBackgroundColor(Color.parseColor("#C005040A")) }
        val (card, col) = R.accentCard(activity)
        col.setPadding(R.u(20f), R.u(16f), R.u(20f), R.u(14f))
        col.addView(R.heading(activity, title.uppercase(), 18f))
        val text = R.text(activity, read(activity, file), 12f, Color.parseColor("#D9FFFFFF")).apply {
            setLineSpacing(0f, 1.3f); setTextIsSelectable(true)
        }
        val sv = ScrollView(activity).apply { addView(text); isVerticalScrollBarEnabled = true }
        val screenH = activity.resources.displayMetrics.heightPixels
        col.addView(sv, android.widget.LinearLayout.LayoutParams(R.MATCH, (screenH * 0.58f).toInt()).apply { topMargin = R.u(10f) })
        col.addView(R.primary(activity, "OK", 13f) { d.dismiss() }, android.widget.LinearLayout.LayoutParams(R.MATCH, R.u(40f)).apply { topMargin = R.u(12f) })
        dim.addView(card, android.widget.FrameLayout.LayoutParams(minOf(R.u(520f), activity.resources.displayMetrics.widthPixels - R.u(30f)),
            R.WRAP, android.view.Gravity.CENTER))
        dim.setOnClickListener { d.dismiss() }
        card.isClickable = true
        d.setContentView(dim)
        d.window?.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Color.TRANSPARENT))
        d.window?.setLayout(android.view.WindowManager.LayoutParams.MATCH_PARENT, android.view.WindowManager.LayoutParams.MATCH_PARENT)
        d.window?.let { w -> try { com.enrp.launcher.utils.SystemUtils.hideSystemUI(w) } catch (_: Exception) {} }
        d.show()
    }

    /** "prefix" + tappable "link" that opens the built-in document. */
    fun linkify(view: TextView, prefix: String, link: String, title: String, file: String, activity: Activity) {
        val s = SpannableString(prefix + link)
        val start = prefix.length
        s.setSpan(object : ClickableSpan() {
            override fun onClick(widget: View) = show(activity, title, file)
        }, start, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        s.setSpan(ForegroundColorSpan(Color.parseColor("#3CC8F0")), start, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        view.text = s
        view.movementMethod = LinkMovementMethod.getInstance()
        view.highlightColor = Color.TRANSPARENT
    }
}

package com.enrp.launcher.endless

import android.app.Activity
import android.app.Dialog
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.text.Html
import android.text.method.LinkMovementMethod
import android.util.Patterns
import android.view.View
import android.view.WindowManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import androidx.lifecycle.LifecycleCoroutineScope
import com.enrp.game.R
import com.enrp.launcher.utils.SystemUtils
import kotlinx.coroutines.launch

object EndlessDialogs {

    private fun fullScreenDialog(activity: Activity, layout: Int, cancelable: Boolean): Dialog =
        Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen).apply {
            setContentView(layout)
            setCancelable(cancelable)
            window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
            window?.let { w -> try { SystemUtils.hideSystemUI(w) } catch (_: Exception) {} }
            window?.decorView?.let { com.enrp.game.gui.endless.Emoji.installView(it) } // ENDLESS: Fluent 3D emoji
        }

    /** First start: EULA + Privacy Policy. Continue is enabled only when both are ticked. */
    fun showPrivacy(activity: Activity, onAccepted: () -> Unit) {
        val d = fullScreenDialog(activity, R.layout.endless_dialog_privacy, false)
        val eula = d.findViewById<CheckBox>(R.id.check_eula)
        val privacy = d.findViewById<CheckBox>(R.id.check_privacy)
        val cont = d.findViewById<TextView>(R.id.btn_continue)

        EndlessDocs.linkify(d.findViewById(R.id.text_eula), "I accept ", "End User License Agreement (EULA)",
            "EULA", EndlessDocs.EULA, activity)
        EndlessDocs.linkify(d.findViewById(R.id.text_privacy), "I accept ", "Privacy Policy",
            "Privacy Policy", EndlessDocs.PRIVACY, activity)
        val update = { cont.isEnabled = eula.isChecked && privacy.isChecked; cont.isClickable = cont.isEnabled }
        eula.setOnCheckedChangeListener { _, _ -> update() }
        privacy.setOnCheckedChangeListener { _, _ -> update() }
        update()

        cont.setOnClickListener {
            if (!cont.isEnabled) return@setOnClickListener
            d.dismiss(); onAccepted()
        }
        d.findViewById<View>(R.id.btn_exit).setOnClickListener { d.dismiss(); activity.finishAffinity() }
        d.show()
    }

    /** VK / Google / Telegram / Recover: not available – tells the player to use e-mail. */
    fun showProviderUnavailable(activity: Activity, provider: String) {
        showError(
            activity,
            "$provider AUTHORIZATION ERROR",
            "$provider sign-in is not available right now.\nPlease use EMAIL to enter your account."
        )
    }

    fun showError(activity: Activity, title: String, message: String, onClose: (() -> Unit)? = null) {
        if (activity.isFinishing || activity.isDestroyed) return
        val d = fullScreenDialog(activity, R.layout.endless_dialog_error, true)
        if (onClose != null) d.setOnDismissListener { onClose() }
        d.findViewById<TextView>(R.id.err_title).text = title
        d.findViewById<TextView>(R.id.err_message).text = message
        val tgSet = EndlessConfig.TELEGRAM_URL.isNotBlank() && !EndlessConfig.TELEGRAM_URL.contains("YOUR")   // ENDLESS: hide unset link
        d.findViewById<TextView>(R.id.err_link).apply {
            if (tgSet) {
                text = Html.fromHtml("More details: <a href=\"${EndlessConfig.TELEGRAM_URL}\">${EndlessConfig.TELEGRAM_URL}</a>", Html.FROM_HTML_MODE_LEGACY)
                movementMethod = LinkMovementMethod.getInstance()
            } else visibility = View.GONE
        }
        d.findViewById<View>(R.id.err_close).setOnClickListener { d.dismiss() }
        d.findViewById<View>(R.id.err_telegram).apply {
            if (tgSet) setOnClickListener { d.dismiss(); SystemUtils.openWebPage(activity, EndlessConfig.TELEGRAM_URL) }
            else visibility = View.GONE
        }
        d.show()
    }

    /** The only working sign-in: e-mail + password (checked directly in MySQL). */
    fun showEmailAuth(activity: Activity, scope: LifecycleCoroutineScope, session: Session, onLoggedIn: () -> Unit) {
        val d = fullScreenDialog(activity, R.layout.endless_dialog_email, true)
        val email = d.findViewById<EditText>(R.id.email_input)
        val pass = d.findViewById<EditText>(R.id.password_input)
        val error = d.findViewById<TextView>(R.id.email_error)
        val progress = d.findViewById<ProgressBar>(R.id.email_progress)
        val loginBtn = d.findViewById<View>(R.id.email_login)
        val regBtn = d.findViewById<View>(R.id.email_register)
        session.email?.let { email.setText(it) }

        fun showError(msg: String) { error.text = msg; error.visibility = View.VISIBLE }

        fun submit(register: Boolean) {
            val e = email.text.toString().trim().lowercase()
            val p = pass.text.toString()
            if (!Patterns.EMAIL_ADDRESS.matcher(e).matches()) return showError("Enter a valid e-mail address.")
            if (p.length < 6) return showError("Password must be at least 6 characters.")
            error.visibility = View.GONE
            progress.visibility = View.VISIBLE
            loginBtn.isEnabled = false; regBtn.isEnabled = false
            scope.launch {
                try {
                    val token = if (register) EndlessApi.register(e, p) else EndlessApi.login(e, p)
                    session.token = token
                    session.email = e
                    d.dismiss()
                    onLoggedIn()
                } catch (ex: Exception) {
                    showError(ex.message ?: "Something went wrong.")
                } finally {
                    progress.visibility = View.GONE
                    loginBtn.isEnabled = true; regBtn.isEnabled = true
                }
            }
        }
        loginBtn.setOnClickListener { submit(false) }
        regBtn.setOnClickListener { submit(true) }
        d.findViewById<View>(R.id.email_close).setOnClickListener { d.dismiss() }
        d.show()
    }
}

/** "Update available" panel (same look as the error panel). */
fun EndlessDialogs.showUpdateAvailable(activity: Activity, sizeText: String, onDownload: () -> Unit, onLater: () -> Unit) {
    val d = Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen).apply {
        setContentView(R.layout.endless_dialog_error)
        setCancelable(false)
        window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window?.let { w -> try { SystemUtils.hideSystemUI(w) } catch (_: Exception) {} }
    }
    d.findViewById<TextView>(R.id.err_icon).text = ""
    d.findViewById<TextView>(R.id.err_title).text = "UPDATE AVAILABLE"
    d.findViewById<TextView>(R.id.err_message).text = "A new game update is ready.\nDownload size: $sizeText"
    d.findViewById<TextView>(R.id.err_link).visibility = View.GONE
    d.findViewById<TextView>(R.id.err_close).apply { text = "DOWNLOAD"; setOnClickListener { d.dismiss(); onDownload() } }
    d.findViewById<TextView>(R.id.err_telegram).apply { text = "LATER"; setOnClickListener { d.dismiss(); onLater() } }
    d.show()
}

/** ENDLESS: error panel with TRY AGAIN + CLOSE (same look as the error panel). */
fun EndlessDialogs.showRetry(activity: Activity, title: String, message: String, onRetry: () -> Unit, onClose: () -> Unit) {
    if (activity.isFinishing || activity.isDestroyed) return
    val d = Dialog(activity, android.R.style.Theme_Translucent_NoTitleBar_Fullscreen).apply {
        setContentView(R.layout.endless_dialog_error)
        setCancelable(false)
        window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        window?.let { w -> try { SystemUtils.hideSystemUI(w) } catch (_: Exception) {} }
    }
    d.findViewById<TextView>(R.id.err_title).text = title
    d.findViewById<TextView>(R.id.err_message).text = message
    d.findViewById<TextView>(R.id.err_link).visibility = View.GONE
    d.findViewById<TextView>(R.id.err_close).apply { text = "TRY AGAIN"; setOnClickListener { d.dismiss(); onRetry() } }
    d.findViewById<TextView>(R.id.err_telegram).apply { visibility = View.VISIBLE; text = "CLOSE"; setOnClickListener { d.dismiss(); onClose() } }
    d.show()
}

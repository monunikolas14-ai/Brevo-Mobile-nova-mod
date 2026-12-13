package com.enrp.game.gui

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.viewbinding.ViewBinding
import com.enrp.game.NewUiList
import com.enrp.game.UiPanel
import com.enrp.game.R
import com.enrp.game.core.Samp.Companion.activity
import kotlin.reflect.KClass


abstract class NativeGui<T : ViewBinding>(private var bindingClass: KClass<T>) : UiPanel {

    private val rootView by lazy { activity.findViewById<FrameLayout>(R.id.ui_layout) }
    private val inflater by lazy { LayoutInflater.from(activity) }

    protected val binding: T by lazy {
        val inflateMethod = bindingClass.java.getMethod("inflate", LayoutInflater::class.java, ViewGroup::class.java, Boolean::class.java)
        inflateMethod.invoke(null, inflater, rootView, false) as T
    }
    private val viewToAdd by lazy { binding.root }

    private val uiId by lazy { NewUiList.getUiId(this) }

    /** ENDLESS: false when the layout could not be built; subclasses must not touch [binding] then */
    @Volatile
    protected var isUiReady = false
        private set

    init {
        activity.runOnUiThread {
            // ENDLESS: an exception on the UI thread kills the whole game. A broken screen must not.
            try {
                (viewToAdd.parent as? ViewGroup)?.removeView(viewToAdd)
                rootView.addView(viewToAdd)
                isUiReady = true
            } catch (e: Throwable) {
                e.printStackTrace()
                println("NativeGui: ${javaClass.simpleName} could not be shown: $e")
            }
        }
    }

    /** run [block] on the UI thread; any exception is logged instead of crashing the game */
    protected fun safeUi(block: () -> Unit) {
        activity.runOnUiThread {
            if (!isUiReady) return@runOnUiThread
            try {
                block()
            } catch (e: Throwable) {
                e.printStackTrace()
                println("NativeGui: ${javaClass.simpleName} UI error: $e")
            }
        }
    }

    override fun destroy() {
        activity.runOnUiThread {
            try {
                if (isUiReady) rootView.removeView(viewToAdd)
            } catch (e: Throwable) {
                e.printStackTrace()
            }
            isUiReady = false

            // screens that are not in NewUiList (id -999) have nothing to report to the server
            try {
                val id = uiId
                if (id != -999) sendPacket(NewUiList.ACTION_ONCLOSED, "")
            } catch (e: Throwable) {
                e.printStackTrace()
            }
        }
    }

    abstract override fun receivePacket(actionId: Int, json: String)

    fun sendPacket(actionId: Int, json: String = "") {
        nativeSendPacket(uiId, actionId, json)
    }

    override fun toggle(show: Boolean) {
        activity.runOnUiThread {
            if (!isUiReady) return@runOnUiThread
            if(show)
                viewToAdd.visibility = View.VISIBLE
            else
                viewToAdd.visibility = View.GONE
        }
    }

    companion object {
        external fun nativeSendPacket(uiId: Int, actionId: Int, data: String)
    }
}

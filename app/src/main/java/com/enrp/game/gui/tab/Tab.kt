package com.enrp.game.gui.tab

import android.content.Context
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import com.enrp.game.core.Samp.Companion.activity
import com.enrp.game.gui.NativeGui
import com.enrp.game.gui.util.LinearLayoutManagerWrapper
import com.enrp.game.databinding.TabBinding

class Tab : NativeGui<TabBinding>(TabBinding::class) {

    private external fun nativeDeleteCppObj()

    private val mTabAdapter: TabAdapter = TabAdapter()

    init {
        activity.runOnUiThread {
            binding.clearSearchButton.setOnClickListener {
                clearEditText()
            }

            binding.goSearchButton.setOnClickListener {
                clearEditText()
            }

            binding.recycle.layoutManager = LinearLayoutManagerWrapper(activity)
            binding.recycle.adapter = mTabAdapter

            binding.searchInput.setText("")
            setVisibleIconInSearchView("")

            binding.closeButton.setOnClickListener {
                destroy()
            }

            binding.searchInput.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(charSequence: CharSequence, i: Int, i1: Int, i2: Int) {}
                override fun onTextChanged(charSequence: CharSequence, i: Int, i1: Int, i2: Int) {}
                override fun afterTextChanged(editable: Editable) {
                    mTabAdapter.updateSearch(editable.toString())
                    setVisibleIconInSearchView(editable.toString())
                }
            })
        }
    }

    private fun clearEditText() {
        binding.searchInput.setText("")
        setVisibleIconInSearchView("")
    }

    override fun destroy() {
        super.destroy()

        activity.runOnUiThread {
            (activity.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(binding.searchInput.windowToken, 0)
            nativeDeleteCppObj()
        }
    }

    override fun receivePacket(actionId: Int, data: String) {
        // ENDLESS: was TODO() -> threw NotImplementedError and crashed the game when the server sent a packet here
    }

    fun setStat(id: Int, color: Int, name: String?, score: Int, ping: Int) {
        activity.runOnUiThread {
            mTabAdapter.addItem(PlayerData(id, color, name, score, ping))
        }
    }

    fun setVisibleIconInSearchView(str: String) {
        activity.runOnUiThread {
            if (str.isEmpty()) {
                binding.goSearchButton.visibility = View.VISIBLE
                binding.clearSearchButton.visibility = View.INVISIBLE
                return@runOnUiThread
            }
            binding.goSearchButton.visibility = View.INVISIBLE
            binding.clearSearchButton.visibility = View.VISIBLE
        }
    }
}
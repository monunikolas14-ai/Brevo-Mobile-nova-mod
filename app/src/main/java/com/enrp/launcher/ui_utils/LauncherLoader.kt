package com.enrp.launcher.ui_utils

import android.content.Context
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import com.enrp.game.databinding.LauncherLoaderBinding
import com.enrp.launcher.common.EasyAnimation.animateVisible
import com.endless.launcher.ui_utils.Elevation
import eightbitlab.com.blurview.RenderScriptBlur

class LauncherLoader(
    private val context: Context,
    private val rootView: ViewGroup,
    private val title: String
) {

    private val binding: LauncherLoaderBinding

    init {
        binding = LauncherLoaderBinding.inflate(LayoutInflater.from(rootView.context))

        rootView.addView(binding.root, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        binding.root.elevation = Elevation.findMaxElevation(rootView) + 1
        binding.title.text = title

        binding.launcherLoadFragment.animateVisible(true)

        val decorView = (context as AppCompatActivity).window.decorView
        binding.blur.setupWith(rootView, RenderScriptBlur(context))
            .setFrameClearDrawable(decorView.background)
            .setBlurRadius(20f)
    }

    fun setTitle(title: String) {
        binding.title.text = title
    }

    fun destroyLoader() {
        binding.launcherLoadFragment.animateVisible(
            isVisible = false,
            withEndAction = {
                rootView.removeView(binding.launcherLoadFragment)
            }
        )
    }
}
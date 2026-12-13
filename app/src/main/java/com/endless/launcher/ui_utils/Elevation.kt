package com.endless.launcher.ui_utils

import android.view.ViewGroup

object Elevation {

    fun findMaxElevation(viewGroup: ViewGroup): Float {
        var maxElevation = 0f
        for (i in 0 until viewGroup.childCount) {
            val child = viewGroup.getChildAt(i)
            if (child.elevation > maxElevation) {
                maxElevation = child.elevation
            }
        }
        return maxElevation
    }
}
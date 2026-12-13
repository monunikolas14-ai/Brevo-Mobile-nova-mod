package com.enrp.launcher.endless

import android.net.Uri
import android.view.Gravity
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.VideoView

/**
 * Puts the animated background into [container].
 * Uses res/raw/endless_bg.mp4 (or endless_bg_purple.mp4 for palette 1) when present,
 * otherwise the ENDLESS picture as a live, never-cropped background ([LiveImageView]).
 */
object LiveBackground {
    fun attach(container: FrameLayout, palette: Int = 0) {
        container.removeAllViews()
        val ctx = container.context
        val name = if (palette == 1) "endless_bg_purple" else "endless_bg"
        val rawId = ctx.resources.getIdentifier(name, "raw", ctx.packageName)
        if (rawId != 0) {
            val video = VideoView(ctx)
            video.setVideoURI(Uri.parse("android.resource://${ctx.packageName}/$rawId"))
            video.setOnPreparedListener { mp -> mp.isLooping = true; mp.setVolume(0f, 0f); video.start() }
            container.addView(video, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER))
        } else {
            // ENDLESS premium: the same key art as the launcher screens (loading screen)
            com.enrp.launcher.ui.Ui.init(ctx)
            val art = try { LiveImageView(ctx) } catch (e: Throwable) { null }
            container.addView(art ?: com.enrp.launcher.ui.CitySkyline(ctx, sun = false),
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        }
    }
}

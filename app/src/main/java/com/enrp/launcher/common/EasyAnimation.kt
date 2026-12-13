package com.enrp.launcher.common

import android.R
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.animation.Animation
import android.view.animation.ScaleAnimation

object EasyAnimation {

    fun View.animateVisible(
        isVisible: Boolean,
        withStartAction: (() -> Unit)? = null,
        withEndAction: (() -> Unit)? = null,
        duration: Long = 300
    ) {
        alpha = if (isVisible) 0.0f else 1.0f
        animate()
            .withStartAction { withStartAction?.invoke() }
            .alpha(if (isVisible) 1.0f else 0.0f)
            .setDuration(duration)
            .withEndAction { withEndAction?.invoke() }
            .start()
    }

    fun View.addRippleEffect(
        rippleColor: Int = Color.parseColor("#FFFFFF"),
        rippleDuration: Long = 150,
        onClick: (() -> Unit)? = null
    ) {
        setOnClickListener {
            val rippleDrawable = RippleDrawable(ColorStateList.valueOf(rippleColor), background, null)
            background = rippleDrawable
            rippleDrawable.setState(intArrayOf(R.attr.state_pressed, R.attr.state_enabled))
            Handler(Looper.getMainLooper()).postDelayed({
                rippleDrawable.setState(intArrayOf())
                onClick?.invoke()
            }, rippleDuration)
        }
    }

    fun View.animateClick(
        duration: Long = 100,
        onStart: (() -> Unit)? = null,
        onEnd: (() -> Unit)? = null
    ) {
        val scaleAnimation = ScaleAnimation(
            1.0f, 0.8f, 1.0f, 0.8f,
            Animation.RELATIVE_TO_SELF, 0.5f,
            Animation.RELATIVE_TO_SELF, 0.5f
        )
        scaleAnimation.duration = duration
        scaleAnimation.repeatCount = 1
        scaleAnimation.repeatMode = Animation.REVERSE
        scaleAnimation.setAnimationListener(object : Animation.AnimationListener {
            override fun onAnimationStart(animation: Animation) {
                onStart?.invoke()
            }
            override fun onAnimationEnd(animation: Animation) {
                onEnd?.invoke()
            }
            override fun onAnimationRepeat(animation: Animation) {}
        })
        setOnClickListener {
            it.startAnimation(scaleAnimation)
        }
    }
}

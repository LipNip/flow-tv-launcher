package com.flowtv.launcher.ui

import android.view.View
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce

/**
 * Apple tvOS-style spring physics using androidx DynamicAnimation.
 */
object Motion {
    fun springScale(
        view: View,
        targetScale: Float,
        targetTranslationY: Float = 0f,
        stiffness: Float = 420f,
        damping: Float = 0.72f
    ) {
        SpringAnimation(view, DynamicAnimation.SCALE_X, targetScale).apply {
            spring = SpringForce(targetScale).setStiffness(stiffness).setDampingRatio(damping)
            start()
        }
        SpringAnimation(view, DynamicAnimation.SCALE_Y, targetScale).apply {
            spring = SpringForce(targetScale).setStiffness(stiffness).setDampingRatio(damping)
            start()
        }
        SpringAnimation(view, DynamicAnimation.TRANSLATION_Y, targetTranslationY).apply {
            spring = SpringForce(targetTranslationY).setStiffness(stiffness).setDampingRatio(damping)
            start()
        }
    }

    fun springX(
        view: View,
        targetX: Float,
        stiffness: Float = 320f,
        damping: Float = 0.78f
    ) {
        SpringAnimation(view, DynamicAnimation.TRANSLATION_X, targetX).apply {
            spring = SpringForce(targetX).setStiffness(stiffness).setDampingRatio(damping)
            start()
        }
    }

    fun fadeInScale(view: View) {
        view.visibility = View.VISIBLE
        view.alpha = 0f
        view.scaleX = 0.96f
        view.scaleY = 0.96f
        view.animate()
            .alpha(1f)
            .scaleX(1f)
            .scaleY(1f)
            .setDuration(240L)
            .start()
    }

    fun fadeOutHide(view: View, onEnd: (() -> Unit)? = null) {
        view.animate()
            .alpha(0f)
            .scaleX(0.97f)
            .scaleY(0.97f)
            .setDuration(180L)
            .withEndAction {
                view.visibility = View.GONE
                onEnd?.invoke()
            }
            .start()
    }

    fun glideHeroContent(view: View) {
        view.animate().cancel()
        view.alpha = 0.72f
        view.translationY = 10f
        view.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(200L)
            .start()
    }
}

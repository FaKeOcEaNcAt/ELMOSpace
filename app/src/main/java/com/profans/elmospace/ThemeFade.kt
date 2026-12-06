package com.profans.elmospace

import android.animation.ValueAnimator
import android.app.Activity
import android.view.View
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import androidx.core.view.doOnPreDraw

internal class ThemeFade(private val activity: Activity) {
    private var cover: View? = null
    val isCovering get() = cover != null

    fun conceal(color: Int, onCovered: () -> Unit) {
        showCover(color, 0f).animate().alpha(1f)
            .setDuration(140L)
            .setInterpolator(AccelerateDecelerateInterpolator())
            .withEndAction(onCovered)
            .start()
    }

    fun showCover(color: Int, alpha: Float = 1f): View {
        clear()
        val container = activity.findViewById<FrameLayout>(android.R.id.content)
        return View(activity).apply {
            setBackgroundColor(color)
            this.alpha = alpha
            isClickable = true
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            container.addView(this, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            ))
        }.also { cover = it }
    }

    fun revealAfterLayout() {
        cover?.let { current ->
            current.doOnPreDraw { if (cover === current) reveal() }
        }
    }

    fun reveal() {
        cover?.animate()?.alpha(0f)
            ?.setDuration(220L)
            ?.setInterpolator(AccelerateDecelerateInterpolator())
            ?.withEndAction(::clear)
            ?.start()
    }

    fun clear() {
        val current = cover ?: return
        cover = null
        current.animate().withEndAction(null).cancel()
        (current.parent as? FrameLayout)?.removeView(current)
    }

    companion object {
        fun enabled(activity: Activity) = ValueAnimator.areAnimatorsEnabled() &&
            !DeviceUnlock.requiresUnlock(activity)
    }
}

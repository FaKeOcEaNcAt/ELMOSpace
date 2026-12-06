package com.profans.elmospace

import android.animation.ValueAnimator
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator

internal class PageNavigationMotion(private val surface: View) {
    private enum class Phase { IDLE, WAITING_ENTRY, ENTERING, EXITING, WAITING_RETURN }

    private var phase = Phase.IDLE
    private var target: ((String) -> Boolean)? = null
    private val timeout = Runnable { cancel() }
    val isEntering get() = phase == Phase.WAITING_ENTRY || phase == Phase.ENTERING
    val isExiting get() = phase == Phase.EXITING || phase == Phase.WAITING_RETURN

    fun prepareThreadEntry(matchesThread: (String) -> Boolean) {
        cancel()
        if (!canAnimate()) return
        target = matchesThread
        phase = Phase.WAITING_ENTRY
        surface.postDelayed(timeout, 6_000L)
    }

    fun expects(url: String): Boolean = target?.invoke(url) == true

    fun returnCommitted(url: String) {
        if (phase == Phase.WAITING_RETURN && expects(url)) cancel()
    }

    fun destinationDrawn(url: String) {
        if (!expects(url)) return
        when (phase) {
            Phase.WAITING_ENTRY -> {
                surface.removeCallbacks(timeout)
                phase = Phase.ENTERING
                surface.translationX = surface.width.toFloat()
                surface.animate().translationX(0f)
                    .setDuration(SLIDE_MS)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction(::cancel)
                    .start()
            }
            Phase.WAITING_RETURN -> cancel()
            else -> Unit
        }
    }

    fun exit(url: String, slide: Boolean, navigate: () -> Unit) {
        if (isExiting) return
        if (!canAnimate()) {
            cancel()
            navigate()
            return
        }
        stopAnimator()
        phase = Phase.EXITING
        target = { it != url }
        val animation = surface.animate()
        if (slide) animation.translationX(surface.width.toFloat()) else animation.alpha(0.74f)
        animation.setDuration(if (slide) SLIDE_MS else 175L)
            .setInterpolator(LinearInterpolator())
            .withEndAction {
                phase = Phase.WAITING_RETURN
                surface.postDelayed(timeout, 750L)
                navigate()
            }
            .start()
    }

    fun cancel() {
        stopAnimator()
        phase = Phase.IDLE
        target = null
        surface.translationX = 0f
        surface.alpha = 1f
    }

    private fun stopAnimator() {
        surface.removeCallbacks(timeout)
        surface.animate().withEndAction(null).cancel()
    }

    private fun canAnimate() = surface.isLaidOut && surface.width > 0 && ValueAnimator.areAnimatorsEnabled()

    private companion object {
        const val SLIDE_MS = 240L
    }
}

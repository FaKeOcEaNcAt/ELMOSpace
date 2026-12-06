package com.profans.elmospace

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PointF
import android.view.View
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import kotlin.math.hypot
import kotlin.math.max

internal class HomeNavigationMotion(
    private val host: ViewGroup, private val color: Int, private val fixedTop: () -> Int = { 0 }
) {
    private var overlay: Mask? = null
    private var animator: ValueAnimator? = null
    private var expectedUrl: String? = null
    private var deferredNavigation: (() -> Unit)? = null
    private var covered = false
    private var ready = false
    private var awaitingHandoff = false
    private val timeout = Runnable { finishCover() }
    private val followHostBounds = View.OnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
        overlay?.layout(0, 0, right - left, bottom - top)
    }

    val isRunning get() = overlay != null
    fun expects(url: String) = url == expectedUrl

    fun start(url: String?, singleFade: Boolean = false) {
        play(url, singleFade, radial = false, touch = null, holdForHandoff = false, navigate = null)
    }

    fun startDiffusion(
        url: String?, touch: PointF?, holdForHandoff: Boolean = false, navigate: (() -> Unit)? = null
    ) {
        play(url, singleFade = false, radial = true, touch = touch,
            holdForHandoff = holdForHandoff, navigate = navigate)
    }

    private fun play(
        url: String?, singleFade: Boolean, radial: Boolean, touch: PointF?,
        holdForHandoff: Boolean, navigate: (() -> Unit)?
    ) {
        cancel()
        if (!ValueAnimator.areAnimatorsEnabled() || !host.isLaidOut) {
            navigate?.invoke()
            return
        }
        expectedUrl = url
        deferredNavigation = navigate
        awaitingHandoff = holdForHandoff
        ready = url == null && !awaitingHandoff
        val offset = IntArray(2)
        if (touch != null) host.getLocationOnScreen(offset)
        val origin = touch?.let {
            PointF((it.x - offset[0]).coerceIn(0f, host.width.toFloat()),
                (it.y - offset[1]).coerceIn(0f, host.height.toFloat()))
        } ?: if (radial) PointF(host.width / 2f, host.height / 2f) else null
        val mask = Mask(host, color, origin, fixedTop())
        overlay = mask
        host.overlay.add(mask)
        host.addOnLayoutChangeListener(followHostBounds)
        mask.layout(0, 0, host.width, host.height)
        if (singleFade) {
            // Most shortcuts are Vue routes; never cover an already rendered page with a solid frame.
            mask.expansion = 1f
            mask.opacity = 0.26f
            mask.invalidate()
            host.invalidate()
            onCovered(mask)
            return
        }
        animate(if (radial) 215L else 115L, mask, { mask.expansion = it }) {
            onCovered(mask)
        }
    }

    private fun onCovered(mask: Mask) {
        covered = true
        val navigate = deferredNavigation
        deferredNavigation = null
        navigate?.invoke()
        if (overlay === mask && covered) {
            if (ready) finishCover() else host.postDelayed(timeout, 850L)
        }
    }

    fun destinationDrawn(url: String) {
        if (url != expectedUrl || awaitingHandoff) return
        ready = true
        if (covered) finishCover()
    }

    fun handoffCompletion(): () -> Unit {
        val mask = overlay
        return {
            if (mask != null && overlay === mask && awaitingHandoff) {
                awaitingHandoff = false
                ready = true
                if (covered) finishCover()
            }
        }
    }

    fun cancel() {
        deferredNavigation = null
        expectedUrl = null
        covered = false
        ready = false
        awaitingHandoff = false
        host.removeCallbacks(timeout)
        host.removeOnLayoutChangeListener(followHostBounds)
        val oldAnimator = animator
        animator = null
        oldAnimator?.cancel()
        overlay?.let { host.overlay.remove(it) }
        overlay = null
    }

    private fun finishCover() {
        val mask = overlay ?: return
        if (!covered) return
        covered = false
        host.removeCallbacks(timeout)
        val startOpacity = mask.opacity
        animate(175L, mask, { mask.opacity = startOpacity * (1f - it) }) { cancel() }
    }

    private fun animate(ms: Long, mask: Mask, update: (Float) -> Unit, finish: () -> Unit) {
        val animation = ValueAnimator.ofFloat(0f, 1f)
        animator = animation
        animation.duration = ms
        animation.interpolator = DecelerateInterpolator()
        animation.addUpdateListener {
            update(it.animatedValue as Float)
            mask.invalidate()
            host.invalidate()
        }
        animation.addListener(object : android.animation.AnimatorListenerAdapter() {
            override fun onAnimationEnd(ended: android.animation.Animator) {
                if (animator !== ended) return
                animator = null
                finish()
            }
        })
        animation.start()
    }

    private class Mask(host: View, color: Int, private val origin: PointF?, private val fixedTop: Int) : View(host.context) {
        var expansion = 0f
        var opacity = 1f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

        override fun onDraw(canvas: Canvas) {
            canvas.save()
            canvas.clipRect(0, fixedTop, width, height)
            paint.alpha = (opacity * (if (origin == null) expansion else 1f) * 255f).toInt()
            if (origin != null) {
                val radius = hypot(max(origin.x, width - origin.x), max(origin.y, height - origin.y))
                canvas.drawCircle(origin.x, origin.y, radius * expansion, paint)
            } else {
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            }
            canvas.restore()
        }
    }
}

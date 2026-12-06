package com.profans.elmospace

import android.animation.ValueAnimator
import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.DecelerateInterpolator
import android.webkit.WebView
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import kotlin.math.max
import kotlin.math.roundToInt

internal class HomePullRefreshLayout(context: Context, attrs: AttributeSet) : FrameLayout(context, attrs) {
    var fixedHeaderHeight: Int = 0
    var canRefresh: () -> Boolean = { false }
    var onRefresh: () -> Unit = {}
    private lateinit var page: WebView
    private val gesture = HomePullGesture(ViewConfiguration.get(context).scaledTouchSlop.toFloat())
    private var ownsTouchStream = false
    private var settleAnimator: ValueAnimator? = null
    private val threshold get() = max(dp(60), hint.height + dp(16)).toFloat()

    private val hint = TextView(context).apply {
        setText(R.string.home_pull_to_refresh)
        setTextColor(ContextCompat.getColor(context, R.color.error_text))
        textSize = 14f
        gravity = Gravity.CENTER
        setPadding(dp(12), 0, dp(12), 0)
        visibility = View.INVISIBLE
    }

    override fun onFinishInflate() {
        super.onFinishInflate()
        page = findViewById(R.id.webView)
        setBackgroundResource(R.color.app_background)
        addView(hint, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.TOP))
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                ownsTouchStream = false
                cancelPull()
                gesture.begin(event.x, event.y, canStartPull())
            }
            MotionEvent.ACTION_MOVE -> {
                if (!gesture.isTracking) return ownsTouchStream || super.dispatchTouchEvent(event)
                if (event.pointerCount == 1 && canRefresh()) {
                    val distance = gesture.move(
                        event.x, event.y, ownsTouchStream || !page.canScrollVertically(-1)
                    )
                    if (distance != null) {
                        if (!ownsTouchStream) {
                            ownsTouchStream = true
                            cancelPageTouches(event)
                        }
                        val message = if (distance >= threshold) R.string.home_release_to_refresh
                            else R.string.home_pull_to_refresh
                        if (hint.text != context.getText(message)) hint.setText(message)
                        showOffset(distance.coerceAtMost(threshold + dp(24)))
                    }
                } else if (ownsTouchStream) {
                    cancelPull()
                } else {
                    gesture.cancel()
                }
                if (ownsTouchStream) return true
            }
            MotionEvent.ACTION_POINTER_DOWN -> {
                gesture.cancel()
                if (ownsTouchStream) {
                    settle()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                if (ownsTouchStream) {
                    val refresh = event.actionMasked == MotionEvent.ACTION_UP && canRefresh() &&
                        gesture.release(event.y, threshold)
                    ownsTouchStream = false
                    gesture.cancel()
                    settle()
                    if (refresh) onRefresh()
                    return true
                }
                gesture.cancel()
            }
        }
        return super.dispatchTouchEvent(event)
    }

    fun cancelPull() {
        gesture.cancel()
        stopSettling()
        showOffset(0f)
    }

    private fun canStartPull() = canRefresh() && !page.canScrollVertically(-1)

    private fun cancelPageTouches(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event)
        try {
            cancel.action = MotionEvent.ACTION_CANCEL
            super.dispatchTouchEvent(cancel)
        } finally {
            cancel.recycle()
        }
    }

    private fun settle() {
        stopSettling()
        val distance = page.translationY
        if (distance <= 0f || !ValueAnimator.areAnimatorsEnabled()) {
            showOffset(0f)
            return
        }
        settleAnimator = ValueAnimator.ofFloat(distance, 0f).apply {
            duration = 180L
            interpolator = DecelerateInterpolator()
            addUpdateListener { showOffset(it.animatedValue as Float) }
            start()
        }
    }

    private fun stopSettling() {
        settleAnimator?.cancel()
        settleAnimator = null
    }

    private fun showOffset(offset: Float) {
        page.translationY = offset
        // Center the entire label in the gap; never paint it over the WebView.
        hint.visibility = if (offset >= hint.height + dp(8)) View.VISIBLE else View.INVISIBLE
        hint.translationY = fixedHeaderHeight + (offset - hint.height) / 2
    }

    override fun onDetachedFromWindow() {
        cancelPull()
        super.onDetachedFromWindow()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}

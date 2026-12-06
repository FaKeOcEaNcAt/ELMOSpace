package com.profans.elmospace

import android.app.Activity
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt

internal class CommunityNotificationBanner(
    private val activity: Activity,
    private val onOpen: (CommunityMessageType) -> Unit
) {
    private val pending = linkedMapOf<CommunityMessageType, Int>()
    private val main = Handler(Looper.getMainLooper())
    private val advance = Runnable { removeCurrent(); showNext() }
    private var current: View? = null

    fun enqueue(type: CommunityMessageType, count: Int) {
        pending[type] = (pending[type] ?: 0) + count
        if (current == null) showNext()
    }

    fun clear() {
        pending.clear()
        main.removeCallbacks(advance)
        removeCurrent()
    }

    private fun showNext() {
        val (type, count) = pending.entries.firstOrNull()?.toPair() ?: return
        pending.remove(type)
        val host = activity.findViewById<FrameLayout>(android.R.id.content)
        val insets = ViewCompat.getRootWindowInsets(host)
            ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val width = minOf(dp(420), (host.width - (insets?.left ?: 0) - (insets?.right ?: 0) - dp(24))
            .coerceAtLeast(dp(120)))
        val banner = TextView(activity).apply {
            text = activity.resources.getQuantityString(type.summaryRes, count, count)
            setTextColor(activity.getColor(R.color.error_text))
            textSize = 15f
            gravity = Gravity.CENTER_VERTICAL
            minHeight = dp(52)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(activity.getColor(R.color.settings_card))
                setStroke(dp(1), AppAccentColor.color(activity))
            }
            elevation = dp(10).toFloat()
            isFocusable = true
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setOnClickListener { clear(); onOpen(type) }
        }
        host.addView(banner, FrameLayout.LayoutParams(width, -2, Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = (insets?.top ?: 0) + dp(8)
        })
        current = banner
        main.postDelayed(advance, 5_000L)
    }

    private fun removeCurrent() {
        val banner = current ?: return
        (banner.parent as? FrameLayout)?.removeView(banner)
        current = null
    }

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).roundToInt()
}

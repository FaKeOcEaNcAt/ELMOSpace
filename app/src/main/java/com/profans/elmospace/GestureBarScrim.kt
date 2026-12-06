package com.profans.elmospace

import android.app.Activity
import android.graphics.Canvas
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.FrameLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.doOnAttach

internal class GestureBarScrim private constructor(private val activity: Activity) : View(activity) {
    private val gradient = GradientDrawable(
        GradientDrawable.Orientation.TOP_BOTTOM,
        if (AppTheme.isDarkMode(activity)) intArrayOf(0x000C1014, 0x440C1014, 0xDC0C1014.toInt())
        else intArrayOf(0x00EFEAE1, 0x44EFEAE1, 0xDCEFEAE1.toInt())
    )
    private val position = IntArray(2)
    private var gestureHeight = 0

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            updateInsets(insets)
            insets
        }
        doOnAttach {
            ViewCompat.getRootWindowInsets(it)?.let(::updateInsets)
            ViewCompat.requestApplyInsets(it)
        }
    }

    private fun updateInsets(insets: WindowInsetsCompat) {
        val nav = insets.getInsets(WindowInsetsCompat.Type.navigationBars())
        val tappable = insets.getInsets(WindowInsetsCompat.Type.tappableElement())
        val nextHeight = if (tappable.bottom == 0 && !insets.isVisible(WindowInsetsCompat.Type.ime())) {
            nav.bottom
        } else 0
        if (nextHeight != gestureHeight) {
            gestureHeight = nextHeight
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        if (gestureHeight == 0) return
        getLocationInWindow(position)
        val bottom = activity.window.decorView.height - position[1]
        val top = bottom - gestureHeight * 2
        if (top >= height || bottom <= 0) return
        // Extend the gradient upward while keeping its base aligned to the navigation inset.
        gradient.setBounds(0, top, width, bottom)
        gradient.draw(canvas)
    }

    companion object {
        fun attach(activity: Activity) {
            val content = activity.findViewById<FrameLayout>(android.R.id.content) ?: return
            content.addView(GestureBarScrim(activity), FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            ))
        }
    }
}

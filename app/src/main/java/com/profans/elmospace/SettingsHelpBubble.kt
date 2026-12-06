package com.profans.elmospace

import android.animation.ValueAnimator
import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import kotlin.math.roundToInt

internal class SettingsHelpBubble(private val activity: Activity) {
    private var overlay: FrameLayout? = null
    private var bubble: FrameLayout? = null
    private var closing = false

    fun bind(row: ViewGroup, message: CharSequence) {
        val title = firstLabel(row) ?: return
        val parent = title.parent as? ViewGroup ?: return
        val position = parent.indexOfChild(title)
        val rowParams = title.layoutParams
        row.layoutParams = row.layoutParams.apply { height = ViewGroup.LayoutParams.WRAP_CONTENT }
        row.minimumHeight = maxOf(row.minimumHeight, dp(56))
        parent.removeView(title)
        val holder = FrameLayout(activity)
        val line = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(title, LinearLayout.LayoutParams(-2, -2, 1f))
        }
        val help = ImageButton(activity).apply {
            setImageResource(R.drawable.ic_settings_help)
            imageTintList = ColorStateList.valueOf(activity.getColor(R.color.error_text))
            val ripple = TypedValue()
            activity.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, ripple, true)
            setBackgroundResource(ripple.resourceId)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
            contentDescription = activity.getString(R.string.settings_option_help, title.text)
            setOnClickListener { show(this, message) }
        }
        line.addView(help, LinearLayout.LayoutParams(dp(36), dp(36)))
        holder.addView(line, FrameLayout.LayoutParams(-2, -2, Gravity.START or Gravity.CENTER_VERTICAL))
        parent.addView(holder, position, rowParams)
    }

    private fun firstLabel(view: View): TextView? {
        if (view is TextView) return view
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) firstLabel(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    private fun show(anchor: View, message: CharSequence) {
        val host = activity.findViewById<FrameLayout>(android.R.id.content)
        if (!host.isLaidOut) return
        val location = IntArray(2)
        val origin = IntArray(2)
        anchor.getLocationOnScreen(location)
        host.getLocationOnScreen(origin)
        val x = location[0] - origin[0] + anchor.width / 2
        val top = location[1] - origin[1]
        val bottom = top + anchor.height
        val visible = Rect()
        host.getWindowVisibleDisplayFrame(visible)
        val bars = ViewCompat.getRootWindowInsets(host)
            ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        val safeTop = maxOf(dp(8), visible.top - origin[1], bars?.top ?: 0)
        val safeBottom = minOf(host.height - dp(8), visible.bottom - origin[1],
            host.height - (bars?.bottom ?: 0))
        val margin = dp(12)
        val width = minOf(dp(325), host.width - margin * 2)
        val aboveSpace = top - safeTop
        val belowSpace = safeBottom - bottom
        val tail = dp(8)
        if (width < dp(80) || maxOf(aboveSpace, belowSpace) < dp(44)) return
        clear()
        val fill = activity.getColor(R.color.settings_card)
        val label = TextView(activity).apply {
            text = message
            textSize = 14f
            setTextColor(activity.getColor(R.color.error_text))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        val body = ScrollView(activity).apply {
            isClickable = true
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(fill)
                setStroke(dp(1), activity.getColor(R.color.nav_divider))
            }
            addView(label)
            measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(maxOf(aboveSpace, belowSpace) - tail, View.MeasureSpec.AT_MOST))
        }
        val height = body.measuredHeight
        val above = belowSpace < height + tail && aboveSpace > belowSpace
        val left = (x - width / 2).coerceIn(margin, host.width - width - margin)
        val pivot = (x - left).coerceIn(dp(18), width - dp(18))
        val arrow = Tail(activity, fill, above)
        val card = FrameLayout(activity).apply {
            isClickable = true
            elevation = dp(10).toFloat()
            addView(body, FrameLayout.LayoutParams(-1, height).apply {
                topMargin = if (above) 0 else tail
            })
            addView(arrow, FrameLayout.LayoutParams(tail * 2, tail).apply {
                leftMargin = pivot - tail
                topMargin = if (above) height - 1 else 1
            })
            pivotX = pivot.toFloat()
            pivotY = if (above) (height + tail).toFloat() else 0f
        }
        val layer = FrameLayout(activity).apply {
            setOnClickListener { dismiss() }
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            addView(card, FrameLayout.LayoutParams(width, height + tail).apply {
                leftMargin = left
                topMargin = if (above) top - height - tail else bottom
            })
        }
        overlay = layer
        bubble = card
        if (ValueAnimator.areAnimatorsEnabled()) {
            card.alpha = 0f
            card.scaleX = 0.75f
            card.scaleY = 0.75f
        }
        host.addView(layer, FrameLayout.LayoutParams(-1, -1))
        if (card.alpha == 0f) animate(card, 1f, 1f, 170L) {}
        label.announceForAccessibility(message)
    }

    fun dismiss(): Boolean {
        val card = bubble ?: return false
        if (closing) return true
        closing = true
        if (ValueAnimator.areAnimatorsEnabled()) animate(card, 0f, 0.75f, 135L, ::clear)
        else clear()
        return true
    }

    fun clear() {
        bubble?.animate()?.withEndAction(null)?.cancel()
        overlay?.let { (it.parent as? ViewGroup)?.removeView(it) }
        overlay = null
        bubble = null
        closing = false
    }

    private fun animate(card: View, alpha: Float, scale: Float, duration: Long, end: () -> Unit) {
        card.animate().alpha(alpha).scaleX(scale).scaleY(scale)
            .setDuration(duration).setInterpolator(AccelerateDecelerateInterpolator())
            .withEndAction(end).start()
    }

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).roundToInt()

    private class Tail(activity: Activity, color: Int, private val pointsDown: Boolean) : View(activity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }
        private val path = Path()

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            val base = if (pointsDown) 0f else h.toFloat()
            path.reset()
            path.moveTo(0f, base)
            path.lineTo(w / 2f, h - base)
            path.lineTo(w.toFloat(), base)
            path.close()
        }

        override fun onDraw(canvas: Canvas) = canvas.drawPath(path, paint)
    }
}

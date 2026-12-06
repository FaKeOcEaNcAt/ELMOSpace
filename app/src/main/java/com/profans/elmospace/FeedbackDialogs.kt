package com.profans.elmospace

import android.animation.ValueAnimator
import android.app.Activity
import android.app.AlertDialog
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt

internal data class FeedbackNoticeSection(val title: String, val body: String)

internal fun feedbackTextAccent(activity: Activity, surface: Int = R.color.settings_card): Int {
    val background = ContextCompat.getColor(activity, surface)
    val normal = ContextCompat.getColor(activity, R.color.error_text)
    val accent = AppAccentColor.color(activity) or 0xFF000000.toInt()
    for (step in 0..10) {
        val shade = ColorUtils.blendARGB(accent, normal, step / 10f)
        if (ColorUtils.calculateContrast(shade, background) >= 4.5) return shade
    }
    return normal
}

internal class FeedbackDialogs(private val activity: Activity) {
    fun consent(sections: List<FeedbackNoticeSection>, onCancel: () -> Unit, onAgree: () -> Unit): AlertDialog {
        val accent = feedbackTextAccent(activity)
        val end = TextView(activity).apply {
            text = "—— 告知与预览结束 ——"
            setTextColor(ContextCompat.getColor(activity, R.color.nav_unselected))
            setTextSize(13f)
            setPadding(0, dp(12), 0, dp(8))
        }
        val scroll = ScrollView(activity).apply {
            isFillViewport = false
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(24), dp(4), dp(24), dp(4))
                for ((title, body) in sections) {
                    addView(TextView(activity).apply {
                        text = title
                        setTypeface(typeface, android.graphics.Typeface.BOLD)
                        setTextColor(accent)
                        setTextSize(15f)
                        setPadding(0, dp(10), 0, dp(4))
                    })
                    addView(TextView(activity).apply {
                        text = body
                        setTextColor(ContextCompat.getColor(activity, R.color.error_text))
                        setTextSize(15f)
                        setLineSpacing(dp(2).toFloat(), 1f)
                    })
                }
                addView(end)
            })
        }
        val hint = TextView(activity).apply {
            text = "滑到内容末尾后即可同意回传"
            setTextColor(ContextCompat.getColor(activity, R.color.nav_unselected))
            setTextSize(13f)
            setPadding(dp(24), dp(8), dp(24), 0)
        }
        val frame = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val height = (activity.window.decorView.height * .40f).roundToInt().coerceIn(dp(96), dp(380))
            addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height))
            addView(hint)
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle("数据收集告知")
            .setView(frame)
            .setNegativeButton("不同意") { _, _ -> onCancel() }
            .setPositiveButton("同意回传") { _, _ -> onAgree() }
            .setOnCancelListener { onCancel() }
            .create()
        secure(dialog)
        dialog.show()
        dialog.setCanceledOnTouchOutside(false)
        val agree = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(accent)
        agree.isEnabled = false
        agree.setTextColor(android.content.res.ColorStateList(
            arrayOf(intArrayOf(android.R.attr.state_enabled), intArrayOf()),
            intArrayOf(accent, ContextCompat.getColor(activity, R.color.nav_unselected))
        ))
        fun update() {
            if (scroll.height > 0 && end.height > 0 && !scroll.canScrollVertically(1)) {
                agree.isEnabled = true
                hint.visibility = View.INVISIBLE
            }
        }
        scroll.setOnScrollChangeListener { _, _, _, _, _ -> update() }
        scroll.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> update() }
        scroll.post { update() }
        return dialog
    }

    fun sending(): AlertDialog {
        val ring = UploadRing()
        val body = FrameLayout(activity).apply {
            addView(ring, FrameLayout.LayoutParams(dp(50), dp(50), android.view.Gravity.CENTER))
            setPadding(0, dp(16), 0, dp(20))
        }
        return AlertDialog.Builder(activity).setTitle("正在回传反馈").setView(body)
            .setCancelable(false).create().also { secure(it); it.show() }
    }

    fun show(builder: AlertDialog.Builder): AlertDialog = builder.create().also { dialog ->
        secure(dialog)
        dialog.show()
        val accent = feedbackTextAccent(activity)
        listOf(AlertDialog.BUTTON_POSITIVE, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_NEUTRAL)
            .forEach { dialog.getButton(it)?.setTextColor(accent) }
    }

    private fun secure(dialog: AlertDialog) {
        dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun dp(value: Int) = (value * activity.resources.displayMetrics.density).roundToInt()

    private inner class UploadRing : View(activity) {
        private var angle = 0f
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = AppAccentColor.color(activity)
            style = Paint.Style.STROKE
            strokeWidth = dp(4).toFloat()
            strokeCap = Paint.Cap.ROUND
        }
        private val motion = ValueAnimator.ofFloat(0f, 360f).apply {
            duration = 1_000
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { angle = it.animatedValue as Float; invalidate() }
        }
        override fun onAttachedToWindow() { super.onAttachedToWindow(); motion.start() }
        override fun onDetachedFromWindow() { motion.cancel(); super.onDetachedFromWindow() }
        override fun onDraw(canvas: Canvas) {
            val inset = paint.strokeWidth / 2
            canvas.drawArc(inset, inset, width - inset, height - inset, angle, 270f, false, paint)
        }
    }
}

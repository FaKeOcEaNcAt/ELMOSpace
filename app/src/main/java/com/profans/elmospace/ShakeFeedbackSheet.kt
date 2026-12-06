package com.profans.elmospace

import android.app.Activity
import android.app.Dialog
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import kotlin.math.roundToInt

internal fun showShakeFeedbackSheet(
    activity: Activity, track: (Dialog) -> Unit, report: () -> Unit, disable: () -> Unit
) {
    fun dp(value: Int) = (value * activity.resources.displayMetrics.density).roundToInt()
    fun color(id: Int) = ContextCompat.getColor(activity, id)
    val textAccent = feedbackTextAccent(activity)
    val accent = AppAccentColor.color(activity)
    val dialog = Dialog(activity).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }
    val maxHeight = (activity.window.decorView.height * .7f).roundToInt().coerceAtLeast(dp(180))
    val scroll = object : ScrollView(activity) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val parentLimit = if (MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.UNSPECIFIED)
                maxHeight else MeasureSpec.getSize(heightMeasureSpec)
            super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(minOf(maxHeight, parentLimit), MeasureSpec.AT_MOST))
        }
    }.apply {
        background = GradientDrawable().apply {
            val r = dp(28).toFloat()
            cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            setColor(color(R.color.settings_card))
        }
        clipToOutline = true
    }
    val content = LinearLayout(activity).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(20), dp(12), dp(20), dp(20))
        addView(android.view.View(activity).apply {
            background = GradientDrawable().apply {
                cornerRadius = dp(2).toFloat()
                setColor(color(R.color.nav_unselected))
            }
        }, LinearLayout.LayoutParams(dp(32), dp(4)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        val heading = LinearLayout(activity).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(TextView(activity).apply {
                text = "报告错误"
                setTextColor(color(R.color.error_text))
                setTextSize(22f)
                setTypeface(typeface, Typeface.BOLD)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(TextView(activity).apply {
                text = "关闭"
                setTextColor(textAccent)
                setTextSize(15f)
                gravity = Gravity.CENTER
                minHeight = dp(48)
                minWidth = dp(48)
                isFocusable = true
                setOnClickListener { dialog.dismiss() }
            })
        }
        addView(heading)
        addView(TextView(activity).apply {
            setText(R.string.shake_report_prompt)
            setTextColor(color(R.color.error_text))
            setTextSize(15f)
            setPadding(0, dp(4), 0, dp(10))
        })
        addView(Button(activity).apply {
            setText(R.string.shake_report_title)
            setTextColor(textAccent)
            backgroundTintList = ColorStateList.valueOf(ColorUtils.blendARGB(color(R.color.settings_card), accent, .12f))
            setOnClickListener { dialog.dismiss(); report() }
        }, LinearLayout.LayoutParams(-1, -2))
        addView(android.view.View(activity).apply { setBackgroundColor(color(R.color.nav_divider)) },
            LinearLayout.LayoutParams(-1, dp(1)).apply { topMargin = dp(12) })
        addView(Switch(activity).apply {
            text = "摇晃报告问题"
            setTextColor(color(R.color.error_text))
            minHeight = dp(48)
            isChecked = true
            thumbTintList = ColorStateList.valueOf(accent)
            trackTintList = ColorStateList.valueOf(ColorUtils.setAlphaComponent(accent, 140))
            setOnCheckedChangeListener { _, enabled ->
                if (!enabled) { dialog.dismiss(); disable() }
            }
        }, LinearLayout.LayoutParams(-1, -2))
        addView(TextView(activity).apply {
            text = "关闭后仍可在「设置 → 反馈问题」手动反馈。"
            setTextColor(color(R.color.nav_unselected))
            setTextSize(13f)
        })
    }
    scroll.addView(content)
    dialog.setContentView(scroll)
    dialog.window?.apply {
        setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        setGravity(Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND or WindowManager.LayoutParams.FLAG_SECURE)
        setDimAmount(.40f)
        setWindowAnimations(R.style.FeedbackSheetAnimation)
    }
    track(dialog)
    dialog.show()
    val available = activity.window.decorView.width
    dialog.window?.setLayout(if (available in 1..dp(560)) -1 else dp(560), -2)
}

package com.profans.elmospace

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.animation.LinearInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

internal object AnniversaryCelebration {
    private const val PREFS_NAME = "anniversary_celebration"
    private const val CELEBRATION_SHOWN = "third_anniversary_shown"
    private val start = LocalDate.of(2026, 12, 5)
    private val end = LocalDate.of(2026, 12, 12)
    private val eventZone = ZoneId.of("Asia/Shanghai")

    fun shouldShow(context: Context) = isActive(LocalDate.now(eventZone)) &&
        !context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(CELEBRATION_SHOWN, false)

    fun isActive(date: LocalDate) = date in start..end

    fun show(activity: Activity, onDismiss: () -> Unit): Dialog {
        val dialog = Dialog(activity)
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dialog.setTitle(R.string.anniversary_title)
        dialog.setCanceledOnTouchOutside(false)
        val accent = AppAccentColor.color(activity)
        val content = FrameLayout(activity)
        val confetti = if (ValueAnimator.areAnimatorsEnabled()) ConfettiView(activity, accent) else null
        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(activity.dp(20), activity.dp(26), activity.dp(20), activity.dp(18))
            background = GradientDrawable().apply {
                cornerRadius = activity.dp(24).toFloat()
                setColor(ContextCompat.getColor(activity, R.color.settings_card))
            }
        }
        val title = TextView(activity).apply {
            setText(R.string.anniversary_title)
            setTextColor(ContextCompat.getColor(activity, R.color.error_text))
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            ViewCompat.setAccessibilityHeading(this, true)
        }
        val replay = Button(activity, null, android.R.attr.borderlessButtonStyle).apply {
            setText(R.string.anniversary_replay)
            setTextColor(ContextCompat.getColor(activity, R.color.error_text))
            isAllCaps = false
            isEnabled = confetti != null
            alpha = if (isEnabled) 1f else 0.45f
            setOnClickListener { confetti?.play() }
        }
        val close = Button(activity).apply {
            setText(R.string.anniversary_close)
            isAllCaps = false
            backgroundTintList = ColorStateList.valueOf(accent)
            setTextColor(if (ColorUtils.calculateLuminance(accent) > 0.179) Color.BLACK else Color.WHITE)
            minimumWidth = activity.dp(104)
            setOnClickListener { dialog.dismiss() }
        }
        card.addView(title, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        card.addView(replay, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { topMargin = activity.dp(14) })
        card.addView(close, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ))

        val cardHost = FrameLayout(activity).apply {
            setPadding(activity.dp(24), activity.dp(16), activity.dp(24), activity.dp(16))
            addView(card, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER
            ))
        }
        val scroll = ScrollView(activity).apply {
            isFillViewport = true
            addView(cardHost)
        }
        content.addView(scroll, FrameLayout.LayoutParams(
            minOf(activity.resources.displayMetrics.widthPixels, activity.dp(448)),
            FrameLayout.LayoutParams.MATCH_PARENT, Gravity.CENTER
        ))
        if (confetti != null) {
            content.addView(confetti, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
            ))
        }
        dialog.setContentView(content)
        dialog.setOnDismissListener { onDismiss() }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.50f)
            if (DeviceUnlock.enabled(activity)) addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        dialog.show()
        dialog.window?.setLayout(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT)
        activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit().putBoolean(CELEBRATION_SHOWN, true).apply()
        return dialog
    }

    private class ConfettiView(context: Context, accent: Int) : View(context) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val colors = intArrayOf(accent, 0xFFFFC857.toInt(), 0xFFF65B81.toInt(),
            0xFF63D8CE.toInt(), 0xFF92A8FF.toInt(), 0xFFFFF4CA.toInt())
        private val pieces = List(84) { index ->
            val angle = 2 * PI * (index + Random.nextFloat()) / 84
            val speed = 0.36f + Random.nextFloat() * 0.76f
            Piece(
                cos(angle).toFloat() * speed,
                sin(angle).toFloat() * speed - 0.12f,
                (5f + Random.nextFloat() * 7f) * resources.displayMetrics.density,
                Random.nextFloat() * 360f,
                (180f + Random.nextFloat() * 540f) * if (index % 2 == 0) 1f else -1f,
                colors[index % colors.size]
            )
        }
        private var seconds = 0f
        private var animator: ValueAnimator? = null

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onAttachedToWindow() {
            super.onAttachedToWindow()
            play()
        }

        fun play() {
            animator?.cancel()
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 2_850L
                interpolator = LinearInterpolator()
                addUpdateListener {
                    seconds = it.animatedFraction * 2.85f
                    invalidate()
                }
                start()
            }
        }

        override fun onDetachedFromWindow() {
            animator?.cancel()
            animator = null
            super.onDetachedFromWindow()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val time = seconds
            val alpha = ((2.85f - time) * 4f).coerceIn(0f, 1f)
            if (alpha <= 0f) return
            val speedScale = minOf(width, height).toFloat()
            val fall = 0.61f * height * time * time
            for (piece in pieces) {
                val x = width * 0.5f + piece.vx * speedScale * time
                val y = height * 0.5f + piece.vy * speedScale * time + fall
                val size = piece.size
                if (x < -size || x > width + size || y < -size || y > height + size) continue
                val rotation = piece.rotation + piece.spin * time
                val shortSide = size * (0.14f + 0.24f * abs(cos(rotation * PI / 180)).toFloat())
                paint.color = piece.color
                paint.alpha = (alpha * 255).roundToInt()
                canvas.save()
                canvas.translate(x, y)
                canvas.rotate(rotation)
                canvas.drawRoundRect(-size / 2f, -shortSide, size / 2f, shortSide, 1.5f, 1.5f, paint)
                canvas.restore()
            }
        }

        private data class Piece(
            val vx: Float, val vy: Float, val size: Float,
            val rotation: Float, val spin: Float, val color: Int
        )
    }

    private fun Context.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}

package com.profans.elmospace

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.roundToInt

internal object FeedbackCrop {
    private val main = Handler(Looper.getMainLooper())

    fun canCapture(activity: Activity): Boolean =
        activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE == 0 &&
            !DeviceUnlock.enabled(activity)

    fun show(
        activity: Activity, track: (Dialog) -> Unit, onDone: (FeedbackImage?) -> Unit
    ): Dialog {
        val dialog = Dialog(activity).apply { requestWindowFeature(Window.FEATURE_NO_TITLE) }
        val accent = AppAccentColor.color(activity)
        val label = TextView(activity).apply {
            text = "拖动框选截图区域，请避开账号和聊天内容。点此移动工具栏。"
            setTextColor(ContextCompat.getColor(activity, R.color.error_text))
        }
        val confirm = Button(activity).apply {
            text = "使用截图"
            setTextColor(feedbackTextAccent(activity))
            isEnabled = false
        }
        val crop = CropView(activity, accent) { confirm.isEnabled = it }
        val footer = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            val padding = dp(12)
            setPadding(padding, padding, padding, dp(4))
            setBackgroundColor(ContextCompat.getColor(activity, R.color.settings_card))
            addView(label)
            addView(LinearLayout(activity).apply {
                gravity = Gravity.END
                addView(Button(activity).apply {
                    setText(R.string.permission_cancel)
                    setOnClickListener { dialog.dismiss() }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(Button(activity).apply {
                    text = "不带截图"
                    setOnClickListener { dialog.dismiss(); onDone(null) }
                }, LinearLayout.LayoutParams(0, -2, 1f))
                addView(confirm, LinearLayout.LayoutParams(0, -2, 1f))
            })
        }
        dialog.setContentView(FrameLayout(activity).apply {
            addView(crop, FrameLayout.LayoutParams(-1, -1))
            addView(footer, FrameLayout.LayoutParams(-1, -2, Gravity.BOTTOM))
        })
        label.setOnClickListener {
            val params = footer.layoutParams as FrameLayout.LayoutParams
            params.gravity = if (params.gravity == Gravity.BOTTOM) Gravity.TOP else Gravity.BOTTOM
            footer.layoutParams = params
        }
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        confirm.setOnClickListener {
            val bounds = crop.selection() ?: return@setOnClickListener
            confirm.isEnabled = false
            crop.isEnabled = false
            label.text = "正在生成截图…"
            capture(activity, crop, bounds) { image ->
                if (!dialog.isShowing || activity.isFinishing || activity.isDestroyed) return@capture
                if (image != null) {
                    dialog.dismiss()
                    onDone(image)
                } else {
                    label.text = "无法截取该区域。可重试、不带截图继续，或点此移动工具栏。"
                    crop.isEnabled = true
                    confirm.isEnabled = crop.selection() != null
                }
            }
        }
        track(dialog)
        dialog.show()
        return dialog
    }

    private fun capture(activity: Activity, view: View, selection: Rect, done: (FeedbackImage?) -> Unit) {
        if (!canCapture(activity)) { done(null); return }
        val viewport = activity.window.decorView
        val cropOrigin = IntArray(2).also(view::getLocationOnScreen)
        val origin = IntArray(2).also(viewport::getLocationOnScreen)
        val inWindow = IntArray(2).also(viewport::getLocationInWindow)
        selection.offset(cropOrigin[0] - origin[0] + inWindow[0], cropOrigin[1] - origin[1] + inWindow[1])
        if (!selection.intersect(inWindow[0], inWindow[1], inWindow[0] + viewport.width, inWindow[1] + viewport.height)) {
            done(null)
            return
        }
        val scale = minOf(1f, 2048f / maxOf(selection.width(), selection.height()))
        val width = (selection.width() * scale).roundToInt().coerceAtLeast(1)
        val height = (selection.height() * scale).roundToInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            PixelCopy.request(activity.window, selection, bitmap, { result ->
                if (result != PixelCopy.SUCCESS || activity.isFinishing || activity.isDestroyed || !canCapture(activity)) {
                    bitmap.recycle()
                    done(null)
                } else {
                    FeedbackWork.io.execute {
                        val image = runCatching {
                            val data = ByteArrayOutputStream()
                            if (bitmap.compress(Bitmap.CompressFormat.JPEG, 86, data) && data.size() <= 5 * MIB)
                                FeedbackImage("image/jpeg", data.toByteArray(), width, height) else null
                        }.getOrNull()
                        bitmap.recycle()
                        main.post { done(if (canCapture(activity)) image else null) }
                    }
                }
            }, main)
        } catch (_: RuntimeException) {
            bitmap.recycle()
            done(null)
        }
    }

    private class CropView(context: Context, accent: Int, private val onValid: (Boolean) -> Unit) : View(context) {
        private val box = Rect()
        private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = accent
            strokeWidth = dp(2).toFloat()
            style = Paint.Style.STROKE
        }
        private var anchorX = 0
        private var anchorY = 0
        private var dragging = false

        init { contentDescription = "拖动框选截图区域" }

        fun selection(): Rect? = if (box.width() >= dp(20) && box.height() >= dp(20)) Rect(box) else null

        override fun onDraw(canvas: Canvas) {
            val saved = canvas.save()
            if (!box.isEmpty) canvas.clipOutRect(box)
            canvas.drawColor(0x80000000.toInt())
            canvas.restoreToCount(saved)
            if (!box.isEmpty) canvas.drawRect(box, border)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (!isEnabled) return false
            val x = event.x.roundToInt().coerceIn(0, width)
            val y = event.y.roundToInt().coerceIn(0, height)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dragging = true
                    anchorX = x
                    anchorY = y
                    box.setEmpty()
                    onValid(false)
                }
                MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (dragging) {
                    box.set(minOf(anchorX, x), minOf(anchorY, y), maxOf(anchorX, x), maxOf(anchorY, y))
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        dragging = false
                        onValid(selection() != null)
                    }
                }
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                    dragging = false
                    box.setEmpty()
                    onValid(false)
                }
            }
            invalidate()
            return true
        }
    }

    private fun View.dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()
}

/** Pass one image to the form without putting image bytes in an Intent or on disk. */
internal object FeedbackCropHandoff {
    private var pending: Pair<String, FeedbackImage>? = null
    private val handler = Handler(Looper.getMainLooper())

    fun put(image: FeedbackImage): String {
        val ticket = UUID.randomUUID().toString()
        pending = ticket to image
        handler.postDelayed({ if (pending?.first == ticket) pending = null }, 30_000)
        return ticket
    }

    fun take(ticket: String?): FeedbackImage? {
        val saved = pending?.takeIf { it.first == ticket } ?: return null
        pending = null
        return saved.second
    }
}

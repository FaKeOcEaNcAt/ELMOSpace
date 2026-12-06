package com.profans.elmospace

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import android.os.SystemClock
import android.view.View

internal enum class CommunitySkeleton { HOME, THREAD, GUIDES, EXCHANGE }

internal class CommunitySkeletonView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density
    private val backgroundColor = context.getColor(R.color.app_background)
    private val cardColor = context.getColor(R.color.settings_card)
    private val dark = AppTheme.isDarkMode(context)
    private val blockColor = if (dark) 0xFF292E33.toInt() else 0xFFE9E4DB.toInt()
    private val highlight = if (dark) 0xFF373E45.toInt() else 0xFFF5F1EA.toInt()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val matrix = Matrix()
    private var gradient: LinearGradient? = null
    private var band = 1f
    private var motion = false
    var kind = CommunitySkeleton.HOME

    init {
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
    }

    fun show(kind: CommunitySkeleton) {
        this.kind = kind
        motion = ValueAnimator.areAnimatorsEnabled()
        animate().withEndAction(null).cancel()
        alpha = 1f
        visibility = VISIBLE
        invalidate()
    }

    fun hide(fade: Boolean, onHidden: () -> Unit = {}) {
        if (visibility != VISIBLE) {
            onHidden()
            return
        }
        motion = false
        animate().withEndAction(null).cancel()
        if (fade && ValueAnimator.areAnimatorsEnabled()) {
            animate().alpha(0f).setDuration(145L).withEndAction {
                visibility = GONE
                onHidden()
            }.start()
        } else {
            visibility = GONE
            onHidden()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        band = (w / density * 0.54f).coerceAtLeast(1f)
        gradient = LinearGradient(0f, 0f, band, band * 0.22f,
            intArrayOf(blockColor, highlight, blockColor), null, Shader.TileMode.CLAMP)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == VISIBLE && motion) invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(backgroundColor)
        if (motion) {
            val phase = (SystemClock.uptimeMillis() % 1150L) / 1150f
            matrix.setTranslate(-band + (width / density + band) * phase, 0f)
            gradient?.setLocalMatrix(matrix)
        }
        val inset = 14 * density
        val width = width.toFloat() - inset * 2
        if (width < 20 * density) return
        canvas.save()
        canvas.translate(inset, inset)
        canvas.scale(density, density)
        val w = width / density
        when (kind) {
            CommunitySkeleton.HOME -> drawFeed(canvas, w)
            CommunitySkeleton.THREAD -> drawThread(canvas, w)
            CommunitySkeleton.GUIDES -> drawGuides(canvas, w)
            CommunitySkeleton.EXCHANGE -> drawExchange(canvas, w)
        }
        canvas.restore()
        if (motion && isShown && windowVisibility == VISIBLE) postInvalidateDelayed(33L)
    }

    private fun drawFeed(canvas: Canvas, width: Float) {
        block(canvas, 0f, 0f, width, (width * .34f).coerceIn(92f, 160f), 12f)
        val shortcuts = (width * .34f).coerceIn(92f, 160f) + 12f
        card(canvas, 0f, shortcuts, width, 66f)
        repeat(5) { index ->
            val x = (index + .5f) * width / 5
            block(canvas, x - 13, shortcuts + 10, 26f, 24f, 8f)
            block(canvas, x - 17, shortcuts + 44, 34f, 7f)
        }
        repeat(2) { index ->
            val y = shortcuts + 78 + index * 174
            card(canvas, 0f, y, width, 162f)
            author(canvas, y + 14, width)
            block(canvas, 14f, y + 61, width * .76f, 13f)
            block(canvas, 14f, y + 84, width * .55f, 10f)
            block(canvas, 14f, y + 111, width * .43f, 37f, 8f)
        }
    }

    private fun drawThread(canvas: Canvas, width: Float) {
        card(canvas, 0f, 0f, width, 275f)
        author(canvas, 15f, width)
        block(canvas, 14f, 65f, width - 28, 16f)
        block(canvas, 14f, 88f, width * .64f, 12f)
        repeat(4) { index ->
            block(canvas, 14f, 124f + 20f * index, (width - 28) * if (index == 3) .69f else 1f, 9f)
        }
        block(canvas, 14f, 218f, (width - 28) * .6f, 36f, 8f)
        card(canvas, 0f, 287f, width, 120f)
        author(canvas, 302f, width)
        block(canvas, 14f, 354f, width * .82f, 10f)
        block(canvas, 14f, 375f, width * .53f, 10f)
    }

    private fun drawGuides(canvas: Canvas, width: Float) {
        repeat(3) { index ->
            val y = 10f + index * 135
            card(canvas, 0f, y, width, 120f)
            block(canvas, 12f, y + 14, width * .55f, 13f)
            block(canvas, 12f, y + 43, width * .24f, 63f, 8f)
            block(canvas, width * .31f, y + 48, width * .61f, 10f)
            block(canvas, width * .31f, y + 71, width * .49f, 10f)
        }
    }

    private fun drawExchange(canvas: Canvas, width: Float) {
        block(canvas, 0f, 10f, width, 38f, 8f)
        val size = (width - 12) / 2
        repeat(6) { index ->
            val x = (index % 2) * (size + 12)
            val y = 62f + (index / 2) * 136f
            card(canvas, x, y, size, 124f)
            block(canvas, x + 12, y + 12, size - 24, 73f, 8f)
            block(canvas, x + 14, y + 99, size * .54f, 9f)
        }
    }

    private fun author(canvas: Canvas, top: Float, width: Float) {
        block(canvas, 14f, top, 34f, 34f, 17f)
        block(canvas, 58f, top + 3, width * .32f, 11f)
        block(canvas, 58f, top + 23, width * .23f, 8f)
    }

    private fun card(canvas: Canvas, x: Float, y: Float, w: Float, h: Float) {
        paint.shader = null
        paint.color = cardColor
        canvas.drawRoundRect(x, y, x + w, y + h, 11f, 11f, paint)
    }

    private fun block(canvas: Canvas, x: Float, y: Float, w: Float, h: Float, radius: Float = 4f) {
        if (w <= 0) return
        paint.color = blockColor
        paint.shader = if (motion) gradient else null
        canvas.drawRoundRect(x, y, x + w, y + h, radius, radius, paint)
    }
}

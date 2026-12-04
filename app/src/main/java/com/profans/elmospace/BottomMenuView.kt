package com.profans.elmospace

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import kotlin.math.abs
import kotlin.math.roundToInt

class BottomMenuView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    var isFloating: Boolean = true
        private set

    private val density = resources.displayMetrics.density
    val isSideRail: Boolean get() = orientation == VERTICAL
    val floatingClearanceCssPx: Int
        get() {
            val params = layoutParams as FrameLayout.LayoutParams
            return ((params.height + params.bottomMargin) / density).roundToInt() + 6
        }
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lens = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheen = Paint(Paint.ANTI_ALIAS_FLAG)
    private val sheenMatrix = Matrix()
    private val sheenGradient = LinearGradient(0f, 0f, 0f, 1f,
        intArrayOf(0xC9FFFFFF.toInt(), 0x18FFFFFF, 0x75FFFFFF),
        floatArrayOf(0f, .52f, 1f), Shader.TileMode.CLAMP)
    private val lensClip = Path()
    private var slideEnabled = false
    private var glass = false
    private var pointerId = MotionEvent.INVALID_POINTER_ID
    private var startX = 0f
    private var startY = 0f
    private var dragging = false
    private var candidate: View? = null
    private var shadowPosition = 0f

    fun applySettings(floating: Boolean, slide: Boolean, glassEnabled: Boolean, dark: Boolean, accent: Int) {
        resetGesture()
        isFloating = floating
        slideEnabled = slide
        glass = glassEnabled
        elevation = if (floating) 5 * density else 0f
        val classicRipple = TypedValue()
        context.theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, classicRipple, true)
        background = when {
            floating && glass -> GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                if (dark) intArrayOf(0xDA30363D.toInt(), 0xCF16191E.toInt())
                else intArrayOf(0xECFFFFFF.toInt(), 0xCDEDE9E0.toInt())
            ).apply {
                cornerRadius = 30 * density
                setStroke(dp(1), if (dark) 0x60FFFFFF else 0xEEFFFFFF.toInt())
            }
            floating -> ContextCompat.getDrawable(context, R.drawable.bg_floating_navigation)
            isSideRail -> ContextCompat.getDrawable(context, R.color.nav_background)
            else -> ContextCompat.getDrawable(context, R.drawable.bg_classic_navigation)
        }
        val itemBackground = if (floating) R.drawable.bg_floating_navigation_item else classicRipple.resourceId
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            child.setBackgroundResource(itemBackground)
            if (isSideRail) child.layoutParams = (child.layoutParams as LayoutParams).apply {
                height = if (floating) 0 else dp(72)
                weight = if (floating) 1f else 0f
            }
        }
        if (isSideRail) {
            val margin = dp(if (floating) 8 else 0)
            val width = resources.getDimensionPixelSize(R.dimen.main_nav_rail_width)
            setPadding(dp(if (floating) 5 else 0), dp(if (floating) 8 else 18),
                dp(if (floating) 5 else 0), dp(if (floating) 8 else 18))
            layoutParams = (layoutParams as LayoutParams).apply {
                this.width = width - 2 * margin
                setMargins(margin, margin, margin, margin)
            }
        } else {
            setPadding(dp(if (floating) 6 else 0), dp(if (floating) 6 else 5),
                dp(if (floating) 6 else 0), dp(if (floating) 6 else 4))
            layoutParams = (layoutParams as FrameLayout.LayoutParams).apply {
                height = if (floating) resources.getDimensionPixelSize(R.dimen.main_floating_nav_height)
                    else dp(CLASSIC_HEIGHT_DP)
                gravity = Gravity.BOTTOM
                leftMargin = dp(if (floating) 16 else 0)
                rightMargin = leftMargin
                topMargin = 0
                bottomMargin = dp(if (floating) 10 else 0)
            }
        }
        glow.shader = RadialGradient(
            0f, 0f, 1f,
            intArrayOf(
                ColorUtils.setAlphaComponent(accent, if (glass) 105 else 135),
                ColorUtils.setAlphaComponent(accent, if (glass) 62 else 74),
                Color.TRANSPARENT
            ),
            floatArrayOf(0f, .62f, 1f),
            Shader.TileMode.CLAMP
        )
        lens.color = if (dark) 0x35384049 else 0x52FFFFFF
    }

    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        if (!slideEnabled) return super.onInterceptTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                resetGesture()
                if (childAt(event.x, event.y) != null) {
                    pointerId = event.getPointerId(0)
                    startX = event.x
                    startY = event.y
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointerId)
                if (index >= 0) {
                    val x = event.getX(index)
                    val dx = abs(x - startX)
                    val dy = abs(event.getY(index) - startY)
                    val along = if (isSideRail) dy else dx
                    val across = if (isSideRail) dx else dy
                    if (along > touchSlop && along > across) {
                        dragging = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                        moveSelection(axis(x, event.getY(index)))
                        return true
                    }
                    if (across > touchSlop) resetGesture()
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> resetGesture()
        }
        return super.onInterceptTouchEvent(event)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!dragging) return super.onTouchEvent(event)
        val index = event.findPointerIndex(pointerId)
        if (index < 0) {
            resetGesture()
            return true
        }
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> moveSelection(axis(event.getX(index), event.getY(index)))
            MotionEvent.ACTION_UP -> {
                val x = event.getX(index)
                val y = event.getY(index)
                val target = if (x in 0f..width.toFloat() && y in 0f..height.toFloat()) {
                    nearestItem(axis(x, y))
                } else {
                    null
                }
                resetGesture()
                target?.performClick()
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> resetGesture()
        }
        return true
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (floatingGlassPreview(canvas)) return
        candidate?.takeIf { dragging }?.let { item ->
            val centerX = if (isSideRail) (item.left + item.right) / 2f else shadowPosition
            val centerY = if (isSideRail) shadowPosition else (item.top + item.bottom) / 2f
            if (glass) {
                val halfWidth = item.width * .45f
                val halfHeight = item.height * .43f
                val radius = halfHeight
                lens.style = Paint.Style.FILL
                canvas.drawRoundRect(centerX - halfWidth, centerY - halfHeight,
                    centerX + halfWidth, centerY + halfHeight, radius, radius, lens)
            }
            canvas.save()
            canvas.translate(centerX, centerY)
            canvas.scale(item.width * .67f, item.height * .55f)
            canvas.drawCircle(0f, 0f, 1f, glow)
            canvas.restore()
        }
        super.dispatchDraw(canvas)
    }

    private fun floatingGlassPreview(canvas: Canvas): Boolean {
        val item = candidate?.takeIf { isFloating && glass && dragging } ?: return false
        if (item.width == 0 || item.height == 0) return false
        val cx = if (isSideRail) (item.left + item.right) / 2f else shadowPosition
        val cy = if (isSideRail) shadowPosition else (item.top + item.bottom) / 2f
        val halfWidth = item.width * if (isSideRail) .49f else .56f
        val halfHeight = item.height * if (isSideRail) .53f else .49f
        val radius = minOf(halfWidth, halfHeight)
        val left = cx - halfWidth
        val top = cy - halfHeight
        val right = cx + halfWidth
        val bottom = cy + halfHeight
        lensClip.rewind()
        lensClip.addRoundRect(left, top, right, bottom, radius, radius, Path.Direction.CW)

        canvas.save()
        canvas.clipOutPath(lensClip)
        super.dispatchDraw(canvas)
        canvas.restore()

        lens.style = Paint.Style.FILL
        canvas.drawPath(lensClip, lens)
        canvas.save()
        canvas.clipPath(lensClip)
        canvas.scale(1.10f, 1.12f, cx, cy)
        super.dispatchDraw(canvas)
        canvas.restore()

        sheenMatrix.setScale(1f, bottom - top)
        sheenMatrix.postTranslate(0f, top)
        sheenGradient.setLocalMatrix(sheenMatrix)
        sheen.shader = sheenGradient
        sheen.style = Paint.Style.STROKE
        sheen.strokeWidth = density
        canvas.drawPath(lensClip, sheen)
        return true
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        if (visibility != VISIBLE) resetGesture()
    }

    private fun childAt(x: Float, y: Float): View? =
        nearestItem(axis(x, y))?.takeIf { x >= it.left && x <= it.right && y >= it.top && y <= it.bottom }

    private fun axis(x: Float, y: Float): Float = if (isSideRail) y else x

    private fun centerOf(item: View): Float =
        axis((item.left + item.right) / 2f, (item.top + item.bottom) / 2f)

    private fun nearestItem(x: Float): View? {
        var nearest: View? = null
        var distance = Float.POSITIVE_INFINITY
        for (index in 0 until childCount) {
            val item = getChildAt(index)
            if (item.visibility != VISIBLE || !item.isEnabled) continue
            val offset = abs(x - centerOf(item))
            if (offset < distance) {
                nearest = item
                distance = offset
            }
        }
        return nearest
    }

    private fun moveSelection(x: Float) {
        val item = nearestItem(x) ?: return
        candidate = item
        val center = centerOf(item)
        val size = if (isSideRail) item.height else item.width
        val delta = (x - center).coerceIn(-size / 2f, size / 2f)
        val edge = (abs(delta) / (size / 2f).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val attraction = .86f * (1f - edge * edge * edge * edge)
        shadowPosition = (center + delta * (1f - attraction)).coerceIn(
            minOf(centerOf(getChildAt(0)), centerOf(getChildAt(childCount - 1))),
            maxOf(centerOf(getChildAt(0)), centerOf(getChildAt(childCount - 1)))
        )
        invalidate()
    }

    private fun resetGesture() {
        pointerId = MotionEvent.INVALID_POINTER_ID
        if (dragging) parent?.requestDisallowInterceptTouchEvent(false)
        dragging = false
        candidate = null
        invalidate()
    }

    private fun dp(value: Int) = (value * density).roundToInt()

    companion object {
        const val CLASSIC_HEIGHT_DP = 65
    }
}

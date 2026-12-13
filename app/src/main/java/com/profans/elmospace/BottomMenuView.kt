package com.profans.elmospace

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.core.content.ContextCompat
import kotlin.math.abs
import kotlin.math.roundToInt

class BottomMenuView(context: Context, attrs: AttributeSet) : LinearLayout(context, attrs) {
    var isFloating: Boolean = true
        private set

    private val density = resources.displayMetrics.density
    val isSideRail: Boolean get() = orientation == VERTICAL
    private val leavesLowerRailEmpty: Boolean get() = isFloating && isSideRail
    val floatingClearanceCssPx: Int
        get() {
            val params = layoutParams as FrameLayout.LayoutParams
            return ((params.height + params.bottomMargin) / density).roundToInt() + 6
        }
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val selection = Paint(Paint.ANTI_ALIAS_FLAG)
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
    private var selectionPosition = 0f
    private var releaseAnimation: ValueAnimator? = null
    private var visibilityAnimation: ValueAnimator? = null
    internal var isVisibilityRequested: Boolean = visibility == VISIBLE
        private set
    var onSelectionPreviewChanged: ((View?) -> Unit)? = null
    val previewItem: View? get() = candidate

    internal fun transitionVisibility(show: Boolean, divider: View?): Boolean {
        if (isVisibilityRequested == show) return false
        isVisibilityRequested = show
        cancelVisibilityAnimation()
        importantForAccessibility = if (show) IMPORTANT_FOR_ACCESSIBILITY_AUTO
            else IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if (!show) resetGesture()

        val targetAlpha = if (show) 1f else 0f
        val startAlpha = if (visibility == VISIBLE) alpha else 0f
        if (!isAttachedToWindow || windowVisibility != VISIBLE || (parent as? View)?.isLaidOut != true ||
            !ValueAnimator.areAnimatorsEnabled() || startAlpha == targetAlpha
        ) {
            finishVisibilityTransition(divider)
            return true
        }

        alpha = startAlpha
        visibility = VISIBLE
        syncVisibilityDivider(divider)
        val animator = ValueAnimator.ofFloat(startAlpha, targetAlpha).apply {
            duration = MENU_VISIBILITY_DURATION_MS
            interpolator = AccelerateDecelerateInterpolator()
            addUpdateListener {
                alpha = it.animatedValue as Float
                divider?.alpha = alpha
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (visibilityAnimation !== animation) return
                    visibilityAnimation = null
                    finishVisibilityTransition(divider)
                }
            })
        }
        visibilityAnimation = animator
        animator.start()
        return true
    }

    internal fun syncVisibilityDivider(divider: View?) {
        divider?.alpha = alpha
        divider?.visibility = if (isFloating) GONE else visibility
    }

    internal fun finishVisibilityTransition(divider: View?) {
        cancelVisibilityAnimation()
        visibility = when {
            isVisibilityRequested -> VISIBLE
            isSideRail -> INVISIBLE // Keep the split viewport width stable while the rail is hidden.
            else -> GONE
        }
        alpha = if (isVisibilityRequested) 1f else 0f
        syncVisibilityDivider(divider)
    }

    private fun cancelVisibilityAnimation() {
        val animation = visibilityAnimation
        visibilityAnimation = null
        animation?.cancel()
    }

    fun applySettings(floating: Boolean, slide: Boolean, glassEnabled: Boolean, dark: Boolean) {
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
                bottomMargin = dp(if (floating) FLOATING_BOTTOM_MARGIN_DP else 0)
            }
        }
        selection.color = ContextCompat.getColor(context, R.color.nav_divider)
        lens.color = if (dark) 0x35384049 else 0x52FFFFFF
    }

    fun applyBottomGestureInset(inset: Int) {
        if (isSideRail) return
        val params = layoutParams as FrameLayout.LayoutParams
        val height = if (isFloating) resources.getDimensionPixelSize(R.dimen.main_floating_nav_height)
            else dp(CLASSIC_HEIGHT_DP) + inset
        val margin = if (isFloating) dp(FLOATING_BOTTOM_MARGIN_DP) + inset else 0
        if (params.height != height || params.bottomMargin != margin) {
            params.height = height
            params.bottomMargin = margin
            layoutParams = params
        }
        val bottomPadding = if (isFloating) dp(6) else dp(4) + inset
        if (paddingBottom != bottomPadding) {
            setPadding(paddingLeft, paddingTop, paddingRight, bottomPadding)
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        if (leavesLowerRailEmpty && MeasureSpec.getMode(heightMeasureSpec) == MeasureSpec.EXACTLY) {
            val height = MeasureSpec.getSize(heightMeasureSpec)
            val emptyHeight = height - activeHeight(height)
            if (paddingBottom != emptyHeight) {
                setPadding(paddingLeft, paddingTop, paddingRight, emptyHeight)
            }
        }
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        if (!isVisibilityRequested) {
            if (event.actionMasked != MotionEvent.ACTION_DOWN) {
                val cancel = MotionEvent.obtain(event)
                cancel.action = MotionEvent.ACTION_CANCEL
                try {
                    super.dispatchTouchEvent(cancel)
                } finally {
                    cancel.recycle()
                }
            }
            return false
        }
        if (leavesLowerRailEmpty && event.actionMasked == MotionEvent.ACTION_DOWN &&
            event.y >= activeHeight(height)
        ) {
            resetGesture()
            return false
        }
        return super.dispatchTouchEvent(event)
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
                    val y = event.getY(index)
                    val leftTrack = if (isSideRail) x < 0f || x >= width else y < 0f || y >= height
                    if ((along > touchSlop && along > across) ||
                        (across > touchSlop && leftTrack) ||
                        (leavesLowerRailEmpty && y >= activeHeight(height))
                    ) {
                        dragging = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                        updateDrag(x, y)
                        return true
                    }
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
            MotionEvent.ACTION_MOVE -> updateDrag(event.getX(index), event.getY(index))
            MotionEvent.ACTION_UP -> {
                updateDrag(event.getX(index), event.getY(index))
                val selected = candidate
                val releasePosition = selectionPosition
                resetGesture()
                if (selected != null) {
                    selected.performClick()
                    settleSelection(selected, releasePosition)
                }
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> resetGesture()
        }
        return true
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (!leavesLowerRailEmpty) {
            drawMenuItems(canvas)
            return
        }
        val checkpoint = canvas.save()
        canvas.clipRect(0, 0, width, activeHeight(height))
        drawMenuItems(canvas)
        canvas.restoreToCount(checkpoint)
    }

    private fun drawMenuItems(canvas: Canvas) {
        if (floatingGlassPreview(canvas)) return
        val item = if (dragging) candidate else if (isFloating) selectedItem() else null
        item?.let {
            val position = if (dragging || releaseAnimation?.isRunning == true) selectionPosition else centerOf(it)
            val x = if (isSideRail) (it.left + it.right) / 2f else position
            val y = if (isSideRail) position else (it.top + it.bottom) / 2f
            canvas.drawRoundRect(x - it.width / 2f, y - it.height / 2f,
                x + it.width / 2f, y + it.height / 2f, 22 * density, 22 * density, selection)
        }
        super.dispatchDraw(canvas)
    }

    private fun selectedItem(): View? {
        for (index in 0 until childCount) {
            val item = getChildAt(index)
            if (item.isSelected && item.visibility == VISIBLE) return item
        }
        return null
    }

    private fun floatingGlassPreview(canvas: Canvas): Boolean {
        val item = candidate?.takeIf { isFloating && glass && dragging } ?: return false
        if (item.width == 0 || item.height == 0) return false
        val cx = if (isSideRail) (item.left + item.right) / 2f else selectionPosition
        val cy = if (isSideRail) selectionPosition else (item.top + item.bottom) / 2f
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
        canvas.drawPath(lensClip, selection)
        canvas.drawPath(lensClip, lens)
        canvas.save()
        canvas.clipPath(lensClip)
        canvas.scale(1.10f, 1.12f, cx, cy)
        val near = if (isSideRail) cy - halfHeight / 1.12f else cx - halfWidth / 1.10f
        val far = if (isSideRail) cy + halfHeight / 1.12f else cx + halfWidth / 1.10f
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            val start = if (isSideRail) child.top else child.left
            val end = if (isSideRail) child.bottom else child.right
            if (child.visibility == VISIBLE && end > near && start < far) drawChild(canvas, child, drawingTime)
        }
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
        nearestItem(axis(x, y))?.takeIf { x >= it.left && x < it.right && y >= it.top && y < it.bottom }

    private fun activeHeight(height: Int): Int = (height * .60f).roundToInt()

    private fun updateDrag(x: Float, y: Float) {
        // Once a drag starts inside a button, ignore drift away from the menu's axis.
        moveSelection(axis(x, y))
    }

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
        val current = candidate
        val first = centerOf(getChildAt(0))
        val last = centerOf(getChildAt(childCount - 1))
        val position = x.coerceIn(minOf(first, last), maxOf(first, last))
        val changed = position != selectionPosition
        selectionPosition = position
        if (current == null || (item !== current &&
                abs(x - centerOf(current)) - abs(x - centerOf(item)) >= dp(5))) {
            candidate = item
            onSelectionPreviewChanged?.invoke(item)
        }
        if (changed || current !== candidate) postInvalidateOnAnimation()
    }

    private fun settleSelection(item: View, from: Float) {
        val center = centerOf(item)
        if (!isFloating || !isShown || !isVisibilityRequested || !item.isSelected ||
            from == center || !ValueAnimator.areAnimatorsEnabled()
        ) return
        releaseAnimation = ValueAnimator.ofFloat(from, center).apply {
            duration = 110L
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                selectionPosition = if (item.isSelected) it.animatedValue as Float else centerOf(selectedItem() ?: item)
                invalidate()
            }
            start()
        }
    }

    private fun resetGesture() {
        releaseAnimation?.cancel()
        releaseAnimation = null
        pointerId = MotionEvent.INVALID_POINTER_ID
        if (dragging) parent?.requestDisallowInterceptTouchEvent(false)
        dragging = false
        if (candidate != null) {
            candidate = null
            onSelectionPreviewChanged?.invoke(null)
        }
        invalidate()
    }

    private fun dp(value: Int) = (value * density).roundToInt()

    companion object {
        const val CLASSIC_HEIGHT_DP = 65
        private const val FLOATING_BOTTOM_MARGIN_DP = 10
        private const val MENU_VISIBILITY_DURATION_MS = 500L
    }
}

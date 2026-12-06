package com.profans.elmospace

import kotlin.math.abs

internal class HomePullGesture(
    private val touchSlop: Float,
    private val resistance: Float = 0.5f
) {
    private enum class Phase { IDLE, POSSIBLE, PULLING }

    private var phase = Phase.IDLE
    private var startX = 0f
    private var startY = 0f
    val isTracking get() = phase != Phase.IDLE

    fun begin(x: Float, y: Float, canPull: Boolean) {
        phase = if (canPull) Phase.POSSIBLE else Phase.IDLE
        startX = x
        startY = y
    }

    fun move(x: Float, y: Float, canStart: Boolean): Float? {
        val dx = abs(x - startX)
        val dy = y - startY
        if (phase == Phase.POSSIBLE) {
            if (!canStart || dy < -touchSlop || (dx > touchSlop && dx >= dy)) {
                cancel()
            } else if (dy > touchSlop && dy > dx * 1.2f) {
                phase = Phase.PULLING
            }
        }
        return if (phase == Phase.PULLING) pullDistance(y) else null
    }

    fun release(y: Float, threshold: Float): Boolean {
        val refresh = phase == Phase.PULLING && pullDistance(y) >= threshold
        cancel()
        return refresh
    }

    fun cancel() {
        phase = Phase.IDLE
    }

    private fun pullDistance(y: Float) = (y - startY - touchSlop).coerceAtLeast(0f) * resistance
}

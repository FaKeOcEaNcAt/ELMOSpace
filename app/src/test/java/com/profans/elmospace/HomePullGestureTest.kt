package com.profans.elmospace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomePullGestureTest {
    private val gesture = HomePullGesture(touchSlop = 8f)

    @Test
    fun releasesAtThresholdAndCannotTriggerTwice() {
        gesture.begin(0f, 0f, canPull = true)
        assertEquals(60f, gesture.move(2f, 128f, canStart = true)!!, 0f)
        assertTrue(gesture.release(128f, threshold = 60f))
        assertFalse(gesture.release(128f, threshold = 60f))
    }

    @Test
    fun releasingAfterPullingBackDoesNotRefresh() {
        gesture.begin(0f, 0f, canPull = true)
        gesture.move(0f, 160f, canStart = true)
        assertEquals(26f, gesture.move(0f, 60f, canStart = true)!!, 0f)
        assertFalse(gesture.release(60f, threshold = 60f))
    }

    @Test
    fun releaseUsesFinalPositionEvenWithoutAnotherMove() {
        gesture.begin(0f, 0f, canPull = true)
        gesture.move(0f, 160f, canStart = true)
        assertFalse(gesture.release(80f, threshold = 60f))
    }

    @Test
    fun horizontalSwipeDoesNotBecomePullGesture() {
        gesture.begin(0f, 0f, canPull = true)
        assertNull(gesture.move(40f, 4f, canStart = true))
        assertNull(gesture.move(40f, 160f, canStart = true))
        assertFalse(gesture.release(160f, threshold = 60f))
    }

    @Test
    fun startingOffTopOrGettingCancelledDoesNotRefresh() {
        gesture.begin(0f, 0f, canPull = false)
        assertNull(gesture.move(0f, 160f, canStart = true))
        assertFalse(gesture.release(160f, threshold = 60f))
        gesture.begin(0f, 0f, canPull = true)
        gesture.move(0f, 160f, canStart = true)
        gesture.cancel()
        assertFalse(gesture.release(160f, threshold = 60f))
    }
}

package com.profans.elmospace

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FeedbackShakeDetectorTest {
    @Test
    fun sustainedImpulsesTriggerOnceThenCoolDown() {
        val detector = FeedbackShakeDetector()
        for (time in 0L..1_000L step 250) assertFalse(detector.sample(time, true))
        assertTrue(detector.sample(1_250L, true))
        for (time in 1_500L..5_000L step 250) assertFalse(detector.sample(time, true))
    }

    @Test
    fun gapsWeakMotionAndResumeResetPreventFalseTriggers() {
        val detector = FeedbackShakeDetector()
        for (time in 0L..5_000L step 1_000) assertFalse(detector.sample(time, true))
        for (time in 5_100L..6_100L step 100) assertFalse(detector.sample(time, false))
        assertFalse(detector.sample(6_200L, true))
        assertFalse(detector.sample(6_600L, true))
        detector.reset()
        assertFalse(detector.sample(7_100L, true))
        assertFalse(detector.sample(7_500L, true))
    }
}

package com.profans.elmospace

import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnniversaryCelebrationTest {
    @Test
    fun activityDatesAreInclusiveAndDoNotRepeatNextYear() {
        assertFalse(AnniversaryCelebration.isActive(LocalDate.of(2026, 12, 4)))
        assertTrue(AnniversaryCelebration.isActive(LocalDate.of(2026, 12, 5)))
        assertTrue(AnniversaryCelebration.isActive(LocalDate.of(2026, 12, 12)))
        assertFalse(AnniversaryCelebration.isActive(LocalDate.of(2026, 12, 13)))
        assertFalse(AnniversaryCelebration.isActive(LocalDate.of(2027, 12, 5)))
    }
}

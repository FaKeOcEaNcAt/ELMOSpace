package com.profans.elmospace

import org.junit.Assert.assertEquals
import org.junit.Test

class PostImageDimmingTest {
    @Test
    fun sliderMapsLinearlyToAtMostNinetyPercentBrightnessReduction() {
        assertEquals("none", WebDarkThemeStyles.postImageFilter(0))
        assertEquals("brightness(0.676)", WebDarkThemeStyles.postImageFilter(36))
        assertEquals("brightness(0.55)", WebDarkThemeStyles.postImageFilter(50))
        assertEquals("brightness(0.1)", WebDarkThemeStyles.postImageFilter(100))
    }

    @Test
    fun filterClampsOutOfRangeValues() {
        assertEquals("none", WebDarkThemeStyles.postImageFilter(-1))
        assertEquals("brightness(0.1)", WebDarkThemeStyles.postImageFilter(101))
    }
}

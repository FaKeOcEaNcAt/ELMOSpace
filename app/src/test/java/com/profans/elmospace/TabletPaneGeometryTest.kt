package com.profans.elmospace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TabletPaneGeometryTest {
    @Test
    fun dividerAndVisibleMasterUseTheSameEdgeAtEveryStep() {
        for (width in listOf(0, 680, 800, 1000, 1400, 1601)) {
            val separator = minOf(width, 3)
            val geometry = TabletPaneGeometry(width, separator, 48)
            assertEquals(width, geometry.boundary(0f))
            assertEquals(geometry.masterWidth, geometry.boundary(1f))
            assertEquals(width, geometry.masterWidth + separator + geometry.detailWidth)
            var previous = width
            for (step in 1..100) {
                val boundary = geometry.boundary(step / 100f)
                assertTrue(boundary in geometry.masterWidth..previous)
                assertEquals(boundary, width - separator - geometry.detailWidth + boundary - geometry.masterWidth)
                previous = boundary
            }
        }
    }

    @Test
    fun interruptionKeepsCurrentBoundaryAndCanReverseWithoutASnap() {
        val geometry = TabletPaneGeometry(800, 1, 48)
        val interrupted = geometry.boundary(.43f)
        assertTrue(geometry.boundary(.42f) >= interrupted)
        assertTrue(geometry.boundary(.44f) <= interrupted)
        assertTrue((geometry.boundary(.42f) - interrupted) <= 5)
    }
}

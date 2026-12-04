package com.profans.elmospace

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PostUpdateNoticeTest {
    @Test
    fun freshInstallDoesNotShow() {
        assertFalse(PostUpdateNotice.shouldShow(33, 0, isReplacement = false))
    }

    @Test
    fun existingInstallationCanShowOnFirstVersionWithNoticeSupport() {
        assertTrue(PostUpdateNotice.shouldShow(33, 0, isReplacement = true))
    }

    @Test
    fun newVersionShowsButAcknowledgedVersionAndDowngradesDoNot() {
        assertTrue(PostUpdateNotice.shouldShow(34, 33, isReplacement = true))
        assertFalse(PostUpdateNotice.shouldShow(34, 34, isReplacement = true))
        assertFalse(PostUpdateNotice.shouldShow(33, 34, isReplacement = true))
    }
}

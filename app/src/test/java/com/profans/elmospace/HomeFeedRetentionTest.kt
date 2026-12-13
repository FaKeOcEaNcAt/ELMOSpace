package com.profans.elmospace

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeFeedRetentionTest {
    @Test
    fun firstVisitAndRepeatedVisibleCallbacksDoNotRefresh() {
        val retention = HomeFeedRetention()
        retention.update(true, 0, 0)
        retention.update(true, 600_000, 0)
        assertFalse(retention.refreshPending)
    }

    @Test
    fun returnsBeforeTimeLimitKeepFeedAndAtLimitRequestOneRefresh() {
        val retention = HomeFeedRetention()
        retention.update(true, 0, 2)
        retention.update(false, 1_000, 2)
        retention.update(true, 120_999, 2)
        assertFalse(retention.refreshPending)

        retention.update(false, 130_000, 2)
        retention.update(false, 240_000, 2)
        retention.update(true, 250_000, 2)
        assertTrue(retention.refreshPending)
        retention.refreshStarted()
        retention.update(true, 250_100, 2)
        assertFalse(retention.refreshPending)
    }

    @Test
    fun zeroRefreshesOnReturnButFreshDocumentDoesNotGetSecondRefresh() {
        val retention = HomeFeedRetention()
        retention.update(true, 0, 0)
        retention.update(false, 1, 0)
        retention.update(true, 1, 0)
        assertTrue(retention.refreshPending)

        retention.resetForNewDocument()
        retention.update(true, 2, 0)
        assertFalse(retention.refreshPending)
    }

    @Test
    fun thresholdIsReadAtReturnInsteadOfWhenLeaving() {
        val retention = HomeFeedRetention()
        retention.update(true, 0, 2)
        retention.update(false, 1_000, 2)
        retention.update(true, 241_000, 5)
        assertFalse(retention.refreshPending)
    }
}

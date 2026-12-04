package com.profans.elmospace

import org.junit.Assert.assertEquals
import org.junit.Test

class CommunityMessageHistoryTest {
    @Test
    fun firstCheckDoesNotNotifyExistingUnreadMessages() {
        val delta = updateCommunityMessageHistory(null, listOf(CommunityMessage("12", false)))
        assertEquals(0, delta.newUnread)
        assertEquals("12", delta.baseline)
    }

    @Test
    fun anEmptyBaselineStillReportsTheFirstNewMessage() {
        val baseline = updateCommunityMessageHistory(null, emptyList()).baseline
        val delta = updateCommunityMessageHistory(baseline, listOf(CommunityMessage("12", false)))
        assertEquals(1, delta.newUnread)
    }

    @Test
    fun onlyUnseenUnreadIdsAreReportedOnce() {
        val messages = listOf(
            CommunityMessage("14", false),
            CommunityMessage("14", false),
            CommunityMessage("13", true),
            CommunityMessage("12", false)
        )
        val delta = updateCommunityMessageHistory("12,11", messages)
        assertEquals(1, delta.newUnread)
        assertEquals("14,13,12,11", delta.baseline)
        assertEquals(0, updateCommunityMessageHistory(delta.baseline, messages).newUnread)
    }
}

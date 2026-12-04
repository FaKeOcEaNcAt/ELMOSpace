package com.profans.elmospace

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HistoryProtectionTest {
    @Test
    fun roundTripRejectsTamperingAndDifferentTopic() {
        val entry = BrowsingHistoryEntry(42, "移动端", "作者", 10, 100, 200, 1,
            "https://example.com/thread?id=42", true)
        val first = HistoryProtection.seal(entry)
        val second = HistoryProtection.seal(entry)
        assertFalse(first.contentEquals(second))
        val decoded = HistoryProtection.open(entry.topicId, first)
        assertEquals(entry.title, decoded.getString(0))
        assertEquals(entry.author, decoded.getString(1))
        assertEquals(entry.url, decoded.getString(2))
        assertTrue(runCatching { HistoryProtection.open(entry.topicId + 1, first) }.isFailure)
        first[first.lastIndex] = (first.last().toInt() xor 1).toByte()
        assertTrue(runCatching { HistoryProtection.open(entry.topicId, first) }.isFailure)
    }
}

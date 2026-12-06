package com.profans.elmospace

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExchangeReservePolicyTest {
    @Test
    fun acceptsCustomNonNegativeIntegers() {
        assertEquals(0, ExchangeReservePolicy.parse("0"))
        assertEquals(517, ExchangeReservePolicy.parse("517"))
        assertEquals(Int.MAX_VALUE, ExchangeReservePolicy.parse("2147483647"))
    }

    @Test
    fun rejectsBlankMalformedAndOverflowingValues() {
        for (input in listOf("", "-1", "3.5", "2e3", "2147483648")) {
            assertNull(input, ExchangeReservePolicy.parse(input))
        }
    }

    @Test
    fun spendCannotLeaveBalanceBelowReserve() {
        assertFalse(ExchangeReservePolicy.canSpend(7, 0, 8))
        assertFalse(ExchangeReservePolicy.canSpend(100, 30, 71))
        assertTrue(ExchangeReservePolicy.canSpend(100, 30, 70))
        assertFalse(ExchangeReservePolicy.canSpend(100, -1, 70))
    }
}

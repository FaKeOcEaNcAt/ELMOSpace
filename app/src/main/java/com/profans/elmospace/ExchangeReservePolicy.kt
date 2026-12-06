package com.profans.elmospace

internal object ExchangeReservePolicy {
    fun parse(input: String): Int? {
        val text = input.trim()
        return if (text.all { it in '0'..'9' }) text.toIntOrNull() else null
    }

    fun canSpend(balance: Int, cost: Int, reserve: Int): Boolean =
        cost >= 0 && balance.toLong() - cost >= reserve
}

package com.codeskraps.freqdroid.feature.trade.overview

import com.codeskraps.freqdroid.domain.model.PairLock
import com.codeskraps.freqdroid.domain.model.Trade
import kotlin.test.Test
import kotlin.test.assertEquals

class PairItemsTest {

    private fun open(pair: String, openDate: String, profitAbs: Double, amount: Double = 1.0) = Trade(
        botId = 1, tradeId = pair.hashCode(), pair = pair, stakeAmount = 100.0, amount = amount,
        openDate = openDate, closeDate = null, openRate = 1.0, closeRate = null,
        profitAbs = profitAbs, profitRatio = profitAbs / 100.0, isOpen = true, leverage = null,
        isShort = false, enterTag = null, exitReason = null,
    )

    private fun lock(pair: String, active: Boolean = true) =
        PairLock(id = 1, pair = pair, lockEndTime = "", reason = "", side = "*", active = active)

    @Test
    fun theWhitelistKeepsFreqTradesOrder() {
        // Not alphabetical, and open trades and locks don't move a pair: the order is the bot's priority.
        val items = buildPairItems(
            whitelist = listOf("SOL/USDT", "ADA/USDT", "ETH/USDT", "BTC/USDT"),
            open = listOf(open("BTC/USDT", "2026-11-01", -1.0), open("ETH/USDT", "2026-11-02", 2.0, amount = 0.0)),
            locks = listOf(lock("SOL/USDT"))
        )
        assertEquals(listOf("SOL/USDT", "ADA/USDT", "ETH/USDT", "BTC/USDT"), items.map { it.pair })
        assertEquals(-1.0, items[3].profitAbs)
    }

    @Test
    fun pairsWithAnOpenTradeOffTheWhitelistFollowItOldestFirst() {
        val items = buildPairItems(
            whitelist = listOf("ADA/USDT", "BTC/USDT"),
            open = listOf(
                open("XRP/USDT", "2026-11-03", 1.0),
                open("BTC/USDT", "2026-11-01", 1.0),
                open("DOT/USDT", "2026-11-02", 1.0),
            ),
            locks = emptyList()
        )
        assertEquals(listOf("ADA/USDT", "BTC/USDT", "DOT/USDT", "XRP/USDT"), items.map { it.pair })
    }

    @Test
    fun onlyActiveLocksMarkAPair() {
        val items = buildPairItems(
            whitelist = listOf("ADA/USDT", "BTC/USDT"),
            open = emptyList(),
            locks = listOf(lock("ADA/USDT"), lock("BTC/USDT", active = false))
        )
        assertEquals(mapOf("ADA/USDT" to true, "BTC/USDT" to false), items.associate { it.pair to it.isLocked })
    }
}

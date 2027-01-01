package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.feature.dashboard.StatsTestBase
import com.codeskraps.freqdroid.feature.dashboard.bot
import com.codeskraps.freqdroid.feature.dashboard.closedTrade
import kotlinx.coroutines.test.runCurrent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val HOUR = 3_600_000L

private fun fill(
    tradeId: Int,
    order: String,
    side: String,
    amount: Double,
    price: Double,
    atMs: Long?,
    tag: String? = null,
    isShort: Boolean = false,
    botId: Long = 1,
) = Fill(botId, tradeId, "BTC/USDT", isShort, order, side, amount, price, atMs, tag)

internal class AddsTrimsTest : StatsTestBase() {

    /** A long built up in three entries, a trim in profit, and the rest closed at a loss. */
    private val laddered = closedTrade(1, 1, profitAbs = -3.0)
    private val ladderedFills = listOf(
        fill(1, "a", "buy", 1.0, 100.0, 0),
        fill(1, "b", "buy", 1.0, 90.0, HOUR, tag = "dca"),
        fill(1, "c", "buy", 2.0, 80.0, 3 * HOUR),
        fill(1, "d", "sell", 2.0, 95.0, 4 * HOUR, tag = "tp1"),
        fill(1, "e", "sell", 2.0, 85.0, 5 * HOUR),
    )

    /** A short at 2× in one go. */
    private val oneShot = closedTrade(1, 2, profitAbs = 2.0, isShort = true).copy(leverage = 2.0)
    private val oneShotFills = listOf(
        fill(2, "f", "sell", 1.0, 100.0, 0, isShort = true),
        fill(2, "g", "buy", 1.0, 90.0, HOUR, isShort = true),
    )

    @Test
    fun aTradeIsReadFromItsFills() {
        val s = scaledTrade(laddered, ladderedFills, maxAdds = 2)!!
        assertEquals(3, s.entries)
        assertEquals(2, s.exits)
        assertEquals(100.0, s.initialStake)
        // 4 at an average of 87.5 before the trim.
        assertEquals(350.0, s.peakStake)
        assertEquals(87.5, s.avgEntryPrice)
        assertEquals(12.5, s.basisImprovementPct!!, 1e-9)
        assertEquals(listOf(10.0, 20.0), s.addMovesPct.map { round6(it) })
        assertEquals(listOf<Long?>(HOUR, 3 * HOUR), s.addDelaysMs)
        assertEquals(15.0, s.trimProfit, 1e-9)
        assertEquals(-5.0, s.finalProfit, 1e-9)
        assertEquals(50.0, s.trimmedPct)
        assertEquals(-10.526316, round6(s.afterTrimMovesPct.single()))
        assertTrue(s.atCap)
        assertEquals(setOf(true to "dca", false to "tp1"), s.tags)
        assertEquals(-3.0, s.profitOnInitialPct!!, 1e-9)
        assertEquals(3.5, s.stakeGrowth!!, 1e-9)
    }

    @Test
    fun aShortCountsTheOtherWayAndLeverageShrinksTheStake() {
        val s = scaledTrade(oneShot, oneShotFills, maxAdds = null)!!
        assertEquals(1 to 1, s.entries to s.exits)
        assertEquals(50.0, s.initialStake)
        assertEquals(10.0, s.finalProfit, 1e-9)
        assertFalse(s.hasAdds || s.hasTrims || s.atCap)
        assertTrue(s.afterTrimMovesPct.isEmpty())
    }

    @Test
    fun noEntryFillIsNoOrderData() {
        assertNull(scaledTrade(laddered, emptyList(), maxAdds = null))
        assertNull(scaledTrade(laddered, ladderedFills.filter { it.side == "sell" }, maxAdds = null))
    }

    @Test
    fun theTradesAddUp() {
        val noOrders = closedTrade(1, 3)
        // Out of order: each trade's are sorted by time.
        val all = addsTrims(listOf(laddered, oneShot, noOrders), (ladderedFills + oneShotFills).reversed(), mapOf(1L to 2))
        assertEquals(2, all.count)
        assertEquals(1, all.withoutOrders)
        assertEquals(1 to 1, all.withAdds to all.withTrims)
        assertEquals(2.0, all.avgEntries)
        assertEquals(1.5, all.avgExits)
        assertEquals(3, all.mostEntries)
        assertEquals(1, all.atCap)
        assertEquals(1 to 1, all.singleEntry.count to all.addedTo.count)
        assertEquals(-3.0, all.addedTo.profit)

        // No trade had two entries: no row for it.
        assertEquals(listOf(1, 3), all.byEntries.map { it.entries })
        assertEquals(listOf(0, 1), all.byEntries.map { it.atCap })

        assertEquals(listOf(1, 2), all.adds.map { it.index })
        assertEquals(listOf(10.0, 20.0), all.adds.map { round6(it.avgMovePct) })
        assertEquals(listOf<Long?>(HOUR, 3 * HOUR), all.adds.map { it.avgDelayMs })
        assertEquals(HOUR, all.avgFirstAddDelayMs)
        assertEquals(2 * HOUR, all.avgBetweenAddsMs)

        with(all.capital!!) {
            assertEquals(100.0, avgInitialStake)
            assertEquals(350.0, maxPeakStake)
            assertEquals(3.5, maxGrowth, 1e-9)
            assertEquals(-3.0, avgProfitOnInitialPct, 1e-9)
        }
        with(all.trims!!) {
            assertEquals(15.0, trimProfit, 1e-9)
            assertEquals(-5.0, finalProfit, 1e-9)
            assertEquals(1, trimmedThenLost)
        }
        assertEquals(listOf(true to "dca", false to "tp1"), all.byTag.map { it.isAdd to it.tag })
        assertEquals(PairScaling("BTC/USDT", 2, 1, 2.0, -3.0, 2.0), all.byPair.single())
    }

    @Test
    fun withoutALimitNoTradeIsAtIt() {
        val all = addsTrims(listOf(laddered), ladderedFills, mapOf(1L to -1))
        assertNull(all.atCap)
        assertFalse(all.trades.single().atCap)
    }

    @Test
    fun manyEntriesShareTheLastRow() {
        val fills = (0 until 8).map { fill(1, "o$it", "buy", 1.0, 100.0 - it, it * HOUR) } +
            fill(1, "x", "sell", 8.0, 99.0, 9 * HOUR)
        val all = addsTrims(listOf(laddered), fills, emptyMap())
        val last = all.byEntries.last()
        assertEquals(6, last.entries)
        assertTrue(last.orMore)
        assertEquals(1, last.stats.count)
    }

    @Test
    fun scaledIsMoreThanOneEntryOrExit() {
        assertFalse(anyScaled(oneShotFills))
        assertTrue(anyScaled(oneShotFills + ladderedFills))
        assertTrue(anyScaled(listOf(fill(5, "a", "buy", 2.0, 1.0, 0), fill(5, "b", "sell", 1.0, 1.0, 1), fill(5, "c", "sell", 1.0, 1.0, 2))))
    }

    @Test
    fun thePageIsThereOnceABotAdjustsOrATradeWasScaled() = statsTest(bot(1), bot(2)) { rig ->
        rig.generals[1] = BotGeneralInfoSnapshot(positionAdjustmentEnable = false)
        rig.generals[2] = BotGeneralInfoSnapshot(positionAdjustmentEnable = true, maxEntryPositionAdjustment = 3)
        val model = ScalingViewModel(rig.botSource, rig.cache, rig.trades, rig.engine)
        runCurrent()
        assertNull(model.state.value.scales)
        model.startAutoSync()
        runCurrent()
        assertEquals(true, model.state.value.scales)
        assertEquals(3, model.state.value.maxAdds[2])

        model.setScope(1)
        runCurrent()
        assertEquals(false, model.state.value.scales)

        // Trades it scaled before the setting was turned off still count.
        rig.trades.fills.value = ladderedFills
        runCurrent()
        assertEquals(true, model.state.value.scales)
        model.stopAutoSync()
    }

    private fun round6(v: Double) = kotlin.math.round(v * 1e6) / 1e6
}

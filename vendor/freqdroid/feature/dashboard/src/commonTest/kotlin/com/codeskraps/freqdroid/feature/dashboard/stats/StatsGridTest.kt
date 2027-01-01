package com.codeskraps.freqdroid.feature.dashboard.stats

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

internal class StatsGridTest {

    @Test
    fun columnsFollowTheWidth() {
        assertEquals(1, statsGridColumns(411.dp))
        assertEquals(1, statsGridColumns(599.dp))
        assertEquals(2, statsGridColumns(600.dp))
        assertEquals(2, statsGridColumns(959.dp))
        assertEquals(3, statsGridColumns(960.dp))
    }

    @Test
    fun everyCardIsThereOnceInBothGrids() {
        for (columns in 2..3) {
            assertEquals(
                StatsCard.entries.sorted(),
                statsGridRows(columns, longShort = true, addsTrims = true).flatten().sorted(),
                "$columns columns"
            )
            assertEquals(
                StatsCard.entries - StatsCard.LONG_SHORT - StatsCard.ADDS_TRIMS,
                statsGridRows(columns, longShort = false).flatten().sorted(),
                "$columns columns, no shorts or adds"
            )
        }
    }

    @Test
    fun everyStatHasACard() {
        assertEquals(StatsPage.entries.toSet(), StatsCard.entries.map { it.page }.toSet())
    }

    @Test
    fun noRowIsWiderThanTheGridAndOnlyTextRowsHaveNoHeight() {
        for (columns in 2..3) for (longShort in listOf(false, true)) for (addsTrims in listOf(false, true)) {
            statsGridRows(columns, longShort, addsTrims).forEach { row ->
                assertEquals(true, row.size <= columns)
                // A chart needs a height: a row is either all charts or all text.
                assertEquals(1, row.map { it.height == null }.distinct().size, row.toString())
            }
        }
    }

    @Test
    fun longShortIsThereOnceABotCanShort() {
        val noAdds = StatsPage.entries - StatsPage.ADDS_TRIMS
        assertEquals(noAdds, statsPages(canShort = true, scales = false, saved = StatsPage.SUMMARY))
        assertEquals(noAdds - StatsPage.LONG_SHORT, statsPages(canShort = false, scales = false, saved = StatsPage.LONG_SHORT))
        assertEquals(noAdds - StatsPage.LONG_SHORT, statsPages(canShort = null, scales = false, saved = StatsPage.SUMMARY))
        // Left open on it: not away and back while the bot's config is read.
        assertEquals(noAdds, statsPages(canShort = null, scales = false, saved = StatsPage.LONG_SHORT))
    }

    @Test
    fun addsTrimsIsThereOnceABotScales() {
        val noShorts = StatsPage.entries - StatsPage.LONG_SHORT
        assertEquals(noShorts, statsPages(canShort = false, scales = true, saved = StatsPage.SUMMARY))
        assertEquals(noShorts - StatsPage.ADDS_TRIMS, statsPages(canShort = false, scales = null, saved = StatsPage.SUMMARY))
        assertEquals(noShorts, statsPages(canShort = false, scales = null, saved = StatsPage.ADDS_TRIMS))
        assertEquals(StatsPage.entries, statsPages(canShort = true, scales = true, saved = StatsPage.SUMMARY))
    }

    @Test
    fun aBacktestHasNoBalance() {
        assertEquals(StatsPage.entries - StatsPage.BALANCE, statsPages(canShort = true, scales = true, saved = StatsPage.SUMMARY, balance = false))
        listOf(2, 3).forEach { columns ->
            assertEquals(
                (StatsCard.entries - StatsCard.BALANCE).sorted(),
                statsGridRows(columns, longShort = true, addsTrims = true, balance = false).flatten().sorted()
            )
        }
    }
}

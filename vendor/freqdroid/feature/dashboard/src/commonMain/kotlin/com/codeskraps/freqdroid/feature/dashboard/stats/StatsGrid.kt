package com.codeskraps.freqdroid.feature.dashboard.stats

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** From this width the Stats tab is a grid of two columns, and from [ThreeColumnsMinWidth] of three. */
internal val TwoColumnsMinWidth = 600.dp

/** Three cards of 300 dp: the narrowest the Profit card's title and periods fit. */
internal val ThreeColumnsMinWidth = 960.dp

/** How many columns of cards fit [width]; 1 is no grid, the pages with their chips. */
internal fun statsGridColumns(width: Dp): Int = when {
    width >= ThreeColumnsMinWidth -> 3
    width >= TwoColumnsMinWidth -> 2
    else -> 1
}

/**
 * The grid's cards under the key figures, each opening [page]. [height] is its chart's height (a
 * row is as tall as its tallest card); null for a card as tall as its text.
 */
internal enum class StatsCard(val page: StatsPage, val height: Dp?, val weight: Float = 1f) {
    CUMULATIVE(StatsPage.CUMULATIVE, 300.dp),
    EQUITY(StatsPage.EQUITY, 300.dp),
    PROFIT(StatsPage.PROFIT, 200.dp),
    DISTRIBUTION(StatsPage.DISTRIBUTION, 200.dp),
    BALANCE(StatsPage.BALANCE, 200.dp),
    CALENDAR(StatsPage.CALENDAR, 200.dp),
    WHAT_IF(StatsPage.WHAT_IF, 200.dp),
    BEST_WORST(StatsPage.BEST_WORST, 200.dp),
    TIME_HELD(StatsPage.TIMING, 140.dp),
    HOUR_OPENED(StatsPage.TIMING, 140.dp),
    WEEKDAY_OPENED(StatsPage.TIMING, 140.dp),
    MARKET(StatsPage.MARKET, 200.dp),
    LONG_SHORT(StatsPage.LONG_SHORT, 200.dp),
    ADDS_TRIMS(StatsPage.ADDS_TRIMS, 200.dp),
    TRADES_LOG(StatsPage.TRADES_LOG, 200.dp),
    PERFORMANCE(StatsPage.PERFORMANCE, null, weight = 1.4f),
    BOTS(StatsPage.SUMMARY, null)
}

/**
 * The cards, row by row, for [columns] (2 or 3), Long / Short only with [longShort] and Adds / trims
 * only with [addsTrims], Balance not for a backtest ([balance] false). A row shares the width, so one card alone is as wide as the grid.
 */
internal fun statsGridRows(
    columns: Int,
    longShort: Boolean,
    addsTrims: Boolean = false,
    balance: Boolean = true
): List<List<StatsCard>> {
    val middle = listOfNotNull(
        StatsCard.PROFIT, StatsCard.DISTRIBUTION, StatsCard.BALANCE.takeIf { balance },
        StatsCard.CALENDAR, StatsCard.WHAT_IF, StatsCard.BEST_WORST,
        StatsCard.TIME_HELD, StatsCard.HOUR_OPENED, StatsCard.WEEKDAY_OPENED
    )
    // With Market and Trades log, eleven: Trades log has the last row to itself in two columns and
    // half of it in three. With Long / Short, twelve: every row is full. Adds / trims makes one more.
    return listOf(listOf(StatsCard.CUMULATIVE, StatsCard.EQUITY)) +
        (middle + listOfNotNull(
            StatsCard.MARKET, StatsCard.LONG_SHORT.takeIf { longShort }, StatsCard.ADDS_TRIMS.takeIf { addsTrims }, StatsCard.TRADES_LOG
        )).chunked(columns) +
        listOf(listOf(StatsCard.PERFORMANCE, StatsCard.BOTS))
}

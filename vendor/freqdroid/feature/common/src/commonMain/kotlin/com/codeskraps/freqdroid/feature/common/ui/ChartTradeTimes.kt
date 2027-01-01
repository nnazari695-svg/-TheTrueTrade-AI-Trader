package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.chartlib.model.ChartOrder
import com.codeskraps.chartlib.util.parseIsoToMs
import com.codeskraps.freqdroid.domain.model.TradeOrder

/**
 * A trade's fills as the chart marks them: every order that executed something (a partly
 * filled one still open included; a cancelled one that never filled left out), on the candle
 * where it filled, at its average price. Placed-at time only for a bot that sends no fill time:
 * a limit order can wait several candles, and its marker would sit on a candle that may never
 * have reached its price. An entry is a buy for a long and a sell for a short.
 */
fun chartOrders(orders: List<TradeOrder>, isShort: Boolean): List<ChartOrder> =
    orders.filter { it.filled > 0.0 }.mapNotNull { order ->
        val ts = order.orderFilledTimestamp ?: order.orderTimestamp ?: return@mapNotNull null
        ChartOrder(
            timestampMs = ts,
            price = order.safePrice,
            isEntry = if (isShort) order.side == "sell" else order.side == "buy"
        )
    }.sortedBy { it.timestampMs }

/**
 * When a closed trade closed, for the chart: its last exit fill's time, or `close_date` when it
 * has no exit order. Null while the trade is open.
 *
 * ChartLib puts the profit label on the exit marker whose time equals the trade's close time
 * exactly; otherwise it draws a separate ring at the close price. `close_date` has whole
 * seconds and never equals an order's millisecond timestamp, so it can't be used directly.
 */
fun chartCloseTimestampMs(closeDate: String?, orders: List<ChartOrder>): Long? {
    if (closeDate == null) return null
    return orders.lastOrNull { !it.isEntry }?.timestampMs ?: parseIsoToMs(closeDate)
}

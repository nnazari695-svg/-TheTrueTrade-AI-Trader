package com.codeskraps.freqdroid.domain.model

import kotlin.math.abs

/**
 * A resting order on an open trade: an entry that hasn't filled, the next DCA step, a limit exit.
 * Comes live from `/status` with the trade and isn't persisted. Stoploss orders are left out,
 * as FreqTrade's `has_open_orders` leaves them out.
 */
data class OpenOrder(
    val botId: Long,
    val tradeId: Int,
    val pair: String,
    val isShort: Boolean,
    val orderId: String,
    /** FreqTrade order side: "buy" or "sell". */
    val side: String,
    val orderType: String?,
    /** Amount still to fill. */
    val remaining: Double,
    val price: Double,
    val orderTimestamp: Long?,
    val orderTag: String?,
    /** The trade's current rate when the order was fetched. */
    val currentRate: Double?,
    val kind: OrderKind =
        if (side.lowercase() == if (isShort) "sell" else "buy") OrderKind.ENTRY else OrderKind.EXIT
) {
    /** Opens or adds to the position (a buy on a long, a sell on a short). */
    val isEntry: Boolean get() = side.lowercase() == if (isShort) "sell" else "buy"

    /**
     * How far the price has to move, as a ratio of the current rate, for this order to fill:
     * negative when it waits below the current rate. Null without a live rate.
     */
    val distanceRatio: Double?
        get() {
            val now = currentRate?.takeIf { it > 0.0 } ?: return null
            if (price <= 0.0) return null
            return price / now - 1.0
        }
}

/**
 * The resting orders of these open trades, closest to filling first. A trade waiting for its
 * entry whose live orders haven't arrived yet (before the first `/status` after the app starts)
 * gets one built from its own fields, so it never drops out of both Positions and Orders.
 */
fun List<Trade>.openOrders(): List<OpenOrder> =
    flatMap { trade ->
        trade.openOrders.ifEmpty {
            if (trade.isPendingEntry) listOf(trade.pendingEntryOrder()) else emptyList()
        }
    }.sortedWith(compareBy(nullsLast()) { it.distanceRatio?.let(::abs) })

/**
 * The stake the open entry orders of these trades hold: a first entry still waiting, the next DCA
 * or ladder step on a position. Each order's amount left to fill at its price, over the trade's
 * leverage. A trade waiting for its entry whose live orders haven't arrived yet counts its own
 * stake. Exits hold no stake.
 */
fun List<Trade>.openEntryOrderStake(): Double = sumOf { trade ->
    val entries = trade.openOrders.filter { it.isEntry }
    when {
        entries.isNotEmpty() ->
            entries.sumOf { it.remaining * it.price } / (trade.leverage?.takeIf { it > 0.0 } ?: 1.0)
        trade.isPendingEntry -> trade.stakeAmount
        else -> 0.0
    }
}

/** The stake of the positions: the open trades with a fill, what they hold now. */
fun List<Trade>.positionStake(): Double = positions().sumOf { it.stakeAmount }

/** Open trades with at least one fill: the positions. */
fun List<Trade>.positions(): List<Trade> = filterNot { it.isPendingEntry }

private fun Trade.pendingEntryOrder() = OpenOrder(
    botId = botId,
    tradeId = tradeId,
    pair = pair,
    isShort = isShort,
    orderId = "",
    side = if (isShort) "sell" else "buy",
    orderType = null,
    remaining = if (openRate > 0.0) stakeAmount * (leverage ?: 1.0) / openRate else 0.0,
    price = openRate,
    orderTimestamp = null,
    orderTag = enterTag,
    currentRate = currentRate
)

package com.codeskraps.freqdroid.domain.model

/** What an order does to its trade's position. FreqTrade only says which side it's on. */
enum class OrderKind {
    /** Opens the position. */
    ENTRY,
    /** Adds to it. */
    ADD,
    /** Takes part of it off. */
    TRIM,
    /** Closes it. */
    EXIT
}

/** A fill's [kind], and on a trim or exit the profit it took. */
data class FillDetails(
    val kind: OrderKind,
    /** In the stake currency, after fees; null on entries and when it can't be worked out. */
    val profitAbs: Double? = null,
    /** [profitAbs] over what the sold part cost, times the leverage, as FreqTrade counts it. */
    val profitRatio: Double? = null
)

/** Finds a fill in [fillDetails]: order ids are only unique within a trade. */
data class FillKey(val botId: Long, val tradeId: Int, val orderId: String)

val Fill.key: FillKey get() = FillKey(botId, tradeId, orderId)

/**
 * Each fill's kind and profit, worked out from its trade's fills in the order they filled.
 * [trades] are the fills' trades; a fill whose trade isn't there gets no profit.
 *
 * As in FreqTrade, an exit is measured against the average entry price at that moment, which
 * exits don't change. A closed trade's costs (fees and funding) are what its price moves made
 * less its profit, shared over its exits by size, so they add up to the trade's profit. An open
 * trade's exits pay its fee rates, and no funding; without the rates (before the first `/status`
 * after the app starts) they have no profit.
 */
fun List<Fill>.fillDetails(trades: List<Trade>): Map<FillKey, FillDetails> {
    val byId = trades.associateBy { it.botId to it.tradeId }
    return buildMap {
        this@fillDetails.groupBy { it.botId to it.tradeId }.forEach { (id, fills) ->
            putAll(tradeFillDetails(fills, byId[id]))
        }
    }
}

private class ExitFill(val fill: Fill, val averageEntry: Double) {
    val cost = averageEntry * fill.amount
    val value = fill.safePrice * fill.amount
    val gross = if (fill.isShort) cost - value else value - cost
}

/** The amounts bought and sold may differ by this much: fees paid in the coin, rounding. */
private const val AMOUNT_TOLERANCE = 0.02

private fun tradeFillDetails(fills: List<Fill>, trade: Trade?): Map<FillKey, FillDetails> {
    val ordered = fills.sortedWith(
        compareBy<Fill> { it.orderTimestamp ?: Long.MIN_VALUE }.thenBy { !it.isEntry }.thenBy { it.orderId }
    )
    val firstEntry = ordered.firstOrNull { it.isEntry }
    val lastExit = ordered.lastOrNull { !it.isEntry }
    var held = 0.0
    var heldCost = 0.0
    var entered = 0.0
    // False once a fill's price or an earlier entry is missing: the average would be wrong.
    var known = true
    val exits = mutableListOf<ExitFill>()
    for (fill in ordered) {
        if (fill.safePrice <= 0.0) known = false
        if (fill.isEntry) {
            held += fill.amount
            heldCost += fill.amount * fill.safePrice
            entered += fill.amount
        } else {
            if (held <= 0.0 || fill.amount > held + entered * AMOUNT_TOLERANCE) known = false
            val average = if (held > 0.0) heldCost / held else 0.0
            exits += ExitFill(fill, average)
            held = (held - fill.amount).coerceAtLeast(0.0)
            heldCost = average * held
        }
    }
    val profits = if (known && trade != null) {
        exitProfits(exits, trade, soldAll = held <= entered * AMOUNT_TOLERANCE)
    } else {
        null
    }
    return ordered.associate { fill ->
        fill.key to when {
            fill === firstEntry -> FillDetails(OrderKind.ENTRY)
            fill.isEntry -> FillDetails(OrderKind.ADD)
            else -> {
                val kind = if (fill === lastExit && trade?.isOpen != true) OrderKind.EXIT else OrderKind.TRIM
                val profit = profits?.get(fill.key)
                FillDetails(kind, profit?.first, profit?.second)
            }
        }
    }
}

/** Profit and ratio per exit; null when the costs aren't known. */
private fun exitProfits(exits: List<ExitFill>, trade: Trade, soldAll: Boolean): Map<FillKey, Pair<Double, Double>>? {
    if (exits.isEmpty()) return null
    if (!trade.isOpen) {
        if (!soldAll) return null
        // The whole trade: exactly what the Closed tab shows.
        exits.singleOrNull()?.let { return mapOf(it.fill.key to (trade.profitAbs to trade.profitRatio)) }
    }
    val costs: (ExitFill) -> Double = if (trade.isOpen) {
        val open = trade.feeOpenRate ?: return null
        val close = trade.feeCloseRate ?: open
        ({ it.cost * open + it.value * close })
    } else {
        val total = exits.sumOf { it.gross } - trade.profitAbs
        val turnover = exits.sumOf { it.cost + it.value }
        ({ total * (it.cost + it.value) / turnover })
    }
    val leverage = trade.leverage?.takeIf { it > 0.0 } ?: 1.0
    return exits.associate {
        val profit = it.gross - costs(it)
        it.fill.key to (profit to profit / it.cost * leverage)
    }
}

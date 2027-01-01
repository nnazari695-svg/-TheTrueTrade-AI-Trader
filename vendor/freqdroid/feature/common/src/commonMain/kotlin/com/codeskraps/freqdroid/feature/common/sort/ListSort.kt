package com.codeskraps.freqdroid.feature.common.sort

import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.OpenOrder
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs
import kotlin.math.abs

/** What a list can be sorted by: its label, and which way it first sorts when picked. */
interface SortField {
    val label: String
    val firstDescending: Boolean
}

/** A list's order: [field], and whether it runs high to low (newest, largest, Z) first. */
data class ListSort<F>(val field: F, val descending: Boolean) where F : Enum<F>, F : SortField {
    /**
     * The order after tapping [picked]: the same field flips its direction, another field starts
     * with its own first direction.
     */
    fun pick(picked: F): ListSort<F> =
        if (picked == field) copy(descending = !descending) else ListSort(picked, picked.firstDescending)

    fun encode(): String = "${field.name}:${if (descending) "desc" else "asc"}"

    companion object {
        inline fun <reified F> decode(text: String, default: ListSort<F>): ListSort<F> where F : Enum<F>, F : SortField {
            val (name, dir) = text.split(':').let { it.getOrNull(0) to it.getOrNull(1) }
            val field = enumValues<F>().firstOrNull { it.name == name } ?: return default
            return ListSort(field, descending = dir == "desc")
        }
    }
}

/** The Bot screen's Positions, and the positions on the Pairs tab. */
enum class PositionSortField(override val label: String, override val firstDescending: Boolean) : SortField {
    OPENED("Opened", false),
    PROFIT_PCT("Profit %", true),
    PROFIT("Profit", true),
    STAKE("Stake", true),
    PAIR("Pair", false),
    ID("ID", true)
}

/** The Bot screen's Open Orders, and the pairs waiting to enter on the Pairs tab. */
enum class OrderSortField(override val label: String, override val firstDescending: Boolean) : SortField {
    CLOSEST("Closest to fill", false),
    PLACED("Placed", true),
    VALUE("Value", true),
    PAIR("Pair", false),
    ID("ID", true)
}

enum class FillSortField(override val label: String, override val firstDescending: Boolean) : SortField {
    TIME("Time", true),
    VALUE("Value", true),
    PAIR("Pair", false),
    ID("ID", true)
}

enum class ClosedSortField(override val label: String, override val firstDescending: Boolean) : SortField {
    CLOSED("Closed", true),
    OPENED("Opened", true),
    PROFIT_PCT("Profit %", true),
    PROFIT("Profit", true),
    DURATION("Duration", true),
    PAIR("Pair", false),
    ID("ID", true)
}

/** As the lists were before they could be sorted. */
object DefaultSorts {
    val positions = ListSort(PositionSortField.OPENED, descending = false)
    val orders = ListSort(OrderSortField.CLOSEST, descending = false)
    val fills = ListSort(FillSortField.TIME, descending = true)
    val closed = ListSort(ClosedSortField.CLOSED, descending = true)
}

/**
 * Compares by [selector] in the sort's direction, with nulls (no live rate, no timestamp) last
 * either way.
 */
fun <T, V : Comparable<V>> sortComparator(descending: Boolean, selector: (T) -> V?): Comparator<T> =
    Comparator { a, b ->
        val x = selector(a)
        val y = selector(b)
        when {
            x == null && y == null -> 0
            x == null -> 1
            y == null -> -1
            descending -> y.compareTo(x)
            else -> x.compareTo(y)
        }
    }

/** FreqTrade's "YYYY-MM-DD HH:MM:SS" sorts as text; parsing only for the duration. */
private fun Trade.durationMs(): Long? {
    val open = parseDateToEpochMs(openDate) ?: return null
    val close = closeDate?.let(::parseDateToEpochMs) ?: return null
    return close - open
}

fun List<Trade>.sortedPositions(sort: ListSort<PositionSortField>): List<Trade> {
    val primary: Comparator<Trade> = when (sort.field) {
        PositionSortField.OPENED -> sortComparator(sort.descending) { it.openDate }
        PositionSortField.PROFIT_PCT -> sortComparator(sort.descending) { it.profitRatio }
        PositionSortField.PROFIT -> sortComparator(sort.descending) { it.profitAbs }
        PositionSortField.STAKE -> sortComparator(sort.descending) { it.stakeAmount }
        PositionSortField.PAIR -> sortComparator(sort.descending) { it.pair }
        PositionSortField.ID -> sortComparator(sort.descending) { it.tradeId }
    }
    return sortedWith(primary.thenBy { it.pair }.thenBy { it.botId }.thenBy { it.tradeId })
}

/** What an order is worth in the stake currency: the amount still to fill at its price. */
val OpenOrder.value: Double get() = remaining * price

fun orderComparator(sort: ListSort<OrderSortField>): Comparator<OpenOrder> = when (sort.field) {
    OrderSortField.CLOSEST -> sortComparator(sort.descending) { it.distanceRatio?.let(::abs) }
    OrderSortField.PLACED -> sortComparator(sort.descending) { it.orderTimestamp }
    OrderSortField.VALUE -> sortComparator(sort.descending) { it.value }
    OrderSortField.PAIR -> sortComparator(sort.descending) { it.pair }
    // The trade's id: a trade's orders stay together.
    OrderSortField.ID -> sortComparator(sort.descending) { it.tradeId }
}

fun List<OpenOrder>.sortedOrders(sort: ListSort<OrderSortField>): List<OpenOrder> =
    sortedWith(orderComparator(sort).thenBy { it.pair }.thenBy { it.botId }.thenBy { it.tradeId })

enum class FillSide(val label: String) { ALL("All"), ENTRIES("Entries"), EXITS("Exits") }

/** The Fills tab's filters; empty shows every fill. */
data class FillFilter(val pair: String = "", val side: FillSide = FillSide.ALL) {
    val isActive: Boolean get() = pair.isNotBlank() || side != FillSide.ALL
    fun matches(fill: Fill): Boolean =
        pairMatches(fill.pair, pair) && when (side) {
            FillSide.ALL -> true
            FillSide.ENTRIES -> fill.isEntry
            FillSide.EXITS -> !fill.isEntry
        }
}

fun List<Fill>.sortedFills(sort: ListSort<FillSortField>, filter: FillFilter = FillFilter()): List<Fill> {
    val primary: Comparator<Fill> = when (sort.field) {
        FillSortField.TIME -> sortComparator(sort.descending) { it.orderTimestamp }
        FillSortField.VALUE -> sortComparator(sort.descending) { it.amount * it.safePrice }
        FillSortField.PAIR -> sortComparator(sort.descending) { it.pair }
        FillSortField.ID -> sortComparator(sort.descending) { it.tradeId }
    }
    return filter { filter.matches(it) }
        .sortedWith(primary.then(sortComparator(true) { it.orderTimestamp }).thenBy { it.orderId })
}

enum class TradeOutcome(val label: String) { ALL("All"), WINS("Wins"), LOSSES("Losses") }
enum class TradeDirection(val label: String) { ALL("All"), LONG("Long"), SHORT("Short") }

/** The Closed Trades tab's filters; empty shows every trade. */
data class ClosedTradeFilter(
    val pair: String = "",
    val outcome: TradeOutcome = TradeOutcome.ALL,
    val direction: TradeDirection = TradeDirection.ALL,
    /** One exit reason, or null for any. */
    val exitReason: String? = null,
    /** One entry tag, or null for any. */
    val enterTag: String? = null
) {
    val isActive: Boolean
        get() = pair.isNotBlank() || outcome != TradeOutcome.ALL || direction != TradeDirection.ALL ||
            exitReason != null || enterTag != null

    fun matches(trade: Trade): Boolean =
        pairMatches(trade.pair, pair) &&
            when (outcome) {
                TradeOutcome.ALL -> true
                TradeOutcome.WINS -> trade.profitAbs > 0.0
                TradeOutcome.LOSSES -> trade.profitAbs <= 0.0
            } &&
            when (direction) {
                TradeDirection.ALL -> true
                TradeDirection.LONG -> !trade.isShort
                TradeDirection.SHORT -> trade.isShort
            } &&
            (exitReason == null || trade.exitReason == exitReason) &&
            (enterTag == null || trade.enterTag == enterTag)
}

fun List<Trade>.sortedClosed(sort: ListSort<ClosedSortField>, filter: ClosedTradeFilter = ClosedTradeFilter()): List<Trade> {
    val primary: Comparator<Trade> = when (sort.field) {
        ClosedSortField.CLOSED -> sortComparator(sort.descending) { it.closeDate }
        ClosedSortField.OPENED -> sortComparator(sort.descending) { it.openDate }
        ClosedSortField.PROFIT_PCT -> sortComparator(sort.descending) { it.profitRatio }
        ClosedSortField.PROFIT -> sortComparator(sort.descending) { it.profitAbs }
        ClosedSortField.DURATION -> sortComparator(sort.descending) { it.durationMs() }
        ClosedSortField.PAIR -> sortComparator(sort.descending) { it.pair }
        ClosedSortField.ID -> sortComparator(sort.descending) { it.tradeId }
    }
    return filter { filter.matches(it) }
        .sortedWith(primary.then(sortComparator(true) { it.closeDate }).thenBy { it.tradeId })
}

/** A pair search ignores case and the `/` and `:` separators, so "btcusdt" finds BTC/USDT. */
fun pairMatches(pair: String, query: String): Boolean {
    val needle = query.normalizedPair()
    return needle.isEmpty() || needle in pair.normalizedPair()
}

private fun String.normalizedPair(): String =
    trim().uppercase().filterNot { it == '/' || it == ':' || it.isWhitespace() }

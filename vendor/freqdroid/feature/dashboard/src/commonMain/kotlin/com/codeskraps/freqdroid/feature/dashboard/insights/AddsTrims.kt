package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.Trade

/**
 * One closed trade read from its fills: how it was built up (adds) and taken down (trims). Amounts
 * are the base currency's, stakes and profits the quote currency's; profits here are before fees.
 */
internal data class ScaledTrade(
    val trade: Trade,
    /** Filled entry orders: the first one and the adds. */
    val entries: Int,
    /** Filled exit orders: the trims and the last one. */
    val exits: Int,
    /** The first entry's stake (its cost over the leverage). */
    val initialStake: Double,
    /** The most stake the trade held at once. */
    val peakStake: Double,
    val firstEntryPrice: Double,
    /** All entries' amount-weighted price. */
    val avgEntryPrice: Double,
    /** Each add's price, in percent against the first entry: positive is the price gone against the trade. */
    val addMovesPct: List<Double>,
    /** Each add's time after the first entry; null where a fill had no time. */
    val addDelaysMs: List<Long?>,
    /** What the trims made before fees, against the entries' average then. */
    val trimProfit: Double,
    /** What the last exit made before fees, on what was left. */
    val finalProfit: Double,
    /** The trims' amount over the most the trade held, in percent. */
    val trimmedPct: Double,
    /** The last exit's price against each trim's, in percent: positive is the rest went on in the trade's favour. */
    val afterTrimMovesPct: List<Double>,
    /** Used every add its bot allows; false when the limit isn't known or there is none. */
    val atCap: Boolean,
    /** The adds' and trims' order tags: (true for an add, tag). */
    val tags: Set<Pair<Boolean, String>>,
) {
    val adds: Int get() = (entries - 1).coerceAtLeast(0)
    val trims: Int get() = (exits - 1).coerceAtLeast(0)
    val hasAdds: Boolean get() = entries > 1
    val hasTrims: Boolean get() = exits > 1

    /** The profit against the first entry's stake, in percent: what the trade returned on what it started with. */
    val profitOnInitialPct: Double? get() = if (initialStake > 0.0) trade.profitAbs / initialStake * 100.0 else null

    /** The most stake held over the first entry's. */
    val stakeGrowth: Double? get() = if (initialStake > 0.0) peakStake / initialStake else null

    /** How much better the average entry is than the first, in percent: positive is a better price. */
    val basisImprovementPct: Double?
        get() = if (firstEntryPrice > 0.0) direction(trade) * (firstEntryPrice - avgEntryPrice) / firstEntryPrice * 100.0 else null
}

private fun direction(trade: Trade): Double = if (trade.isShort) -1.0 else 1.0

/**
 * [trade] read from [fills], its own, oldest first. Null without an entry fill: a trade cached
 * before the app kept orders. [maxAdds] is its bot's add limit (-1 none, null not known).
 */
internal fun scaledTrade(trade: Trade, fills: List<Fill>, maxAdds: Int?): ScaledTrade? {
    val entries = fills.filter { it.isEntry }
    val first = entries.firstOrNull() ?: return null
    val exits = fills.filterNot { it.isEntry }
    val lev = trade.leverage?.takeIf { it > 0.0 } ?: 1.0
    val dir = direction(trade)
    val lastExit = exits.lastOrNull()

    var amount = 0.0
    var avg = 0.0
    var peakAmount = 0.0
    var peakStake = 0.0
    var trimProfit = 0.0
    var trimmed = 0.0
    var finalProfit = 0.0
    val trimPrices = mutableListOf<Double>()
    fills.forEach { f ->
        if (f.isEntry) {
            avg = if (amount + f.amount > 0.0) (amount * avg + f.amount * f.safePrice) / (amount + f.amount) else f.safePrice
            amount += f.amount
            peakAmount = maxOf(peakAmount, amount)
            peakStake = maxOf(peakStake, amount * avg / lev)
        } else {
            val sold = minOf(f.amount, amount).coerceAtLeast(0.0)
            val made = dir * (f.safePrice - avg) * sold
            if (f === lastExit) {
                finalProfit = made
            } else {
                trimProfit += made
                trimmed += sold
                trimPrices += f.safePrice
            }
            amount -= sold
        }
    }
    val entryAmount = entries.sumOf { it.amount }
    val closePrice = lastExit?.safePrice
    return ScaledTrade(
        trade = trade,
        entries = entries.size,
        exits = exits.size,
        initialStake = first.amount * first.safePrice / lev,
        peakStake = peakStake,
        firstEntryPrice = first.safePrice,
        avgEntryPrice = if (entryAmount > 0.0) entries.sumOf { it.amount * it.safePrice } / entryAmount else first.safePrice,
        addMovesPct = entries.drop(1).map { dir * (first.safePrice - it.safePrice) / first.safePrice * 100.0 },
        addDelaysMs = entries.drop(1).map { add ->
            val from = first.orderTimestamp
            val at = add.orderTimestamp
            if (from != null && at != null) at - from else null
        },
        trimProfit = trimProfit,
        finalProfit = finalProfit,
        trimmedPct = if (peakAmount > 0.0) trimmed / peakAmount * 100.0 else 0.0,
        afterTrimMovesPct = if (closePrice == null) emptyList() else trimPrices.map { dir * (closePrice - it) / it * 100.0 },
        atCap = maxAdds != null && maxAdds > 0 && entries.size - 1 >= maxAdds,
        tags = (entries.drop(1).mapNotNull { f -> f.orderTag?.takeIf { it.isNotBlank() }?.let { true to it } } +
            exits.filter { it !== lastExit }.mapNotNull { f -> f.orderTag?.takeIf { it.isNotBlank() }?.let { false to it } }).toSet(),
    )
}

/** The trades closed after [entries] entries (the last row: that many or more). */
internal data class EntriesRow(val entries: Int, val orMore: Boolean, val stats: SideStats, val atCap: Int)

/** The [index]-th add (1 is the first) over every trade that got that far. */
internal data class AddRow(val index: Int, val count: Int, val avgMovePct: Double, val avgDelayMs: Long?)

/** An adds' or trims' order tag, and the trades that had it. */
internal data class TagRow(val isAdd: Boolean, val tag: String, val trades: Int, val wins: Int, val profit: Double)

/** A pair's trades: how many got adds and what those made. */
internal data class PairScaling(
    val pair: String,
    val trades: Int,
    val withAdds: Int,
    val avgEntries: Double,
    /** The trades with adds; null without one. */
    val profitWithAdds: Double?,
    val profitWithout: Double?,
)

/** Stats → Adds / trims: the closed trades of one currency, read from their fills. */
internal data class AddsTrims(
    /** The trades with fills: the rest were cached before the app kept orders. */
    val trades: List<ScaledTrade>,
    val withoutOrders: Int,
    val withAdds: Int,
    val withTrims: Int,
    val avgEntries: Double,
    val avgExits: Double,
    val mostEntries: Int,
    /** Trades that used every add; null when no bot in view sent its limit. */
    val atCap: Int?,
    val singleEntry: SideStats,
    val addedTo: SideStats,
    val singleExit: SideStats,
    val trimmed: SideStats,
    val byEntries: List<EntriesRow>,
    /** Over the trades with adds; null without one. */
    val capital: Capital?,
    val adds: List<AddRow>,
    val avgBasisImprovementPct: Double?,
    val avgFirstAddDelayMs: Long?,
    val avgBetweenAddsMs: Long?,
    /** Over the trades with trims; null without one. */
    val trims: Trims?,
    val byTag: List<TagRow>,
    val byPair: List<PairScaling>,
) {
    val count: Int get() = trades.size
    val scales: Boolean get() = withAdds > 0 || withTrims > 0
}

/** What the trades with adds tied up, and what they made on it. */
internal data class Capital(
    val avgInitialStake: Double,
    val avgPeakStake: Double,
    val maxPeakStake: Double,
    val avgGrowth: Double,
    val maxGrowth: Double,
    /** FreqTrade's profit %: against all the stake the trade put in. */
    val avgProfitPct: Double,
    /** Against the first entry's stake. */
    val avgProfitOnInitialPct: Double,
)

internal data class Trims(
    val trimProfit: Double,
    val finalProfit: Double,
    val avgTrimmedPct: Double,
    /** Trims in profit, and the trade closed at a loss all the same. */
    val trimmedThenLost: Int,
    /** The last exit's price against the trims', in percent; null without a trim before a last exit. */
    val avgAfterTrimPct: Double?,
)

/** Rows of Profit by entries before the last one takes the rest. */
private const val ENTRY_ROWS = 6

/**
 * [closed] (one currency) read from [fills] (theirs and maybe others', any order). [maxAdds] is each
 * bot's add limit (-1 none); a bot missing from it hasn't sent one.
 */
internal fun addsTrims(closed: List<Trade>, fills: List<Fill>, maxAdds: Map<Long, Int?>): AddsTrims {
    val byTrade = fills.groupBy { it.botId to it.tradeId }
    val scaled = closed.mapNotNull { t ->
        byTrade[t.botId to t.tradeId]?.let { own ->
            scaledTrade(t, own.sortedWith(compareBy({ it.orderTimestamp ?: Long.MIN_VALUE }, { it.orderId })), maxAdds[t.botId])
        }
    }
    val added = scaled.filter { it.hasAdds }
    val trimmed = scaled.filter { it.hasTrims }
    val capKnown = scaled.any { (maxAdds[it.trade.botId] ?: -1) > 0 }

    val mostEntries = scaled.maxOfOrNull { it.entries } ?: 0
    val byEntries = if (scaled.isEmpty()) emptyList() else {
        val last = minOf(mostEntries, ENTRY_ROWS)
        (1..last).mapNotNull { n ->
            val orMore = n == last && mostEntries > last
            val these = scaled.filter { if (orMore) it.entries >= n else it.entries == n }
            these.takeIf { it.isNotEmpty() }?.let { EntriesRow(n, orMore, sideStats(it.map { s -> s.trade }), it.count { s -> s.atCap }) }
        }
    }

    val maxAddIndex = added.maxOfOrNull { it.adds } ?: 0
    val addRows = (1..maxAddIndex).mapNotNull { i ->
        val reached = added.filter { it.adds >= i }
        if (reached.isEmpty()) return@mapNotNull null
        val delays = reached.mapNotNull { it.addDelaysMs[i - 1] }
        AddRow(i, reached.size, reached.map { it.addMovesPct[i - 1] }.average(), delays.takeIf { it.isNotEmpty() }?.average()?.toLong())
    }
    val firstDelays = added.mapNotNull { it.addDelaysMs.firstOrNull() }
    val gaps = added.flatMap { s -> s.addDelaysMs.zipWithNext { a, b -> if (a != null && b != null) b - a else null }.filterNotNull() }

    val tagRows = scaled.flatMap { s -> s.tags.map { it to s } }
        .groupBy({ it.first }, { it.second })
        .map { (key, trades) ->
            TagRow(key.first, key.second, trades.size, trades.count { it.trade.profitRatio >= 0.0 }, trades.sumOf { it.trade.profitAbs })
        }
        .sortedWith(compareByDescending<TagRow> { it.isAdd }.thenByDescending { it.trades })

    val byPair = scaled.groupBy { it.trade.pair }.map { (pair, trades) ->
        val (withAdds, without) = trades.partition { it.hasAdds }
        PairScaling(
            pair = pair,
            trades = trades.size,
            withAdds = withAdds.size,
            avgEntries = trades.map { it.entries.toDouble() }.average(),
            profitWithAdds = withAdds.takeIf { it.isNotEmpty() }?.sumOf { it.trade.profitAbs },
            profitWithout = without.takeIf { it.isNotEmpty() }?.sumOf { it.trade.profitAbs },
        )
    }.sortedWith(compareByDescending<PairScaling> { it.withAdds }.thenByDescending { it.avgEntries })

    return AddsTrims(
        trades = scaled,
        withoutOrders = closed.size - scaled.size,
        withAdds = added.size,
        withTrims = trimmed.size,
        avgEntries = scaled.map { it.entries.toDouble() }.averageOrZero(),
        avgExits = scaled.map { it.exits.toDouble() }.averageOrZero(),
        mostEntries = mostEntries,
        atCap = if (capKnown) scaled.count { it.atCap } else null,
        singleEntry = sideStats(scaled.filterNot { it.hasAdds }.map { it.trade }),
        addedTo = sideStats(added.map { it.trade }),
        singleExit = sideStats(scaled.filterNot { it.hasTrims }.map { it.trade }),
        trimmed = sideStats(trimmed.map { it.trade }),
        byEntries = byEntries,
        capital = added.takeIf { it.isNotEmpty() }?.let { a ->
            Capital(
                avgInitialStake = a.map { it.initialStake }.average(),
                avgPeakStake = a.map { it.peakStake }.average(),
                maxPeakStake = a.maxOf { it.peakStake },
                avgGrowth = a.mapNotNull { it.stakeGrowth }.averageOrZero(),
                maxGrowth = a.mapNotNull { it.stakeGrowth }.maxOrNull() ?: 0.0,
                avgProfitPct = a.map { it.trade.profitRatio * 100.0 }.average(),
                avgProfitOnInitialPct = a.mapNotNull { it.profitOnInitialPct }.averageOrZero(),
            )
        },
        adds = addRows,
        avgBasisImprovementPct = added.mapNotNull { it.basisImprovementPct }.takeIf { it.isNotEmpty() }?.average(),
        avgFirstAddDelayMs = firstDelays.takeIf { it.isNotEmpty() }?.average()?.toLong(),
        avgBetweenAddsMs = gaps.takeIf { it.isNotEmpty() }?.average()?.toLong(),
        trims = trimmed.takeIf { it.isNotEmpty() }?.let { t ->
            val after = t.flatMap { it.afterTrimMovesPct }
            Trims(
                trimProfit = t.sumOf { it.trimProfit },
                finalProfit = t.sumOf { it.finalProfit },
                avgTrimmedPct = t.map { it.trimmedPct }.average(),
                trimmedThenLost = t.count { it.trimProfit > 0.0 && it.trade.profitAbs < 0.0 },
                avgAfterTrimPct = after.takeIf { it.isNotEmpty() }?.average(),
            )
        },
        byTag = tagRows,
        byPair = byPair,
    )
}

private fun List<Double>.averageOrZero(): Double = if (isEmpty()) 0.0 else average()

/**
 * Whether the trades behind [fills] were built up or taken down in steps: a trade with more than
 * one entry or more than one exit.
 */
internal fun anyScaled(fills: List<Fill>): Boolean =
    fills.groupBy { it.botId to it.tradeId }.values.any { own -> own.count { it.isEntry } > 1 || own.count { !it.isEntry } > 1 }

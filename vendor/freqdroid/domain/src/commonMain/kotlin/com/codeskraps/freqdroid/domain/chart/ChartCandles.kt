package com.codeskraps.freqdroid.domain.chart

import com.codeskraps.freqdroid.domain.model.timeframeMinutes

/**
 * Candles a chart can show in place of the strategy's own: another timeframe, or another pair. A bot
 * has what its strategy merged into its candles ([group]), its other pairs ([isAnalysed]), and longer
 * candles made of any pair's own; a backtest's server has them on disk.
 */
data class ChartCandles(
    /** As the exchange has it ("BTC/USDT"), or as much as the strategy's column names say; blank when they say nothing. */
    val pair: String,
    val timeframe: String,
    /** Of the chart's own pair: its trades are on these candles too. */
    val isOwnPair: Boolean,
    /** The strategy reads them. */
    val isStrategys: Boolean = true,
    /** The strategy's columns a bot's are rebuilt from; null for any others. */
    val group: ColumnGroup? = null,
    /** Another pair of the bot's, in the timeframe its strategy runs on: with its indicators and signals. */
    val isAnalysed: Boolean = false
)

/** The columns of one set of candles among a strategy's: "btc_usdt_open_1h" is "btc_usdt_" + open + "_1h". */
data class ColumnGroup(val prefix: String, val suffix: String) {
    fun column(name: String) = prefix + name + suffix

    internal fun has(column: String) =
        column.length > prefix.length + suffix.length && column.startsWith(prefix) && column.endsWith(suffix)
}

private val PRICES = listOf("open", "high", "low", "close")
private val CANDLE = PRICES + listOf("date", "volume")

/**
 * The candles a strategy merged into its own (`@informative`, `merge_informative_pair`), whatever it
 * names them. The date has to be there too: Heikin-Ashi's ha_open to ha_close aren't other candles.
 */
fun columnGroups(columns: Collection<String>): List<ColumnGroup> {
    val all = columns.toSet()
    return all.flatMap { column ->
        Regex("date").findAll(column).map { ColumnGroup(column.take(it.range.first), column.drop(it.range.last + 1)) }
    }.filter { group -> group != ColumnGroup("", "") && PRICES.all { group.column(it) in all } }.distinct()
}

/** [group]'s indicators among [columns], by their name without the group's: "rsi" to "rsi_1h". */
fun indicatorsOf(group: ColumnGroup, columns: Collection<String>): Map<String, String> {
    // "btc_usdt_rsi_1h" also ends like the pair's own 1h: it's of the group that says most.
    val groups = columnGroups(columns).sortedByDescending { it.prefix.length + it.suffix.length }
    return columns.filter { column -> groups.firstOrNull { it.has(column) } == group }
        .associateBy { it.substring(group.prefix.length, it.length - group.suffix.length) }
        .filterKeys { it !in CANDLE }
}

/** What a [ColumnGroup]'s name says: its timeframe, and the pair's currencies when it names them. */
data class GroupName(val timeframe: String?, val currencies: List<String>) {
    /** "BTC/USDT", "BTC" or blank. */
    val pair: String get() = currencies.joinToString(if (currencies.size == 2) "/" else " ")

    /** Whether it can be [pair] ("BTC/USDT:USDT"): it names it, its base, or nothing. */
    fun fits(pair: String): Boolean {
        val named = pair.substringBefore(':').uppercase()
        return currencies.isEmpty() || this.pair == named || currencies.singleOrNull() == named.substringBefore('/')
    }
}

private val NOT_A_NAME = Regex("[^A-Za-z0-9]+")

fun ColumnGroup.name(): GroupName {
    val words = (prefix.split(NOT_A_NAME) + suffix.split(NOT_A_NAME)).filter { it.isNotEmpty() }
    val timeframe = words.lastOrNull { timeframeMinutes(it) != null }
    return GroupName(timeframe, (if (timeframe == null) words else words - timeframe).map { it.uppercase() })
}

/** Of [stored], what a chart of [pair] can show, the strategy's first ([columns] are its), without its own ([timeframe]). */
fun chartCandles(
    stored: List<Pair<String, String>>, pair: String, timeframe: String, columns: Collection<String>
): List<ChartCandles> {
    val quote = pair.substringAfter('/')
    val strategys = columnGroups(columns).map { it.name() }
    return stored.distinct().filter { it != pair to timeframe }.map { (of, its) ->
        ChartCandles(
            of, its, isOwnPair = of == pair,
            isStrategys = strategys.any { name ->
                name.timeframe == its && when {
                    name.currencies.isEmpty() -> of == pair
                    name.currencies.size == 1 -> name.fits(of) && of.substringAfter('/') == quote
                    else -> name.fits(of)
                }
            }
        )
    }.inMenuOrder()
}

/** The chart's own pair first, then what the strategy reads, then the rest by name; short timeframes before long ones. */
fun List<ChartCandles>.inMenuOrder(): List<ChartCandles> = sortedWith(
    compareBy({ !it.isOwnPair }, { of -> none { it.pair == of.pair && it.isStrategys } }, { it.pair }, { timeframeMinutes(it.timeframe) ?: Int.MAX_VALUE })
)

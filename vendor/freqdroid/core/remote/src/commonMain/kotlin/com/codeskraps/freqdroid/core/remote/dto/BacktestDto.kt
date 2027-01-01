package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.BACKTEST_BOT_ID
import com.codeskraps.freqdroid.domain.model.BacktestReport
import com.codeskraps.freqdroid.domain.model.BacktestResult
import com.codeskraps.freqdroid.domain.model.BacktestRun
import com.codeskraps.freqdroid.domain.model.BacktestSetting
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.PeriodWindow
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.domain.model.WalletPoint
import com.codeskraps.freqdroid.domain.model.periodProfitStats
import com.codeskraps.freqdroid.domain.model.toSnapshot
import com.codeskraps.freqdroid.domain.model.tradeTimeMs
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.buildClassSerialDescriptor
import kotlinx.serialization.encoding.CompositeDecoder
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.encoding.decodeStructure
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/** An entry of `GET /backtest/history`. */
@Serializable
data class BacktestHistoryEntryDto(
    val filename: String,
    val strategy: String,
    @SerialName("run_id") val runId: String? = null,
    /** When it ran, in seconds; the traded stretch below is in seconds too. */
    @SerialName("backtest_start_time") val ranAt: Long? = null,
    val notes: String? = null,
    @SerialName("backtest_start_ts") val fromTs: Long? = null,
    @SerialName("backtest_end_ts") val toTs: Long? = null,
    val timeframe: String? = null,
    @SerialName("timeframe_detail") val timeframeDetail: String? = null
)

fun BacktestHistoryEntryDto.toDomain() = BacktestRun(
    filename = filename,
    strategy = strategy,
    runId = runId.orEmpty(),
    ranAtMs = (ranAt ?: 0L) * 1000,
    notes = notes.orEmpty(),
    fromMs = fromTs?.let { it * 1000 },
    toMs = toTs?.let { it * 1000 },
    timeframe = timeframe.orEmpty(),
    timeframeDetail = timeframeDetail.orEmpty()
)

/** `GET /backtest/history/result`: the same answer as a finished backtest's. */
@Serializable
data class BacktestResponseDto(@SerialName("backtest_result") val result: BacktestResultDto? = null)

@Serializable
data class BacktestResultDto(val strategy: Map<String, BacktestStrategyDto> = emptyMap())

/** A strategy's report. Files from older FreqTrades lack fields, so every one can be missing. */
@Serializable
data class BacktestStrategyDto(
    val trades: List<BacktestTradeDto> = emptyList(),
    @SerialName("best_pair") val bestPair: BacktestRowDto? = null,
    @SerialName("trade_count_short") val tradeCountShort: Int? = null,
    @SerialName("total_volume") val totalVolume: Double? = null,
    @SerialName("profit_mean") val profitMean: Double? = null,
    @SerialName("profit_total") val profitTotal: Double? = null,
    @SerialName("profit_total_abs") val profitTotalAbs: Double? = null,
    val cagr: Double? = null,
    val expectancy: Double? = null,
    @SerialName("expectancy_ratio") val expectancyRatio: Double? = null,
    val sortino: Double? = null,
    val sharpe: Double? = null,
    val sqn: Double? = null,
    @SerialName("p_value") val pValue: Double? = null,
    @SerialName("profit_factor") val profitFactor: Double? = null,
    /** Milliseconds, unlike the history's. */
    @SerialName("backtest_start_ts") val fromTs: Double? = null,
    @SerialName("backtest_end_ts") val toTs: Double? = null,
    @SerialName("market_change") val marketChange: Double? = null,
    @SerialName("stake_amount") val stakeAmount: JsonElement? = null,
    @SerialName("stake_currency") val stakeCurrency: String? = null,
    @SerialName("starting_balance") val startingBalance: Double? = null,
    @SerialName("final_balance") val finalBalance: Double? = null,
    @SerialName("rejected_signals") val rejectedSignals: Int? = null,
    @SerialName("timedout_entry_orders") val timedOutEntries: Int? = null,
    @SerialName("timedout_exit_orders") val timedOutExits: Int? = null,
    @SerialName("canceled_trade_entries") val cancelledTradeEntries: Int? = null,
    @SerialName("canceled_entry_orders") val cancelledEntryOrders: Int? = null,
    @SerialName("replaced_entry_orders") val replacedEntryOrders: Int? = null,
    /** What could be open at once: the setting, or the number of pairs when that's lower. */
    @SerialName("max_open_trades") val maxOpenTrades: Double? = null,
    @SerialName("max_open_trades_setting") val maxOpenTradesSetting: Double? = null,
    val timeframe: String? = null,
    @SerialName("timeframe_detail") val timeframeDetail: String? = null,
    val timerange: String? = null,
    val pairlist: List<String> = emptyList(),
    @SerialName("enable_protections") val enableProtections: Boolean? = null,
    @SerialName("freqaimodel") val freqaiModel: String? = null,
    val stoploss: Double? = null,
    @SerialName("trailing_stop") val trailingStop: Boolean? = null,
    @SerialName("trailing_stop_positive") val trailingStopPositive: Double? = null,
    @SerialName("trailing_stop_positive_offset") val trailingStopPositiveOffset: Double? = null,
    @SerialName("trailing_only_offset_is_reached") val trailingOnlyOffsetIsReached: Boolean? = null,
    @SerialName("use_custom_stoploss") val useCustomStoploss: Boolean? = null,
    @SerialName("minimal_roi") val minimalRoi: Map<String, Double?> = emptyMap(),
    @SerialName("use_exit_signal") val useExitSignal: Boolean? = null,
    @SerialName("exit_profit_only") val exitProfitOnly: Boolean? = null,
    @SerialName("exit_profit_offset") val exitProfitOffset: Double? = null,
    @SerialName("ignore_roi_if_entry_signal") val ignoreRoiIfEntrySignal: Boolean? = null,
    @SerialName("trading_mode") val tradingMode: String? = null,
    @SerialName("margin_mode") val marginMode: String? = null,
    @SerialName("draws") val draws: Int? = null,
    @SerialName("max_drawdown_account") val maxDrawdownAccount: Double? = null,
    @SerialName("max_drawdown_abs") val maxDrawdownAbs: Double? = null,
    @SerialName("drawdown_start") val drawdownStart: String? = null,
    @SerialName("drawdown_end") val drawdownEnd: String? = null,
    @SerialName("csum_min") val minBalance: Double? = null,
    @SerialName("csum_max") val maxBalance: Double? = null,
    @SerialName("wallet_stats") val walletStats: BacktestWalletStatsDto? = null
)

@Serializable
data class BacktestRowDto(
    /** A list for a mix tag's row; `best_pair`'s is the pair. */
    val key: JsonElement? = null,
    @SerialName("profit_total_abs") val profitTotalAbs: Double? = null
)

@Serializable
data class BacktestWalletStatsDto(
    @SerialName("max_drawdown_account") val maxDrawdownAccount: Double? = null,
    @SerialName("max_drawdown_abs") val maxDrawdownAbs: Double? = null
)

@Serializable
data class BacktestTradeDto(
    val pair: String,
    @SerialName("stake_amount") val stakeAmount: Double? = null,
    val amount: Double? = null,
    /** "2025-08-31 00:00:00+00:00". */
    @SerialName("open_date") val openDate: String = "",
    @SerialName("close_date") val closeDate: String? = null,
    @SerialName("open_rate") val openRate: Double? = null,
    @SerialName("close_rate") val closeRate: Double? = null,
    /** Rates, not amounts. */
    @SerialName("fee_open") val feeOpen: Double? = null,
    @SerialName("fee_close") val feeClose: Double? = null,
    @SerialName("profit_ratio") val profitRatio: Double? = null,
    @SerialName("profit_abs") val profitAbs: Double? = null,
    @SerialName("exit_reason") val exitReason: String? = null,
    @SerialName("min_rate") val minRate: Double? = null,
    @SerialName("max_rate") val maxRate: Double? = null,
    @SerialName("is_open") val isOpen: Boolean? = null,
    @SerialName("enter_tag") val enterTag: String? = null,
    val leverage: Double? = null,
    @SerialName("is_short") val isShort: Boolean? = null,
    @SerialName("funding_fees") val fundingFees: Double? = null,
    val orders: List<BacktestOrderDto>? = null
)

@Serializable
data class BacktestOrderDto(
    val amount: Double? = null,
    @SerialName("safe_price") val safePrice: Double? = null,
    @SerialName("ft_order_side") val side: String? = null,
    @SerialName("order_filled_timestamp") val filledTs: Long? = null,
    @SerialName("ft_is_entry") val isEntry: Boolean? = null,
    @SerialName("ft_order_tag") val tag: String? = null
)

/** FreqTrade's dates are "yyyy-MM-dd HH:mm:ss" with an offset in a result, always UTC's; the app keeps them without. */
private fun utc(date: String): String = date.take(19).replace('T', ' ')

private fun utcFromMs(ms: Long): String = utc(kotlin.time.Instant.fromEpochMilliseconds(ms).toString())

private fun BacktestTradeDto.toDomain(id: Int, stakeCurrency: String): Trade {
    val filled = orders.orEmpty().filter { it.filledTs != null }
    // As FreqTrade charges them: the rate on what each order was worth, in the stake currency.
    fun fees(entry: Boolean, rate: Double?): Double? {
        if (rate == null) return null
        val worth = filled.filter { it.isEntry == entry }.takeIf { it.isNotEmpty() }
            ?.sumOf { (it.amount ?: 0.0) * (it.safePrice ?: 0.0) }
            ?: ((amount ?: 0.0) * ((if (entry) openRate else closeRate) ?: 0.0))
        return worth * rate
    }
    return Trade(
        botId = BACKTEST_BOT_ID,
        tradeId = id,
        pair = pair,
        stakeAmount = stakeAmount ?: 0.0,
        amount = amount ?: 0.0,
        openDate = utc(openDate),
        closeDate = closeDate?.let(::utc),
        openRate = openRate ?: 0.0,
        closeRate = closeRate,
        profitAbs = profitAbs ?: 0.0,
        profitRatio = profitRatio ?: 0.0,
        isOpen = isOpen == true || closeDate == null,
        leverage = leverage,
        isShort = isShort == true,
        enterTag = enterTag?.takeIf { it.isNotBlank() },
        exitReason = exitReason?.takeIf { it.isNotBlank() },
        feeOpenCost = fees(entry = true, rate = feeOpen),
        feeOpenCurrency = stakeCurrency,
        feeCloseCost = fees(entry = false, rate = feeClose),
        feeCloseCurrency = stakeCurrency,
        fundingFees = fundingFees,
        maxRate = maxRate,
        minRate = minRate,
        feeOpenRate = feeOpen,
        feeCloseRate = feeClose
    )
}

private fun BacktestTradeDto.fills(id: Int): List<Fill> = orders.orEmpty().mapIndexedNotNull { i, order ->
    if (order.filledTs == null) return@mapIndexedNotNull null
    Fill(
        botId = BACKTEST_BOT_ID,
        tradeId = id,
        pair = pair,
        isShort = isShort == true,
        orderId = "$id-${i + 1}",
        side = order.side.orEmpty(),
        amount = order.amount ?: 0.0,
        safePrice = order.safePrice ?: 0.0,
        orderTimestamp = order.filledTs,
        orderTag = order.tag
    )
}

/** Only to work the figures out with; the snapshot leaves it behind. */
private val NoBot = Bot(id = BACKTEST_BOT_ID, name = "", apiUrl = "", username = "", password = "")

/**
 * The result as the Stats pages read a bot. The run's own figures are FreqTrade's from the report;
 * what it doesn't have (the drawdown it ended in, the long and short halves) is worked out from the
 * trades with the app's port of FreqTrade's statistics.
 */
fun BacktestStrategyDto.toDomain(filename: String, strategy: String): BacktestResult {
    val stake = stakeCurrency.orEmpty()
    val starting = startingBalance ?: 0.0
    val byOpen = trades.sortedBy { it.openDate }
    val domainTrades = byOpen.mapIndexed { i, trade -> trade.toDomain(i + 1, stake) }
    val fills = byOpen.flatMapIndexed { i, trade -> trade.fills(i + 1) }

    val opens = domainTrades.mapNotNull { tradeTimeMs(it.openDate) }
    val closes = domainTrades.mapNotNull { t -> t.closeDate?.let { tradeTimeMs(it) } }
    val fromMs = fromTs?.toLong() ?: opens.minOrNull() ?: 0L
    val toMs = maxOf(toTs?.toLong() ?: 0L, closes.maxOrNull() ?: 0L, fromMs)

    val shorts = (tradeCountShort ?: 0) > 0 || domainTrades.any { it.isShort }
    val base = BotGeneralInfo(
        bot = NoBot,
        strategy = strategy,
        stakeAmount = (stakeAmount as? JsonPrimitive)?.contentOrNull.orEmpty(),
        stakeCurrency = stake,
        tradingMode = tradingMode.orEmpty(),
        marginMode = marginMode.orEmpty(),
        maxOpenTrades = (maxOpenTradesSetting ?: maxOpenTrades)?.toInt() ?: 0,
        shortAllowed = shorts,
        timeframe = timeframe.orEmpty(),
        runmode = "backtest",
        trailingStop = trailingStop == true,
        trailingStopPositive = trailingStopPositive,
        trailingStopPositiveOffset = trailingStopPositiveOffset,
        trailingOnlyOffsetIsReached = trailingOnlyOffsetIsReached == true,
        useCustomStoploss = useCustomStoploss == true,
        stoploss = stoploss,
        botStartDate = utcFromMs(fromMs)
    )
    val computed = periodProfitStats(
        info = if (shorts) base.copy(longInfo = base, shortInfo = base) else base,
        // From the start of time: every trade, and nothing counted as closed before.
        window = PeriodWindow(Long.MIN_VALUE, null),
        trades = domainTrades,
        fills = fills,
        startingBalance = starting,
        span = fromMs..toMs
    )
    // Not Calmar: FreqTrade before 2026.12 saved it 5.2 times too high (calmarRatio), and the file doesn't say which wrote it.
    // Without a closed trade FreqTrade fills some of these with 0 and some with -100.
    val info = if (domainTrades.isEmpty()) computed else computed.copy(
        profitClosedCoin = profitTotalAbs ?: computed.profitClosedCoin,
        profitClosedRatioMean = profitMean ?: computed.profitClosedRatioMean,
        profitClosedRatio = profitTotal ?: computed.profitClosedRatio,
        profitAllCoin = profitTotalAbs ?: computed.profitAllCoin,
        profitAllRatioMean = profitMean ?: computed.profitAllRatioMean,
        profitAllRatio = profitTotal ?: computed.profitAllRatio,
        profitFactor = profitFactor ?: computed.profitFactor,
        expectancy = expectancy ?: computed.expectancy,
        expectancyRatio = expectancyRatio ?: computed.expectancyRatio,
        tradingVolume = totalVolume ?: computed.tradingVolume,
        cagr = cagr ?: computed.cagr,
        sharpe = sharpe ?: computed.sharpe,
        sortino = sortino ?: computed.sortino,
        sqn = sqn ?: computed.sqn,
        maxDrawdownPct = maxDrawdownAccount?.let { it * 100.0 } ?: computed.maxDrawdownPct,
        maxDrawdownAbs = maxDrawdownAbs ?: computed.maxDrawdownAbs,
        maxDrawdownStart = drawdownStart?.let(::utc) ?: computed.maxDrawdownStart,
        maxDrawdownEnd = drawdownEnd?.let(::utc) ?: computed.maxDrawdownEnd
    )
    val final = finalBalance ?: (starting + info.profitClosedCoin)
    return BacktestResult(
        filename = filename,
        strategy = strategy,
        info = info.toSnapshot(),
        trades = domainTrades,
        fills = fills,
        balance = BalanceInfo(
            total = final,
            stakeCurrency = stake,
            startingCapitalRatio = info.profitClosedRatio,
            startingCapital = starting,
            managedTotal = final
        ),
        equity = WalletHistory(closedEquity(domainTrades, starting, fromMs), captureStartMs = null, stakeCurrency = stake),
        report = BacktestReport(
            pValue = pValue,
            marketChange = marketChange,
            draws = draws ?: domainTrades.count { !it.isOpen && it.profitAbs == 0.0 },
            rejectedSignals = rejectedSignals,
            timedOutEntries = timedOutEntries,
            timedOutExits = timedOutExits,
            cancelledTradeEntries = cancelledTradeEntries,
            cancelledEntryOrders = cancelledEntryOrders,
            replacedEntryOrders = replacedEntryOrders,
            minBalance = minBalance?.takeIf { domainTrades.isNotEmpty() },
            maxBalance = maxBalance?.takeIf { domainTrades.isNotEmpty() },
            walletDrawdown = walletStats?.maxDrawdownAccount,
            walletDrawdownAbs = walletStats?.maxDrawdownAbs
        ),
        settings = settingsUsed(),
        fromMs = fromMs,
        toMs = toMs
    )
}

/** The starting balance, then what each close made of it. */
private fun closedEquity(trades: List<Trade>, starting: Double, fromMs: Long): List<WalletPoint> {
    var balance = starting
    val closed = trades.mapNotNull { t -> t.closeDate?.let { tradeTimeMs(it) }?.let { it to t.profitAbs } }.sortedBy { it.first }
    return listOf(WalletPoint(fromMs, starting)) + closed.groupBy({ it.first }, { it.second }).map { (at, profits) ->
        balance += profits.sum()
        WalletPoint(at, balance)
    }
}

/** FreqTrade's `minimal_roi`: the ratio to take from each minute on, the earliest first. */
internal fun roiSteps(minimalRoi: Map<String, Double?>): List<Pair<Int, Double>> =
    minimalRoi.entries.mapNotNull { (minutes, ratio) -> ratio?.let { (minutes.toIntOrNull() ?: 0) to it } }.sortedBy { it.first }

private fun BacktestStrategyDto.settingsUsed(): List<BacktestSetting> = buildList {
    fun add(setting: Pair<String, String>, isAmount: Boolean = false) = add(BacktestSetting(setting.first, setting.second, isAmount))
    fun onOff(name: String, value: Boolean?) = value?.let { add(name to if (it) "On" else "Off") }
    fun percent(value: Double) = "${plain(kotlin.math.round(value * 1e6) / 1e4)}%"
    timerange?.takeIf { it.isNotBlank() }?.let { add("Timerange" to it) }
    timeframe?.takeIf { it.isNotBlank() }?.let { add("Timeframe" to it) }
    timeframeDetail?.takeIf { it.isNotBlank() }?.let { add("Detail timeframe" to it) }
    tradingMode?.takeIf { it.isNotBlank() }?.let { add("Trading mode" to listOfNotNull(it, marginMode?.takeIf(String::isNotBlank)).joinToString(" ")) }
    startingBalance?.let { add("Starting balance" to "${plain(it)} ${stakeCurrency.orEmpty()}".trim(), isAmount = true) }
    (stakeAmount as? JsonPrimitive)?.contentOrNull?.let { stake ->
        val amount = stake.toDoubleOrNull()
        // "100.0" and "100" are one stake, and Compare goes by the text. A small one stays as it's written ("0.0005").
        val text = amount?.takeIf { it == kotlin.math.floor(it) }?.let(::plain) ?: stake
        add("Stake" to if (amount != null) "$text ${stakeCurrency.orEmpty()}".trim() else stake, isAmount = amount != null)
    }
    (maxOpenTradesSetting ?: maxOpenTrades)?.let { add("Max open trades" to if (it < 0) "No limit" else plain(it)) }
    if (pairlist.isNotEmpty()) add("Pairs" to pairlist.size.toString())
    trades.firstOrNull()?.feeOpen?.let { add("Fee" to percent(it)) }
    stoploss?.let { add("Stoploss" to percent(it)) }
    onOff("Custom stoploss", useCustomStoploss)
    onOff("Trailing stop", trailingStop)
    if (trailingStop == true) {
        trailingStopPositive?.let { add("Trailing stop, once positive" to percent(it)) }
        trailingStopPositiveOffset?.let { add("Trailing offset" to percent(it)) }
        onOff("Trail only past the offset", trailingOnlyOffsetIsReached)
    }
    roiSteps(minimalRoi).takeIf { it.isNotEmpty() }
        ?.let { steps -> add("ROI" to steps.joinToString(", ") { (minutes, ratio) -> "${percent(ratio)} from $minutes min" }) }
    onOff("Exit signals", useExitSignal)
    onOff("Exit signals only in profit", exitProfitOnly)
    if (exitProfitOnly == true) exitProfitOffset?.let { add("Profit they need" to percent(it)) }
    onOff("Entry signal keeps past ROI", ignoreRoiIfEntrySignal)
    onOff("Protections", enableProtections)
    freqaiModel?.takeIf { it.isNotBlank() }?.let { add("FreqAI model" to it) }
}

/** Without a ".0" on whole numbers, the same on every platform. */
private fun plain(value: Double): String =
    if (value == kotlin.math.floor(value) && kotlin.math.abs(value) < 1e15) value.toLong().toString() else value.toString()

/**
 * `GET /backtest/history/{file}/{strategy}/wallet`: a row per candle, hundreds of thousands for a
 * long run. Read row by row into points, so it never holds the rows as JSON. `market_change` answers
 * the same way, its value in `rel_mean`.
 */
@Serializable(with = BacktestWalletSerializer::class)
class BacktestWalletDto(val points: List<WalletPoint>)

internal object BacktestWalletSerializer : KSerializer<BacktestWalletDto> {
    private val names = ListSerializer(String.serializer())

    override val descriptor: SerialDescriptor = buildClassSerialDescriptor("BacktestWallet") {
        element("columns", names.descriptor, isOptional = true)
        element("data", ListSerializer(JsonArray.serializer()).descriptor, isOptional = true)
    }

    override fun deserialize(decoder: Decoder): BacktestWalletDto = decoder.decodeStructure(descriptor) {
        var time = -1
        var total = -1
        var points = emptyList<WalletPoint>()
        while (true) {
            when (decodeElementIndex(descriptor)) {
                // FreqTrade sends the columns before the rows.
                0 -> decodeSerializableElement(descriptor, 0, names).let {
                    time = it.indexOf("__date_ts")
                    total = it.indexOfFirst { name -> name == "total_quote" || name == "rel_mean" }
                }
                1 -> points = decodeSerializableElement(descriptor, 1, Rows(time, total))
                CompositeDecoder.DECODE_DONE -> break
            }
        }
        BacktestWalletDto(points)
    }

    override fun serialize(encoder: Encoder, value: BacktestWalletDto) = error("Only read")

    private class Rows(private val time: Int, private val total: Int) : KSerializer<List<WalletPoint>> {
        override val descriptor: SerialDescriptor = ListSerializer(JsonArray.serializer()).descriptor

        override fun deserialize(decoder: Decoder): List<WalletPoint> = decoder.decodeStructure(descriptor) {
            buildList {
                while (true) {
                    val index = decodeElementIndex(descriptor)
                    if (index == CompositeDecoder.DECODE_DONE) break
                    val row = decodeSerializableElement(descriptor, index, JsonArray.serializer())
                    val at = (row.getOrNull(time) as? JsonPrimitive)?.longOrNull ?: continue
                    val worth = (row.getOrNull(total) as? JsonPrimitive)?.doubleOrNull ?: continue
                    add(WalletPoint(at, worth))
                }
            }
        }

        override fun serialize(encoder: Encoder, value: List<WalletPoint>) = error("Only read")
    }
}

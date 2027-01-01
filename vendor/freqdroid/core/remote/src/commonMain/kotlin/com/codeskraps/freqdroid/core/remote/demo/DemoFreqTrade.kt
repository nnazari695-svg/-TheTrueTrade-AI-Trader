package com.codeskraps.freqdroid.core.remote.demo

import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.core.remote.demo.DemoMarket.HOUR_MS
import com.codeskraps.freqdroid.core.remote.dto.AllProfitDto
import com.codeskraps.freqdroid.core.remote.dto.BalancesDto
import com.codeskraps.freqdroid.core.remote.dto.BlacklistDto
import com.codeskraps.freqdroid.core.remote.dto.BotConfigDto
import com.codeskraps.freqdroid.core.remote.dto.CountDto
import com.codeskraps.freqdroid.core.remote.dto.DailyDto
import com.codeskraps.freqdroid.core.remote.dto.DailyRowDto
import com.codeskraps.freqdroid.core.remote.dto.CurrencyBalanceDto
import com.codeskraps.freqdroid.core.remote.dto.DeleteTradeResponse
import com.codeskraps.freqdroid.core.remote.dto.EntryStatsDto
import com.codeskraps.freqdroid.core.remote.dto.ExitStatsDto
import com.codeskraps.freqdroid.core.remote.dto.ForceEnterPayload
import com.codeskraps.freqdroid.core.remote.dto.ForceExitPayload
import com.codeskraps.freqdroid.core.remote.dto.HealthDto
import com.codeskraps.freqdroid.core.remote.dto.LogsResponseDto
import com.codeskraps.freqdroid.core.remote.dto.MixTagStatsDto
import com.codeskraps.freqdroid.core.remote.dto.PairCandlesDto
import com.codeskraps.freqdroid.core.remote.dto.PairLockDto
import com.codeskraps.freqdroid.core.remote.dto.LockPayloadDto
import com.codeskraps.freqdroid.core.remote.dto.PairLocksResponseDto
import com.codeskraps.freqdroid.core.remote.dto.PerformanceEntryDto
import com.codeskraps.freqdroid.core.remote.dto.ProfitDto
import com.codeskraps.freqdroid.core.remote.dto.ResultMsg
import com.codeskraps.freqdroid.core.remote.dto.StatusResponse
import com.codeskraps.freqdroid.core.remote.dto.CustomDataEntryDto
import com.codeskraps.freqdroid.core.remote.dto.StrategyDto
import com.codeskraps.freqdroid.core.remote.dto.SysInfoDto
import com.codeskraps.freqdroid.core.remote.dto.TradeCustomDataDto
import com.codeskraps.freqdroid.core.remote.dto.StrategyParamDto
import com.codeskraps.freqdroid.core.remote.dto.TradeDetailDto
import com.codeskraps.freqdroid.core.remote.dto.TradeDto
import com.codeskraps.freqdroid.core.remote.dto.TradeOrderDto
import com.codeskraps.freqdroid.core.remote.dto.TradesResponse
import com.codeskraps.freqdroid.core.remote.dto.WalletHistoryDto
import com.codeskraps.freqdroid.core.remote.dto.WhitelistDto
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sqrt
import kotlin.time.Clock
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/**
 * A simulated FreqTrade bot for [com.codeskraps.freqdroid.domain.model.DemoBot], answering
 * every API call in memory with the same DTOs a real bot's JSON would decode into.
 *
 * Trades follow a fixed schedule: one trade every [SLOT_MS] since [ANCHOR_MS], each with a pair,
 * an open time and a close time worked out from [DemoMarket]'s prices. So the history is the same
 * after a restart (it has to be: the app caches closed trades by id), and trades open and close by
 * themselves as time passes. Force entries, exits, deletions, blacklist and lock changes are kept
 * in memory only and are gone after a restart.
 */
@OptIn(ExperimentalTime::class)
internal class DemoFreqTrade(
    private val now: () -> Long = { Clock.System.now().toEpochMilliseconds() }
) {
    /** A fill after the first entry: an add (DCA) or a partial exit, with its order tag. */
    private class Leg(val ms: Long, val amount: Double, val rate: Double, val tag: String)

    private class SimTrade(
        val id: Int,
        val pair: Int,
        val openMs: Long,
        val firstRate: Double,
        val firstAmount: Double,
        val enterTag: String,
        val closeMs: Long?,
        val closeRate: Double?,
        val exitReason: String?,
        val isShort: Boolean = false,
        val adds: List<Leg> = emptyList(),
        val partials: List<Leg> = emptyList()
    ) {
        val isOpen: Boolean get() = closeMs == null
        val amount: Double get() = firstAmount + adds.sumOf { it.amount }
        val stake: Double get() = firstAmount * firstRate + adds.sumOf { it.amount * it.rate }
        // FreqTrade's open_rate is the average entry once a trade has adds.
        val openRate: Double get() = if (adds.isEmpty()) firstRate else DemoMarket.round(pair, stake / amount)
        val cost: Double get() = stake * (1 + FEE)
        val remaining: Double get() = amount - partials.sumOf { it.amount }
        val symbol: String get() = DemoMarket.pairs[pair].symbol
        val entrySide: String get() = if (isShort) "sell" else "buy"
        val exitSide: String get() = if (isShort) "buy" else "sell"

        fun profitAbs(currentRate: Double): Double {
            val exitRate = closeRate ?: currentRate
            return if (isShort) {
                // Sold at the entries, bought back at the partial exits and the close.
                stake * (1 - FEE) - partials.sumOf { it.amount * it.rate * (1 + FEE) } - remaining * exitRate * (1 + FEE)
            } else {
                partials.sumOf { it.amount * it.rate * (1 - FEE) } + remaining * exitRate * (1 - FEE) - cost
            }
        }

        /** What the open part of the trade is up or down at [rate], fees left out. */
        fun unrealized(rate: Double): Double = remaining * (rate - openRate) * if (isShort) -1 else 1

        /** The trade as it stood at [at]: later adds, partial exits and its close not yet there. */
        fun asOf(at: Long): SimTrade {
            val closed = closeMs != null && closeMs <= at
            return copy(
                closeMs = if (closed) closeMs else null,
                closeRate = if (closed) closeRate else null,
                exitReason = if (closed) exitReason else null,
                adds = adds.filter { it.ms <= at },
                partials = partials.filter { it.ms <= at }
            )
        }

        fun copy(
            closeMs: Long? = this.closeMs,
            closeRate: Double? = this.closeRate,
            exitReason: String? = this.exitReason,
            adds: List<Leg> = this.adds,
            partials: List<Leg> = this.partials
        ) = SimTrade(id, pair, openMs, firstRate, firstAmount, enterTag, closeMs, closeRate, exitReason, isShort, adds, partials)
    }

    private class ForcedExit(val ms: Long, val rate: Double)

    private val mutex = Mutex()
    private val botStartMs = now() - WINDOW_MS
    private val slotCache = HashMap<Long, SimTrade>()

    private var running = true
    // FreqTrade's PAUSED: the loop runs, no new entries. /start clears it, /stop wins over it.
    private var paused = false
    private val blacklist = mutableListOf("LUNA/USDT", "FTT/USDT")
    private val forced = HashMap<Int, ForcedExit>()
    private val partials = HashMap<Int, MutableList<Leg>>()
    private val deleted = HashSet<Int>()
    private val deletedLocks = HashSet<Int>()
    private val manualLocks = mutableListOf<PairLockDto>()
    private var nextLockId = MANUAL_LOCK_ID_START
    private val manual = mutableListOf<SimTrade>()
    private var nextManualId = MANUAL_ID_START

    // ---- schedule ----

    private fun slot(k: Long): SimTrade = slotCache.getOrPut(k) {
        val ki = k.toInt()
        val pair = ((k * 3) % DemoMarket.pairs.size).toInt()
        // About one trade in four is a short: it wins when the price falls.
        val short = DemoMarket.unit(ki, 18) < 0.25
        val dir = if (short) -1.0 else 1.0
        // A modest strategy, winning about three trades in five: pick the entry hour (within the slot)
        // and the exit hour so the trade's outcome matches, or the closest there is.
        val win = DemoMarket.unit(ki, 12) < 0.6
        val slotStart = minuteFloor(ANCHOR_MS + k * SLOT_MS + (DemoMarket.unit(ki, 11) * 50).toLong() * 60_000)
        val extraMinutes = (DemoMarket.unit(ki, 14) * 50).toLong() * 60_000
        val firstOffset = (DemoMarket.unit(ki, 17) * 6).toInt()
        val firstHours = 8 + (DemoMarket.unit(ki, 13) * 12).toInt()
        var openMs = slotStart + firstOffset * HOUR_MS
        var closeMs = openMs + firstHours * HOUR_MS + extraMinutes
        var bestScore = Double.MAX_VALUE
        search@ for (o in 0 until 6) {
            val candidateOpen = slotStart + ((firstOffset + o) % 6) * HOUR_MS
            val candidateRate = DemoMarket.price(pair, candidateOpen)
            for (d in 0..32) {
                val candidateClose = candidateOpen + (8 + (firstHours - 8 + d) % 33) * HOUR_MS + extraMinutes
                val r = (DemoMarket.price(pair, candidateClose) / candidateRate - 1) * dir
                val inRange = if (win) r in 0.006..0.035 else r in -0.03..-0.006
                // Out of range: how far from a typical win (+1.5%) or loss (-1.3%).
                val score = if (inRange) 0.0 else kotlin.math.abs(r - if (win) 0.015 else -0.013)
                if (score < bestScore) {
                    bestScore = score
                    openMs = candidateOpen
                    closeMs = candidateClose
                    if (inRange) break@search
                }
            }
        }
        val openRate = DemoMarket.price(pair, openMs)
        val closeRate = DemoMarket.price(pair, closeMs)
        val won = (closeRate - openRate) * dir > 0
        val pick = DemoMarket.unit(ki, 15)
        val reason = if (won) {
            when {
                pick < 0.5 -> "roi"
                pick < 0.8 -> "exit_signal"
                else -> "trailing_stop_loss"
            }
        } else {
            if (pick < 0.6) "stop_loss" else "exit_signal"
        }
        val firstAmount = roundAmount(STAKE / openRate)
        val held = closeMs - openMs
        // Position adjustment, as a DCA strategy would: one trade in four adds half its stake at the
        // worst price in the first half of the trade, and one in five takes a third off at the
        // best price in its last half.
        fun pick(from: Double, to: Double, better: (Double, Double) -> Boolean): kotlin.Pair<Long, Double> {
            var bestMs = minuteFloor(openMs + (held * from).toLong())
            var bestRate = DemoMarket.price(pair, bestMs)
            var ms = bestMs
            while (ms < openMs + held * to) {
                val rate = DemoMarket.price(pair, ms)
                if (better(rate, bestRate)) { bestMs = ms; bestRate = rate }
                ms += HOUR_MS / 4
            }
            return bestMs to bestRate
        }
        val adds = if (DemoMarket.unit(ki, 19) < 0.25) {
            val (ms, rate) = pick(0.15, 0.5) { a, b -> (a - b) * dir < 0 }
            listOf(Leg(ms, roundAmount(STAKE / 2 / rate), rate, "dca"))
        } else {
            emptyList()
        }
        val trims = if (DemoMarket.unit(ki, 21) < 0.2) {
            val (ms, rate) = pick(0.5, 0.9) { a, b -> (a - b) * dir > 0 }
            val amount = roundAmount((firstAmount + adds.sumOf { it.amount }) / 3)
            listOf(Leg(ms, amount, rate, "take_partial"))
        } else {
            emptyList()
        }
        SimTrade(
            id = ki + 1,
            pair = pair,
            openMs = openMs,
            firstRate = openRate,
            firstAmount = firstAmount,
            enterTag = ENTER_TAGS[(DemoMarket.unit(ki, 16) * ENTER_TAGS.size).toInt()],
            closeMs = closeMs,
            closeRate = closeRate,
            exitReason = reason,
            isShort = short,
            adds = adds,
            partials = trims
        )
    }

    /** Every trade as of [at]: the schedule in the window, the user's own trades, their changes. */
    private fun tradesAt(at: Long): List<SimTrade> {
        val firstSlot = max(0L, (at - WINDOW_MS - ANCHOR_MS) / SLOT_MS)
        val lastSlot = (at - ANCHOR_MS) / SLOT_MS
        val scheduled = (firstSlot..lastSlot).map { slot(it) }
            .filter { it.openMs <= at && it.openMs >= at - WINDOW_MS }
        return (scheduled + manual)
            .filter { it.id !in deleted }
            .map { t -> applyChanges(t, at) }
            .sortedBy { it.id }
    }

    /**
     * The trade as of [at]: still open if its close is later, then the user's exits. Once the
     * user has exited some or all of it, the schedule's later adds and partial exits are off.
     */
    private fun applyChanges(t: SimTrade, at: Long): SimTrade {
        var trade = t.asOf(at)
        val p = partials[t.id]
        val f = forced[t.id]
        val userFrom = listOfNotNull(p?.minOf { it.ms }, f?.ms).minOrNull()
        if (userFrom != null && (trade.closeMs == null || userFrom < trade.closeMs)) {
            trade = trade.copy(adds = trade.adds.filter { it.ms < userFrom }, partials = trade.partials.filter { it.ms < userFrom })
        }
        if (f != null && (trade.closeMs == null || f.ms < trade.closeMs)) {
            trade = trade.copy(closeMs = f.ms, closeRate = f.rate, exitReason = "force_exit")
        }
        return if (p != null) trade.copy(partials = trade.partials + p) else trade
    }

    private fun closedTrades(at: Long) = tradesAt(at).filter { !it.isOpen }.sortedBy { it.closeMs }
    private fun openTrades(at: Long) = tradesAt(at).filter { it.isOpen }

    // ---- DTOs ----

    // One entry in three is a limit order that waits two candles before it fills, as on a real
    // bot: placed at order_timestamp, filled at order_filled_timestamp (the trade's open).
    private fun ordersOf(t: SimTrade): List<TradeOrderDto> = buildList {
        val placed = if (t.id % 3 == 0) t.openMs - 2 * HOUR_MS else t.openMs
        add(
            TradeOrderDto(
                "demo-${t.id}-entry", t.entrySide, t.firstAmount, t.firstRate, placed, t.enterTag, false,
                orderType = if (placed < t.openMs) "limit" else "market", orderFilledTimestamp = t.openMs
            )
        )
        val legs = t.adds.mapIndexed { i, a -> Triple("add-${i + 1}", t.entrySide, a) } +
            t.partials.mapIndexed { i, e -> Triple("exit-${i + 1}", t.exitSide, e) }
        legs.sortedBy { it.third.ms }.forEach { (name, side, leg) ->
            add(TradeOrderDto("demo-${t.id}-$name", side, leg.amount, leg.rate, leg.ms, leg.tag, false, orderType = "market", orderFilledTimestamp = leg.ms))
        }
        if (!t.isOpen) {
            add(TradeOrderDto("demo-${t.id}-exit", t.exitSide, t.remaining, t.closeRate!!, t.closeMs, t.exitReason, false, orderFilledTimestamp = t.closeMs))
        }
    }

    // Below the entry for a long, above it for a short.
    private fun stopRate(t: SimTrade) = DemoMarket.round(t.pair, t.openRate * (1 + if (t.isShort) -STOPLOSS else STOPLOSS))

    /** The lowest and highest price [t] saw while open, sampled every 15 minutes. */
    private fun priceRange(t: SimTrade, at: Long): Pair<Double, Double> {
        val end = t.closeMs ?: at
        var minRate = t.openRate
        var maxRate = t.openRate
        var ms = t.openMs
        while (ms <= end) {
            val p = DemoMarket.price(t.pair, ms)
            minRate = min(minRate, p)
            maxRate = max(maxRate, p)
            ms += HOUR_MS / 4
        }
        t.closeRate?.let { minRate = min(minRate, it); maxRate = max(maxRate, it) }
        return minRate to maxRate
    }

    private fun tradeDto(t: SimTrade, at: Long): TradeDto {
        val current = DemoMarket.price(t.pair, at)
        val profit = t.profitAbs(current)
        val range = priceRange(t, at)
        return TradeDto(
            tradeId = t.id,
            pair = t.symbol,
            stakeAmount = cents(t.stake),
            amount = t.remaining,
            openDate = formatDate(t.openMs),
            closeDate = t.closeMs?.let { formatDate(it) },
            openRate = t.openRate,
            closeRate = t.closeRate,
            profitAbs = money(profit),
            profitRatio = ratio(profit / t.cost),
            isOpen = t.isOpen,
            leverage = 1.0,
            isShort = t.isShort,
            enterTag = t.enterTag,
            exitReason = t.exitReason,
            orders = ordersOf(t),
            hasOpenOrders = false,
            feeOpen = FEE,
            feeClose = FEE,
            feeOpenCost = money(t.stake * FEE),
            feeOpenCurrency = STAKE_CURRENCY,
            feeCloseCost = t.closeRate?.let { money(t.remaining * it * FEE) },
            feeCloseCurrency = if (t.isOpen) null else STAKE_CURRENCY,
            minRate = range.first,
            maxRate = range.second,
            currentRate = if (t.isOpen) current else null,
            totalProfitAbs = if (t.isOpen) money(profit) else null,
            totalProfitRatio = if (t.isOpen) ratio(profit / t.cost) else null,
            stoplossCurrentDistRatio = if (t.isOpen) ratio((stopRate(t) - current) / current) else null
        )
    }

    private fun detailDto(t: SimTrade, at: Long): TradeDetailDto {
        val current = DemoMarket.price(t.pair, at)
        val profit = t.profitAbs(current)
        val (minRate, maxRate) = priceRange(t, at)
        return TradeDetailDto(
            tradeId = t.id,
            pair = t.symbol,
            isOpen = t.isOpen,
            isShort = t.isShort,
            openDate = formatDate(t.openMs),
            openDateTimestamp = t.openMs,
            enterTag = t.enterTag,
            stakeAmount = cents(t.stake),
            leverage = 1.0,
            amount = t.remaining,
            openRate = t.openRate,
            closeRate = t.closeRate,
            closeDate = t.closeMs?.let { formatDate(it) },
            closeDateTimestamp = t.closeMs,
            exitReason = t.exitReason,
            profitRatio = ratio(profit / t.cost),
            profitAbs = money(profit),
            minRate = minRate,
            maxRate = maxRate,
            feeOpen = FEE,
            feeOpenCost = money(t.stake * FEE),
            feeOpenCurrency = STAKE_CURRENCY,
            feeClose = if (t.isOpen) null else FEE,
            feeCloseCost = t.closeRate?.let { money(t.remaining * it * FEE) },
            feeCloseCurrency = if (t.isOpen) null else STAKE_CURRENCY,
            stopLossAbs = stopRate(t),
            stopLossRatio = STOPLOSS,
            initialStopLossAbs = stopRate(t),
            initialStopLossRatio = STOPLOSS,
            openTradeValue = money(t.cost),
            tradingMode = TRADING_MODE,
            orders = ordersOf(t),
            hasOpenOrders = false,
            currentRate = if (t.isOpen) current else null,
            totalProfitAbs = if (t.isOpen) money(profit) else null,
            totalProfitRatio = if (t.isOpen) ratio(profit / t.cost) else null,
            stoplossCurrentDistRatio = if (t.isOpen) ratio((stopRate(t) - current) / current) else null
        )
    }

    private fun findTrade(id: Int, at: Long): SimTrade =
        tradesAt(at).firstOrNull { it.id == id } ?: throw BotApiException("invalid argument", 400)

    // ---- API ----

    suspend fun config(): BotConfigDto = mutex.withLock {
        BotConfigDto(
            dryRun = true,
            stakeCurrency = STAKE_CURRENCY,
            version = VERSION,
            apiVersionRaw = API_VERSION,
            strategy = "DemoStrategy",
            stakeAmountRaw = JsonPrimitive(STAKE),
            maxOpenTradesRaw = JsonPrimitive(MAX_OPEN_TRADES),
            exchange = "binance",
            tradingMode = TRADING_MODE,
            marginMode = "isolated",
            forceEntryEnable = true,
            timeframe = "1h",
            timeframeMin = 60,
            state = stateName(),
            botName = DEMO_NAME,
            runmode = "dry_run",
            shortAllowed = true,
            availableCapital = STARTING_CAPITAL,
            positionAdjustmentEnable = true,
            maxEntryPositionAdjustmentRaw = JsonPrimitive(1),
            trailingStop = true,
            trailingStopPositive = 0.01,
            trailingStopPositiveOffset = 0.02,
            trailingOnlyOffsetIsReached = true,
            stoploss = STOPLOSS
        )
    }

    /**
     * `GET /trades/{id}/custom-data`: what DemoStrategy keeps on an open trade (a DCA count, a
     * stage, a target), so the Trade screen has some to show. Closed trades have none, as most
     * strategies only set data while a trade runs. An unknown trade is a 404, as on FreqTrade.
     */
    suspend fun customData(id: Int): List<TradeCustomDataDto> = mutex.withLock {
        val at = now()
        val t = tradesAt(at).firstOrNull { it.id == id }
            ?: throw BotApiException("No trade found for trade_id: $id", 404)
        if (!t.isOpen) return@withLock emptyList()
        fun iso(ms: Long) = formatDate(ms).replace(' ', 'T')
        val opened = iso(t.openMs)
        // Rewritten halfway through the trade so far, to the minute.
        val rewritten = iso(minuteFloor(t.openMs + (at - t.openMs) / 2))
        val dca = t.adds.size
        listOf(
            TradeCustomDataDto(
                tradeId = t.id,
                customData = listOf(
                    CustomDataEntryDto("dca_count", "int", JsonPrimitive(dca), opened, rewritten.takeIf { dca > 0 }),
                    CustomDataEntryDto("stage", "str", JsonPrimitive(if (dca > 0) "scaling" else "entry"), opened, rewritten),
                    CustomDataEntryDto("target_rate", "float", JsonPrimitive(roundAmount(t.openRate * 1.03)), opened)
                )
            )
        )
    }

    /** `GET /strategy/DemoStrategy`: a few hyperopt parameters, so the Summary has some to show. */
    fun strategy(): StrategyDto = StrategyDto(
        strategy = "DemoStrategy",
        timeframe = "1h",
        params = listOf(
            StrategyParamDto("IntParameter", "buy_ema_fast", "buy", JsonPrimitive(12)),
            StrategyParamDto("IntParameter", "buy_ema_slow", "buy", JsonPrimitive(26)),
            StrategyParamDto("IntParameter", "buy_rsi", "buy", JsonPrimitive(32)),
            StrategyParamDto("CategoricalParameter", "buy_trigger", "buy", JsonPrimitive("ema_cross")),
            StrategyParamDto("DecimalParameter", "sell_profit_offset", "sell", JsonPrimitive(0.012), decimals = 3),
            StrategyParamDto("IntParameter", "sell_rsi", "sell", JsonPrimitive(72)),
            StrategyParamDto("BooleanParameter", "use_cooldown", "protection", JsonPrimitive(true)),
            StrategyParamDto("IntParameter", "cooldown_lookback", "protection", JsonPrimitive(2))
        )
    )

    suspend fun trades(limit: Int, offset: Int): TradesResponse = mutex.withLock {
        val at = now()
        val closed = tradesAt(at).filter { !it.isOpen }
        val page = closed.drop(offset).take(limit).map { tradeDto(it, at) }
        TradesResponse(trades = page, tradesCount = page.size, totalTrades = closed.size)
    }

    suspend fun status(): List<TradeDto> = mutex.withLock {
        val at = now()
        openTrades(at).map { tradeDto(it, at) }
    }

    suspend fun trade(id: Int): TradeDetailDto = mutex.withLock {
        val at = now()
        detailDto(findTrade(id, at), at)
    }

    suspend fun reloadTrade(id: Int): TradeDto = mutex.withLock {
        val at = now()
        tradeDto(findTrade(id, at), at)
    }

    suspend fun profit(): ProfitDto = mutex.withLock { profitAt(now()) }

    suspend fun allProfit(): AllProfitDto = mutex.withLock {
        val p = profitAt(now())
        AllProfitDto(all = p, long = p, short = null)
    }

    private fun profitAt(at: Long): ProfitDto {
        val all = tradesAt(at)
        val closed = all.filter { !it.isOpen }.sortedBy { it.closeMs }
        val closedProfits = closed.map { it.profitAbs(0.0) }
        val closedRatios = closed.map { it.profitAbs(0.0) / it.cost }
        val allProfits = all.map { it.profitAbs(DemoMarket.price(it.pair, at)) }
        val allRatios = all.zip(allProfits) { t, p -> p / t.cost }
        val wins = closedProfits.filter { it > 0 }
        val losses = closedProfits.filter { it <= 0 }
        val closedCoin = closedProfits.sum()
        val allCoin = allProfits.sum()

        // Drawdown on the closed-profit balance curve.
        var balance = STARTING_CAPITAL
        var peak = balance
        var peakMs = closed.firstOrNull()?.openMs ?: at
        var maxDd = 0.0
        var maxDdPct = 0.0
        var maxDdStart = peakMs
        var maxDdEnd = peakMs
        closed.forEachIndexed { i, t ->
            balance += closedProfits[i]
            if (balance > peak) {
                peak = balance
                peakMs = t.closeMs!!
            }
            val dd = peak - balance
            if (dd > maxDd) {
                maxDd = dd
                maxDdPct = dd / peak
                maxDdStart = peakMs
                maxDdEnd = t.closeMs!!
            }
        }
        val currentDd = peak - balance

        // Daily returns for Sharpe and Sortino.
        val firstMs = all.minOfOrNull { it.openMs } ?: at
        val days = max(1L, (at - firstMs) / DAY_MS + 1).toInt()
        val daily = DoubleArray(days)
        closed.forEachIndexed { i, t ->
            val d = ((t.closeMs!! - firstMs) / DAY_MS).toInt().coerceIn(0, days - 1)
            daily[d] += closedProfits[i] / STARTING_CAPITAL
        }
        val mean = daily.average()
        val std = sqrt(daily.map { (it - mean).pow(2) }.average())
        val downside = sqrt(daily.map { min(0.0, it).pow(2) }.average())
        val sharpe = if (std > 0) mean / std * sqrt(365.0) else 0.0
        val sortino = if (downside > 0) mean / downside * sqrt(365.0) else 0.0
        val years = max(1.0, (at - firstMs).toDouble() / DAY_MS) / 365.0
        val cagr = ((STARTING_CAPITAL + closedCoin) / STARTING_CAPITAL).pow(1 / years) - 1
        val ratioMean = closedRatios.average().takeIf { it.isFinite() } ?: 0.0
        val ratioStd = sqrt(closedRatios.map { (it - ratioMean).pow(2) }.average()).takeIf { it.isFinite() } ?: 0.0
        val sqn = if (ratioStd > 0) sqrt(closedRatios.size.toDouble()) * ratioMean / ratioStd else 0.0

        // As FreqTrade's get_best_pair: the most profit in coin, and that over what its trades cost.
        val best = closed.groupBy { it.symbol }.maxByOrNull { (_, of) -> of.sumOf { it.profitAbs(0.0) } }
        val bestAbs = best?.value?.sumOf { it.profitAbs(0.0) } ?: 0.0
        val bestCost = best?.value?.sumOf { it.cost } ?: 0.0
        val avgDurationMs = closed.map { it.closeMs!! - it.openMs }.average().takeIf { it.isFinite() } ?: 0.0
        val avgWin = wins.average().takeIf { it.isFinite() } ?: 0.0
        val avgLoss = -(losses.average().takeIf { it.isFinite() } ?: 0.0)
        val winrate = if (closed.isEmpty()) 0.0 else wins.size.toDouble() / closed.size
        val first = all.minByOrNull { it.openMs }
        val latest = all.maxByOrNull { it.openMs }

        return ProfitDto(
            profitClosedCoin = money(closedCoin),
            profitClosedRatioMean = ratio(ratioMean),
            profitClosedRatio = ratio(closedCoin / STARTING_CAPITAL),
            profitAllCoin = money(allCoin),
            profitAllRatioMean = ratio(allRatios.average().takeIf { it.isFinite() } ?: 0.0),
            profitAllRatioSum = ratio(allRatios.sum()),
            profitAllRatio = ratio(allCoin / STARTING_CAPITAL),
            tradeCount = all.size,
            closedTradeCount = closed.size,
            winningTrades = wins.size,
            losingTrades = losses.size,
            avgDuration = formatDuration(avgDurationMs.toLong()),
            profitFactor = ratio(if (losses.isEmpty()) 0.0 else wins.sum() / -losses.sum()),
            winrate = ratio(winrate),
            expectancy = money(closedProfits.average().takeIf { it.isFinite() } ?: 0.0),
            expectancyRatio = ratio(if (avgLoss > 0) (1 + avgWin / avgLoss) * winrate - 1 else 0.0),
            tradingVolume = money(closed.sumOf { it.stake * 2 } + all.filter { it.isOpen }.sumOf { it.stake }),
            bestPair = best?.key.orEmpty(),
            bestPairProfitRatio = ratio(if (bestCost > 0) bestAbs / bestCost else 0.0),
            bestPairProfitAbs = money(bestAbs),
            cagr = ratio(cagr),
            calmar = ratio(if (maxDdPct > 0) cagr / maxDdPct else 0.0),
            sharpe = ratio(sharpe),
            sortino = ratio(sortino),
            sqn = ratio(sqn),
            maxDrawdownAbs = money(maxDd),
            maxDrawdownPct = ratio(maxDdPct),
            maxDrawdownStart = formatDate(maxDdStart),
            maxDrawdownEnd = formatDate(maxDdEnd),
            currentDrawdownAbs = money(currentDd),
            currentDrawdownPct = ratio(if (peak > 0) currentDd / peak else 0.0),
            currentDrawdownStart = formatDate(peakMs),
            botStartTimestamp = botStartMs,
            botStartDate = formatDate(botStartMs),
            firstTradeTimestamp = first?.openMs,
            firstTradeDate = first?.let { formatDate(it.openMs) }.orEmpty(),
            latestTradeTimestamp = latest?.openMs,
            latestTradeDate = latest?.let { formatDate(it.openMs) }.orEmpty()
        )
    }

    suspend fun count(): CountDto = mutex.withLock {
        val open = openTrades(now())
        CountDto(current = open.size, max = MAX_OPEN_TRADES, totalStake = cents(open.sumOf { it.stake }))
    }

    suspend fun balance(): BalancesDto = mutex.withLock {
        val at = now()
        val all = tradesAt(at)
        val open = all.filter { it.isOpen }
        // Each open trade holds its margin (what's left of its stake) and what it's up or down;
        // what its partial exits made is back in the free balance.
        val stakeFree = STARTING_CAPITAL +
            all.filter { !it.isOpen }.sumOf { it.profitAbs(0.0) } +
            open.sumOf { t ->
                val rate = DemoMarket.price(t.pair, at)
                t.profitAbs(rate) - t.unrealized(rate) - t.remaining * t.openRate
            }
        val positions = open.map { t ->
            val rate = DemoMarket.price(t.pair, at)
            val value = t.remaining * t.openRate + t.unrealized(rate)
            CurrencyBalanceDto(
                currency = DemoMarket.pairs[t.pair].base,
                balance = t.remaining,
                free = t.remaining,
                used = 0.0,
                estStake = money(value),
                estStakeBot = money(value),
                botOwned = t.remaining,
                stake = STAKE_CURRENCY,
                side = if (t.isShort) "short" else "long",
                isPosition = true,
                isBotManaged = true
            )
        }
        val usdt = CurrencyBalanceDto(
            currency = STAKE_CURRENCY,
            balance = money(stakeFree),
            free = money(stakeFree),
            used = 0.0,
            estStake = money(stakeFree),
            estStakeBot = money(stakeFree),
            botOwned = money(stakeFree),
            stake = STAKE_CURRENCY,
            isBotManaged = true
        )
        val total = stakeFree + positions.sumOf { it.estStake }
        BalancesDto(
            currencies = listOf(usdt) + positions,
            total = money(total),
            totalBot = money(total),
            stake = STAKE_CURRENCY,
            note = "Simulating a dry run (demo).",
            startingCapital = STARTING_CAPITAL,
            startingCapitalRatio = ratio((total - STARTING_CAPITAL) / STARTING_CAPITAL),
            startingCapitalPct = ((total - STARTING_CAPITAL) / STARTING_CAPITAL * 10_000).roundToLong() / 100.0
        )
    }

    suspend fun historicBalance(): WalletHistoryDto = mutex.withLock {
        val at = now()
        val all = tradesAt(at)
        val start = (at - WINDOW_MS) / HOUR_MS * HOUR_MS
        val rows = mutableListOf<JsonArray>()
        var t = start
        while (t <= at) {
            var total = STARTING_CAPITAL
            for (trade in all) {
                if (trade.openMs > t) continue
                total += trade.asOf(t).profitAbs(DemoMarket.price(trade.pair, t))
            }
            rows += JsonArray(listOf(JsonPrimitive(formatDate(t)), JsonPrimitive(t), JsonPrimitive(money(total))))
            t += HOUR_MS
        }
        WalletHistoryDto(
            columns = listOf("date", "__date_ts", "total_quote"),
            data = rows,
            length = rows.size,
            captureStartTs = start
        )
    }

    /**
     * `GET /sysinfo`: a 4-core host, its CPU drifting with the minute (it moves between visits
     * but stays the same for one) and RAM a little busier while more trades are open.
     */
    suspend fun sysInfo(): SysInfoDto = mutex.withLock {
        val at = now()
        val minute = at / 60_000
        val cores = List(4) { core -> 4.0 + ((minute * 7 + core * 13) % 23) }
        val avg = cores.average()
        val open = tradesAt(at).count { it.isOpen }
        SysInfoDto(
            cpuPct = cores,
            cpuAvg = avg,
            cpuCount = cores.size,
            cpuLoadAvg = mapOf("1m" to cents(avg / 25), "5m" to cents(avg / 30), "15m" to cents(avg / 32)),
            ramPct = 41.0 + open * 2.5
        )
    }

    /**
     * `/daily?timescale=1`: today's (UTC) closed profit and the balance before it. The demo runs
     * on `available_capital`, so FreqTrade's balance is the capital plus all closed profit.
     */
    suspend fun daily(): DailyDto = mutex.withLock {
        val at = now()
        val closed = tradesAt(at).filter { !it.isOpen }
        val dayStart = at - at % DAY_MS
        val total = STARTING_CAPITAL + closed.sumOf { it.profitAbs(0.0) }
        val today = closed.filter { it.closeMs!! >= dayStart }
        val todayProfit = today.sumOf { it.profitAbs(0.0) }
        val start = total - todayProfit
        DailyDto(
            data = listOf(
                DailyRowDto(
                    absProfit = cents(todayProfit),
                    startingBalance = cents(start),
                    relProfit = if (start > 0) todayProfit / start else 0.0,
                    tradeCount = today.size
                )
            )
        )
    }

    suspend fun health(): HealthDto = mutex.withLock {
        HealthDto(lastProcessTs = now() / 1000 - 3, botStartTs = botStartMs / 1000)
    }

    suspend fun performance(): List<PerformanceEntryDto> = mutex.withLock {
        grouped { it.symbol }.map { (key, s) -> PerformanceEntryDto(key, s.ratio, s.ratio * 100, s.abs, s.count) }
    }

    suspend fun entries(): List<EntryStatsDto> = mutex.withLock {
        grouped { it.enterTag }.map { (key, s) -> EntryStatsDto(key, s.ratio, s.ratio * 100, s.abs, s.count) }
    }

    suspend fun exits(): List<ExitStatsDto> = mutex.withLock {
        grouped { it.exitReason.orEmpty() }.map { (key, s) -> ExitStatsDto(key, s.ratio, s.ratio * 100, s.abs, s.count) }
    }

    suspend fun mixTags(): List<MixTagStatsDto> = mutex.withLock {
        grouped { "${it.enterTag} ${it.exitReason}" }.map { (key, s) -> MixTagStatsDto(key, s.ratio, s.ratio * 100, s.abs, s.count) }
    }

    private class Sums(val ratio: Double, val abs: Double, val count: Int)

    private fun grouped(key: (SimTrade) -> String): List<kotlin.Pair<String, Sums>> =
        closedTrades(now()).groupBy(key).map { (k, ts) ->
            k to Sums(
                ratio = ratio(ts.sumOf { it.profitAbs(0.0) / it.cost }),
                abs = money(ts.sumOf { it.profitAbs(0.0) }),
                count = ts.size
            )
        }.sortedByDescending { it.second.abs }

    suspend fun whitelist(): WhitelistDto = mutex.withLock {
        val list = DemoMarket.pairs.map { it.symbol }.filter { it !in blacklist }
        WhitelistDto(whitelist = list, whitelistLength = list.size, method = listOf("StaticPairList"))
    }

    suspend fun blacklist(): BlacklistDto = mutex.withLock { blacklistDto() }

    suspend fun addBlacklist(pairs: List<String>): BlacklistDto = mutex.withLock {
        pairs.map { it.trim().uppercase() }.filter { it.isNotEmpty() && it !in blacklist }.forEach { blacklist += it }
        blacklistDto()
    }

    suspend fun removeBlacklist(pairs: List<String>): BlacklistDto = mutex.withLock {
        blacklist.removeAll { it in pairs }
        blacklistDto()
    }

    private fun blacklistDto() = BlacklistDto(
        blacklist = blacklist.toList(),
        blacklistExpanded = blacklist.toList(),
        length = blacklist.size,
        method = listOf("StaticPairList")
    )

    suspend fun locks(): PairLocksResponseDto = mutex.withLock { locksDto(now()) }

    suspend fun deleteLock(id: Int): PairLocksResponseDto = mutex.withLock {
        deletedLocks += id
        locksDto(now())
    }

    /** `POST /locks`: manual locks, kept until they end or are deleted. */
    suspend fun addLocks(payload: List<LockPayloadDto>): PairLocksResponseDto = mutex.withLock {
        val at = now()
        payload.forEach { p ->
            if (DemoMarket.indexOf(p.pair) < 0) throw BotApiException("Pair ${p.pair} is not available on the demo bot.", 400)
            val until = runCatching { Instant.parse(p.until).toEpochMilliseconds() }
                .getOrElse { throw BotApiException("Invalid until: ${p.until}", 422) }
            manualLocks += PairLockDto(
                id = nextLockId++,
                pair = p.pair,
                lockTime = formatDate(at),
                lockTimestamp = at,
                lockEndTime = formatDate(until),
                lockEndTimestamp = until,
                reason = p.reason ?: "",
                side = p.side,
                active = true
            )
        }
        locksDto(at)
    }

    /** A 3-hour cooldown on each pair whose trade hit its stoploss, as a protection would set. */
    private fun locksDto(at: Long): PairLocksResponseDto {
        val locks = closedTrades(at)
            .filter { it.exitReason == "stop_loss" && it.closeMs!! + LOCK_MS > at && it.id !in deletedLocks }
            .map { t ->
                val end = t.closeMs!! + LOCK_MS
                PairLockDto(
                    id = t.id,
                    pair = t.symbol,
                    lockTime = formatDate(t.closeMs),
                    lockTimestamp = t.closeMs,
                    lockEndTime = formatDate(end),
                    lockEndTimestamp = end,
                    reason = "Stoploss cooldown",
                    side = "*",
                    active = true
                )
            }
        val manual = manualLocks.filter { it.lockEndTimestamp > at && it.id !in deletedLocks }
        val all = locks + manual
        return PairLocksResponseDto(lockCount = all.size, locks = all)
    }

    suspend fun logs(limit: Int): LogsResponseDto = mutex.withLock {
        val at = now()
        val events = mutableListOf<kotlin.Pair<Long, List<String>>>()
        for (t in tradesAt(at).filter { it.openMs > at - 2 * DAY_MS }) {
            events += t.openMs to listOf(
                "freqtrade.freqtradebot", "INFO",
                "${if (t.isShort) "Short" else "Long"} signal found: about create a new trade for ${t.symbol} with stake_amount: " +
                    "${money(t.firstAmount * t.firstRate)} and price: ${t.firstRate} ..."
            )
            t.closeMs?.let { close ->
                events += close to listOf(
                    "freqtrade.freqtradebot", "INFO",
                    "Exit for ${t.symbol} detected. Reason: ${t.exitReason}"
                )
            }
        }
        var beat = at / FIVE_MIN_MS * FIVE_MIN_MS
        repeat(12) {
            events += beat to listOf(
                "freqtrade.worker", "INFO",
                "Bot heartbeat. PID=1, version='$VERSION', state='${stateName().uppercase()}'"
            )
            beat -= FIVE_MIN_MS
        }
        val logs = events.sortedBy { it.first }.takeLast(limit).map { (ms, e) ->
            JsonArray(
                listOf(
                    JsonPrimitive(formatDate(ms)),
                    JsonPrimitive(ms / 1000.0),
                    JsonPrimitive(e[0]),
                    JsonPrimitive(e[1]),
                    JsonPrimitive(e[2])
                )
            )
        }
        LogsResponseDto(logCount = logs.size, logs = logs)
    }

    private val FOUR_HOURS_MS = 4 * HOUR_MS

    private val SIGNAL_COLUMNS = listOf("long", "short").flatMap { side ->
        listOf("enter_$side", "exit_$side", "_enter_${side}_signal_close", "_exit_${side}_signal_close")
    }.toSet()

    suspend fun pairCandles(pair: String, limit: Int, columns: List<String>?): PairCandlesDto = mutex.withLock {
        val index = DemoMarket.indexOf(pair)
        if (index < 0) throw BotApiException("No data for $pair, 1h in dry_run found.", 502)
        val at = now()
        val count = limit.coerceIn(1, 1500)
        // Enough for the 4h EMA 20 too.
        val warmup = 120
        val lastOpen = at / HOUR_MS * HOUR_MS
        val opens = (count + warmup - 1 downTo 0).map { lastOpen - it * HOUR_MS }
        val candles = opens.map { DemoMarket.candle(index, it, at) }
        val closes = candles.map { it.close }
        val ema20 = DemoMarket.ema(closes, 20)
        val rsi = DemoMarket.rsi(closes, 14)
        val macd = DemoMarket.macd(closes)
        // The 4h candles the strategy merges in, each from the hour that closes with it, as FreqTrade does.
        val fours = candles.groupBy { it.openMs / FOUR_HOURS_MS * FOUR_HOURS_MS }.filterValues { it.size == 4 }.toList()
        val fourCloses = fours.map { (_, hours) -> hours.last().close }
        val fourEma = DemoMarket.ema(fourCloses, 20)
        val fourRsi = DemoMarket.rsi(fourCloses, 14)
        val fourAt = fours.withIndex().associate { (i, four) -> four.first to i }
        val tradesForPair = tradesAt(at).filter { it.pair == index }
        // As FreqTrade: the signal fires on the candle before the trade opens (or closes) on the next.
        fun entryHours(short: Boolean) = tradesForPair.filter { it.isShort == short }
            .map { it.openMs / HOUR_MS * HOUR_MS - HOUR_MS }.toSet()
        fun exitHours(short: Boolean) = tradesForPair.filter { it.isShort == short }
            .mapNotNull { it.closeMs?.div(HOUR_MS)?.times(HOUR_MS)?.minus(HOUR_MS) }.toSet()
        val hours = listOf(false, true).associateWith { entryHours(it) to exitHours(it) }

        val allColumns = listOf(
            "date", "open", "high", "low", "close", "volume",
            "ema20", "rsi", "macd", "macdsignal", "enter_long", "exit_long",
            "_enter_long_signal_close", "_exit_long_signal_close", "enter_short", "exit_short",
            "_enter_short_signal_close", "_exit_short_signal_close",
            "date_4h", "open_4h", "high_4h", "low_4h", "close_4h", "volume_4h", "ema20_4h", "rsi_4h", "__date_ts"
        )
        // FreqTrade sends the signal columns whatever columns were asked for.
        val wanted = if (columns.isNullOrEmpty()) {
            allColumns
        } else {
            allColumns.filter { it in OHLCV || it in columns || it in SIGNAL_COLUMNS }
        }
        val rows = (warmup until candles.size).map { i ->
            val c = candles[i]
            val signals = hours.entries.flatMap { (short, h) ->
                val side = if (short) "short" else "long"
                val (entries, exits) = h
                listOf(
                    "enter_$side" to JsonPrimitive(if (c.openMs in entries) 1 else 0),
                    "exit_$side" to JsonPrimitive(if (c.openMs in exits) 1 else 0),
                    "_enter_${side}_signal_close" to number(c.close.takeIf { c.openMs in entries }),
                    "_exit_${side}_signal_close" to number(c.close.takeIf { c.openMs in exits })
                )
            }.toMap()
            val four = fourAt[(c.openMs + HOUR_MS) / FOUR_HOURS_MS * FOUR_HOURS_MS - FOUR_HOURS_MS]
            val fourHours = four?.let { fours[it].second }
            val values = signals + mapOf(
                "date_4h" to (four?.let { JsonPrimitive(formatDate(fours[it].first).replace(' ', 'T') + "Z") } ?: JsonNull),
                "open_4h" to number(fourHours?.first()?.open),
                "high_4h" to number(fourHours?.maxOf { it.high }),
                "low_4h" to number(fourHours?.minOf { it.low }),
                "close_4h" to number(fourHours?.last()?.close),
                "volume_4h" to number(fourHours?.sumOf { it.volume }),
                "ema20_4h" to number(four?.let { fourEma[it] }?.let { DemoMarket.round(index, it) }),
                "rsi_4h" to number(four?.let { fourRsi[it] }?.let { (it * 100).roundToLong() / 100.0 }),
                "date" to JsonPrimitive(formatDate(c.openMs) + "+00:00"),
                "open" to JsonPrimitive(c.open),
                "high" to JsonPrimitive(c.high),
                "low" to JsonPrimitive(c.low),
                "close" to JsonPrimitive(c.close),
                "volume" to JsonPrimitive(c.volume),
                "ema20" to number(ema20[i]?.let { DemoMarket.round(index, it) }),
                "rsi" to number(rsi[i]?.let { (it * 100).roundToLong() / 100.0 }),
                "macd" to number(macd.macd[i]?.let { DemoMarket.round(index, it) }),
                "macdsignal" to number(macd.signal[i]?.let { DemoMarket.round(index, it) }),
                "__date_ts" to JsonPrimitive(c.openMs)
            )
            JsonArray(wanted.map { values.getValue(it) })
        }
        PairCandlesDto(
            pair = DemoMarket.pairs[index].symbol,
            timeframe = "1h",
            columns = wanted,
            allColumns = allColumns,
            data = rows,
            length = rows.size
        )
    }

    // Hex colours, as ChartLib before 1.8.1 read no CSS names ("orange").
    fun plotConfig(): JsonObject = buildJsonObject {
        putJsonObject("main_plot") {
            putJsonObject("ema20") { put("color", "#FF9800") }
        }
        putJsonObject("subplots") {
            putJsonObject("RSI") {
                putJsonObject("rsi") { put("color", "#AB47BC") }
            }
            putJsonObject("MACD") {
                putJsonObject("macd") { put("color", "#42A5F5") }
                putJsonObject("macdsignal") { put("color", "#FF9800") }
            }
        }
    }

    // ---- control ----

    private fun stateName() = when {
        !running -> "stopped"
        paused -> "paused"
        else -> "running"
    }

    suspend fun start(): StatusResponse = mutex.withLock {
        if (running && !paused) return@withLock StatusResponse("already running")
        running = true
        paused = false
        StatusResponse("starting trader ...")
    }

    suspend fun stop(): StatusResponse = mutex.withLock {
        if (!running) return@withLock StatusResponse("already stopped")
        running = false
        paused = false
        StatusResponse("stopping trader ...")
    }

    /** `/pause` (and `/stopentry`, `/stopbuy`): running or stopped → paused, as `_rpc_pause`. */
    suspend fun stopBuy(): StatusResponse = mutex.withLock {
        if (!running) {
            running = true
            paused = true
            return@withLock StatusResponse(
                "starting bot with trader in paused state, no entries will occur. Run /start to enable entries."
            )
        }
        paused = true
        StatusResponse("paused, no more entries will occur from now. Run /start to enable entries.")
    }

    suspend fun reloadConfig(): StatusResponse = mutex.withLock {
        StatusResponse("Reloading config ...")
    }

    suspend fun forceEnter(payload: ForceEnterPayload): JsonElement = mutex.withLock {
        if (!running || paused) throw BotApiException("trader is not running", 400)
        if (payload.side != "long" && payload.side != "short") throw BotApiException("Side must be long or short.", 400)
        if ((payload.leverage ?: 1.0) > 1.0) throw BotApiException("The demo bot trades at 1x leverage only.", 400)
        val index = DemoMarket.indexOf(payload.pair)
        if (index < 0) {
            throw BotApiException("Pair ${payload.pair} is not available on the demo bot. Try one of its whitelist.", 400)
        }
        val at = now()
        openTrades(at).firstOrNull { it.pair == index }?.let {
            throw BotApiException("position for ${it.symbol} already open - id: ${it.id}", 400)
        }
        val rate = payload.price?.takeIf { it > 0 }?.let { DemoMarket.round(index, it) }
            ?: DemoMarket.price(index, at)
        val stake = payload.stakeAmount?.takeIf { it > 0 } ?: STAKE
        val trade = SimTrade(
            id = nextManualId++,
            pair = index,
            openMs = at,
            firstRate = rate,
            firstAmount = roundAmount(stake / rate),
            enterTag = payload.entryTag?.takeIf { it.isNotBlank() } ?: "force_entry",
            closeMs = null,
            closeRate = null,
            exitReason = null,
            isShort = payload.side == "short"
        )
        manual += trade
        Json.encodeToJsonElement(tradeDto(trade, at))
    }

    suspend fun forceExit(payload: ForceExitPayload): ResultMsg = mutex.withLock {
        val at = now()
        val targets = if (payload.tradeId == "all") {
            openTrades(at)
        } else {
            val id = payload.tradeId.toIntOrNull() ?: throw BotApiException("invalid argument", 400)
            listOf(openTrades(at).firstOrNull { it.id == id } ?: throw BotApiException("invalid argument", 400))
        }
        for (t in targets) {
            val rate = payload.price?.takeIf { it > 0 }?.let { DemoMarket.round(t.pair, it) }
                ?: DemoMarket.price(t.pair, at)
            val amount = payload.amount
            if (amount != null && amount > 0 && amount < t.remaining * 0.999) {
                partials.getOrPut(t.id) { mutableListOf() } += Leg(at, roundAmount(amount), rate, "force_exit")
            } else {
                forced[t.id] = ForcedExit(at, rate)
            }
        }
        ResultMsg(
            if (payload.tradeId == "all") "Created exit orders for all open trades."
            else "Created exit order for trade ${payload.tradeId}."
        )
    }

    suspend fun deleteTrade(id: Int): DeleteTradeResponse = mutex.withLock {
        findTrade(id, now())
        deleted += id
        DeleteTradeResponse(
            cancelOrderCount = 0,
            result = "success",
            resultMsg = "Deleted trade $id. Closed 0 open orders.",
            tradeId = id
        )
    }

    suspend fun cancelOpenOrder(id: Int): Unit = mutex.withLock {
        findTrade(id, now())
        throw BotApiException("No open order for trade_id.", 400)
    }

    companion object {
        /** 2026-01-01T00:00:00Z: slot 0 of the trade schedule. */
        const val ANCHOR_MS = 1_767_225_600_000L
        const val SLOT_MS = 6 * HOUR_MS
        const val DAY_MS = 24 * HOUR_MS
        const val WINDOW_MS = 30 * DAY_MS
        private const val FIVE_MIN_MS = 300_000L
        private const val LOCK_MS = 3 * HOUR_MS
        const val MANUAL_ID_START = 100_001
        // Stoploss cooldown locks take their trade's id; manual ones count from here.
        private const val MANUAL_LOCK_ID_START = 500_001

        const val STAKE = 100.0
        const val STARTING_CAPITAL = 1_000.0
        const val FEE = 0.001
        const val STOPLOSS = -0.08
        const val MAX_OPEN_TRADES = 6
        const val STAKE_CURRENCY = "USDT"
        const val TRADING_MODE = "futures"
        const val VERSION = "2026.10"
        const val API_VERSION = 2.49
        const val DEMO_NAME = "Demo bot"

        private val OHLCV = setOf("date", "open", "high", "low", "close", "volume", "__date_ts")
        private val ENTER_TAGS = listOf("ema_cross", "rsi_dip", "breakout")

        private fun number(value: Double?): JsonElement = value?.let { JsonPrimitive(it) } ?: JsonNull

        private fun money(v: Double) = (v * 1e8).roundToLong() / 1e8
        private fun ratio(v: Double) = if (v.isFinite()) (v * 1e6).roundToLong() / 1e6 else 0.0
        // Like an exchange's amount precision; the stake shown is then rounded to the cent, as a
        // real bot reports the stake it was configured with.
        private fun roundAmount(v: Double) = (v * 1e8).roundToLong() / 1e8
        private fun cents(v: Double) = (v * 100).roundToLong() / 100.0
        private fun minuteFloor(ms: Long) = ms / 60_000 * 60_000

        /** FreqTrade's "YYYY-MM-DD HH:MM:SS", in UTC. */
        fun formatDate(ms: Long): String {
            val days = ms.floorDiv(DAY_MS)
            val secOfDay = (ms - days * DAY_MS) / 1000
            // Howard Hinnant's civil_from_days.
            val z = days + 719_468
            val era = z.floorDiv(146_097L)
            val doe = z - era * 146_097
            val yoe = (doe - doe / 1460 + doe / 36_524 - doe / 146_096) / 365
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
            val mp = (5 * doy + 2) / 153
            val day = doy - (153 * mp + 2) / 5 + 1
            val month = if (mp < 10) mp + 3 else mp - 9
            val year = yoe + era * 400 + if (month <= 2) 1 else 0
            fun two(v: Long) = v.toString().padStart(2, '0')
            return "$year-${two(month)}-${two(day)} ${two(secOfDay / 3600)}:${two(secOfDay / 60 % 60)}:${two(secOfDay % 60)}"
        }

        /** Python's str(timedelta) without microseconds: "5:02:11", "1 day, 2:03:04". */
        fun formatDuration(ms: Long): String {
            val total = ms / 1000
            val days = total / 86_400
            val rest = total % 86_400
            val hms = "${rest / 3600}:${(rest / 60 % 60).toString().padStart(2, '0')}:${(rest % 60).toString().padStart(2, '0')}"
            return when (days) {
                0L -> hms
                1L -> "1 day, $hms"
                else -> "$days days, $hms"
            }
        }
    }
}

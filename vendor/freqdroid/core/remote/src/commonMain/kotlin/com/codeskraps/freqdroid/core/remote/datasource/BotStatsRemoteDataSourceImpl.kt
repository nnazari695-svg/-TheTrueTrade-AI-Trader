package com.codeskraps.freqdroid.core.remote.datasource

import com.codeskraps.freqdroid.domain.util.runCatchingCancellable
import com.codeskraps.freqdroid.core.remote.api.FreqTradeApi

import com.codeskraps.freqdroid.domain.model.ApiFeature
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.TotalStake
import com.codeskraps.freqdroid.domain.model.LogEntry
import com.codeskraps.freqdroid.domain.model.PairLock
import com.codeskraps.freqdroid.domain.model.UnsupportedApiFeatureException
import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.core.remote.dto.toCandleResult
import com.codeskraps.freqdroid.core.remote.dto.toPlotConfig
import com.codeskraps.freqdroid.core.remote.dto.LockPayloadDto
import kotlin.time.Instant
import com.codeskraps.freqdroid.domain.model.PairlistInfo
import com.codeskraps.freqdroid.core.remote.dto.ProfitDto
import com.codeskraps.freqdroid.core.remote.dto.toLogEntry
import com.codeskraps.freqdroid.core.remote.dto.managedTotal
import com.codeskraps.freqdroid.core.remote.dto.toWalletHistory
import com.codeskraps.freqdroid.core.remote.dto.ALL_CANDLES
import com.codeskraps.freqdroid.core.remote.dto.INFORMATIVE_CANDLE
import com.codeskraps.freqdroid.core.remote.dto.PairCandlesDto
import com.codeskraps.freqdroid.core.remote.dto.lastClose
import com.codeskraps.freqdroid.core.remote.dto.toInformativeCandles
import com.codeskraps.freqdroid.core.remote.dto.toLongerCandles
import com.codeskraps.freqdroid.core.remote.dto.toOtherCandles
import com.codeskraps.freqdroid.domain.chart.ChartCandles
import com.codeskraps.freqdroid.domain.chart.columnGroups
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.BotHealth
import com.codeskraps.freqdroid.core.remote.dto.toBotHealth
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.CandleResult
import com.codeskraps.freqdroid.domain.model.CurrencyBalance
import com.codeskraps.freqdroid.domain.model.PerformanceStats
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.domain.model.StatsRow
import com.codeskraps.freqdroid.domain.model.WalletHistory
import com.codeskraps.freqdroid.core.remote.dto.roiSteps
import com.codeskraps.freqdroid.core.remote.dto.toStrategyParameters
import com.codeskraps.freqdroid.core.remote.dto.toBotSysInfo
import com.codeskraps.freqdroid.domain.model.BotSysInfo
import com.codeskraps.freqdroid.domain.model.StrategyParameters
import io.github.aakira.napier.Napier
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

class BotStatsRemoteDataSourceImpl(
    private val api: FreqTradeApi
) : BotStatsRemoteDataSource {

    private data class StrategyMemo(val strategy: String, val value: StrategyParameters, val at: TimeMark)

    // `/strategy/{name}` also sends the strategy's source, so its parameters are fetched again
    // only when the bot runs another strategy or the last fetch is [STRATEGY_PARAMS_TTL] old.
    private val strategyMemo = MutableStateFlow<Map<String, StrategyMemo>>(emptyMap())

    override suspend fun fetchSysInfo(bot: Bot): BotSysInfo? = withContext(Dispatchers.Default) {
        try {
            api.getSysInfo(bot.apiUrl, bot.username, bot.password).toBotSysInfo()
        } catch (e: BotApiException) {
            // Bots from before /sysinfo answer 404: there's nothing to show.
            if (e.statusCode == 404) null else throw e
        }
    }

    override suspend fun fetchStrategyParameters(bot: Bot): StrategyParameters = withContext(Dispatchers.Default) {
        val config = api.getConfig(bot.apiUrl, bot.username, bot.password)
        val strategy = config.strategy
        if (strategy.isBlank() || config.apiVersion?.supports(ApiFeature.STRATEGY_PARAMETERS) != true) {
            return@withContext StrategyParameters()
        }
        val key = "${bot.apiUrl}|${bot.username}"
        strategyMemo.value[key]
            ?.takeIf { it.strategy == strategy && it.at.elapsedNow() < STRATEGY_PARAMS_TTL }
            ?.let { return@withContext it.value }
        val value = api.getStrategy(bot.apiUrl, bot.username, bot.password, strategy).toStrategyParameters()
            .copy(strategy = strategy)
        strategyMemo.update { it + (key to StrategyMemo(strategy, value, TimeSource.Monotonic.markNow())) }
        value
    }

    override suspend fun testConnection(url: String, username: String, password: String) = withContext(Dispatchers.Default) {
        BotKind.fromRunmode(api.testConnection(url, username, password).runmode)
    }

    override suspend fun fetchBotKind(bot: Bot): BotKind = withContext(Dispatchers.Default) {
        BotKind.fromRunmode(api.getConfig(bot.apiUrl, bot.username, bot.password).runmode)
    }

    override suspend fun fetchGeneralInfo(bot: Bot): BotGeneralInfo = withContext(Dispatchers.Default) { coroutineScope {
        val allProfitDeferred = async { api.getAllProfit(bot.apiUrl, bot.username, bot.password) }
        val configDeferred    = async { api.getConfig(bot.apiUrl, bot.username, bot.password) }

        val allProfit = allProfitDeferred.await()
        val profit    = allProfit.all
        val config    = configDeferred.await()

        val stakeAmount = config.stakeAmount
        val stakeAmountStr = when {
            config.isUnlimitedStake -> "unlimited"
            stakeAmount != null -> {
                val long = stakeAmount.toLong()
                if (stakeAmount == long.toDouble()) long.toString() else stakeAmount.toString()
            }
            else -> ""
        }

        fun profitToInfo(p: ProfitDto) = BotGeneralInfo(
            bot = bot,
            freqtradeVersion = config.version,
            strategy = config.strategy,
            stakeAmount = stakeAmountStr,
            stakeCurrency = config.stakeCurrency,
            exchange = config.exchange,
            tradingMode = config.tradingMode,
            marginMode = config.marginMode,
            maxOpenTrades = config.maxOpenTrades,
            stoplossOnExchange = config.stoplossOnExchange,
            demoTrading = config.demoTrading,
            forceEntryEnable = config.forceEntryEnable,
            // What the bot says (a strategy with `can_short = False` can turn it off on futures);
            // only without the field, any non-spot trading mode.
            shortAllowed = config.shortAllowed ?: config.tradingMode.let { it.isNotEmpty() && it != "spot" },
            isLive = !config.dryRun,
            botState = config.state,
            timeframe = config.timeframe,
            timeframeMin = config.timeframeMin,
            botName = config.botName,
            runmode = config.runmode,
            availableCapital = config.availableCapital,
            positionAdjustmentEnable = config.positionAdjustmentEnable,
            maxEntryPositionAdjustment = config.maxEntryPositionAdjustment,
            trailingStop = config.trailingStop,
            trailingStopPositive = config.trailingStopPositive,
            trailingStopPositiveOffset = config.trailingStopPositiveOffset,
            trailingOnlyOffsetIsReached = config.trailingOnlyOffsetIsReached,
            roi = roiSteps(config.minimalRoi.orEmpty()),
            useCustomStoploss = config.useCustomStoploss,
            stoploss = config.stoploss,
            profitClosedCoin = p.profitClosedCoin,
            profitClosedRatioMean = p.profitClosedRatioMean,
            profitClosedRatio = p.profitClosedRatio,
            profitAllCoin = p.profitAllCoin,
            profitAllRatioMean = p.profitAllRatioMean,
            profitAllRatioSum = p.profitAllRatioSum,
            profitAllRatio = p.profitAllRatio,
            tradeCount = p.tradeCount,
            closedTradeCount = p.closedTradeCount,
            winningTrades = p.winningTrades,
            losingTrades = p.losingTrades,
            avgDuration = p.avgDuration,
            profitFactor = p.profitFactor,
            winrate = p.winrate,
            expectancy = p.expectancy,
            expectancyRatio = p.expectancyRatio,
            tradingVolume = p.tradingVolume,
            bestPair = p.bestPair,
            bestPairProfit = p.bestPairProfitRatio * 100.0,
            bestPairProfitAbs = p.bestPairProfitAbs,
            cagr = p.cagr,
            calmar = p.correctedCalmar,
            sharpe = p.sharpe,
            sortino = p.sortino,
            sqn = p.sqn,
            maxDrawdownAbs = p.maxDrawdownAbs,
            maxDrawdownPct = p.maxDrawdownPct * 100.0,
            maxDrawdownStart = p.maxDrawdownStart,
            maxDrawdownEnd = p.maxDrawdownEnd,
            currentDrawdownAbs = p.currentDrawdownAbs,
            currentDrawdownPct = p.currentDrawdownPct * 100.0,
            currentDrawdownStart = p.currentDrawdownStart,
            botStartDate = p.botStartDate,
            firstTradeDate = p.firstTradeDate,
            latestTradeDate = p.latestTradeDate,
        )

        profitToInfo(profit).copy(
            longInfo  = allProfit.long?.let  { profitToInfo(it) },
            shortInfo = allProfit.short?.let { profitToInfo(it) },
        )
    } }

    override suspend fun fetchPerformanceStats(bot: Bot): PerformanceStats = withContext(Dispatchers.Default) { coroutineScope {
        val perfDeferred = async {
            runCatchingCancellable { api.getPerformance(bot.apiUrl, bot.username, bot.password) }
                .getOrDefault(emptyList())
        }
        val entriesDeferred = async {
            runCatchingCancellable { api.getEntries(bot.apiUrl, bot.username, bot.password) }
                .getOrDefault(emptyList())
        }
        val exitsDeferred = async {
            runCatchingCancellable { api.getExits(bot.apiUrl, bot.username, bot.password) }
                .getOrDefault(emptyList())
        }
        val mixTagsDeferred = async {
            runCatchingCancellable { api.getMixTags(bot.apiUrl, bot.username, bot.password) }
                .getOrDefault(emptyList())
        }

        PerformanceStats(
            performance = perfDeferred.await().map {
                StatsRow(label = it.pair, profitPct = it.profitPercent, profitAbs = it.profitAbs, count = it.count)
            },
            entries = entriesDeferred.await().map {
                StatsRow(label = it.enterTag, profitPct = it.profitPercent, profitAbs = it.profitAbs, count = it.count)
            },
            exits = exitsDeferred.await().map {
                StatsRow(label = it.exitReason, profitPct = it.profitPercent, profitAbs = it.profitAbs, count = it.count)
            },
            mixTags = mixTagsDeferred.await().map {
                StatsRow(label = it.mixTag, profitPct = it.profitPercent, profitAbs = it.profitAbs, count = it.count)
            }
        )
    } }

    override suspend fun fetchBalanceInfo(bot: Bot): BalanceInfo = withContext(Dispatchers.Default) {
        val dto = api.getBalance(bot.apiUrl, bot.username, bot.password)
        BalanceInfo(
            currencies = dto.currencies.map { c ->
                CurrencyBalance(
                    currency = c.currency,
                    available = c.botOwned ?: c.free,
                    estStake = c.estStake,
                    stake = c.stake,
                    isPosition = c.isPosition
                )
            },
            total = dto.totalBot ?: dto.total,
            stakeCurrency = dto.stake,
            note = dto.note,
            startingCapitalRatio = dto.startingCapitalRatio,
            startingCapital = dto.startingCapital,
            managedTotal = dto.managedTotal()
        )
    }

    override suspend fun fetchTotalStake(bot: Bot): TotalStake = withContext(Dispatchers.Default) {
        val today = api.getDaily(bot.apiUrl, bot.username, bot.password, timescale = 1).data.firstOrNull()
        TotalStake(today?.startingBalance?.let { it + today.absProfit })
    }

    override suspend fun fetchWalletHistory(bot: Bot): WalletHistory = withContext(Dispatchers.Default) { coroutineScope {
        val historyDeferred = async { runCatchingCancellable { api.getHistoricBalance(bot.apiUrl, bot.username, bot.password) } }
        val configDeferred = async { runCatchingCancellable { api.getConfig(bot.apiUrl, bot.username, bot.password) } }

        val config = configDeferred.await().getOrNull()
        val stakeCurrency = config?.stakeCurrency ?: ""
        // /historic_balance arrived in API 2.48 (FreqTrade 2026.4); older bots 404 and used
        // to leave an empty chart with no hint why.
        val version = config?.apiVersion
        if (version != null && !version.supports(ApiFeature.HISTORIC_BALANCE)) {
            historyDeferred.cancel()
            return@coroutineScope WalletHistory(
                points = emptyList(),
                captureStartMs = null,
                stakeCurrency = stakeCurrency,
                unsupportedReason = ApiFeature.HISTORIC_BALANCE.requirement
            )
        }
        historyDeferred.await().getOrThrow().toWalletHistory(stakeCurrency)
    } }

    override suspend fun fetchPairlistInfo(bot: Bot): PairlistInfo = withContext(Dispatchers.Default) { coroutineScope {
        val whitelistDeferred = async { api.getWhitelist(bot.apiUrl, bot.username, bot.password) }
        val blacklistDeferred = async { api.getBlacklist(bot.apiUrl, bot.username, bot.password) }

        val whitelist = whitelistDeferred.await()
        val blacklist = blacklistDeferred.await()

        PairlistInfo(
            methods = whitelist.method,
            whitelist = whitelist.whitelist,
            blacklist = blacklist.blacklist
        )
    } }

    override suspend fun fetchPairLocks(bot: Bot): List<PairLock> = withContext(Dispatchers.Default) {
        api.getLocks(bot.apiUrl, bot.username, bot.password).locks.map { it.toDomain() }
    }

    override suspend fun deletePairLock(bot: Bot, lockId: Int): List<PairLock> = withContext(Dispatchers.Default) {
        api.deleteLock(bot.apiUrl, bot.username, bot.password, lockId).locks.map { it.toDomain() }
    }

    @OptIn(kotlin.time.ExperimentalTime::class)
    override suspend fun addPairLock(
        bot: Bot,
        pair: String,
        side: String,
        untilMs: Long,
        reason: String?
    ): List<PairLock> = withContext(Dispatchers.Default) {
        val payload = LockPayloadDto(
            pair = pair,
            side = side,
            until = Instant.fromEpochMilliseconds(untilMs).toString(),
            reason = reason?.trim()?.takeIf { it.isNotEmpty() }
        )
        try {
            api.addLocks(bot.apiUrl, bot.username, bot.password, listOf(payload)).locks.map { it.toDomain() }
        } catch (e: BotApiException) {
            // No such route before 2024.4: FastAPI answers 405 (GET /locks exists) or 404.
            if (e.statusCode == 404 || e.statusCode == 405) {
                throw UnsupportedApiFeatureException(ApiFeature.ADD_PAIR_LOCK, api.knownApiVersion(bot.apiUrl))
            }
            throw e
        }
    }

    override suspend fun fetchLogs(bot: Bot, limit: Int): List<LogEntry> = withContext(Dispatchers.Default) {
        api.getLogs(bot.apiUrl, bot.username, bot.password, limit)
            .logs.map { it.toLogEntry() }
    }

    override suspend fun fetchCandles(bot: Bot, pair: String, columns: List<String>?, limit: Int): CandleResult = withContext(Dispatchers.Default) {
        val config = api.getConfig(bot.apiUrl, bot.username, bot.password)
        val timeframe = config.timeframe
        Napier.d("fetchCandles: pair=$pair timeframe=$timeframe limit=$limit columns=$columns")
        val usePost = config.apiVersion?.supports(ApiFeature.PAIR_CANDLES_POST) == true
        val dto = api.getPairCandles(bot.apiUrl, bot.username, bot.password, pair, timeframe, limit, columns, usePost)
        Napier.d("fetchCandles: response pair=${dto.pair} timeframe=${dto.timeframe} columns=${dto.columns} length=${dto.length} dataRows=${dto.data.size}")
        val result = dto.toCandleResult()
        Napier.d("fetchCandles: parsed ${result.candles.size} candles, ${result.annotations.size} annotations, ${result.indicatorData.size} indicators")
        result
    }

    override suspend fun fetchOtherCandles(bot: Bot, pair: String, columns: List<String>): List<ChartCandles> =
        withContext(Dispatchers.Default) { coroutineScope {
            val whitelist = async { api.getWhitelist(bot.apiUrl, bot.username, bot.password).whitelist }
            // Without any, "close": no columns at all would be every one of the strategy's.
            val merged = columnGroups(columns).flatMap { group -> INFORMATIVE_CANDLE.map(group::column) }.ifEmpty { listOf("close") }
            held(bot, pair, merged).toOtherCandles(pair, whitelist.await())
        } }

    override suspend fun fetchCandlesOf(bot: Bot, pair: String, candles: ChartCandles, columns: List<String>): CandleResult =
        withContext(Dispatchers.Default) {
            val group = candles.group
            when {
                candles.isAnalysed -> fetchCandles(bot, candles.pair, columns.ifEmpty { null })
                group == null -> held(bot, candles.pair, listOf("close")).toLongerCandles(candles.timeframe)
                else -> held(bot, pair, INFORMATIVE_CANDLE.map(group::column) + group.column("volume") + columns).toInformativeCandles(candles, columns)
            }
        }

    /** All the candles the bot holds of [pair] (about 1,000), with [columns]. */
    private suspend fun held(bot: Bot, pair: String, columns: List<String>): PairCandlesDto {
        val config = api.getConfig(bot.apiUrl, bot.username, bot.password)
        val usePost = config.apiVersion?.supports(ApiFeature.PAIR_CANDLES_POST) == true
        return api.getPairCandles(bot.apiUrl, bot.username, bot.password, pair, config.timeframe, ALL_CANDLES, columns, usePost)
    }

    override suspend fun fetchLastPrices(bot: Bot, pairs: List<String>): Map<String, Double> = withContext(Dispatchers.Default) {
        if (pairs.isEmpty()) return@withContext emptyMap()
        val config = api.getConfig(bot.apiUrl, bot.username, bot.password)
        val usePost = config.apiVersion?.supports(ApiFeature.PAIR_CANDLES_POST) == true
        // A few at a time: a whitelist can be 50+ pairs and each is its own request.
        val permits = Semaphore(4)
        coroutineScope {
            pairs.distinct().map { pair ->
                async {
                    permits.withPermit {
                        try {
                            api.getPairCandles(
                                bot.apiUrl, bot.username, bot.password, pair, config.timeframe,
                                limit = 1, columns = listOf("close"), usePost = usePost
                            ).lastClose()?.let { pair to it }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            Napier.d("fetchLastPrices: $pair failed: ${e.message}")
                            null
                        }
                    }
                }
            }.awaitAll().filterNotNull().toMap()
        }
    }

    override suspend fun fetchPlotConfig(bot: Bot): PlotConfig? = withContext(Dispatchers.Default) {
        try {
            api.getPlotConfig(bot.apiUrl, bot.username, bot.password).toPlotConfig()
        } catch (e: Exception) {
            Napier.w("fetchPlotConfig failed: ${e.message}")
            null
        }
    }

    override suspend fun fetchHealth(bot: Bot): BotHealth = withContext(Dispatchers.Default) {
        api.getHealth(bot.apiUrl, bot.username, bot.password).toBotHealth()
    }
}

private fun com.codeskraps.freqdroid.core.remote.dto.PairLockDto.toDomain() = PairLock(
    id = id,
    pair = pair,
    lockEndTime = lockEndTime,
    reason = reason,
    side = side,
    active = active
)

private val STRATEGY_PARAMS_TTL = 30.minutes

package com.codeskraps.freqdroid.feature.common.screens.trade

import com.codeskraps.freqdroid.domain.util.runCatchingCancellable
import com.codeskraps.freqdroid.feature.common.ui.formatDecimal
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeActionDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.usecase.GetTradeDetailUseCase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class TradeViewModel(
    private val botLocalDataSource: BotLocalDataSource,
    private val tradeLocalDataSource: TradeLocalDataSource,
    private val statsRemoteDataSource: BotStatsRemoteDataSource,
    private val tradeActionDataSource: TradeActionDataSource,
    private val getTradeDetailUseCase: GetTradeDetailUseCase
) : ViewModel() {

    private val _state = MutableStateFlow(TradeUiState())
    val state: StateFlow<TradeUiState> = _state.asStateFlow()

    private var initialMode: TradeMode = TradeMode.AUTO
    private var initialPair: String? = null
    private var initialTradeId: Int? = null

    fun initialize(
        botId: Long?,
        pair: String?,
        tradeId: Int?,
        initialMode: TradeMode
    ) {
        this.initialMode = initialMode
        this.initialPair = pair
        this.initialTradeId = tradeId
        _state.update { it.copy(showBotPicker = botId == null) }
        viewModelScope.launch {
            if (botId != null) {
                val bot = botLocalDataSource.getBotById(botId)
                if (bot != null) {
                    selectBot(bot, autoPair = pair)
                } else {
                    _state.update { it.copy(error = "Bot not found") }
                }
            } else {
                loadBots()
            }
        }
    }

    private suspend fun loadBots() {
        _state.update { it.copy(isLoadingBots = true, error = null) }
        try {
            val bots = botLocalDataSource.getEnabledBots()
            _state.update { it.copy(bots = bots, isLoadingBots = false) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(isLoadingBots = false, error = e.message) }
        }
    }

    fun pickBot(bot: Bot) {
        viewModelScope.launch { selectBot(bot, autoPair = null) }
    }

    private suspend fun selectBot(bot: Bot, autoPair: String?) {
        _state.update {
            it.copy(
                selectedBot = bot,
                selectedPair = null,
                pairOptions = emptyList(),
                openTradeForPair = null,
                tradeDetail = null,
                isLoadingPairs = true,
                error = null
            )
        }
        // Fetch config + pairlist concurrently
        try {
            val info = statsRemoteDataSource.fetchGeneralInfo(bot)
            val pairlist = runCatchingCancellable { statsRemoteDataSource.fetchPairlistInfo(bot) }.getOrNull()
            // We don't subscribe; query the per-bot/pair list lazily when a pair is picked.
            val pairs = buildList {
                pairlist?.whitelist?.let { addAll(it) }
            }.distinct().sorted()
            _state.update {
                it.copy(
                    isLoadingPairs = false,
                    pairOptions = pairs,
                    forceEntryEnabled = info.forceEntryEnable,
                    shortAllowed = info.shortAllowed,
                    tradingMode = info.tradingMode,
                    stakeCurrency = info.stakeCurrency
                )
            }
            // Auto-pick a pair if provided
            if (autoPair != null) selectPair(autoPair)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(isLoadingPairs = false, error = e.message) }
        }
    }

    fun selectPair(pair: String) {
        val bot = _state.value.selectedBot ?: return
        _state.update {
            it.copy(
                selectedPair = pair,
                openTradeForPair = null,
                tradeDetail = null,
                amount = "",
                price = "",
                error = null
            )
        }
        viewModelScope.launch {
            // Look up an existing open trade for this pair on the selected bot.
            val openTrade = runCatchingCancellable {
                tradeLocalDataSource.getTradesByBotAndPair(bot.id, pair)
                    .firstOrNull { it.closeDate == null }
            }.getOrNull()
            _state.update { it.copy(openTradeForPair = openTrade) }
            // Resolve effective mode if AUTO
            val resolvedMode = when (initialMode) {
                TradeMode.AUTO -> if (openTrade != null) TradeMode.EXIT else TradeMode.ENTER
                else -> initialMode
            }
            _state.update { it.copy(mode = resolvedMode) }
            if (resolvedMode == TradeMode.EXIT && openTrade != null) {
                loadTradeDetail(bot.id, openTrade.tradeId)
            }
        }
    }

    private suspend fun loadTradeDetail(botId: Long, tradeId: Int) {
        _state.update { it.copy(isLoadingTradeDetail = true) }
        try {
            val detail = getTradeDetailUseCase(botId, tradeId)
            _state.update {
                it.copy(
                    isLoadingTradeDetail = false,
                    tradeDetail = detail,
                    amount = fmtAmount(detail.amount),
                    price = detail.closeRate?.let { rate -> fmtValue(rate) } ?: ""
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(isLoadingTradeDetail = false, error = e.message) }
        }
    }

    fun setMode(mode: TradeMode) {
        val s = _state.value
        val bot = s.selectedBot
        if (mode == TradeMode.EXIT && bot != null && s.openTradeForPair != null && s.tradeDetail == null) {
            viewModelScope.launch { loadTradeDetail(bot.id, s.openTradeForPair.tradeId) }
        }
        _state.update { it.copy(mode = mode) }
    }

    // ---- Shared form setters ----
    fun setOrderType(value: String) = _state.update { it.copy(orderType = value) }
    fun setPrice(value: String) = _state.update { it.copy(price = value) }

    // ---- Enter setters ----
    fun setSide(value: String) = _state.update { it.copy(side = value) }
    fun setStakeAmount(value: String) = _state.update { it.copy(stakeAmount = value) }
    fun setEntryTag(value: String) = _state.update { it.copy(entryTag = value) }
    fun setLeverage(value: String) = _state.update { it.copy(leverage = value) }

    // ---- Exit setters ----
    fun setAmount(value: String) = _state.update { it.copy(amount = value) }
    fun setAmountPercent(percent: Int) {
        val detail = _state.value.tradeDetail ?: return
        val newAmount = detail.amount * percent / 100.0
        _state.update { it.copy(amount = fmtShareOf(newAmount, detail.amount)) }
    }
    fun setPricePercent(percent: Int) {
        val detail = _state.value.tradeDetail ?: return
        val currentRate = detail.displayRate
        val newPrice = currentRate * (1.0 + percent / 100.0)
        _state.update { it.copy(price = fmtValue(newPrice)) }
    }

    fun execute() {
        val s = _state.value
        val bot = s.selectedBot ?: return
        val pair = s.selectedPair ?: return
        _state.update { it.copy(isExecuting = true, error = null) }
        viewModelScope.launch {
            try {
                val msg = when (s.mode) {
                    TradeMode.ENTER, TradeMode.AUTO -> {
                        val price = if (s.orderType == "limit") s.price.toDoubleOrNull() else null
                        val stake = s.stakeAmount.toDoubleOrNull()
                        val leverage = s.leverage.toDoubleOrNull()
                        tradeActionDataSource.forceEnter(
                            botId = bot.id,
                            pair = pair,
                            side = s.side,
                            orderType = s.orderType,
                            price = price,
                            stakeAmount = stake,
                            entryTag = s.entryTag.ifBlank { null },
                            leverage = leverage
                        )
                    }
                    TradeMode.EXIT -> {
                        val tradeId = s.openTradeForPair?.tradeId
                            ?: throw IllegalStateException("No open trade for $pair")
                        val amount = s.amount.toDoubleOrNull()
                            ?: throw IllegalStateException("Invalid amount")
                        val price = if (s.orderType == "limit") s.price.toDoubleOrNull() else null
                        tradeActionDataSource.forceExitPartial(
                            botId = bot.id,
                            tradeId = tradeId,
                            orderType = s.orderType,
                            amount = amount,
                            price = price
                        )
                    }
                }
                _state.update { it.copy(isExecuting = false, result = msg) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(isExecuting = false, error = e.message ?: "Action failed") }
            }
        }
    }

    fun dismissResult() {
        _state.update { it.copy(result = null) }
    }
}

/**
 * [value] rounded to at most [decimals] places, trailing zeros trimmed: the shared
 * [formatDecimal]. (This file's own version truncated digit by digit, so −2% of 72.35 showed
 * as 70.90299998.)
 */
internal fun fmtDecimal(value: Double, decimals: Int): String = formatDecimal(value, decimals)

/**
 * A share of [total] (a slider position, a % pill) with no more decimals than [total] has:
 * 79% of 1.356 is 1.071, not 1.07690182.
 */
internal fun fmtShareOf(value: Double, total: Double): String =
    fmtDecimal(value, fmtAmount(total).substringAfter('.', "").length)

internal fun fmtValue(value: Double): String = fmtDecimal(value, 8)
internal fun fmtAmount(value: Double): String = fmtDecimal(value, 8)

package com.codeskraps.freqdroid.feature.dashboard.balance

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.feature.dashboard.scope.CachedStatsSync
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.model.CurrencyBalance
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.openEntryOrderStake
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val SYNC_INTERVAL_MS = 30_000L

data class BalanceState(
    /** One merged balance per stake currency; a single entry when all bots share one. */
    val balances: List<BalanceInfo> = emptyList(),
    /** The stake the open entry orders hold, by stake currency (as [balances] are merged). */
    val openOrderStake: Map<String, Double> = emptyMap(),
    val isLoading: Boolean = true,
    val error: String? = null
)

class BalanceViewModel(
    botLocalDataSource: BotLocalDataSource,
    cache: BotStatsCacheLocalDataSource,
    tradeLocalDataSource: TradeLocalDataSource,
    engine: SyncEngine
) : ViewModel() {

    private val _state = MutableStateFlow(BalanceState())
    val state: StateFlow<BalanceState> = _state.asStateFlow()

    private val sync = CachedStatsSync(
        botLocalDataSource, engine, SyncKind.Balance, SYNC_INTERVAL_MS,
        observe = cache::observeBalance
    )

    init {
        viewModelScope.launch {
            combine(sync.state, tradeLocalDataSource.observeOpenTrades()) { stats, openTrades ->
                stats to openOrderStakeByCurrency(stats.perBot, openTrades)
            }.collect { (stats, openOrderStake) ->
                _state.update {
                    it.copy(
                        balances = mergeBalancesByStakeCurrency(stats.perBot.map { (_, balance) -> balance }),
                        openOrderStake = openOrderStake,
                        isLoading = stats.isLoading,
                        error = stats.error
                    )
                }
            }
        }
    }

    /** The bot the Stats tab is filtered to; null for all enabled bots. */
    fun setScope(botId: Long?) = sync.setScope(botId)

    fun startAutoSync() = sync.start()

    fun stopAutoSync() = sync.stop()
}

/**
 * The stake the open entry orders of the bots in [perBot] hold, summed per stake currency, the key
 * [mergeBalancesByStakeCurrency] merges by. Currencies with none are left out.
 */
internal fun openOrderStakeByCurrency(perBot: List<Pair<Bot, BalanceInfo>>, openTrades: List<Trade>): Map<String, Double> {
    val byBot = openTrades.groupBy { it.botId }
    return perBot.groupBy({ (_, balance) -> balance.stakeCurrency.trim() }, { (bot, _) -> bot.id })
        .mapValues { (_, botIds) -> botIds.sumOf { byBot[it].orEmpty().openEntryOrderStake() } }
        .filterValues { it > 0.0 }
}

/**
 * Merges per-bot balances into one [BalanceInfo] per stake currency, in order of first
 * appearance. Totals and est. stake values are only comparable within one stake currency,
 * so a USDT bot and a BTC bot give two entries rather than one meaningless sum.
 */
internal fun mergeBalancesByStakeCurrency(balances: List<BalanceInfo>): List<BalanceInfo> =
    balances.groupBy { it.stakeCurrency.trim() }.map { (stakeCurrency, group) ->
        mergeBalances(stakeCurrency, group)
    }

private fun mergeBalances(stakeCurrency: String, balances: List<BalanceInfo>): BalanceInfo {
    val totalFunds = balances.sumOf { it.total }
    // Merge currencies by (currency, stake) key — sum available and estStake
    val mergedCurrencies = balances.flatMap { it.currencies }
        .groupBy { it.currency to it.stake }
        .map { (key, group) ->
            CurrencyBalance(
                currency = key.first,
                available = group.sumOf { it.available },
                estStake = group.sumOf { it.estStake },
                stake = key.second,
                isPosition = group.any { it.isPosition }
            )
        }
    // Weighted average of startingCapitalRatio based on total
    val weightedRatio = if (totalFunds > 0)
        balances.sumOf { it.startingCapitalRatio * it.total } / totalFunds
    else 0.0
    return BalanceInfo(
        currencies = mergedCurrencies,
        total = totalFunds,
        stakeCurrency = stakeCurrency,
        note = "",
        startingCapitalRatio = weightedRatio,
        startingCapital = balances.sumOf { it.startingCapital }
    )
}

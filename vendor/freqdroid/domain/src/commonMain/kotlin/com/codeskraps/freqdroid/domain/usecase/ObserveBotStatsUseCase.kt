package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.Cached
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfoSnapshot
import com.codeskraps.freqdroid.domain.model.BotStats
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.openProfitRatioOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

/**
 * Each bot's summary row (the Bots tab and the widgets), from the cache: general info, balance,
 * the last status the sync engine saw and the open trades. A bot is left out until something about
 * it is cached. Bots keep their list order.
 */
class ObserveBotStatsUseCase(
    private val bots: BotLocalDataSource,
    private val cache: BotStatsCacheLocalDataSource,
    private val trades: TradeLocalDataSource,
) {
    @OptIn(ExperimentalCoroutinesApi::class)
    operator fun invoke(): Flow<List<BotStats>> =
        bots.observeBots()
            .map { list -> list.sortedWith(compareBy({ it.sortOrder }, { it.id })) }
            .distinctUntilChanged()
            .flatMapLatest { list ->
                if (list.isEmpty()) return@flatMapLatest flowOf(emptyList())
                val perBot = list.map { bot ->
                    combine(
                        cache.observeGeneralInfo(bot.id),
                        cache.observeBalance(bot.id),
                        cache.observeStatus(bot.id),
                    ) { general, balance, status -> Triple(general, balance, status) }
                }
                val openByBot = trades.observeOpenTrades().map { open -> open.groupBy { it.botId } }
                combine(combine(perBot) { it.toList() }, openByBot) { cached, open ->
                    list.zip(cached).mapNotNull { (bot, c) ->
                        botStatsOf(bot, c.first, c.second, c.third, open[bot.id].orEmpty())
                    }
                }
            }
            .distinctUntilChanged()
}

/** A bot's summary row from its cached kinds; null with nothing cached. */
internal fun botStatsOf(
    bot: Bot,
    general: Cached<BotGeneralInfoSnapshot>?,
    balance: Cached<BalanceInfo>?,
    status: Cached<BotStatus>?,
    openTrades: List<Trade>,
): BotStats? {
    if (general == null && balance == null && status == null) return null
    val g = general?.value
    val b = balance?.value
    return BotStats(
        bot = bot,
        status = status?.value ?: BotStatus.OFFLINE,
        isLive = g?.isLive ?: false,
        openCount = openTrades.size,
        maxCount = g?.maxOpenTrades ?: 0,
        totalTrades = g?.tradeCount ?: 0,
        openProfitRatio = openProfitRatioOf(openTrades),
        openProfitAbs = if (g != null) g.profitAllCoin - g.profitClosedCoin else 0.0,
        closedProfitRatio = g?.profitClosedRatio ?: 0.0,
        closedProfitAbs = g?.profitClosedCoin ?: 0.0,
        balance = b?.total ?: 0.0,
        stakeCurrency = g?.stakeCurrency?.takeIf { it.isNotEmpty() } ?: b?.stakeCurrency.orEmpty(),
        winningTrades = g?.winningTrades ?: 0,
        losingTrades = g?.losingTrades ?: 0,
        updatedAtMs = general?.fetchedAtMs,
    )
}

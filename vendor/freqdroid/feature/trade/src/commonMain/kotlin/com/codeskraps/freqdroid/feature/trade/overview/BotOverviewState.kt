package com.codeskraps.freqdroid.feature.trade.overview

import com.codeskraps.freqdroid.domain.model.BotStatus



import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.BotHealth
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.PairLock
import com.codeskraps.freqdroid.domain.model.PairlistInfo
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.WalletHistory

enum class OverviewPeriod(val label: String, val approxMs: Long) {
    DAY("1D", 24L * 60 * 60 * 1000),
    WEEK("1W", 7L * 24 * 60 * 60 * 1000),
    MONTH("1M", 30L * 24 * 60 * 60 * 1000),
    THREE_MONTHS("3M", 90L * 24 * 60 * 60 * 1000),
    ALL("ALL", Long.MAX_VALUE)
}

/** The Bot screen's chart: Stats' Equity and Cumulative for the selected period, or the balance. */
enum class OverviewChart(val label: String) {
    EQUITY("Equity"),
    CUMULATIVE("Cumulative"),
    BALANCE("Balance")
}

enum class OverviewTab(val label: String) {
    POSITIONS("Positions"),
    ORDERS("Open Orders"),
    FILLS("Fills"),
    CLOSED_TRADES("Closed Trades"),
    PAIRS("Pairs")
}

data class BotOverviewState(
    val isLoading: Boolean = true,
    val error: String? = null,
    val generalInfo: BotGeneralInfo? = null,
    val balance: BalanceInfo = BalanceInfo(),
    /**
     * [balance] came from the bot (cached or fetched). Until it has, the header shows "—"
     * rather than the default's 0 (a bot opened for the first time, a resync, a slow cache read).
     */
    val balanceLoaded: Boolean = false,
    /** When [balance] was fetched; null until it has been. */
    val balanceFetchedAtMs: Long? = null,
    val walletHistory: WalletHistory? = null,
    val openTrades: List<Trade> = emptyList(),
    val closedTrades: List<Trade> = emptyList(),
    val fills: List<Fill> = emptyList(),
    val pairlistInfo: PairlistInfo = PairlistInfo(),
    val pairLocks: List<PairLock> = emptyList(),
    val selectedPeriod: OverviewPeriod = OverviewPeriod.MONTH,
    val selectedTab: OverviewTab = OverviewTab.POSITIONS,
    val chart: OverviewChart = OverviewChart.EQUITY,
    /** Min `fetched_at` across cached snapshot kinds — drives the "Updated X ago" indicator. */
    val lastUpdatedMs: Long? = null,
    /** Latest `/health`, refreshed on the slow loop; not cached. */
    val health: BotHealth? = null,
    /** Wall-clock time of the [health] fetch, so the stall check uses the same "now". */
    val healthCheckedAtMs: Long? = null,
    /** A blacklist change or lock deletion is running. */
    val isMutatingPairs: Boolean = false,
    /** Why the last blacklist change or lock deletion failed. */
    val pairError: String? = null,
    /** Whether the bot answers ([botStatusOf]); null until the engine has tried. */
    val connection: BotStatus? = null,
    /** Menu → Full re-sync is running. */
    val isResyncing: Boolean = false
) {
    /** A running bot whose main loop hasn't ticked for minutes. */
    val isStalled: Boolean
        get() {
            val h = health ?: return false
            val at = healthCheckedAtMs ?: return false
            return h.isStalled(nowMs = at, botState = generalInfo?.botState)
        }
}

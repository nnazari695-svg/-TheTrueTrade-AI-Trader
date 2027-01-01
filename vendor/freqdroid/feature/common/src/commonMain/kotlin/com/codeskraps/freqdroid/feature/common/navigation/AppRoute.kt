package com.codeskraps.freqdroid.feature.common.navigation

import com.codeskraps.freqdroid.feature.common.screens.trade.TradeMode
import kotlinx.serialization.Serializable

/**
 * Every screen of the app as data (docs/architecture.md → Navigation Flow). Content pushes a route
 * through [LocalAppNavigator]; each platform's shell decides how it is shown: on Android an
 * entry on the Navigation 3 back stack (`AppNavigation`), on iPhone a destination on a SwiftUI
 * `NavigationStack`. The content of each route is chosen in `:feature:bot` (`RouteContent`),
 * the one module that sees every feature, with an exhaustive `when`, so a route without
 * content doesn't compile.
 *
 * Arguments are primitives (and one enum) so they cross to Swift, and the routes are
 * [Serializable] so Android can save its back stack (as JSON, `BackStackSaver`). [page] is the usage-stats page.
 */
@Serializable
sealed interface AppRoute {

    // ── Tab roots ──

    /** The Bots tab: the totals and a card per bot, or with exactly one enabled bot its screen. */
    @Serializable
    data object Bots : AppRoute

    /** The Pairs tab: every bot's pairs, a search and a chip per bot. */
    @Serializable
    data object Pairs : AppRoute

    /** The Stats tab: the chips, for all bots or one. */
    @Serializable
    data object Stats : AppRoute

    /** The Backtest tab, while a backtest server is saved: FreqTrade servers in webserver mode. */
    @Serializable
    data object Backtest : AppRoute

    // ── A bot ──

    /** One bot's screen. */
    @Serializable
    data class Bot(val botId: Long) : AppRoute

    /** The candle chart of [botId], opened on [pair] (or the bot's first pair when blank). */
    @Serializable
    data class Chart(val botId: Long, val pair: String = "") : AppRoute

    /** Entering or exiting a trade. All null opens it on the first bot. */
    @Serializable
    data class Trade(
        val botId: Long? = null,
        val pair: String? = null,
        val tradeId: Int? = null,
        val mode: TradeMode = TradeMode.AUTO
    ) : AppRoute

    /** One trade, open or closed. */
    @Serializable
    data class TradeDetail(val botId: Long, val tradeId: Int) : AppRoute

    /** The bot's logs. */
    @Serializable
    data class Logs(val botId: Long) : AppRoute

    /** The bot's FreqTrade config, read-only. */
    @Serializable
    data class BotConfig(val botId: Long) : AppRoute

    /** Adding a bot ([botId] null) or editing one's connection. */
    @Serializable
    data class BotSetup(val botId: Long? = null) : AppRoute

    // ── Stats ──

    /**
     * Stats → Performance: one row's closed trades in the app's cache, a pair, an entry tag, an exit
     * reason or a mix tag ([tab]) called [label], for [botId] (null: all bots) over [period] (a
     * `StatsPeriod.encode()`; blank or "all" for all of it), in [currency] (blank: whatever they're in).
     */
    @Serializable
    data class PerformanceRow(
        val tab: PerformanceTab,
        val label: String,
        val botId: Long? = null,
        val period: String = "",
        val currency: String = ""
    ) : AppRoute

    // ── Backtest ──

    /** One saved backtest: [strategy]'s run in [file] on the backtest server [serverId]. */
    @Serializable
    data class BacktestResult(val serverId: Long, val file: String, val strategy: String) : AppRoute

    /** [PerformanceRow] for a backtest's trades. */
    @Serializable
    data class BacktestRow(
        val serverId: Long,
        val file: String,
        val strategy: String,
        val tab: PerformanceTab,
        val label: String,
        val period: String = "",
        val currency: String = ""
    ) : AppRoute

    /** One of a backtest's trades, by its number in it. */
    @Serializable
    data class BacktestTrade(val serverId: Long, val file: String, val strategy: String, val tradeId: Int) : AppRoute

    /** [pair]'s candles in a backtest with its trades, on [tradeId] or, without one, on the last. */
    @Serializable
    data class BacktestChart(
        val serverId: Long,
        val file: String,
        val strategy: String,
        val pair: String,
        val tradeId: Int? = null
    ) : AppRoute

    /**
     * The form that runs a backtest on a server; for a bot, filled in with its setup and the days since it
     * started, or since [fromMs].
     */
    @Serializable
    data class BacktestNew(val serverId: Long, val botId: Long? = null, val fromMs: Long? = null) : AppRoute

    /** The candles a backtest server has, and downloading more. */
    @Serializable
    data class BacktestCandles(val serverId: Long) : AppRoute

    /** Saved backtests side by side, with [botId]'s real trades to begin with; the screen can add other bots. */
    @Serializable
    data class BacktestCompare(val runs: List<BacktestRef>, val botId: Long? = null) : AppRoute

    /** The notification list, filtered to [botName] when given. */
    @Serializable
    data class Notifications(val botName: String? = null) : AppRoute

    // ── Settings ──

    @Serializable
    data object Settings : AppRoute

    /** Settings → Bots: the list of bots, their order and whether each is on. */
    @Serializable
    data object ManageBots : AppRoute

    /** Settings → Notification Server (ntfy). */
    @Serializable
    data object NtfySettings : AppRoute

    /** Settings → Per-bot Notifications. */
    @Serializable
    data object BotChannels : AppRoute

    /** Settings → Primary Colour. */
    @Serializable
    data object ColourSettings : AppRoute

    /** A tab's root rather than a pushed screen. */
    val isTabRoot: Boolean get() = this == Bots || this == Pairs || this == Stats || this == Backtest

    /**
     * The usage-stats page: a stable path without ids or names (CLAUDE.md, "Usage stats").
     * Null for a screen not counted on its own (Stats and a backtest count their chips instead).
     */
    val page: String?
        get() = when (this) {
            Bots -> "home"
            Pairs -> "pairs"
            Stats -> null
            Backtest -> "backtest"
            is Bot -> "bot/overview"
            is Chart -> "chart"
            is Trade -> "trade"
            is TradeDetail -> "trade-detail"
            is Logs -> "logs"
            is BotConfig -> "bot/config"
            is BotSetup -> "bot-setup"
            is Notifications -> "notifications"
            is PerformanceRow -> "stats/performance/" + tab.page
            is BacktestResult -> null
            is BacktestRow -> "backtest/performance/" + tab.page
            is BacktestTrade -> "backtest/trade"
            is BacktestChart -> "backtest/chart"
            is BacktestCompare -> "backtest/compare"
            is BacktestNew -> "backtest/new"
            is BacktestCandles -> "backtest/candles"
            Settings -> "settings"
            ManageBots -> "settings/bots"
            NtfySettings -> "settings/notifications"
            BotChannels -> "settings/bot-channels"
            ColourSettings -> "settings/colour"
        }
}

/** One saved backtest, as [AppRoute.BacktestResult] names it. */
@Serializable
data class BacktestRef(val serverId: Long, val file: String, val strategy: String)

/** The end of a row's usage-stats page. */
private val PerformanceTab.page: String
    get() = when (this) {
        PerformanceTab.PERFORMANCE -> "pair"
        PerformanceTab.ENTRIES -> "entry"
        PerformanceTab.EXITS -> "exit"
        PerformanceTab.MIX_TAG -> "mix-tag"
    }

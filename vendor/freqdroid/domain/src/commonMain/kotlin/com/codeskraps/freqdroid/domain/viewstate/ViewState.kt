package com.codeskraps.freqdroid.domain.viewstate

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource

/**
 * What the user last picked on a screen (a chip, a period, a chart's window), kept in the
 * settings table so the screen opens as they left it, across restarts. Nothing here is sent
 * anywhere. Per-bot keys go with the bot ([forBot], `BotLocalDataSource.deleteBot`).
 */
object ViewStateKeys {
    /** The Bot screen's period chips (1D … ALL): per bot, and the last pick on any bot. */
    fun botPeriod(botId: Long) = "view_bot_period_$botId"
    const val BOT_PERIOD = "view_bot_period"

    /** The Bot screen's chart chips (Equity, Cumulative, Balance): per bot, and the last pick. */
    fun botChart(botId: Long) = "view_bot_chart_$botId"
    const val BOT_CHART = "view_bot_chart"

    /** The Bot screen's tab chips (Positions … Pairs): per bot, and the last pick. */
    fun botTab(botId: Long) = "view_bot_tab_$botId"
    const val BOT_TAB = "view_bot_tab"

    const val STATS_PAGE = "view_stats_page"
    /** The Stats tab's bot pill: a bot id, or empty for All. */
    const val STATS_BOT = "view_stats_bot"
    /** Stats' period chip, as `StatsPeriod.encode` writes it. */
    const val STATS_PERIOD = "view_stats_period"
    /** The period sheet's "Compare with the period before": "true", or off otherwise. */
    const val STATS_COMPARE = "view_stats_compare"
    const val STATS_PROFIT_PERIOD = "view_stats_profit_period"
    const val STATS_PROFIT_MODE = "view_stats_profit_mode"
    /** The Cumulative page's Edge chip, an `EdgeMetric` name. */
    const val STATS_EDGE_METRIC = "view_stats_edge_metric"
    const val STATS_TIMING_MODE = "view_stats_timing_mode"
    const val STATS_DISTRIBUTION_BINS = "view_stats_distribution_bins"
    const val STATS_DISTRIBUTION_MODE = "view_stats_distribution_mode"
    const val STATS_PERFORMANCE_TAB = "view_stats_performance_tab"
    /** Performance's "More figures" of a backtest: "true", or off otherwise. */
    const val STATS_PERFORMANCE_FIGURES = "view_stats_performance_figures"
    const val STATS_SUMMARY_DIRECTION = "view_stats_summary_direction"

    /** The chart's strategy signals (Indicators sheet), per bot: "true" or "false", shown when unset. */
    fun chartSignals(botId: Long) = "view_chart_signals_$botId"

    /** The chart's strategy annotations (Indicators sheet), per bot: "true" or "false", shown when unset. */
    fun chartAnnotations(botId: Long) = "view_chart_annotations_$botId"

    /** The list of trades beside a backtest's chart: "false" when hidden. */
    const val CHART_TRADES = "view_chart_trades"

    /** Where a second chart is (a `SecondChart` name), and the first one's part of the room for each place. */
    const val CHART_SECOND = "view_chart_second"
    fun chartSecondShare(place: String) = "view_chart_second_share_$place"

    /** What the second chart shows, per bot: "own", "1h" or "1h BTC/USDT". */
    fun chartSecondCandles(botId: Long) = "view_chart_second_candles_$botId"

    /** The chart's zoom (a pinch), per bot: how many candles fit across it; the default when unset. */
    fun chartVisibleCandles(botId: Long) = "view_chart_visible_candles_$botId"

    /**
     * The lists' sort orders ("FIELD:asc" or "FIELD:desc"), the same on every bot. Positions and
     * Open Orders also order the Pairs tab's positions and waiting entries.
     */
    const val SORT_POSITIONS = "view_sort_positions"
    const val SORT_ORDERS = "view_sort_orders"
    const val SORT_FILLS = "view_sort_fills"
    const val SORT_CLOSED = "view_sort_closed"

    /** Trade details' Strategy data section, the same on every trade: "false" collapsed, open when unset. */
    const val TRADE_STRATEGY_DATA_EXPANDED = "view_trade_strategy_data_expanded"

    /** The Logs screen's Auto-load switch: "true" or "false". */
    const val LOGS_AUTO_LOAD = "view_logs_auto_load"

    /** Stats → Cumulative's range selector, for All ([botId] null) or one bot. */
    fun statsCumulativeWindow(botId: Long?) = "view_stats_cumulative_window_${botId ?: "all"}"

    /** Stats → Equity's range selector, for All ([botId] null) or one bot. */
    fun statsEquityWindow(botId: Long?) = "view_stats_equity_window_${botId ?: "all"}"

    /** What a backtest server's opened runs made (`BacktestResults`), as its list doesn't say. */
    fun backtestProfits(serverId: Long) = "view_backtest_profits_$serverId"

    /** The strategies the latest runs from here ran with, by run. */
    fun backtestPrints(serverId: Long) = "view_backtest_prints_$serverId"

    /** What a backtest server's run form was last filled in with. */
    fun backtestForm(serverId: Long) = "view_backtest_form_$serverId"

    /** The day (UTC, in ms) a bot's backtests were last started from, picked by the user. */
    fun backtestSince(botId: Long) = "view_backtest_since_$botId"

    /** What a backtest server's download form was last filled in with. */
    fun candleForm(serverId: Long) = "view_candle_form_$serverId"

    /** The download a backtest server is running for this app, and what's left of it. */
    fun candleDownload(serverId: Long) = "view_candle_download_$serverId"

    /** Every key that belongs to [botId], to drop with the bot. */
    fun forBot(botId: Long): List<String> = listOf(
        botPeriod(botId),
        botChart(botId),
        botTab(botId),
        statsCumulativeWindow(botId),
        statsEquityWindow(botId),
        chartSignals(botId),
        chartAnnotations(botId),
        chartVisibleCandles(botId),
        chartSecondCandles(botId),
        backtestProfits(botId),
        backtestPrints(botId),
        backtestForm(botId),
        backtestSince(botId),
        candleForm(botId),
        candleDownload(botId)
    )
}

/** The enum constant saved under [key], or [default] when none is (or it's no longer one). */
inline fun <reified E : Enum<E>> SettingsLocalDataSource.getEnum(key: String, default: E): E {
    val name = getString(key, "")
    return enumValues<E>().firstOrNull { it.name == name } ?: default
}

fun SettingsLocalDataSource.putEnum(key: String, value: Enum<*>) = putString(key, value.name)

fun SettingsLocalDataSource.getInt(key: String, default: Int): Int =
    getString(key, "").toIntOrNull() ?: default

fun SettingsLocalDataSource.putInt(key: String, value: Int) = putString(key, value.toString())

fun SettingsLocalDataSource.chartWindow(key: String): ChartWindow =
    ChartWindow.decode(getString(key, ""))

fun SettingsLocalDataSource.putChartWindow(key: String, window: ChartWindow) =
    putString(key, window.encode())

package com.codeskraps.freqdroid.domain.model

/**
 * What a FreqTrade server does, from `runmode` in `/show_config`. The two are different processes
 * and each refuses the other's calls with HTTP 503, so the server decides this, not a setting.
 */
enum class BotKind {
    /** `freqtrade trade`, live or dry-run. */
    TRADING,

    /** `freqtrade webserver`: runs and serves backtests, and has no trades, profit or balance. */
    BACKTEST;

    companion object {
        /** Anything but `webserver` trades, as FreqUI has it (older bots send no `runmode`). */
        fun fromRunmode(runmode: String): BotKind = if (runmode == "webserver") BACKTEST else TRADING

        /** The kind saved as [name]; unknown is a trading bot, which every bot was before kinds. */
        fun fromName(name: String?): BotKind = entries.firstOrNull { it.name == name } ?: TRADING
    }
}

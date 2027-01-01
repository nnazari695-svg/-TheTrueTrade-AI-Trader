package com.codeskraps.freqdroid.domain.model

/**
 * Something worth telling the user about a bot (docs/alerts.md): what its websocket said (a
 * fill, a cancel, a lock, a warning), or what the app noticed itself (unreachable, back, trades
 * closed while the computer slept). Desktop and web show them; phones have push.
 */
data class BotAlert(
    val botId: Long,
    val kind: AlertKind,
    /** When the app got it, epoch ms. */
    val at: Long = 0,
    val pair: String? = null,
    val tradeId: Int? = null,
    val isShort: Boolean = false,
    /** A closing exit's profit on the whole trade, a partial exit's on what it sold. */
    val profitRatio: Double? = null,
    val profitAmount: Double? = null,
    /** The stake currency, for [profitAmount] and [stakeAmount]. */
    val currency: String? = null,
    val stakeAmount: Double? = null,
    val rate: Double? = null,
    /** The exit reason, a cancel's reason or a lock's. */
    val reason: String? = null,
    /** A status, warning or strategy message, as the bot wrote it. */
    val text: String? = null,
    /** An exit that sold part of the trade (`is_final_exit` false). */
    val partial: Boolean = false,
    /** A lock's end, epoch ms. */
    val untilMs: Long? = null,
    /** A liquidation warning's liquidation price. */
    val liquidationRate: Double? = null,
    /** How many trades a [AlertKind.CATCH_UP] covers. */
    val count: Int? = null,
)

/** What an alert is about, in the [group] its switch is in. */
enum class AlertKind(val group: AlertGroup) {
    EXIT_FILL(AlertGroup.EXITS),
    /** Trades that closed while the app couldn't hear the bot (asleep, offline). */
    CATCH_UP(AlertGroup.EXITS),
    ENTRY_FILL(AlertGroup.ENTRIES),
    ENTRY_CANCEL(AlertGroup.CANCELS),
    EXIT_CANCEL(AlertGroup.CANCELS),
    PAIR_LOCKED(AlertGroup.PROTECTIONS),
    ALL_LOCKED(AlertGroup.PROTECTIONS),
    STATUS(AlertGroup.BOT),
    WARNING(AlertGroup.BOT),
    LIQUIDATION(AlertGroup.BOT),
    UNREACHABLE(AlertGroup.BOT),
    BACK_ONLINE(AlertGroup.BOT),
    STRATEGY(AlertGroup.STRATEGY),
}

/** The switches in Settings → Alerts, most important first, and whether each starts on. */
enum class AlertGroup(val onByDefault: Boolean) {
    EXITS(true),
    BOT(true),
    PROTECTIONS(true),
    CANCELS(true),
    ENTRIES(false),
    STRATEGY(false),
}

package com.codeskraps.freqdroid.feature.common.alerts

import com.codeskraps.freqdroid.domain.model.AlertKind
import com.codeskraps.freqdroid.domain.model.BotAlert
import com.codeskraps.freqdroid.feature.common.theme.DisplayTimeZone
import com.codeskraps.freqdroid.feature.common.ui.fmtMoney
import com.codeskraps.freqdroid.feature.common.ui.fmtRate
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedMoney
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.util.formatBotTime

/** An alert as a notification or a pop-up shows it. */
data class AlertMessage(val title: String, val body: String)

/**
 * The words for [alert] (docs/alerts.md). An alert about the bot itself names it in the title; a
 * trade's starts its body with [botName] only among [manyBots]. Amounts follow privacy mode.
 */
fun alertMessage(
    alert: BotAlert,
    botName: String?,
    manyBots: Boolean = true,
    zone: DisplayTimeZone = DisplayTimeZone.LOCAL,
): AlertMessage {
    val pair = alert.pair ?: "A trade"
    val side = if (alert.isShort) " short" else ""
    val prefix = botName?.takeIf { manyBots }
    fun body(vararg parts: String?) = listOfNotNull(prefix, *parts).filter { it.isNotBlank() }.joinToString(" · ")
    fun money(amount: Double?) = amount?.let { fmtSignedMoney(it, alert.currency.orEmpty()) + alert.currency.suffix() }
    val bot = botName ?: "Your bot"
    return when (alert.kind) {
        AlertKind.EXIT_FILL -> AlertMessage(
            title = listOfNotNull(
                if (alert.partial) "$pair$side partly closed" else "$pair$side closed",
                alert.profitRatio?.let { fmtSignedPct(it * 100) },
            ).joinToString(" "),
            body = body(money(alert.profitAmount), alert.reason?.readable()),
        )
        AlertKind.CATCH_UP -> AlertMessage(
            title = "While you were away: ${alert.count ?: 0} trades closed",
            body = body(money(alert.profitAmount)),
        )
        AlertKind.ENTRY_FILL -> AlertMessage(
            title = if (alert.partial) "$pair$side position increased" else "$pair$side opened",
            body = body(
                alert.stakeAmount?.let { fmtMoney(it, alert.currency.orEmpty()) + alert.currency.suffix() },
                alert.rate?.let { "at ${fmtRate(it)}" },
                alert.reason?.readable(),
            ),
        )
        AlertKind.ENTRY_CANCEL -> AlertMessage("$pair$side entry cancelled", body(alert.reason?.readable()))
        AlertKind.EXIT_CANCEL -> AlertMessage("$pair$side exit cancelled", body(alert.reason?.readable()))
        AlertKind.PAIR_LOCKED -> AlertMessage(
            title = "$pair locked" + alert.until(zone),
            body = body(alert.reason),
        )
        AlertKind.ALL_LOCKED -> AlertMessage(
            title = "$bot: all pairs locked" + alert.until(zone),
            body = alert.reason.orEmpty(),
        )
        AlertKind.STATUS -> AlertMessage(bot, alert.text.orEmpty().plain().replaceFirstChar { it.uppercase() })
        AlertKind.WARNING -> AlertMessage("$bot: warning", alert.text.orEmpty().plain())
        AlertKind.LIQUIDATION -> AlertMessage(
            title = "$pair$side near liquidation",
            body = body(
                alert.liquidationRate?.let { "liquidates at ${fmtRate(it)}" },
                alert.rate?.let { "now ${fmtRate(it)}" },
            ),
        )
        AlertKind.UNREACHABLE -> AlertMessage(
            "$bot isn't answering",
            "No connection for 3 minutes: the bot, its server or this computer's network may be down.",
        )
        AlertKind.BACK_ONLINE -> AlertMessage("$bot is back", "Connected again.")
        AlertKind.STRATEGY -> AlertMessage(bot, alert.text.orEmpty().plain())
    }
}

private fun String?.suffix() = if (isNullOrBlank()) "" else " $this"

private fun BotAlert.until(zone: DisplayTimeZone) =
    untilMs?.let { " until " + formatBotTime(it, zone) }.orEmpty()

/** "stop_loss" → "stop loss"; FreqTrade's exit reasons are snake_case. */
private fun String.readable() = replace('_', ' ')

/** FreqTrade writes its messages for Telegram: drop the Markdown marks. */
internal fun String.plain(): String =
    replace(Regex("[*`]"), "").replace(Regex("\\s+"), " ").trim()

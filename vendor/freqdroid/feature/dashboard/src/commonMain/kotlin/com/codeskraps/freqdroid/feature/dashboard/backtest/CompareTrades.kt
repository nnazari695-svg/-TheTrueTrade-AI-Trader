package com.codeskraps.freqdroid.feature.dashboard.backtest

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.backtest.MatchedTrade
import com.codeskraps.freqdroid.domain.backtest.TradeMatch
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.ui.fmtRate
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.ui.fmtDecimals
import com.codeskraps.freqdroid.feature.common.util.formatBotTime
import com.codeskraps.freqdroid.feature.dashboard.general.Note
import com.codeskraps.freqdroid.feature.dashboard.general.SummaryCard
import com.codeskraps.freqdroid.feature.dashboard.general.windowLabel
import kotlin.math.abs

/** Which of a match's trades are listed. */
private enum class MatchList { BOTH, ONLY_BOT, ONLY_RUN }

/** How many trades are listed at first, and with each "Show more". */
private const val LISTED = 20

/** From here a side's prices fit beside why it ended. */
private val OneLineWidth = 440.dp

/** The trades a backtest and a bot both made, and the ones only one of them did; nothing without any. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TradesCard(state: CompareState, labels: List<ColumnLabel>) {
    val matches = state.matches.filter { it.trades.trades.isNotEmpty() }
    var picked by rememberSaveable { mutableIntStateOf(0) }
    val shown = matches.getOrNull(picked) ?: matches.firstOrNull() ?: return
    val match = shown.trades
    val bot = labels[shown.bot].name
    var asked by rememberSaveable { mutableStateOf(MatchList.BOTH) }
    val lists = listOf(MatchList.BOTH to match.both, MatchList.ONLY_BOT to match.onlyBot, MatchList.ONLY_RUN to match.onlyRun)
        .filter { it.second.isNotEmpty() }
    val (list, trades) = lists.firstOrNull { it.first == asked } ?: lists.first()
    var count by rememberSaveable(shown.run, shown.bot, list) { mutableIntStateOf(LISTED) }

    SummaryCard("Trades", note = windowLabel(match.days)) {
        if (matches.size > 1) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            matches.forEachIndexed { i, m ->
                val run = labels[m.run]
                SelectorChip("${run.detail.ifBlank { run.name }} and ${labels[m.bot].name}", selected = m === shown, onClick = { picked = i })
            }
        }
        Text(matchTitle(match), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        matchNotes(match, bot).forEach { Note(it) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            lists.forEach { (which, of) ->
                val name = when (which) {
                    MatchList.BOTH -> "Both"
                    MatchList.ONLY_BOT -> "Only $bot"
                    MatchList.ONLY_RUN -> "Only the backtest"
                }
                SelectorChip("$name ${of.size}", selected = which == list, onClick = { asked = which })
            }
        }
        BoxWithConstraints {
            val narrow = maxWidth < OneLineWidth
            Column { trades.take(count).forEach { MatchRow(it, bot, narrow) } }
        }
        if (trades.size > count) TextButton(onClick = { count += LISTED }) { Text("Show more (${trades.size - count})") }
    }
}

internal fun matchTitle(match: TradeMatch): String =
    "${match.both.size} of ${match.trades.size} ${if (match.trades.size == 1) "trade matches" else "trades match"}"

/** What the matched ones made in each, and why the rest can be right too. */
internal fun matchNotes(match: TradeMatch, bot: String): List<String> = buildList {
    val run = match.runProfit
    val real = match.botProfit
    if (run != null && real != null) {
        val reasons = when (match.otherReasons) {
            0 -> ""
            1 -> " 1 ended for another reason."
            else -> " ${match.otherReasons} ended for another reason."
        }
        add("The ${match.endedCount} that ended in both made ${fmtSignedPct(run * 100)} on average in the backtest and ${fmtSignedPct(real * 100)} in $bot.$reasons")
    }
    if (match.both.size < match.trades.size) {
        add("Some don't match with the same strategy either: orders that didn't fill, a pair list that changed, no free slot, or a trade opened by hand.")
    }
}

/** How the bot's prices were beside the backtest's: "entry 0.02% higher, exit 0.10% lower"; null when they're the same. */
internal fun priceDifferences(trade: MatchedTrade): String? {
    val run = trade.run ?: return null
    val bot = trade.bot ?: return null
    fun of(name: String, before: Double?, after: Double?): String? {
        if (before == null || after == null || before <= 0.0) return null
        val percent = (after / before - 1) * 100
        val text = abs(percent).fmtDecimals(2)
        return if (text == "0.00") null else "$name $text% ${if (percent > 0) "higher" else "lower"}"
    }
    return listOfNotNull(
        of("entry", run.openRate, bot.openRate),
        if (trade.bothEnded) of("exit", run.closeRate, bot.closeRate) else null
    ).joinToString(", ").ifBlank { null }
}

@Composable
private fun MatchRow(trade: MatchedTrade, bot: String, narrow: Boolean) {
    val zone = rememberDisplayTimeZone()
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                trade.trade.pair + if (trade.trade.isShort) " · Short" else "",
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)
            )
            Text(formatBotTime(trade.openedMs, zone), style = MaterialTheme.typography.bodySmall, color = muted)
        }
        trade.run?.let { SideRow("Backtest", it, "open at the end".takeIf { trade.runEndedFirst }, muted, narrow) }
        trade.bot?.let { SideRow(bot, it, "still open".takeIf { _ -> it.isOpen }, if (trade.otherReason) MaterialTheme.colorScheme.error else muted, narrow) }
        priceDifferences(trade)?.let { Note("$bot: $it") }
    }
}

/** One side's profit, why it ended and its prices. [held]: what to say in place of a reason, as it hadn't ended. */
@Composable
private fun SideRow(name: String, trade: Trade, held: String?, reasonColor: Color, narrow: Boolean) = Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    val small = MaterialTheme.typography.bodySmall
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Text(name, style = small, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(80.dp))
    // An open one's moves all the time, and it isn't followed here.
    Text(
        if (trade.isOpen) "–" else fmtSignedPct(trade.profitRatio * 100), style = small, fontWeight = FontWeight.Medium,
        color = when { trade.isOpen -> muted; trade.profitRatio >= 0 -> ColorProfit; else -> ColorLoss },
        modifier = Modifier.width(64.dp)
    )
    val reason = held ?: trade.exitReason?.ifBlank { null } ?: "–"
    val prices = listOfNotNull(trade.openRate, trade.closeRate.takeIf { !trade.isOpen }).joinToString(" → ") { fmtRate(it) }
    if (narrow) Column(Modifier.weight(1f)) {
        Text(reason, style = small, color = reasonColor)
        Text(prices, style = small, color = muted)
    } else {
        Text(reason, style = small, color = reasonColor, modifier = Modifier.weight(1f))
        Text(prices, style = small, color = muted, modifier = Modifier.weight(1.4f))
    }
}

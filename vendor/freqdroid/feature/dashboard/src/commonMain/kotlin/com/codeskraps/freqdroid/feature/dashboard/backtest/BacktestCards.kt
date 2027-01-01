package com.codeskraps.freqdroid.feature.dashboard.backtest

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.BacktestResult
import com.codeskraps.freqdroid.domain.model.BacktestSetting
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import com.codeskraps.freqdroid.feature.common.theme.freqCardColors
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.fmtMoney
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.ui.signColor
import com.codeskraps.freqdroid.feature.dashboard.general.CardDivider
import com.codeskraps.freqdroid.feature.dashboard.general.Line
import com.codeskraps.freqdroid.feature.dashboard.general.Note
import com.codeskraps.freqdroid.feature.dashboard.general.SummaryCard
import kotlin.math.pow
import kotlin.math.roundToLong

/** One line of a backtest's report; [rate] is a percentage, coloured by its sign. */
internal data class ReportLine(val label: String, val value: String, val rate: Double? = null)

/** What FreqTrade reports of a backtest and never of a bot: whether it's luck, the market, and what didn't get in. */
@Composable
internal fun BacktestReportCard(result: BacktestResult) {
    // The Stats period and Long / Short don't change these.
    SummaryCard("Backtest", note = "The whole run") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { BacktestReportLines(result) }
    }
}

@Composable
internal fun BacktestReportLines(result: BacktestResult) {
    val report = result.report
    val currency = result.balance.stakeCurrency
    fun money(amount: Double) = "${fmtMoney(amount, currency)} $currency".trim()
    val figures = buildList {
        report.marketChange?.let { add(ReportLine("Market change", fmtSignedPct(it * 100), it)) }
        report.walletDrawdown?.let { add(ReportLine("Worst wallet drop", "${fmt2(it * 100)}%" + report.walletDrawdownAbs?.let { abs -> " (${money(abs)})" }.orEmpty())) }
        report.minBalance?.let { add(ReportLine("Lowest balance", money(it))) }
        report.maxBalance?.let { add(ReportLine("Highest balance", money(it))) }
        if (report.draws > 0) add(ReportLine("Closed flat", "${report.draws}, counted as won"))
    }
    val misses = missedLines(result)
    report.pValue?.let {
        Line("Mean profit p-value", pValueText(it))
        Note(pValueMeaning(it))
        if (figures.isNotEmpty()) CardDivider()
    }
    figures.forEach { Line(it.label, it.value, it.rate?.let { rate -> signColor(rate) } ?: Color.Unspecified) }
    if (misses.isNotEmpty()) {
        if (figures.isNotEmpty() || report.pValue != null) CardDivider()
        misses.forEach { Line(it.label, it.value) }
    }
}

/** Signals and orders that made no trade; the ones that never happened are left out, bar the first. */
internal fun missedLines(result: BacktestResult): List<ReportLine> = with(result.report) {
    listOfNotNull(
        rejectedSignals?.let { "Entry signals rejected" to it },
        timedOutEntries?.takeIf { it > 0 }?.let { "Entries timed out" to it },
        timedOutExits?.takeIf { it > 0 }?.let { "Exits timed out" to it },
        cancelledTradeEntries?.takeIf { it > 0 }?.let { "Trades cancelled" to it },
        cancelledEntryOrders?.takeIf { it > 0 }?.let { "Entry orders cancelled" to it },
        replacedEntryOrders?.takeIf { it > 0 }?.let { "Entry orders replaced" to it }
    ).map { (label, count) -> ReportLine(label, count.toString()) }
}

/** Four decimals, as FreqTrade prints it; "<0.0001" rather than a 0 it isn't. */
internal fun pValueText(p: Double): String {
    val scaled = (p * 10.0.pow(4)).roundToLong()
    return if (scaled == 0L && p > 0) "<0.0001" else "${scaled / 10_000}.${(scaled % 10_000).toString().padStart(4, '0')}"
}

/** What [p] says, with FreqTrade's usual bar of 0.05. */
internal fun pValueMeaning(p: Double): String =
    if (p < 0.05) "Under 0.05: an average profit this far from zero is unlikely to be chance alone. That doesn't prove an edge."
    else "0.05 or more: the average profit can't be told apart from chance."

/** The setting's value, unless amounts are hidden and it's one. */
internal fun settingText(setting: BacktestSetting, mask: (String) -> String = ::maskAmount): String =
    if (setting.isAmount) mask(setting.value) else setting.value

/** What the run was given, folded, as a bot's setup is. */
@Composable
internal fun BacktestSetupCard(result: BacktestResult) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth(), colors = freqCardColors()) {
        Column(Modifier.fillMaxWidth().animateContentSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClickLabel = if (expanded) "Hide the settings" else "Show the settings") { expanded = !expanded }
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Settings used", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                    Note(listOf(result.info.exchange, result.info.tradingMode, result.info.timeframe).filter { it.isNotBlank() }.joinToString(" · "))
                }
                Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
            }
            if (expanded) {
                Column(
                    Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) { result.settings.forEach { Line(it.name, settingText(it)) } }
            }
        }
    }
}

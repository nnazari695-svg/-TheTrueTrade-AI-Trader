package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.feature.dashboard.backtest.LocalBacktest
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.DurationRange
import androidx.compose.animation.animateContentSize
import com.codeskraps.freqdroid.feature.common.ui.fmtAmount2
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.StrategyParameters
import com.codeskraps.freqdroid.domain.model.TradeDirection
import com.codeskraps.freqdroid.domain.model.TradeOutcome
import com.codeskraps.freqdroid.domain.model.TradeStreaks
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorPending
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.theme.freqCardColors
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone
import com.codeskraps.freqdroid.feature.common.ui.botColor
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.pairQuoteColor
import com.codeskraps.freqdroid.feature.common.ui.pairAnnotated
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import com.codeskraps.freqdroid.feature.common.ui.fmt6
import com.codeskraps.freqdroid.feature.common.ui.fmtMoney
import com.codeskraps.freqdroid.feature.common.ui.fmtPctMoney
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedMoney
import com.codeskraps.freqdroid.feature.common.util.CurrencyAmount
import com.codeskraps.freqdroid.feature.common.util.elapsedTime
import com.codeskraps.freqdroid.feature.common.util.formatBotTime
import com.codeskraps.freqdroid.feature.common.util.formatDuration
import com.codeskraps.freqdroid.feature.common.util.formatTotals
import kotlin.math.abs

private typealias BotInfo = Pair<Bot, BotGeneralInfo>

// ── Profit ──

@Composable
internal fun ProfitCard(
    bots: List<BotInfo>,
    totals: SummaryTotals,
    startDate: String,
    /** What the profit runs to, epoch ms; null for now. */
    endMs: Long? = null,
    /** The Stats period is set: [startDate] is its start, not the bot's. */
    overPeriod: Boolean = false,
    /** For the worst pair and the best and worst trade, from the cached closed trades. */
    runs: ClosedTradeRuns = ClosedTradeRuns(),
    /** The period before's figures, to show what changed since; null when not comparing. */
    before: SummaryTotals? = null
) {
    val isBacktest = LocalBacktest.current != null
    val span = elapsedTime(startDate, endMs ?: currentTimeMillis())
    SummaryCard("Closed profit", note = span?.let { if (endMs != null) "Over $it" else if (overPeriod) "Over the last $it" else "Trading for $it" }) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                totals.closedProfit.formatTotals(),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.SemiBold,
                color = signColor(totals.closedProfit),
                modifier = Modifier.weight(1f)
            )
            // In the currency with one; USDT and BTC bots can't be added up, so then not at all.
            before?.let { b ->
                val now = totals.closedProfit.singleOrNull()
                val then = b.closedProfit.singleOrNull()
                if (now != null && then != null && now.currency == then.currency) {
                    ChangeText(moneyChange(now.amount, then.amount, now.currency))
                }
            }
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Note("${fmtSignedPct(totals.closedRatio * 100)} (${totals.closedPerTrade.formatTotals()}) per trade", modifier = Modifier.weight(1f))
            before?.let { ChangeText(pointsChange(totals.closedRatio * 100, it.closedRatio * 100)) }
        }
        CardDivider()
        // A backtest closes every trade at its end.
        if (!isBacktest) Line(
            "With open trades",
            "${totals.allProfit.formatTotals()} (${fmt2(totals.allRatio * 100)}%)",
            signColor(totals.allProfit)
        )
        // The coin alone and the amount without its currency, so each line fits on a phone.
        totals.best?.let { best ->
            Line("Best pair", buildString {
                append("${coinOf(best.bestPair)} ")
                append(
                    if (best.bestPairProfitAbs == 0.0) fmtSignedPct(best.bestPairProfit)
                    else fmtPctMoney(best.bestPairProfit, best.bestPairProfitAbs, best.stakeCurrency)
                )
            })
        }
        runs.worstPair?.let { worst ->
            Line(
                "Worst pair",
                "${coinOf(worst.pair)} ${fmtPctMoney(worst.profitRatio * 100, worst.profitAbs, runs.currency.orEmpty())}"
            )
        }
        runs.bestAndWorst?.let { (bestTrade, worstTrade) ->
            fun trade(t: Trade) = "${coinOf(t.pair)} " +
                (runs.currency?.let { fmtPctMoney(t.profitRatio * 100, t.profitAbs, it) } ?: fmtSignedPct(t.profitRatio * 100))
            Line("Best trade", trade(bestTrade), signColorOf(bestTrade.profitAbs))
            Line("Worst trade", trade(worstTrade), signColorOf(worstTrade.profitAbs))
        }
        PerBot(bots) { info ->
            "${fmtMoney(info.profitClosedCoin, info.stakeCurrency)} ${info.stakeCurrency}".trim() to
                if (info.profitClosedCoin >= 0) ColorProfit else ColorLoss
        }
    }
}

// ── Invested vs return ──

/** A ring per stake currency: what was invested and what it earned or lost. Nothing until that's known. */
@Composable
internal fun InvestedCard(bots: List<BotInfo>, balances: Map<Long, BalanceInfo>) {
    val totals = investedReturns(bots.map { it.second }, balances)
    if (totals.isEmpty()) return
    SummaryCard("Invested vs return", note = "With open trades".takeIf { LocalBacktest.current == null }) {
        totals.forEachIndexed { i, total ->
            if (i > 0) CardDivider()
            InvestedRing(total)
        }
        if (bots.size > 1) {
            CardDivider()
            bots.forEach { (bot, info) ->
                val own = investedReturn(info, balances[bot.id])
                Line(
                    bot.name,
                    own?.let { "${fmtMoney(it.invested, it.currency)} ${it.currency} · ${signedPct(it.pct)}" } ?: "–",
                    when {
                        own == null -> Color.Unspecified
                        own.isLoss -> ColorLoss
                        else -> ColorProfit
                    },
                    labelColor = botColor(bot.color)
                )
            }
        }
    }
}

@Composable
private fun InvestedRing(total: InvestedReturn) {
    val base = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
    val color = if (total.isLoss) ColorLoss else ColorProfit
    fun money(amount: Double) = "${fmtMoney(amount, total.currency)} ${total.currency}".trim()
    Row(
        Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(132.dp), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val width = 18.dp.toPx()
                val topLeft = Offset(width / 2, width / 2)
                val arc = Size(size.width - width, size.height - width)
                // A small return is still a visible sliver; none at all is a plain ring.
                val sweep = if (total.slice > 0.0) (total.slice * 360).toFloat().coerceAtLeast(MinSweep) else 0f
                val gap = if (sweep > 0f && sweep < 360f - 2 * SliceGap) SliceGap else 0f
                fun slice(of: Color, start: Float, degrees: Float) =
                    drawArc(of, start, degrees, useCenter = false, topLeft = topLeft, size = arc, style = Stroke(width))
                slice(color, -90f, sweep)
                slice(base, -90f + sweep + gap, (360f - sweep - 2 * gap).coerceAtLeast(0f))
            }
            Text(
                signedPct(total.pct),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = color,
                maxLines = 1
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            RingFigure("Invested", money(total.invested), dot = base.takeIf { !total.isLoss })
            RingFigure(
                if (total.isLoss) "Lost" else "Return",
                if (total.isLoss) money(-total.profit) else "${fmtSignedMoney(total.profit, total.currency)} ${total.currency}".trim(),
                dot = color, valueColor = color
            )
            // At a loss the grey is what's left of it; in profit the whole ring is.
            RingFigure(if (LocalBacktest.current == null) "Worth now" else "Worth at the end", money(total.worth), dot = base.takeIf { total.isLoss })
        }
    }
}

/** Degrees: the least a return gets on the ring, and the space between the two slices. */
private const val MinSweep = 3f
private const val SliceGap = 1.5f

/** A figure beside the ring; [dot] is the colour of its slice, null when it has none. */
@Composable
private fun RingFigure(label: String, value: String, dot: Color?, valueColor: Color = Color.Unspecified) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(dot ?: Color.Transparent))
        Column {
            Note(label)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, color = valueColor)
        }
    }
}

// ── Drawdown ──

/** The current drawdown beside the worst one; with several bots, the worst bot's of each, named. */
@Composable
internal fun DrawdownCard(bots: List<BotInfo>, totals: SummaryTotals, before: SummaryTotals? = null, endMs: Long? = null) {
    val several = bots.size > 1
    val now = totals.currentDrawdown
    val max = totals.maxDrawdown
    val backtest = LocalBacktest.current
    SummaryCard("Drawdown") {
        if (max == null && now == null) {
            Note("None so far")
            return@SummaryCard
        }
        val zone = rememberDisplayTimeZone()
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            DrawdownFigures(
                if (backtest == null) "Now" else "At the end", now, several,
                span = now?.let { elapsedTime(it.start, endMs ?: currentTimeMillis()) }?.let { "For $it" },
                dates = now?.start?.takeIf { it.isNotBlank() }?.let { "Since ${formatBotTime(it, zone)}" },
                alignment = Alignment.Start, modifier = Modifier.weight(1f)
            )
            DrawdownFigures(
                "Worst", max, several,
                // From the peak to the lowest point, as the dates under it: not until it recovered.
                span = max?.let { elapsedTime(it.start, it.end) }?.let { "Lasted $it" },
                dates = max?.takeIf { it.start.isNotBlank() && it.end.isNotBlank() }
                    ?.let { "${formatBotTime(it.start, zone, withZone = false)} –\n${formatBotTime(it.end, zone)}" },
                alignment = Alignment.End, modifier = Modifier.weight(1f),
                // The worst drop in each period; a deeper one is worse. "Now" isn't over a period.
                change = before?.let { pointsChange(totals.maxDrawdownPct, it.maxDrawdownPct, Better.DOWN) }
            )
        }
        // How much of the worst drop the current one is. Of two bots' it would compare nothing.
        if (!several && max != null) {
            SplitBar(listOf(ColorLoss to ((now?.pct ?: 0.0) / max.pct).toFloat()), Modifier.padding(top = 8.dp))
        }
        PerBot(bots) { info ->
            "now ${fmt2(info.currentDrawdownPct)}% · worst ${fmt2(info.maxDrawdownPct)}%" to Color.Unspecified
        }
    }
}

@Composable
private fun DrawdownFigures(
    label: String,
    drawdown: Drawdown?,
    named: Boolean,
    span: String?,
    dates: String?,
    alignment: Alignment.Horizontal,
    modifier: Modifier,
    change: Change? = null
) {
    val align = if (alignment == Alignment.End) TextAlign.End else TextAlign.Start
    Column(modifier, horizontalAlignment = alignment) {
        Note(if (named && drawdown != null) "$label, ${drawdown.botName}" else label, align)
        Text(
            if (drawdown == null) "None" else "${fmt2(drawdown.pct)}%",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (drawdown == null) MaterialTheme.colorScheme.onSurface else ColorLoss
        )
        change?.let { ChangeText(it) }
        if (drawdown == null) return@Column
        if (drawdown.amount > 0) {
            Text("${fmtMoney(drawdown.amount, drawdown.currency)} ${drawdown.currency}".trim(), style = MaterialTheme.typography.bodySmall)
        }
        span?.let { Text(it, style = MaterialTheme.typography.bodySmall, textAlign = align) }
        dates?.let { Note(it, align) }
    }
}

// ── Trades ──

@Composable
internal fun TradesCard(
    bots: List<BotInfo>,
    totals: SummaryTotals,
    streaks: TradeStreaks?,
    durations: Map<TradeOutcome, Long>,
    gross: List<GrossTotal>,
    /** Shortest and longest winner and loser, as FreqTrade's backtest report has them. */
    range: DurationRange? = null,
    before: SummaryTotals? = null
) {
    SummaryCard(
        "Trades",
        note = "${totals.trades} in total" + if (totals.openTrades > 0) ", ${totals.openTrades} open" else ""
    ) {
        if (totals.wins + totals.losses == 0) {
            Note("None closed yet")
            return@SummaryCard
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                "${fmt2(totals.winrate * 100)}% won",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            before?.let { b ->
                ChangeText(pointsChange(totals.winrate * 100, b.winrate * 100), Modifier.padding(end = 8.dp))
            }
            streaks?.let {
                Text(
                    currentStreak(it.current),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (it.current >= 0) ColorProfit else ColorLoss
                )
            }
        }
        // By amount only with one stake currency: USDT and BTC can't share a bar.
        val amountShare = gross.singleOrNull()?.profitShare
        Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            LabelledBar(if (amountShare != null) "Count" else null, totals.winrate)
            amountShare?.let { LabelledBar("Amount", it) }
        }
        WonLostRow("", "Won", "Lost", ColorProfit, ColorLoss)
        WonLostRow("Trades", totals.wins.toString(), totals.losses.toString())
        gross.forEach { g ->
            val suffix = if (gross.size > 1) " ${g.currency}" else ""
            WonLostRow(
                "Gross$suffix",
                fmtSignedMoney(g.profit, g.currency),
                fmtMoney(-g.loss, g.currency),
                ColorProfit,
                ColorLoss
            )
            if (g.avgWin != null || g.avgLoss != null) {
                WonLostRow(
                    "Avg trade$suffix",
                    avgTrade(g.avgWinPct, g.avgWin, g.currency),
                    avgTrade(g.avgLossPct, g.avgLoss?.let { -it }, g.currency)
                )
            }
        }
        if (TradeOutcome.WIN in durations || TradeOutcome.LOSS in durations) {
            WonLostRow(
                "Avg duration",
                durations[TradeOutcome.WIN]?.let(::formatDuration) ?: "–",
                durations[TradeOutcome.LOSS]?.let(::formatDuration) ?: "–"
            )
        }
        range?.takeIf { it.longestWin != null || it.longestLoss != null }?.let { r ->
            WonLostRow("Shortest", r.shortestWin?.let(::formatDuration) ?: "–", r.shortestLoss?.let(::formatDuration) ?: "–")
            WonLostRow("Longest", r.longestWin?.let(::formatDuration) ?: "–", r.longestLoss?.let(::formatDuration) ?: "–")
        }
        streaks?.let { WonLostRow("Longest streak", it.longestWin.toString(), it.longestLoss.toString()) }
        PerBot(bots) { info ->
            val closed = info.winningTrades + info.losingTrades
            val won = if (closed > 0) " · ${fmt2(info.winningTrades * 100.0 / closed)}% won" else ""
            "${info.tradeCount} trades$won" to Color.Unspecified
        }
    }
}

/** The amount under the percentage: side by side they don't fit a phone's half column. */
private fun avgTrade(pct: Double?, amount: Double?, currency: String): String =
    if (pct == null || amount == null) "–" else "${fmtSignedPct(pct)}\n${fmtMoney(amount, currency)}"

/** A won/lost [SplitBar] of [wonShare] (0 to 1), with [label] before it when there's more than one. */
@Composable
private fun LabelledBar(label: String?, wonShare: Double) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        label?.let { Note(it, modifier = Modifier.widthIn(min = 56.dp)) }
        SplitBar(listOf(ColorProfit to wonShare.toFloat(), ColorLoss to (1 - wonShare).toFloat()))
    }
}

@Composable
private fun WonLostRow(label: String, won: String, lost: String, wonColor: Color = Color.Unspecified, lostColor: Color = Color.Unspecified) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Note(label, modifier = Modifier.weight(1.4f))
        listOf(won to wonColor, lost to lostColor).forEach { (text, color) ->
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = color,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// ── Days ──

/**
 * The closed trades by UTC day, as FreqTrade's backtest report counts them: days won, flat and
 * lost from the first close to the last (a day without a close is flat), the best, average
 * (flat days counted) and worst day, and trades a day. A day is
 * its profit over what its trades staked, and in coin; with several stake currencies, its trades' % added up.
 */
@Composable
internal fun DaysCard(runs: ClosedTradeRuns) {
    val days = runs.days ?: return
    val total = days.winning + days.draw + days.losing
    SummaryCard("Days", note = "${fmt2(days.tradesPerDay)} trades a day") {
        Text(
            "${fmt2(days.winning * 100.0 / total)}% won",
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold
        )
        SplitBar(
            listOf(
                ColorProfit to days.winning.toFloat() / total,
                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.25f) to days.draw.toFloat() / total,
                ColorLoss to days.losing.toFloat() / total
            ),
            Modifier.padding(vertical = 8.dp)
        )
        Line("Won / flat / lost", "${days.winning} / ${days.draw} / ${days.losing}")
        @Composable
        fun dayLine(label: String, abs: Double, stakeRatio: Double, summedRatio: Double) = Line(
            label,
            runs.currency?.let { fmtPctMoney(stakeRatio * 100, abs, it) } ?: fmtSignedPct(summedRatio * 100),
            signColorOf(if (runs.currency != null) abs else summedRatio)
        )
        dayLine("Best day", days.bestAbs, days.bestStakeRatio, days.bestRatio)
        dayLine("Avg day", days.avgAbs, days.avgStakeRatio, days.avgRatio)
        dayLine("Worst day", days.worstAbs, days.worstStakeRatio, days.worstRatio)
        Note(
            "Days are UTC; one with no closed trade is flat and counts in the average. " +
                if (runs.currency != null) "The % is of what the day's trades staked." else "The % is the day's trades' added up.",
            modifier = Modifier.padding(top = 4.dp)
        )
    }
}

private fun signColorOf(v: Double): Color = if (v >= 0) ColorProfit else ColorLoss

// ── Ratios ──

/**
 * A ratio as it's shown: [rated] is the number its [scale] judges, [text] what's written, and
 * [name] and [meaning] explain it.
 */
private class Ratio(
    val label: String,
    val scale: RatioScale,
    val rated: Double,
    val text: String,
    val name: String,
    val meaning: String,
    val unit: String = "",
    /** Since the period before; null when not comparing or it had none. */
    val change: Change? = null
)

/**
 * Each ratio on a bar from losing to good, with a word for where it is; a tap explains it, and warns
 * while it's [tooEarlyToRate]. Nothing when no bot sends any (none has closed a trade).
 */
@Composable
internal fun RatiosCard(bots: List<BotInfo>, totals: SummaryTotals, before: SummaryTotals? = null, endMs: Long? = null) {
    // Only when the period before had the ratio too (0 is FreqTrade's "none").
    fun change(of: (SummaryTotals) -> Double, scale: Double = 1.0) =
        before?.let { b -> of(b).takeIf { it != 0.0 }?.let { changeOf(of(totals) * scale, it * scale) } }
    val ratios = listOfNotNull(
        Ratio(
            "Profit factor", RatioScale.PROFIT_FACTOR, totals.profitFactor, fmt2(totals.profitFactor),
            "Gross profit ÷ gross loss", "Won ${fmt2(totals.profitFactor)} for every 1 lost.",
            change = change({ it.profitFactor })
        ).takeIf { totals.profitFactor != 0.0 },
        Ratio(
            "CAGR", RatioScale.CAGR_PCT, totals.cagr * 100, "${fmt2(totals.cagr * 100)}%",
            "Compound annual growth rate", "What a year would bring if it went on as it has so far.", unit = "%",
            change = change({ it.cagr }, 100.0)
        ).takeIf { totals.cagr != 0.0 },
        Ratio(
            "Sharpe", RatioScale.SHARPE, totals.sharpe, fmt2(totals.sharpe),
            "Profit ÷ its swings", "The steadier the profit, the higher. Scaled to a year.",
            change = change({ it.sharpe })
        ).takeIf { totals.sharpe != 0.0 },
        Ratio(
            "Sortino", RatioScale.SORTINO, totals.sortino, fmt2(totals.sortino),
            "Profit ÷ its losing swings", "As Sharpe, but only losses count against it. Scaled to a year.",
            change = change({ it.sortino })
        ).takeIf { totals.sortino != 0.0 },
        Ratio(
            "Calmar", RatioScale.CALMAR, totals.calmar, fmt2(totals.calmar),
            "Profit ÷ worst drawdown", "How well the profit pays for the worst drop. Scaled to a year.",
            change = change({ it.calmar })
        ).takeIf { totals.calmar != 0.0 },
        Ratio(
            "SQN", RatioScale.SQN, totals.sqn, fmt2(totals.sqn),
            "System quality number", "How steady the profit per trade is. It grows with the number of trades.",
            change = change({ it.sqn })
        ).takeIf { totals.sqn != 0.0 },
        Ratio(
            "Expectancy", RatioScale.EXPECTANCY_RATIO, totals.expectancyRatio,
            "${fmtAmount2(totals.expectancy)} (${fmt2(totals.expectancyRatio)})",
            "Average profit per trade", "In brackets, the same for every 1 an average losing trade loses. The bar shows that one.",
            change = change({ it.expectancyRatio })
        ).takeIf { totals.expectancy != 0.0 },
    )
    if (ratios.isEmpty()) return
    val early = tooEarlyToRate(bots.map { it.second }, endMs ?: currentTimeMillis())
    val warning = when {
        early.isEmpty() -> null
        bots.size == 1 -> "Too early to rely on: under 30 closed trades or 30 days."
        else -> "Too early to rely on: ${early.joinToString { it.bot.name }} with under 30 closed trades or 30 days."
    }
    SummaryCard("Ratios", note = "Tap one to explain it") {
        ratios.forEach { key(it.label) { RatioRow(it, warning) } }
    }
}

@Composable
private fun RatioRow(ratio: Ratio, warning: String?) {
    var explained by rememberSaveable { mutableStateOf(false) }
    val rating = ratio.scale.rate(ratio.rated)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = if (explained) "Hide what it means" else "What it means") { explained = !explained }
            .padding(vertical = 6.dp)
            .animateContentSize()
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Note(ratio.label, modifier = Modifier.weight(0.27f))
            Text(
                buildAnnotatedString {
                    append(ratio.text)
                    // Only the arrow here; how much is in the explanation.
                    ratio.change?.takeIf { it.arrow != "=" }?.let {
                        withStyle(SpanStyle(color = changeColor(it))) { append(" ${it.arrow}") }
                    }
                },
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.26f)
            )
            RatioBar(ratio.scale.position(ratio.rated), rating, Modifier.weight(0.31f))
            Text(
                rating.label,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.End,
                modifier = Modifier.weight(0.16f)
            )
        }
        if (explained) RatioExplanation(ratio, rating, warning)
    }
}

/** A bubble under its ratio: what it is, what it means, where each band starts, and [warning]. */
@Composable
private fun RatioExplanation(ratio: Ratio, rating: RatioRating, warning: String?) {
    Column(
        Modifier
            .padding(top = 8.dp)
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surface, RoundedCornerShape(12.dp))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text(ratio.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Text(ratio.meaning, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        ratio.change?.let { change ->
            Text(
                if (change.arrow == "=") "The same as the period before." else "${change.text}${ratio.unit.let { if (it == "%") " pts" else "" }} since the period before.",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = changeColor(change)
            )
        }
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val scale = ratio.scale
            val colors = ratingColors()
            RatioRating.entries.forEach { band ->
                val limit = when (band) {
                    RatioRating.LOSING -> "< ${fmt2(scale.weak)}"
                    RatioRating.WEAK -> "≥ ${fmt2(scale.weak)}"
                    RatioRating.FAIR -> "≥ ${fmt2(scale.fair)}"
                    RatioRating.GOOD -> "≥ ${fmt2(scale.good)}"
                } + ratio.unit
                val color = colors[band.ordinal]
                Column(
                    Modifier
                        .weight(1f)
                        .background(color.copy(alpha = if (band == rating) 0.22f else 0f), RoundedCornerShape(6.dp))
                        .padding(vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(band.label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, color = color)
                    Text(limit, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
            }
        }
        warning?.let {
            Row(
                Modifier.padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Default.Warning, contentDescription = null, tint = ColorPending, modifier = Modifier.size(16.dp))
                Text(it, style = MaterialTheme.typography.labelMedium, color = ColorPending)
            }
        }
    }
}

/** By [RatioRating]'s order. */
@Composable
private fun ratingColors(): List<Color> {
    val amber = ColorPending
    return listOf(ColorLoss, amber, lerp(amber, ColorProfit, 0.5f), ColorProfit)
}

/** The four bands, [rating]'s in full colour, and a dot at [position] (0 to 1). */
@Composable
private fun RatioBar(position: Float, rating: RatioRating, modifier: Modifier) {
    val marker = MaterialTheme.colorScheme.onSurface
    val ring = MaterialTheme.colorScheme.surfaceVariant
    val colors = ratingColors()
    Canvas(modifier.height(12.dp)) {
        val gap = 2.dp.toPx()
        val band = (size.width - gap * (colors.size - 1)) / colors.size
        val thickness = 6.dp.toPx()
        colors.forEachIndexed { i, color ->
            drawRoundRect(
                color = if (i == rating.ordinal) color else color.copy(alpha = 0.3f),
                topLeft = Offset(i * (band + gap), (size.height - thickness) / 2),
                size = Size(band, thickness),
                cornerRadius = CornerRadius(2.dp.toPx())
            )
        }
        val radius = 4.dp.toPx()
        val center = Offset((position * size.width).coerceIn(radius, size.width - radius), size.height / 2)
        drawCircle(ring, radius + 2.dp.toPx(), center)
        drawCircle(marker, radius, center)
    }
}

// ── Costs ──

/** Fees, with their [feeShare] of the profit before them in percent, funding and volume; nothing without any. */
@Composable
internal fun CostsCard(totals: SummaryTotals, summary: FeeSummary, feeShare: Double?) {
    val volume = totals.volume.any { it.amount > 0 }
    if (summary.fees.isEmpty() && summary.funding.isEmpty() && !volume) return
    SummaryCard("Costs") {
        if (summary.fees.isNotEmpty()) {
            Line("Fees paid", summary.fees.formatTotals(::fmtFee))
            feeShare?.let { share ->
                val taken = (share / 100).toFloat().coerceIn(0f, 1f)
                SplitBar(listOf(ColorLoss to taken, ColorProfit to 1 - taken), Modifier.padding(vertical = 4.dp))
                // Over 100%, fees turned a profit into a loss.
                Text(
                    "Fees took ${fmt2(share)}% of the gross profit",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (share > 100.0) ColorLoss else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (summary.funding.isNotEmpty()) Line("Funding fees", summary.funding.formatTotals(::fmtFunding), signColor(summary.funding))
        if (volume) Line("Trading volume", totals.volume.formatTotals())
    }
}

// ── Setup ──

/** What each bot runs: its name, strategy and state, and the rest when it's unfolded. */
@Composable
internal fun SetupCard(state: GeneralState, direction: TradeDirection) {
    Card(Modifier.fillMaxWidth(), colors = freqCardColors()) {
        state.botInfos.forEachIndexed { i, (bot, info) ->
            key(bot.id) {
                if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                // Only for the strategy the bot runs now; a cached set from another one is stale.
                val params = state.strategyParams[bot.id]?.takeIf { it.params.isNotEmpty() && it.strategy == info.strategy }
                BotSetup(bot, info, info.inDirection(direction), params)
            }
        }
    }
}

@Composable
private fun BotSetup(bot: Bot, info: BotGeneralInfo, directed: BotGeneralInfo, params: StrategyParameters?) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().animateContentSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClickLabel = if (expanded) "Hide the setup" else "Show the setup") { expanded = !expanded }
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    listOf(bot.name, info.strategy).filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    color = botColor(bot.color),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Note(
                    listOf(
                        info.botState.replace('_', ' ').replaceFirstChar { it.uppercase() },
                        if (info.isLive) "Live" else "Dry run",
                        stake(info),
                        market(info)
                    ).filter { it.isNotBlank() }.joinToString(" · ")
                )
            }
            Icon(if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore, contentDescription = null)
        }
        if (expanded) {
            Column(
                Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                val zone = rememberDisplayTimeZone()
                if (info.botStartDate.isNotBlank()) Line("Bot started", formatBotTime(info.botStartDate, zone))
                elapsedTime(info.botStartDate)?.let { Line("Trading for", it) }
                if (info.firstTradeDate.isNotBlank()) Line("First trade opened", formatBotTime(info.firstTradeDate, zone))
                if (info.latestTradeDate.isNotBlank()) Line("Last trade opened", formatBotTime(info.latestTradeDate, zone))
                CardDivider()
                Line("Average profit", "${fmt2(directed.profitAllRatioMean * 100)}% (∑ ${fmt2(directed.profitAllRatioSum * 100)}%)")
                if (directed.avgDuration.isNotBlank()) Line("Average duration", directed.avgDuration)
                CardDivider()
                Line("Stoploss on exchange", if (info.stoplossOnExchange) "Enabled" else "Disabled")
                Line("Force entry", if (info.forceEntryEnable) "Enabled" else "Disabled")
                if (info.freqtradeVersion.isNotBlank()) Line("FreqTrade", info.freqtradeVersion)
                params?.let {
                    CardDivider()
                    Parameters(it)
                }
            }
        }
    }
}

/** FreqUI's "{max_open_trades}x{stake_amount} {stake_currency}", e.g. "3x100 USDT". */
private fun stake(info: BotGeneralInfo): String = buildString {
    append(if (info.maxOpenTrades == -1) "∞" else info.maxOpenTrades.toString())
    if (info.stakeAmount.isNotBlank()) append("x${maskAmount(info.stakeAmount)}")
    if (info.stakeCurrency.isNotBlank()) append(" ${info.stakeCurrency}")
}

/** "binance futures isolated". */
private fun market(info: BotGeneralInfo): String =
    listOf(info.exchange + if (info.demoTrading) " (Demo)" else "", info.tradingMode, info.marginMode)
        .filter { it.isNotBlank() }.joinToString(" ")

/** FreqUI's "Strategy parameters": one block per space, name and current value. */
@Composable
private fun ColumnScope.Parameters(params: StrategyParameters) {
    Text("Strategy parameters", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
    params.bySpace.forEach { (space, list) ->
        Text(
            text = space.replaceFirstChar { it.uppercase() },
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(top = 4.dp)
        )
        list.forEach { Line(it.name, it.value) }
    }
}

// ── Shared pieces ──

@Composable
internal fun SummaryCard(title: String, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Card(Modifier.fillMaxWidth(), colors = freqCardColors()) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(Modifier.fillMaxWidth().padding(bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                note?.let { Note(it) }
            }
            content()
        }
    }
}

/** With several bots, a line for each under a card's figures: its name in its colour, and [value] with its colour. */
@Composable
private fun PerBot(bots: List<BotInfo>, value: (BotGeneralInfo) -> Pair<String, Color>) {
    if (bots.size < 2) return
    CardDivider()
    bots.forEach { (bot, info) ->
        val (text, color) = value(info)
        Line(bot.name, text, color, labelColor = botColor(bot.color))
    }
}

@Composable
internal fun Line(
    label: String,
    value: String,
    valueColor: Color = Color.Unspecified,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) = Line(label, AnnotatedString(value), valueColor, labelColor)

/** A line whose value is styled, as a pair with its quote currency smaller. */
@Composable
internal fun Line(
    label: String,
    value: AnnotatedString,
    valueColor: Color = Color.Unspecified,
    labelColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = labelColor, modifier = Modifier.widthIn(max = 150.dp))
        Text(
            value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun Note(text: String, textAlign: TextAlign = TextAlign.Start, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = textAlign,
        modifier = modifier
    )
}

@Composable
internal fun CardDivider() = HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)

/** [parts] side by side, each a share (0 to 1) of the width. The figures beside it say the same in text. */
@Composable
private fun SplitBar(parts: List<Pair<Color, Float>>, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .height(6.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
    ) {
        var rest = 1f
        parts.forEach { (color, share) ->
            val part = share.coerceIn(0f, rest)
            // fillMaxWidth takes a share of what the parts before it left.
            if (part > 0f) Box(Modifier.fillMaxHeight().fillMaxWidth(part / rest).background(color))
            rest -= part
        }
    }
}

@Composable
private fun signColor(totals: List<CurrencyAmount>): Color = when {
    totals.all { it.amount >= 0 } -> ColorProfit
    totals.all { it.amount < 0 } -> ColorLoss
    else -> MaterialTheme.colorScheme.onSurface
}

private fun currentStreak(n: Int): String = when {
    n == 1 -> "Last one won"
    n == -1 -> "Last one lost"
    n >= 0 -> "Last $n won"
    else -> "Last ${-n} lost"
}

private fun signedPct(v: Double) = "${if (v >= 0) "+" else "−"}${fmt2(abs(v))}%"

/** Fees run small, and in coins like BNB or BTC smaller still: keep their digits below 1. */
private fun fmtFee(value: Double): String = if (abs(value) >= 1) fmt2(value) else fmt6(value)

/** Funding signed: + received, − paid. */
private fun fmtFunding(value: Double): String = (if (value > 0) "+" else "") + fmtFee(value)

/** A pair's coin: "LINK" for "LINK/USDT" or "LINK/USDT:USDT". */
internal fun coinOf(pair: String): String = pair.substringBefore('/')

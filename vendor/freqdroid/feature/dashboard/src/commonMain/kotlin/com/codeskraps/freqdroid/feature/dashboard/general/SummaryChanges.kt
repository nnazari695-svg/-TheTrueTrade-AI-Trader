package com.codeskraps.freqdroid.feature.dashboard.general

import com.codeskraps.freqdroid.feature.dashboard.backtest.LocalBacktest
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import com.codeskraps.freqdroid.domain.model.PeriodWindow
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.HIDDEN_AMOUNT
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.fmtMoney
import com.codeskraps.freqdroid.feature.common.util.MONTHS
import kotlin.math.abs
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

/** Under this many closed trades in either period, the changes are marked as rough. */
internal const val FEW_TRADES_TO_COMPARE = 30

/** Which way is better for a figure: up (profit), down (drawdown), or neither (a count). */
internal enum class Better { UP, DOWN, NEITHER }

/**
 * How a figure moved since the period before, as the Summary writes it: [arrow] (↑, ↓, or = when
 * it rounds to nothing), [amount] without a sign, and whether that's [good] (null: neither).
 */
internal data class Change(val arrow: String, val amount: String, val good: Boolean?) {
    val text: String get() = if (arrow == "=") "= same" else "$arrow $amount"
}

/** [now] − [before], written by [format] (given the size, never negative). */
internal fun changeOf(now: Double, before: Double, better: Better = Better.UP, format: (Double) -> String = ::fmt2): Change {
    val delta = now - before
    val amount = format(abs(delta))
    // A hidden amount still shows which way it went.
    if (amount.none { it in '1'..'9' } && HIDDEN_AMOUNT !in amount) return Change("=", amount, null)
    if (delta == 0.0) return Change("=", amount, null)
    val up = delta > 0
    val good = when (better) {
        Better.UP -> up
        Better.DOWN -> !up
        Better.NEITHER -> null
    }
    return Change(if (up) "↑" else "↓", amount, good)
}

/** A change in percentage points: "4.20 pts". */
internal fun pointsChange(nowPct: Double, beforePct: Double, better: Better = Better.UP): Change =
    changeOf(nowPct, beforePct, better) { "${fmt2(it)} pts" }

/** A change in [currency]: "12.40 USDT". */
internal fun moneyChange(now: Double, before: Double, currency: String): Change =
    changeOf(now, before) { "${fmtMoney(it, currency)} $currency".trim() }

/** [change] in its colour: green when better, red when worse, grey when neither or the same. */
@Composable
internal fun ChangeText(change: Change, modifier: Modifier = Modifier) {
    val color = when (change.good) {
        true -> ColorProfit
        false -> ColorLoss
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val spoken = when (change.arrow) {
        "↑" -> "Up ${change.amount} on the period before"
        "↓" -> "Down ${change.amount} on the period before"
        else -> "The same as the period before"
    }
    Text(
        change.text,
        style = MaterialTheme.typography.bodySmall,
        fontWeight = FontWeight.Medium,
        color = color,
        maxLines = 1,
        modifier = modifier.semantics { contentDescription = spoken }
    )
}

/** The colour [ChangeText] gives [change], for an arrow inside other text. */
@Composable
internal fun changeColor(change: Change): Color = when (change.good) {
    true -> ColorProfit
    false -> ColorLoss
    null -> MaterialTheme.colorScheme.onSurfaceVariant
}

/**
 * Over the cards while comparing: what the arrows are measured from (its dates, how long, how many
 * trades closed in it), and when to read them as rough. [before] is null when nothing closed in it.
 */
@Composable
internal fun CompareHeader(comparison: Comparison, before: SummaryTotals?, now: SummaryTotals) {
    val dates = windowLabel(comparison.window)
    val who = if (LocalBacktest.current == null) "The bots" else "The backtest"
    val lines = buildList {
        if (before == null) {
            add("Nothing to compare: no trades closed from $dates.")
            return@buildList
        }
        val closed = before.wins + before.losses
        add("Changes since $dates, the period before this one (${if (closed == 1) "1 closed trade" else "$closed closed trades"}).")
        comparison.firstTradeMs?.let { add("$who only traded from ${dayLabel(it)} in it.") }
        if (closed < FEW_TRADES_TO_COMPARE || now.wins + now.losses < FEW_TRADES_TO_COMPARE) {
            add("Under $FEW_TRADES_TO_COMPARE closed trades in one of them: read the changes as rough.")
        }
    }
    Column(Modifier.fillMaxWidth()) {
        lines.forEach {
            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@OptIn(ExperimentalTime::class)
private fun ymd(ms: Long): Triple<Int, Int, Int> {
    val s = Instant.fromEpochMilliseconds(ms).toString()
    return Triple(s.take(4).toInt(), s.substring(5, 7).toInt(), s.substring(8, 10).toInt())
}

/** "Mar 3, 2026"; UTC, as the period sheet's days. */
private fun dayLabel(ms: Long): String {
    val (year, month, day) = ymd(ms)
    return "${MONTHS[month - 1]} $day, $year"
}

/** "Jun 22 – Sep 21, 2026", or with both years when they differ; UTC. */
internal fun windowLabel(window: PeriodWindow): String {
    val (fromYear, fromMonth, fromDay) = ymd(window.fromMs)
    val to = window.toMs ?: return "${dayLabel(window.fromMs)} to now"
    val (toYear, toMonth, toDay) = ymd(to)
    val from = "${MONTHS[fromMonth - 1]} $fromDay" + if (fromYear != toYear) ", $fromYear" else ""
    return "$from – ${MONTHS[toMonth - 1]} $toDay, $toYear"
}

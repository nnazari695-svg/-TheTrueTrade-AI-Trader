package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.feature.common.util.utcDateParts
import com.codeskraps.freqdroid.feature.dashboard.backtest.LocalBacktest
import androidx.compose.foundation.background
import com.codeskraps.freqdroid.feature.common.ui.fmtAmount2
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.ui.pairAnnotated
import com.codeskraps.freqdroid.feature.common.ui.pairQuoteColor
import com.codeskraps.freqdroid.feature.common.util.MONTHS
import com.codeskraps.freqdroid.feature.common.util.todayUtcDateParts
import com.codeskraps.freqdroid.feature.dashboard.timing.WEEKDAYS
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Stats → Calendar: a month of days, each greener or redder by what its closed trades made, against
 * the month's best or worst day. A tapped day lists its trades. Days are UTC, as in Profit.
 */
@Composable
internal fun CalendarPage(viewModel: ClosedTradesViewModel) {
    val state by viewModel.state.collectAsState()
    WithClosedTrades(state) {
        val byDay = remember(state.trades) { tradesByDay(state.trades) }
        val end = LocalBacktest.current?.lastDayMs
        // Today, or the backtest's last day, which isn't marked.
        val today = remember(end) { end?.let(::utcDateParts) ?: todayUtcDateParts() }
        val first = byDay.keys.minOfOrNull { it.yearMonth } ?: today.yearMonth
        // The month and the day are still there on the way back from a trade.
        var shownIndex by rememberSaveable { mutableIntStateOf(today.yearMonth.index) }
        val shown = yearMonthOf(shownIndex)
        // Another bot or currency may start later.
        val month = maxOf(shown, first)
        var selected by rememberSaveable(month.index) { mutableStateOf<Int?>(null) }
        val calendar = remember(byDay, month) { calendarMonth(byDay, month) }
        val day = selected?.let { calendar.days.getOrNull(it - 1) }
        val navigator = LocalAppNavigator.current

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 8.dp + LocalBottomBarPadding.current)
        ) {
            item { CurrencyRow(state.currencies, state.currency, viewModel::setCurrency) }
            item {
                MonthHeader(
                    calendar, state.currency,
                    onPrevious = { shownIndex = month.previous.index }.takeIf { month > first },
                    onNext = { shownIndex = month.next.index }.takeIf { month < today.yearMonth }
                )
            }
            item {
                MonthGrid(
                    calendar,
                    selected = selected,
                    today = today.day.takeIf { end == null && today.yearMonth == month },
                    onSelect = { selected = if (selected == it) null else it }
                )
            }
            if (day == null) {
                item { Note("Tap a day for its trades. Days are in UTC.", Modifier.padding(top = 12.dp)) }
            } else {
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${MONTHS[month.month - 1]} ${day.day}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f)
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                signedMoney(day.profit, state.currency),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium,
                                color = profitColor(day.profit)
                            )
                            Note(
                                "${if (day.trades.size == 1) "1 trade" else "${day.trades.size} trades"} · ${fmtSignedPct(day.profitPct)}"
                            )
                        }
                    }
                    DayRow(AnnotatedString("Pair"), "Profit %", "Profit", isHeader = true)
                    HorizontalDivider()
                }
                items(day.trades, key = { "${it.botId}-${it.tradeId}" }) { trade ->
                    DayTrade(trade) { navigator.push(AppRoute.TradeDetail(trade.botId, trade.tradeId)) }
                }
            }
        }
    }
}

/** Months since year 0, to save one as a number. */
private val YearMonth.index: Int get() = year * 12 + month - 1
private fun yearMonthOf(index: Int) = YearMonth(index / 12, index % 12 + 1)

/** This month (a backtest's last), small, for the dashboard's card: the colours without the amounts. */
@Composable
internal fun CalendarPreview(trades: List<Trade>, modifier: Modifier) {
    val end = LocalBacktest.current?.lastDayMs
    val today = remember(end) { end?.let(::utcDateParts) ?: todayUtcDateParts() }
    val calendar = remember(trades, today) { calendarMonth(tradesByDay(trades), today.yearMonth) }
    Box(modifier) { MonthGrid(calendar, selected = null, today = today.day.takeIf { end == null }, onSelect = null) }
}

@Composable
private fun MonthHeader(calendar: CalendarMonth, currency: String, onPrevious: (() -> Unit)?, onNext: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onPrevious?.invoke() }, enabled = onPrevious != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous month")
        }
        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${MONTHS[calendar.month.month - 1]} ${calendar.month.year}", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            if (calendar.tradeCount > 0) {
                Text(
                    signedMoney(calendar.profit, currency),
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.Medium,
                    color = profitColor(calendar.profit)
                )
                Note("${calendar.greenDays} green, ${calendar.redDays} red · ${if (calendar.tradeCount == 1) "1 trade" else "${calendar.tradeCount} trades"}")
            } else {
                Note("No closed trades")
            }
        }
        IconButton(onClick = { onNext?.invoke() }, enabled = onNext != null) {
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next month")
        }
    }
}

@Composable
private fun MonthGrid(calendar: CalendarMonth, selected: Int?, today: Int?, onSelect: ((Int) -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            WEEKDAYS.forEach {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
        val cells = List<CalendarDay?>(calendar.leadingBlanks) { null } + calendar.days
        cells.chunked(7).forEach { week ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                repeat(7) { i ->
                    val day = week.getOrNull(i)
                    if (day == null) Box(Modifier.weight(1f))
                    else DayCell(day, calendar.strength(day), day.day == selected, day.day == today, onSelect?.let { { it(day.day) } }, Modifier.weight(1f))
                }
            }
        }
    }
}

/** One day; without [onClick] it's the card's small one, the number only. */
@Composable
private fun DayCell(day: CalendarDay, strength: Float, selected: Boolean, today: Boolean, onClick: (() -> Unit)?, modifier: Modifier) {
    val shape = RoundedCornerShape(6.dp)
    val traded = day.trades.isNotEmpty()
    val fill = if (traded) profitColor(day.profit).copy(alpha = 0.2f + 0.6f * strength)
    else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    Column(
        modifier
            .height(if (onClick == null) 26.dp else 48.dp)
            .clip(shape)
            .background(fill)
            .then(
                when {
                    selected -> Modifier.border(2.dp, MaterialTheme.colorScheme.onSurface, shape)
                    today -> Modifier.border(1.dp, MaterialTheme.colorScheme.primary, shape)
                    else -> Modifier
                }
            )
            .then(if (onClick != null) Modifier.clickable(enabled = traded, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) {
                contentDescription = if (traded) "Day ${day.day}: ${fmtAmount2(day.profit)}, ${day.trades.size} trades" else "Day ${day.day}: no trades"
            },
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            day.day.toString(),
            style = MaterialTheme.typography.labelSmall,
            color = if (traded) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (traded && onClick != null) Text(maskAmount(shortAmount(day.profit)), style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

/** A day's profit as it fits a cell: "+1.2k", "-14", "+3.1", "+0.004". */
internal fun shortAmount(amount: Double): String {
    val size = abs(amount)
    fun decimals(v: Double, scale: Int) = ((v * scale).roundToInt() / scale.toDouble()).toString().removeSuffix(".0")
    val text = when {
        size == 0.0 -> return "0"
        size >= 9_950 -> "${(size / 1_000).roundToInt()}k"
        size >= 999.5 -> "${decimals(size / 1_000, 10)}k"
        size >= 9.95 -> size.roundToInt().toString()
        size >= 0.095 -> decimals(size, 10)
        size >= 0.0005 -> "0." + (size * 1_000).roundToInt().toString().padStart(3, '0').trimEnd('0')
        else -> "<.001"
    }
    return (if (amount < 0) "-" else "+") + text
}

@Composable
private fun DayTrade(trade: Trade, onClick: () -> Unit) {
    val pair = pairAnnotated(trade.pair, pairQuoteColor())
    DayRow(
        label = if (trade.isShort) pair + AnnotatedString(" · Short") else pair,
        profitPct = fmt2(trade.profitRatio * 100),
        profit = fmtAmount2(trade.profitAbs),
        valueColor = profitColor(trade.profitAbs),
        modifier = Modifier.clickable(onClick = onClick)
    )
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
}

/** A row of the day's table, as Performance's and Profit's are. */
@Composable
private fun DayRow(
    label: AnnotatedString,
    profitPct: String,
    profit: String,
    modifier: Modifier = Modifier,
    isHeader: Boolean = false,
    valueColor: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    val style = if (isHeader) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall
    val weight = if (isHeader) FontWeight.Bold else FontWeight.Normal
    Row(modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = style,
            fontWeight = weight,
            color = if (isHeader) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            modifier = Modifier.weight(1.8f)
        )
        Text(profitPct, style = style, fontWeight = weight, color = valueColor, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
        Text(profit, style = style, fontWeight = weight, color = valueColor, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
    }
}

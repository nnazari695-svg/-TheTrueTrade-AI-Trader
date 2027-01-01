package com.codeskraps.freqdroid.feature.dashboard.stats

import com.codeskraps.freqdroid.feature.dashboard.backtest.endingAt
import com.codeskraps.freqdroid.feature.dashboard.backtest.LocalBacktest
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.model.PeriodWindow
import com.codeskraps.freqdroid.domain.model.StatsPeriod
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.tradeTimeMs
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.ui.ActionSheet
import com.codeskraps.freqdroid.feature.common.ui.RangePreviewStyle
import com.codeskraps.freqdroid.feature.common.ui.RangeSelector
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.ui.SheetButton
import com.codeskraps.freqdroid.feature.common.ui.quoteCurrency
import com.codeskraps.freqdroid.feature.common.util.MONTHS
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

private const val DAY_MS = 86_400_000L

/** The Stats period, for the grid's cards ([StatsPeriodEffect]). */
internal val LocalStatsPeriod = staticCompositionLocalOf<StatsPeriod> { StatsPeriod.All }

/** Calls [apply] with the Stats period now and whenever it changes. */
@Composable
internal fun StatsPeriodEffect(apply: (StatsPeriod) -> Unit) {
    val period = LocalStatsPeriod.current
    LaunchedEffect(period) { apply(period) }
}

/**
 * The Stats period's chip, pinned at the end of the tab row: "All", a preset ("3M") or a stretch
 * ("Mar–Dec"), filled with the accent colour when it isn't All, so a filtered Stats shows it.
 */
@Composable
internal fun StatsPeriodChip(period: StatsPeriod, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val filtered = period != StatsPeriod.All
    FilterChip(
        selected = filtered,
        onClick = onClick,
        modifier = modifier,
        label = { Text(periodLabel(period, LocalBacktest.current?.toMs), fontSize = 12.sp, maxLines = 1, fontWeight = if (filtered) FontWeight.SemiBold else null) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
            containerColor = Color.Transparent,
            labelColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
    )
}

/** "Now", or a backtest's end ([endMs]). */
private fun statsNow(endMs: Long?): Long = endMs ?: currentTimeMillis()

/**
 * What the chip says: "All", "3M", or the stretch's months ("Mar–Dec", "Mar–now", "Mar"). A
 * backtest's runs to its end ([endMs]), not to now.
 */
internal fun periodLabel(period: StatsPeriod, endMs: Long? = null): String = when (period) {
    StatsPeriod.All -> "All"
    is StatsPeriod.Last -> period.preset.label
    is StatsPeriod.Between -> {
        val from = monthOf(period.fromMs)
        val to = (period.toMs ?: endMs)?.let(::monthOf) ?: "now"
        if (from == to) from else "$from–$to"
    }
}

/**
 * Pick the Stats period: a preset moves the range selector to it, or drag the selector (over the
 * closed trades' profit day by day) to any stretch of days. Nothing changes until "Show these days".
 */
@Composable
internal fun StatsPeriodSheet(
    period: StatsPeriod,
    compare: Boolean,
    botId: Long?,
    onApply: (StatsPeriod, compare: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    val model = rememberViewModel<StatsPeriodViewModel>()
    val endMs = LocalBacktest.current?.toMs
    LaunchedEffect(botId, endMs) {
        model.setEnd(endMs)
        model.setScope(botId)
    }
    val days by model.days.collectAsState()
    // The stretch on the selector, as day indices; set from the period once the days are in.
    // What the sheet shows until "Show these days": a preset, or the days dragged to.
    var draft by remember { mutableStateOf(period) }
    var compareDraft by remember { mutableStateOf(compare) }
    var range by remember(days.starts.size) { mutableStateOf(days.indicesOf(if (endMs == null) draft else draft.endingAt(endMs), statsNow(endMs))) }

    ActionSheet(title = "Period", onDismiss = onDismiss) {
        Text(
            if (endMs != null) "Stats show the trades closed in it, counted back from the backtest's end."
            else "Stats show the trades closed in it. FreqTrade's figures are worked out again for it, as FreqTrade does for a start date.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val presets = StatsPeriod.Preset.entries.map { StatsPeriod.Last(it) } + StatsPeriod.All
            presets.forEach { p ->
                SelectorChip(
                    text = periodLabel(p, endMs),
                    selected = p == draft,
                    // Moves the range selector to it; "Show these days" applies it.
                    onClick = {
                        draft = p
                        range = days.indicesOf(if (endMs == null) p else p.endingAt(endMs), statsNow(endMs))
                    },
                    modifier = Modifier.weight(1f),
                    fillWidth = true
                )
            }
        }
        if (days.starts.size > 1) {
            Spacer(Modifier.height(16.dp))
            Text("Or drag to pick the days", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(8.dp))
            RangeSelector(
                totalCount = days.starts.size,
                windowStart = range.first,
                windowEnd = range.second,
                onWindowChange = { start, end ->
                    range = start to end
                    draft = days.periodOf(start, end)
                },
                preview = days.cumulative,
                previewStyle = RangePreviewStyle.LINE,
                modifier = Modifier.fillMaxWidth().height(56.dp)
            )
            val toNow = endMs == null && draft.window(currentTimeMillis())?.toNow ?: true
            Text(
                "${dayLabel(days.starts[range.first])} → ${if (toNow) "now" else dayLabel(days.starts[range.second])} · " +
                    tradeCount(days.closedPerDay.subList(range.first, range.second + 1).sum()),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp, bottom = 16.dp)
            )
        }
        if (days.starts.size <= 1) Spacer(Modifier.height(16.dp))
        val unavailable = days.cannotCompare(if (endMs == null) draft else draft.endingAt(endMs), statsNow(endMs))
        CompareRow(
            checked = compareDraft,
            note = unavailable
                ?: "The Summary shows how much each figure went up or down since the same stretch just before it.",
            enabled = unavailable == null,
            onChange = { compareDraft = it }
        )
        Spacer(Modifier.height(16.dp))
        // A preset stays a preset (it rolls on with the clock); dragged days are those days.
        SheetButton(text = "Show these days", onClick = {
            onApply(draft, compareDraft)
            onDismiss()
        })
    }
}

/** "Compare with the period before", greyed out with [note] saying why when there's nothing to compare. */
@Composable
private fun CompareRow(checked: Boolean, note: String, enabled: Boolean, onChange: (Boolean) -> Unit) {
    val alpha = if (enabled) 1f else 0.5f
    Row(
        Modifier
            .fillMaxWidth()
            .toggleable(value = checked && enabled, enabled = enabled, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).alpha(alpha)) {
            Text("Compare with the period before", style = MaterialTheme.typography.bodyLarge)
            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked && enabled, onCheckedChange = null, enabled = enabled, modifier = Modifier.padding(start = 12.dp))
    }
}

private fun tradeCount(n: Int) = if (n == 1) "1 closed trade" else "$n closed trades"

/** "91 days", or "1 day". */
internal fun spanOf(window: PeriodWindow): String {
    val days = (((window.toMs ?: currentTimeMillis()) - window.fromMs + DAY_MS / 2) / DAY_MS).coerceAtLeast(1)
    return if (days == 1L) "1 day" else "$days days"
}

/**
 * The days the sheet's range selector spans, from the first closed trade's (UTC) to today:
 * each day's start, its closed trades and the profit so far by then (in the stake currency, or in
 * % of stake with more than one currency).
 */
internal class PeriodDays(
    val starts: List<Long> = emptyList(),
    val closedPerDay: List<Int> = emptyList(),
    val cumulative: List<Double> = emptyList(),
    /** Each closed trade's close, in epoch ms, to tell exactly what a stretch holds. */
    val closes: List<Long> = emptyList()
) {
    /** [period] on the selector; the whole of it for All. */
    fun indicesOf(period: StatsPeriod, nowMs: Long): Pair<Int, Int> {
        val last = (starts.size - 1).coerceAtLeast(0)
        val window = period.window(nowMs) ?: return 0 to last
        val start = starts.indexOfLast { it <= window.fromMs }.coerceAtLeast(0)
        val end = window.toMs?.let { to -> starts.indexOfLast { it <= to }.coerceAtLeast(start) } ?: last
        return start to end
    }

    /**
     * Why [period] can't be compared with the stretch before it, or null when it can: All has
     * nothing before it, and a stretch before the first closed trade has nothing in it.
     */
    fun cannotCompare(period: StatsPeriod, nowMs: Long): String? {
        val before = period.previousWindow(nowMs) ?: return "All has no period before it."
        return if (closes.none { it in before }) "No trades closed in the ${spanOf(before)} before it." else null
    }

    /** The days [start]..[end] as a period: to now when [end] is today. */
    fun periodOf(start: Int, end: Int): StatsPeriod.Between =
        StatsPeriod.Between(starts[start], if (end >= starts.lastIndex) null else starts[end] + DAY_MS - 1)

    companion object {
        fun of(closed: List<Trade>, nowMs: Long): PeriodDays {
            val timed = closed.mapNotNull { t -> t.closeDate?.let { tradeTimeMs(it) }?.let { it to t } }
            val byDay = timed.map { (ms, t) -> ms.floorDiv(DAY_MS) to t }
            if (byDay.isEmpty()) return PeriodDays()
            val first = byDay.minOf { it.first }
            val today = nowMs.floorDiv(DAY_MS)
            val ratio = closed.map { quoteCurrency(it.pair) }.distinct().size > 1
            val grouped = byDay.groupBy({ it.first }, { it.second })
            var running = 0.0
            val days = (first..maxOf(first, today)).toList()
            return PeriodDays(
                starts = days.map { it * DAY_MS },
                closedPerDay = days.map { grouped[it]?.size ?: 0 },
                cumulative = days.map { d ->
                    running += grouped[d].orEmpty().sumOf { if (ratio) it.profitRatio * 100.0 else it.profitAbs }
                    running
                },
                closes = timed.map { it.first }
            )
        }
    }
}

/** The closed trades in the Stats scope, as [PeriodDays] for the sheet. */
internal class StatsPeriodViewModel(tradeLocalDataSource: TradeLocalDataSource) : ViewModel() {
    private val scope = MutableStateFlow<Long?>(null)

    /** Where the days end: a backtest's end; null for today. */
    private val end = MutableStateFlow<Long?>(null)

    fun setScope(botId: Long?) {
        scope.value = botId
    }

    fun setEnd(ms: Long?) {
        end.value = ms
    }

    val days: StateFlow<PeriodDays> = combine(tradeLocalDataSource.observeClosedTrades(), scope, end) { trades, botId, endMs ->
        PeriodDays.of(if (botId == null) trades else trades.filter { it.botId == botId }, statsNow(endMs))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PeriodDays())
}

@OptIn(ExperimentalTime::class)
private fun ymd(ms: Long): Triple<Int, Int, Int> {
    val s = Instant.fromEpochMilliseconds(ms).toString()
    return Triple(s.take(4).toInt(), s.substring(5, 7).toInt(), s.substring(8, 10).toInt())
}

/** "Mar" in this year, "Mar ’25" otherwise; UTC. */
private fun monthOf(ms: Long): String {
    val (year, month, _) = ymd(ms)
    val thisYear = ymd(currentTimeMillis()).first
    return MONTHS[month - 1] + if (year != thisYear) " ’${(year % 100).toString().padStart(2, '0')}" else ""
}

/** "Mar 3, 2026"; UTC, as FreqTrade's dates. */
private fun dayLabel(ms: Long): String {
    val (year, month, day) = ymd(ms)
    return "${MONTHS[month - 1]} $day, $year"
}

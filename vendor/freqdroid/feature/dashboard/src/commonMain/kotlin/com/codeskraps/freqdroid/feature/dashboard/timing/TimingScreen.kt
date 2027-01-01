package com.codeskraps.freqdroid.feature.dashboard.timing

import androidx.compose.foundation.Canvas
import com.codeskraps.freqdroid.feature.common.ui.fmtAmount2
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.theme.DisplayTimeZone
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone
import com.codeskraps.freqdroid.feature.common.ui.DirectionFilterRow
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.util.localUtcOffsetMs
import kotlin.math.abs

/**
 * The least a chart's bars get. Low enough for all three to stop above the bottom bar on a phone,
 * bot pills and system bars included; a shorter screen (landscape) scrolls.
 */
private val MIN_CHART_HEIGHT = 100.dp

internal val WEEKDAYS = listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun")

/**
 * Stats → Timing: the closed trades' profit by how long they were held, and by the hour of day
 * and the weekday they opened, in the display time zone: added up, or the average trade's percentage
 * ([TimingMode]). Tapping a bar names its trades, win rate, profit and average.
 */
@Composable
internal fun TimingPage(viewModel: TimingViewModel) {
    val state by viewModel.state.collectAsState()
    val zone = rememberDisplayTimeZone()
    val timing = rememberTradeTiming(state.trades, zone)

    when {
        state.isLoading -> FreqDroidSpinner(Modifier.fillMaxSize())
        state.trades.isEmpty() && !state.hasShorts -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No closed trades", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        else -> BoxWithConstraints(Modifier.fillMaxSize()) {
            val viewportHeight = maxHeight
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    // The charts share what's left of the screen; their least height scrolls it.
                    .heightIn(min = viewportHeight)
                    .height(IntrinsicSize.Max)
                    // Nothing on top: the chips' own touch margins are the gap, as on the other pages.
                    .padding(start = 16.dp, end = 16.dp, bottom = 8.dp + LocalBottomBarPadding.current)
            ) {
                if (state.hasShorts) {
                    DirectionFilterRow(selected = state.direction, onSelect = viewModel::setDirection)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TimingMode.entries.forEach { mode ->
                        SelectorChip(
                            text = mode.label,
                            selected = state.mode == mode,
                            onClick = { viewModel.setMode(mode) },
                            modifier = Modifier.weight(1f),
                            fillWidth = true
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                val zoneNote = zone.timingNote
                if (timing.byHeld.isNotEmpty()) {
                    TimingChart(
                        title = "By time held",
                        buckets = timing.byHeld,
                        labelOf = { timing.heldLabels[it] },
                        axisLabel = { timing.heldLabels[it] },
                        mode = state.mode,
                    )
                    Spacer(Modifier.height(24.dp))
                }
                TimingChart(
                    title = "By hour opened$zoneNote",
                    buckets = timing.byHour,
                    labelOf = { "${it.toString().padStart(2, '0')}:00" },
                    axisLabel = ::hourAxisLabel,
                    mode = state.mode,
                )
                Spacer(Modifier.height(24.dp))
                TimingChart(
                    title = "By weekday opened$zoneNote",
                    buckets = timing.byWeekday,
                    labelOf = { WEEKDAYS[it] },
                    axisLabel = { WEEKDAYS[it] },
                    mode = state.mode,
                )
            }
        }
    }
}

/** [tradeTiming] of [trades] by the hour and weekday in [zone]. */
@Composable
internal fun rememberTradeTiming(trades: List<Trade>, zone: DisplayTimeZone): TradeTiming = remember(trades, zone) {
    val offset = localUtcOffsetMs()
    tradeTiming(trades) { ms -> if (zone == DisplayTimeZone.UTC) ms else ms + offset(ms) }
}

/** Marks hours and weekdays counted in UTC. */
internal val DisplayTimeZone.timingNote: String get() = if (this == DisplayTimeZone.UTC) " (UTC)" else ""

/** Every sixth hour, as many as fit. */
internal fun hourAxisLabel(hour: Int): String? = if (hour % 6 == 0) hour.toString().padStart(2, '0') else null

/**
 * One bar per bucket, up for profit (green) and down for loss (red) from a zero line; an empty
 * bucket has none. The tapped bar stays bright and is described under the chart ([TimingBars] is
 * the bars alone, for the dashboard's cards).
 */
@Composable
private fun ColumnScope.TimingChart(
    title: String,
    buckets: List<TimingBucket>,
    labelOf: (Int) -> String,
    axisLabel: (Int) -> String?,
    mode: TimingMode,
) {
    var selected by remember(buckets) { mutableStateOf<Int?>(null) }
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant

    Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
    Spacer(Modifier.height(8.dp))
    TimingBars(
        buckets = buckets,
        axisLabel = axisLabel,
        selected = selected,
        mode = mode,
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .heightIn(min = MIN_CHART_HEIGHT)
            .pointerInput(buckets) {
                detectTapGestures { pos ->
                    val slot = size.width.toFloat() / buckets.size
                    val i = (pos.x / slot).toInt().coerceIn(0, buckets.lastIndex)
                    selected = if (selected == i || buckets[i].count == 0) null else i
                }
            }
    )
    Spacer(Modifier.height(6.dp))
    val selectedIndex = selected
    val sel = selectedIndex?.let { buckets[it] }
    Text(
        text = if (sel == null || selectedIndex == null) {
            "Tap a bar for its trades" + if (buckets.any { it.isFaint(mode) }) " · Faded: fewer than $FEW_TRADES" else ""
        }
        else "${labelOf(selectedIndex)} · ${if (sel.count == 1) "1 trade" else "${sel.count} trades"} · ${fmt2(sel.winRatePct)}% won · " +
            "${fmtAmount2(sel.profit, signed = true)} · avg ${signed(sel.avgProfitPct)}%",
        style = MaterialTheme.typography.bodySmall,
        color = when {
            sel == null -> labelColor
            sel.value(mode) >= 0 -> ColorProfit
            else -> ColorLoss
        }
    )
}

private fun signed(value: Double): String = (if (value >= 0) "+" else "") + fmt2(value)

/**
 * One bar per bucket around a zero line, its height [mode]'s value, [selected]'s bright and the
 * ones with few trades faded ([TimingBucket.isFaint]); see [TimingChart].
 */
@Composable
internal fun TimingBars(
    buckets: List<TimingBucket>,
    axisLabel: (Int) -> String?,
    modifier: Modifier = Modifier,
    selected: Int? = null,
    mode: TimingMode = TimingMode.TOTAL,
) {
    val textMeasurer = rememberTextMeasurer()
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelStyle = TextStyle(fontSize = 10.sp, color = labelColor)

    Canvas(modifier = modifier) {
        val axisH = 16.dp.toPx()
        val chartH = size.height - axisH
        val slot = size.width / buckets.size
        val maxAbs = buckets.maxOf { abs(it.value(mode)) }.takeIf { it > 0.0 } ?: 1.0
        val hasLoss = buckets.any { it.value(mode) < 0.0 }
        val hasProfit = buckets.any { it.value(mode) > 0.0 }
        // The zero line: at the bottom with only profits, the top with only losses, else halfway.
        val zeroY = when {
            hasLoss && hasProfit -> chartH / 2f
            hasLoss -> 0f
            else -> chartH
        }
        val span = if (hasLoss && hasProfit) chartH / 2f else chartH
        drawLine(gridColor, Offset(0f, zeroY), Offset(size.width, zeroY), 1.dp.toPx())
        buckets.forEachIndexed { i, b ->
            if (b.count > 0) {
                val value = b.value(mode)
                val h = (abs(value) / maxAbs * span).toFloat().coerceAtLeast(1.dp.toPx())
                val top = if (value >= 0.0) zeroY - h else zeroY
                val color = if (value >= 0.0) ColorProfit else ColorLoss
                val alpha = when {
                    selected == i -> 0.85f
                    selected != null -> 0.3f
                    b.isFaint(mode) -> 0.35f
                    else -> 0.85f
                }
                val barW = slot * 0.7f
                drawRect(color.copy(alpha = alpha), Offset(i * slot + (slot - barW) / 2f, top), Size(barW, h))
            }
            axisLabel(i)?.let { text ->
                val m = textMeasurer.measure(text, labelStyle)
                val x = (i * slot + slot / 2f - m.size.width / 2f).coerceIn(0f, size.width - m.size.width)
                drawText(m, topLeft = Offset(x, chartH + 2.dp.toPx()))
            }
        }
    }
}

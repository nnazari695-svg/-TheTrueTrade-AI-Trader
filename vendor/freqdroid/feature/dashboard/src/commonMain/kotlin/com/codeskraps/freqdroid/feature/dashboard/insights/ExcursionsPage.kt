package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.feature.dashboard.backtest.LocalBacktest
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeskraps.freqdroid.domain.model.TradeExcursion
import com.codeskraps.freqdroid.domain.model.excursion
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.ui.fmt2

/**
 * Stats → Best / worst: a dot per closed trade, by how far its price went against it (or its way)
 * while it was open, and where it closed. Price moves, before fees and leverage: a trade closed a
 * little above its entry can still be a loss.
 */
@Composable
internal fun ExcursionsPage(viewModel: ClosedTradesViewModel) {
    val state by viewModel.state.collectAsState()
    WithClosedTrades(state) {
        val all = remember(state.trades) { state.trades.mapNotNull { it.excursion() } }
        if (all.isEmpty()) {
            CenteredNote((if (LocalBacktest.current == null) "The bot sent" else "The backtest has") + " no highest and lowest price for these trades")
            return@WithClosedTrades
        }
        // Still there on the way back from the trade.
        var modeIndex by rememberSaveable { mutableIntStateOf(0) }
        val mode = ExcursionMode.entries[modeIndex]
        var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
        val selected = remember(all, selectedKey) { all.find { it.key == selectedKey } }
        val navigator = LocalAppNavigator.current

        FillOrScroll(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp + LocalBottomBarPadding.current)
        ) {
            CurrencyRow(state.currencies, state.currency, viewModel::setCurrency)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExcursionMode.entries.forEach {
                    SelectorChip(it.label, mode == it, { modeIndex = it.ordinal }, Modifier.weight(1f), fillWidth = true)
                }
            }
            Spacer(Modifier.height(8.dp))
            ExcursionChart(all, mode, selected, { selectedKey = it?.key }, Modifier.fillMaxWidth().weight(1f).heightIn(min = MinChartHeight))
            val trade = selected
            Row(Modifier.fillMaxWidth().heightIn(min = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                if (trade != null) {
                    Note(
                        "${trade.trade.pair} · closed ${pct(trade.closedPct)} · worst ${pct(-trade.adverse * 100)} · best ${pct(trade.favourable * 100)} · Open",
                        Modifier.clickable { navigator.push(AppRoute.TradeDetail(trade.trade.botId, trade.trade.tradeId)) }
                            .padding(vertical = 8.dp),
                        color = if (trade.isWin) ColorProfit else ColorLoss
                    )
                } else {
                    val within = remember(all, mode) { nineInTenWithin(all, mode) }
                    Note(
                        when {
                            within == null -> "Tap a dot for its trade"
                            mode == ExcursionMode.WORST -> "9 in 10 winners never went below ${pct(-within)} · Tap a dot for its trade"
                            else -> "9 in 10 losers were never above ${pct(within)} · Tap a dot for its trade"
                        }
                    )
                }
            }
            Note(
                if (mode == ExcursionMode.WORST) "Up: the close. Right: its worst point. Dashed: closed at its worst. Before fees and leverage."
                else "Up: the close. Right: its best point. Dashed: closed at its best. Before fees and leverage."
            )
            val missing = state.trades.size - all.size
            if (missing > 0) Note("$missing of ${state.trades.size} trades left out: no highest and lowest price")
        }
    }
}

/** A trade's id counts from 1 on each bot. */
private val TradeExcursion.key: String get() = "${trade.botId}-${trade.tradeId}"

private fun pct(value: Double): String = (if (value > 0) "+" else "") + fmt2(value) + "%"

/**
 * Where the plot is in a canvas of [size], and where a move and a close are in it. The left edge
 * is as far in as the widest y label ([labelWidth] measures one), so the plot takes the rest; the
 * right keeps room for the selected dot's ring.
 */
private class ExcursionPlot(
    excursions: List<TradeExcursion>,
    private val mode: ExcursionMode,
    size: Size,
    density: Density,
    labelWidth: (String) -> Int
) {
    val xMax = (excursions.maxOf { it.movePct(mode) } * 1.05).coerceAtLeast(0.1)
    private val low = minOf(0.0, excursions.minOf { it.closedPct })
    private val high = maxOf(0.0, excursions.maxOf { it.closedPct })
    private val pad = ((high - low) * 0.05).coerceAtLeast(0.05)
    val yMin = low - pad
    val yMax = high + pad
    val yTicks = niceTicks(yMin, yMax, 6)
    val left = (yTicks.maxOfOrNull { (_, label) -> labelWidth("$label%") } ?: 0) + with(density) { 4.dp.toPx() }
    val right = size.width - with(density) { 8.dp.toPx() }
    val top = with(density) { 8.dp.toPx() }
    val bottom = size.height - with(density) { 20.dp.toPx() }
    fun x(move: Double) = left + (move / xMax).toFloat() * (right - left)
    fun y(closed: Double) = bottom - ((closed - yMin) / (yMax - yMin)).toFloat() * (bottom - top)
    fun at(e: TradeExcursion) = Offset(x(e.movePct(mode)), y(e.closedPct))
}

/** The dots; a tap picks the nearest with [onSelect], null where it isn't for picking. */
@Composable
internal fun ExcursionChart(
    excursions: List<TradeExcursion>,
    mode: ExcursionMode,
    selected: TradeExcursion?,
    onSelect: ((TradeExcursion?) -> Unit)?,
    modifier: Modifier
) {
    val measurer = rememberTextMeasurer()
    val style = TextStyle(fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val strong = MaterialTheme.colorScheme.onSurface
    val diagonal = MaterialTheme.colorScheme.onSurfaceVariant
    val labelWidth: (String) -> Int = { measurer.measure(it, style).size.width }
    Canvas(
        modifier
            .clipToBounds()
            .then(if (onSelect == null) Modifier else Modifier.pointerInput(excursions, mode) {
                detectTapGestures { tap ->
                    val plot = ExcursionPlot(excursions, mode, Size(size.width.toFloat(), size.height.toFloat()), this, labelWidth)
                    val nearest = excursions.minBy { (plot.at(it) - tap).getDistanceSquared() }
                    onSelect(nearest.takeIf { (plot.at(it) - tap).getDistance() <= 24.dp.toPx() })
                }
            })
    ) {
        val plot = ExcursionPlot(excursions, mode, size, this, labelWidth)
        if (plot.right <= plot.left || plot.bottom <= plot.top) return@Canvas
        val sign = if (mode == ExcursionMode.WORST) "-" else "+"
        plot.yTicks.forEach { (value, label) ->
            val y = plot.y(value)
            drawLine(grid, Offset(plot.left, y), Offset(plot.right, y), (if (value == 0.0) 1.5.dp else 0.5.dp).toPx())
            val text = measurer.measure("$label%", style)
            drawText(text, topLeft = Offset(plot.left - text.size.width - 4.dp.toPx(), y - text.size.height / 2f))
        }
        niceTicks(0.0, plot.xMax, 5).forEach { (value, label) ->
            val x = plot.x(value)
            drawLine(grid, Offset(x, plot.top), Offset(x, plot.bottom), 0.5.dp.toPx())
            val text = measurer.measure(if (value == 0.0) "0%" else "$sign$label%", style)
            drawText(text, topLeft = Offset((x - text.size.width / 2f).coerceAtMost(size.width - text.size.width), plot.bottom + 4.dp.toPx()))
        }
        // Where a trade that closed at its worst (or best) would be.
        val end = if (mode == ExcursionMode.WORST) minOf(plot.xMax, -plot.yMin) else minOf(plot.xMax, plot.yMax)
        drawLine(
            diagonal,
            Offset(plot.x(0.0), plot.y(0.0)),
            Offset(plot.x(end), plot.y(if (mode == ExcursionMode.WORST) -end else end)),
            1.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
        )
        excursions.forEach {
            drawCircle((if (it.isWin) ColorProfit else ColorLoss).copy(alpha = 0.6f), 4.dp.toPx(), plot.at(it))
        }
        selected?.let { drawCircle(strong, 7.dp.toPx(), plot.at(it), style = Stroke(2.dp.toPx())) }
    }
}

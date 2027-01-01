package com.codeskraps.freqdroid.feature.dashboard.insights

import com.codeskraps.freqdroid.feature.dashboard.backtest.LocalBacktest
import androidx.compose.foundation.Canvas
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.SummaryLine
import com.codeskraps.freqdroid.feature.common.ui.fmtMoney
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.heightIn

/**
 * Stats → What if: where the profit could go over the next trades if they were drawn at random from
 * the past ones. A fan of 1,000 runs: half of them in the darker band, 9 in 10 in the lighter one.
 */
@Composable
internal fun WhatIfPage(viewModel: ClosedTradesViewModel) {
    val state by viewModel.state.collectAsState()
    WithClosedTrades(state) {
        if (state.trades.size < WHAT_IF_MIN_TRADES) {
            CenteredNote("Needs at least $WHAT_IF_MIN_TRADES closed trades: there are ${state.trades.size}")
            return@WithClosedTrades
        }
        val shown = rememberWhatIf(state.trades)
        if (shown == null) {
            FreqDroidSpinner(Modifier.fillMaxSize())
            return@WithClosedTrades
        }
        FillOrScroll(
            Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp + LocalBottomBarPadding.current),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CurrencyRow(state.currencies, state.currency, viewModel::setCurrency)
            val end = shown.steps.last()
            Text("The next $WHAT_IF_NEXT_TRADES trades", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            WhatIfChart(shown, Modifier.fillMaxWidth().weight(1f).heightIn(min = MinChartHeight))
            Note("1,000 random mixes of the last ${state.trades.size} trades, not a forecast")
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                SummaryLine("End in profit", "${shown.endInProfitPct.roundToInt()}%")
                SummaryLine("Middle result", signedMoney(end.p50, state.currency))
                SummaryLine("9 in 10 end between", "${fmtMoney(end.p5, state.currency)} and ${signedMoney(end.p95, state.currency)}")
                SummaryLine("Typical drop on the way", "${fmtMoney(shown.typicalDrawdown, state.currency)} ${state.currency}".trim())
            }
        }
    }
}

/** [whatIf] of [trades], worked out off the main thread; null until it's ready, or with too few. */
@Composable
internal fun rememberWhatIf(trades: List<Trade>): WhatIf? {
    val result by produceState<WhatIf?>(null, trades) {
        value = withContext(Dispatchers.Default) { whatIf(trades.map { it.profitAbs }) }
    }
    return result
}

@Composable
internal fun WhatIfChart(whatIf: WhatIf, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val start = if (LocalBacktest.current == null) "Now" else "End"
    val style = TextStyle(fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    val grid = MaterialTheme.colorScheme.outlineVariant
    val zero = MaterialTheme.colorScheme.outline
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val steps = whatIf.steps
        val low = minOf(0.0, steps.minOf { it.p5 })
        val high = maxOf(0.0, steps.maxOf { it.p95 })
        val pad = ((high - low) * 0.05).takeIf { it > 0.0 } ?: 1.0
        val yMin = low - pad
        val yMax = high + pad
        val yLabels = niceTicks(yMin, yMax, 6).map { (value, label) -> value to measurer.measure(maskAmount(label), style) }
        val left = yLabels.maxOf { it.second.size.width } + 4.dp.toPx()
        val bottom = size.height - 20.dp.toPx()
        val top = 4.dp.toPx()
        if (size.width <= left || bottom <= top) return@Canvas
        fun x(step: Int) = left + step.toFloat() / steps.lastIndex * (size.width - left)
        fun y(value: Double) = bottom - ((value - yMin) / (yMax - yMin)).toFloat() * (bottom - top)

        yLabels.forEach { (value, text) ->
            val y = y(value)
            drawLine(if (value == 0.0) zero else grid, Offset(left, y), Offset(size.width, y), (if (value == 0.0) 1.dp else 0.5.dp).toPx())
            drawText(text, topLeft = Offset(left - text.size.width - 4.dp.toPx(), y - text.size.height / 2f))
        }
        niceTicks(0.0, steps.lastIndex.toDouble(), 5).forEach { (value, label) ->
            val text = measurer.measure(if (value == 0.0) start else label, style)
            val at = (x(value.toInt()) - text.size.width / 2f).coerceIn(left, size.width - text.size.width)
            drawText(text, topLeft = Offset(at, bottom + 4.dp.toPx()))
        }
        fun band(lower: (WhatIfStep) -> Double, upper: (WhatIfStep) -> Double) = Path().apply {
            moveTo(x(0), y(upper(steps[0])))
            steps.forEachIndexed { i, s -> lineTo(x(i), y(upper(s))) }
            for (i in steps.indices.reversed()) lineTo(x(i), y(lower(steps[i])))
            close()
        }
        drawPath(band({ it.p5 }, { it.p95 }), color.copy(alpha = 0.15f))
        drawPath(band({ it.p25 }, { it.p75 }), color.copy(alpha = 0.25f))
        val middle = Path().apply {
            moveTo(x(0), y(steps[0].p50))
            steps.forEachIndexed { i, s -> lineTo(x(i), y(s.p50)) }
        }
        drawPath(middle, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round))
    }
}

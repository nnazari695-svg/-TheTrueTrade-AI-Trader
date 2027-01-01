package com.codeskraps.freqdroid.feature.dashboard.insights

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedMoney
import com.codeskraps.freqdroid.feature.dashboard.profitdistribution.niceStep
import kotlin.math.ceil
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.verticalScroll

/** [content] once there are closed trades; the spinner or a note until then. */
@Composable
internal fun WithClosedTrades(state: ClosedTradesState, content: @Composable () -> Unit) = when {
    state.isLoading -> FreqDroidSpinner(Modifier.fillMaxSize())
    state.trades.isEmpty() -> CenteredNote("No closed trades")
    else -> content()
}

@Composable
internal fun CenteredNote(text: String) {
    Box(Modifier.fillMaxSize().padding(horizontal = 24.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The least a chart that fills the page gets, below which the page scrolls instead ([FillOrScroll]). */
internal val MinChartHeight = 180.dp

/**
 * A page that fills the screen, its charts sharing the height with `weight` and a least height
 * (`heightIn`). On a screen too short for that (a phone on its side) it scrolls.
 */
@Composable
internal fun FillOrScroll(
    modifier: Modifier = Modifier,
    verticalArrangement: Arrangement.Vertical = Arrangement.Top,
    content: @Composable ColumnScope.() -> Unit
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val viewportHeight = maxHeight
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .heightIn(min = viewportHeight)
                .height(IntrinsicSize.Max)
                .then(modifier),
            verticalArrangement = verticalArrangement,
            content = content
        )
    }
}

/** A chip per currency, when the bots in view make their profit in more than one. */
@Composable
internal fun CurrencyRow(currencies: List<String>, selected: String, onSelect: (String) -> Unit, modifier: Modifier = Modifier) {
    if (currencies.size < 2) return
    Row(
        modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        currencies.forEach { SelectorChip(it.ifBlank { "Other" }, it == selected, { onSelect(it) }) }
    }
}

@Composable
internal fun Note(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, modifier = modifier, style = MaterialTheme.typography.bodySmall, color = color)

internal fun profitColor(value: Double): Color = if (value >= 0.0) ColorProfit else ColorLoss

/** "+12.50 USDT". */
internal fun signedMoney(amount: Double, currency: String): String = "${fmtSignedMoney(amount, currency)} $currency".trim()

/** Round values about [count] apart from [from] to [to], and how each is written. */
internal fun niceTicks(from: Double, to: Double, count: Int): List<Pair<Double, String>> {
    val step = niceStep(((to - from).takeIf { it > 0.0 } ?: 1.0) / count.coerceAtLeast(1))
    // 2.5 and 0.25 need one decimal more than 2 and 0.2 do.
    val decimals = ceil(-log10(step) - 1e-9).toInt().coerceAtLeast(0).let { d ->
        val scaled = step * 10.0.pow(d)
        if (scaled - round(scaled) > 1e-6 || round(scaled) - scaled > 1e-6) d + 1 else d
    }
    val first = ceil(from / step - 1e-9).toLong()
    return generateSequence(first) { it + 1 }.map { it * step }.takeWhile { it <= to + step * 1e-6 }
        .map { it to fixed(it, decimals) }.toList()
}

private fun fixed(value: Double, decimals: Int): String {
    val scale = 10.0.pow(decimals)
    val scaled = round(value * scale).toLong()
    val digits = (if (scaled < 0) -scaled else scaled).toString().padStart(decimals + 1, '0')
    val text = if (decimals == 0) digits else digits.dropLast(decimals) + "." + digits.takeLast(decimals)
    return if (scaled < 0) "-$text" else text
}

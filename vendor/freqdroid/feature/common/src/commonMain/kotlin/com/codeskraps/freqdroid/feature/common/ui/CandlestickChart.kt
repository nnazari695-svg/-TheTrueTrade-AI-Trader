package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.codeskraps.freqdroid.domain.model.Candle
import com.codeskraps.freqdroid.domain.model.ChartAnnotation
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.feature.common.theme.ChartMarkerPlacement
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.theme.DisplayTimeZone
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.feature.common.util.localUtcOffsetMs
import com.codeskraps.freqdroid.feature.common.util.utcOffsetLabel
import com.codeskraps.chartlib.model.ChartStyle
import com.codeskraps.chartlib.model.PriceScale
import com.codeskraps.chartlib.model.TimeAxisConfig
import com.codeskraps.chartlib.model.Candle as ChartCandle
import com.codeskraps.chartlib.model.ChartAnnotation as ChartChartAnnotation
import com.codeskraps.chartlib.model.ChartTrade
import com.codeskraps.chartlib.model.PriceLine
import com.codeskraps.chartlib.model.ChartColors
import com.codeskraps.chartlib.ui.ChartViewState
import com.codeskraps.chartlib.model.MarkerPlacement
import com.codeskraps.chartlib.model.TradeMarkerConfig
import com.codeskraps.chartlib.model.LineStyle
import com.codeskraps.chartlib.model.ReferenceLine
import com.codeskraps.chartlib.model.SubplotConfig as ChartSubplotConfig
import com.codeskraps.chartlib.util.parseChartColor
import com.codeskraps.chartlib.model.PlotConfig as ChartPlotConfig
import com.codeskraps.chartlib.model.IndicatorConfig as ChartIndicatorConfig
import com.codeskraps.chartlib.model.ChartType as ChartChartType

// Trades as FreqUI draws them: longs blue, shorts purple. Strategy signals are green and amber
// (`ChartSignals` in :feature:dashboard), so a trade marker never reads as a signal.
const val TRADE_LONG_COLOR = "#0066FF"
const val TRADE_SHORT_COLOR = "#AD00FF"
private val ColorTradeLong = Color(0xFF0066FF)
private val ColorTradeShort = Color(0xFFAD00FF)
// Deep red: not the short trades' purple it used to share, and darker than the stoploss line.
private val ColorLiquidation = Color(0xFFD50000)

data class PendingOrderLevel(
    val price: Double,
    val isEntry: Boolean,
    val label: String? = null,
    /** The order's trade is a short: its line takes the short colour. */
    val isShort: Boolean = false,
)

@Composable
fun CandlestickChart(
    candles: List<Candle>,
    prevDayPx: Double = 0.0,
    trades: List<ChartTrade> = emptyList(),
    annotations: List<ChartAnnotation> = emptyList(),
    plotConfig: PlotConfig? = null,
    indicatorData: Map<String, List<Double?>> = emptyMap(),
    chartStyle: ChartStyle = ChartStyle.Candles,
    logScale: Boolean = false,
    timeZone: DisplayTimeZone = DisplayTimeZone.DEFAULT,
    openTradeStopLoss: Double? = null,
    openTradeLiquidationPrice: Double? = null,
    pendingOrders: List<PendingOrderLevel> = emptyList(),
    markerPlacement: ChartMarkerPlacement = ChartMarkerPlacement.DEFAULT,
    subplotHeights: Map<String, Float> = emptyMap(),
    onSubplotHeightsChange: ((Map<String, Float>) -> Unit)? = null,
    /** The zoom, as how many candles fit across the chart; null for ChartLib's default. */
    visibleCandles: Float? = null,
    /** A pinch ended: the candles now across the chart, to keep and pass back as [visibleCandles]. */
    onVisibleCandlesChange: ((Float) -> Unit)? = null,
    /** [candles] is a part of a longer history that moves along with the user (a backtest's). */
    slidingWindow: Boolean = false,
    /** The first and last candle in view, for [slidingWindow] to follow. */
    onVisibleRangeChange: ((firstMs: Long, lastMs: Long) -> Unit)? = null,
    /** The most a pinch fits across the chart; null for ChartLib's own limit. */
    maxVisibleCandles: Float? = null,
    /** Moves the chart by time from outside. */
    viewState: ChartViewState? = null,
    /** The user dragged or zoomed: the times at the chart's edges before and after. */
    onUserMove: ((from: LongRange, to: LongRange) -> Unit)? = null,
    /** Another chart's crosshair, and this one's for it. */
    crosshairMs: Long? = null,
    onCrosshairChange: ((Long?) -> Unit)? = null,
    /** What another chart shows, marked on this one. */
    markedRange: LongRange? = null,
    modifier: Modifier = Modifier
) {
    val chartColors = ChartColors(
        volume = MaterialTheme.colorScheme.surfaceContainerHighest,
        // The price header sits on the chart background; ChartLib's default is white.
        text = MaterialTheme.colorScheme.onSurface,
        // Every marker of a trade in its side's colour; the profit label keeps green and red.
        entryLong = ColorTradeLong,
        exitLong = ColorTradeLong,
        closeLong = ColorTradeLong,
        entryShort = ColorTradeShort,
        exitShort = ColorTradeShort,
        closeShort = ColorTradeShort,
        profit = ColorProfit,
        loss = ColorLoss,
    )
    // Real candles for every style: ChartLib draws Heikin-Ashi shapes itself and keeps the real
    // prices in the header, crosshair and fill markers.
    val chartCandles = remember(candles) { candles.map { it.toChart() } }
    // Settings → Appearance → Time zone, named in the corner under the price axis. Daily candles
    // keep their UTC date either way.
    val timeAxis = remember(timeZone) {
        when (timeZone) {
            DisplayTimeZone.LOCAL -> {
                val offset = localUtcOffsetMs()
                TimeAxisConfig(utcOffsetMs = offset, zoneLabel = utcOffsetLabel(offset(currentTimeMillis())))
            }
            DisplayTimeZone.UTC -> TimeAxisConfig(zoneLabel = utcOffsetLabel(0L))
        }
    }

    val lines = buildList {
        if (chartCandles.isNotEmpty()) {
            val lastCandle = chartCandles.last()
            val priceColor = if (lastCandle.close >= lastCandle.open) chartColors.bullCandle else chartColors.bearCandle
            // The last one held is nobody's current price.
            if (!slidingWindow) add(PriceLine(price = lastCandle.close, color = priceColor, priority = 100))

            val openTrade = trades.firstOrNull { it.isOpen }
            if (openTrade != null) {
                // The open trade's lines in its side's colour, as its markers.
                val entryColor = if (openTrade.isShort) ColorTradeShort else ColorTradeLong
                add(PriceLine(price = openTrade.openRate, color = entryColor, label = "Entry", priority = 30))

                openTradeStopLoss?.let {
                    add(
                        PriceLine(
                            price = it,
                            color = chartColors.bearCandle,
                            label = "SL",
                            lineStyle = LineStyle.Dashed,
                            priority = 20
                        )
                    )
                }
                openTradeLiquidationPrice?.let {
                    add(
                        PriceLine(
                            price = it,
                            color = ColorLiquidation,
                            label = "Liq",
                            lineStyle = LineStyle.Dashed,
                            priority = 10
                        )
                    )
                }
            }
            // Resting orders, also on a pair whose only trade is an entry that hasn't filled: that
            // trade has no markers and no Entry line, only its Limit line.
            addAll(pendingOrderLines(pendingOrders))
        }
    }

    val chartPlotConfig = plotConfig?.toChart(indicatorData)
    val promotedKeys = chartPlotConfig?.subplotPromotedKeys().orEmpty()
    val chartIndicatorData = if (promotedKeys.isEmpty()) indicatorData else indicatorData - promotedKeys

    com.codeskraps.chartlib.ui.CandlestickChart(
        candles = chartCandles,
        prevDayPx = prevDayPx,
        // Off hides the buy and sell markers; the open trade's Entry / SL / Liq lines above stay.
        trades = if (markerPlacement == ChartMarkerPlacement.OFF) emptyList() else trades,
        annotations = annotations.map { it.toChart() },
        plotConfig = chartPlotConfig,
        indicatorData = chartIndicatorData,
        priceLines = lines,
        colors = chartColors,
        tradeMarkers = TradeMarkerConfig(
            placement = when (markerPlacement) {
                ChartMarkerPlacement.CANDLE -> MarkerPlacement.Candle
                ChartMarkerPlacement.FILL_PRICE, ChartMarkerPlacement.OFF -> MarkerPlacement.Price
            }
        ),
        timeAxis = timeAxis,
        priceScale = if (logScale) PriceScale.Log else PriceScale.Linear,
        chartStyle = chartStyle,
        enableCrosshair = true,
        // Indicator panes resize by dragging their top bar; the caller keeps the heights.
        subplotHeights = subplotHeights,
        onSubplotHeightsChange = onSubplotHeightsChange,
        // A pinch is kept by the caller too (the chart screen, per bot).
        visibleCandles = visibleCandles,
        onVisibleCandlesChange = onVisibleCandlesChange,
        slidingWindow = slidingWindow,
        onVisibleRangeChange = onVisibleRangeChange,
        maxVisibleCandles = maxVisibleCandles,
        viewState = viewState,
        onUserMove = onUserMove,
        crosshairMs = crosshairMs,
        onCrosshairChange = onCrosshairChange,
        markedRange = markedRange,
        modifier = modifier
    )
}

/** The chart's dotted Limit / Exit lines for [pendingOrders], in their trade's side's colour. */
internal fun pendingOrderLines(pendingOrders: List<PendingOrderLevel>): List<PriceLine> =
    pendingOrders.map { o ->
        val name = if (o.isEntry) "Limit" else "Exit"
        val tag = o.label?.takeIf { it.isNotBlank() }
        PriceLine(
            price = o.price,
            color = if (o.isShort) ColorTradeShort else ColorTradeLong,
            label = if (tag != null) "$name $tag" else name,
            lineStyle = LineStyle.Dotted,
            priority = 5,
            // The nearest order off each edge stays on the axis; the others show as they scroll in.
            pinWhenOffscreen = true
        )
    }

private fun Candle.toChart() = ChartCandle(
    timestamp = timestamp, open = open, high = high, low = low, close = close, volume = volume
)

private fun ChartAnnotation.toChart(): ChartChartAnnotation = when (this) {
    is ChartAnnotation.Area -> ChartChartAnnotation.Area(startMs, endMs, yStart, yEnd, color, label)
    is ChartAnnotation.Line -> ChartChartAnnotation.Line(startMs, endMs, yStart, yEnd, width, lineStyle, color, label)
    is ChartAnnotation.Point -> ChartChartAnnotation.Point(xMs, y, size, shape, color, label)
}

private fun PlotConfig.toChart(indicatorData: Map<String, List<Double?>>) = ChartPlotConfig(
    id = id.toString(),
    name = name,
    mainPlot = mainPlot.mapValues { (_, v) -> v.toChart() },
    subplots = subplots.mapValues { (_, sub) -> sub.toSubplot(indicatorData) }
)

private fun Map<String, com.codeskraps.freqdroid.domain.model.IndicatorConfig>.toSubplot(
    indicatorData: Map<String, List<Double?>>
): ChartSubplotConfig {
    val levels = subplotLevels(mapValues { (_, cfg) -> cfg.type }, indicatorData)
    val series = mutableMapOf<String, ChartIndicatorConfig>()
    val refs = mutableListOf<ReferenceLine>()
    for ((name, cfg) in this) {
        val level = levels[name]
        if (level != null) {
            refs += ReferenceLine(
                value = level,
                color = parseChartColor(cfg.color) ?: Color.Gray,
                style = cfg.lineStyle.toLineStyle() ?: LineStyle.Dashed,
                showInOverlay = true,
                label = name
            )
        } else {
            series[name] = cfg.toChart()
        }
    }
    return ChartSubplotConfig(indicators = series, referenceLines = refs)
}

private fun String?.toLineStyle(): LineStyle? = when (this?.lowercase()) {
    null, "" -> null
    "solid" -> LineStyle.Solid
    "dot" -> LineStyle.Dotted
    else -> LineStyle.Dashed
}

private fun ChartPlotConfig.subplotPromotedKeys(): Set<String> =
    subplots.values.flatMap { it.referenceLines.mapNotNull { ref -> ref.label } }.toSet()

private fun com.codeskraps.freqdroid.domain.model.IndicatorConfig.toChart() = ChartIndicatorConfig(
    color = color,
    type = ChartChartType.valueOf(type.name),
    fillTo = fillTo,
    fillColor = fillColor,
    fillLabel = fillLabel,
    opacity = opacity,
    lineStyle = lineStyle.toLineStyle(),
    lineWidth = lineWidth,
    showMarkers = showMarkers
)

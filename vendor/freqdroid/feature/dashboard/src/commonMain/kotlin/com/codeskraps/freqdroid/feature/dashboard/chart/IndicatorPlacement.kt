package com.codeskraps.freqdroid.feature.dashboard.chart

import com.codeskraps.freqdroid.domain.model.Candle
import kotlin.math.max

/**
 * Whether an indicator belongs on the price chart: most of its values (80%) sit on the candles'
 * price scale, their low-to-high range widened by half of it or 10% of the price, whichever is
 * more. Bands and moving averages do; RSI, MACD or a volume ratio don't. With no values or no
 * candles it goes in a panel. [series] are the indicator's lines, each running with [candles].
 */
internal fun isOnPriceScale(series: List<List<Double?>>, candles: List<Candle>): Boolean {
    if (candles.isEmpty()) return false
    val values = series.flatten().filterNotNull().filter { it.isFinite() }
    if (values.isEmpty()) return false
    val low = candles.minOf { it.low }
    val high = candles.maxOf { it.high }
    val margin = max((high - low) * 0.5, high * 0.1)
    val range = (low - margin)..(high + margin)
    return values.count { it in range } >= values.size * 0.8
}

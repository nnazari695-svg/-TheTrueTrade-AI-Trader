package com.codeskraps.freqdroid.core.remote.demo

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin

/**
 * Made-up prices for the demo bot. Each pair's price is a pure function of time: a few slow
 * waves plus hashed noise at 4-hour, 1-hour and 5-minute scales. The same instant always gives
 * the same price, so candles, trades and the chart agree with each other and stay the same
 * across app restarts. Not real market data.
 */
internal object DemoMarket {

    class Pair(val symbol: String, val base: String, val price: Double, val volatility: Double)

    val pairs = listOf(
        Pair("BTC/USDT", "BTC", 97_000.0, 0.8),
        Pair("ETH/USDT", "ETH", 3_500.0, 1.0),
        Pair("SOL/USDT", "SOL", 205.0, 1.3),
        Pair("BNB/USDT", "BNB", 680.0, 0.9),
        Pair("XRP/USDT", "XRP", 2.35, 1.3),
        Pair("ADA/USDT", "ADA", 0.92, 1.4),
        Pair("DOGE/USDT", "DOGE", 0.36, 1.6),
        Pair("LINK/USDT", "LINK", 21.5, 1.3),
        Pair("AVAX/USDT", "AVAX", 37.0, 1.4),
        Pair("DOT/USDT", "DOT", 7.4, 1.3),
    )

    const val HOUR_MS = 3_600_000L
    private const val FIVE_MIN_MS = 300_000L

    fun indexOf(symbol: String): Int = pairs.indexOfFirst { it.symbol.equals(symbol, ignoreCase = true) }

    /** The price of pair [index] at [ms], rounded like an exchange would quote it. */
    fun price(index: Int, ms: Long): Double = round(index, rawPrice(index, ms))

    fun round(index: Int, value: Double): Double {
        val ref = pairs[index].price
        val decimals = when {
            ref >= 1_000 -> 2
            ref >= 10 -> 3
            ref >= 1 -> 4
            else -> 5
        }
        val f = 10.0.pow(decimals)
        return (value * f).roundToLong() / f
    }

    private fun rawPrice(index: Int, ms: Long): Double {
        val p = pairs[index]
        val hours = ms.toDouble() / HOUR_MS
        val v = p.volatility
        var log = 0.0
        WAVES.forEachIndexed { w, (period, amplitude) ->
            val phase = unit(index, 1000 + w) * 2 * PI
            log += amplitude * v * sin(2 * PI * hours / period + phase)
        }
        log += 0.014 * v * lerpNoise(index, 1, ms, 4 * HOUR_MS)
        log += 0.006 * v * lerpNoise(index, 2, ms, HOUR_MS)
        log += 0.0015 * v * lerpNoise(index, 3, ms, FIVE_MIN_MS)
        return p.price * exp(log)
    }

    /** Period in hours to amplitude of log-price. */
    private val WAVES = listOf(29.3 to 0.010, 113.0 to 0.028, 397.0 to 0.055, 1301.0 to 0.085)

    private fun lerpNoise(index: Int, salt: Int, ms: Long, step: Long): Double {
        val t = ms.toDouble() / step
        val i = floor(t).toLong()
        val f = t - i
        val a = signed(index, salt, i)
        val b = signed(index, salt, i + 1)
        return a + (b - a) * f
    }

    /** One 1h candle: open, high, low, close and volume. */
    class Candle(val openMs: Long, val open: Double, val high: Double, val low: Double, val close: Double, val volume: Double)

    /** The candle opening at [openMs]; a candle still forming ends at [nowMs]. */
    fun candle(index: Int, openMs: Long, nowMs: Long): Candle {
        val end = min(openMs + HOUR_MS, nowMs)
        val open = rawPrice(index, openMs)
        val close = rawPrice(index, end)
        var high = max(open, close)
        var low = min(open, close)
        var t = openMs + FIVE_MIN_MS
        while (t < end) {
            val p = rawPrice(index, t)
            high = max(high, p)
            low = min(low, p)
            t += FIVE_MIN_MS
        }
        val hour = openMs / HOUR_MS
        // Wicks a little past the 5-minute samples.
        high *= 1 + 0.0012 * unit(index, 5, hour)
        low *= 1 - 0.0012 * unit(index, 6, hour)
        val volume = (40_000 + 160_000 * unit(index, 7, hour)) / pairs[index].price * 10
        return Candle(
            openMs = openMs,
            open = round(index, open),
            high = round(index, high),
            low = round(index, low),
            close = round(index, close),
            volume = (volume * 100).roundToLong() / 100.0
        )
    }

    // ---- indicators, over a list of closes ----

    fun ema(values: List<Double>, period: Int): List<Double?> {
        val k = 2.0 / (period + 1)
        var prev: Double? = null
        return values.mapIndexed { i, v ->
            prev = if (prev == null) {
                if (i == period - 1) values.subList(0, period).average() else null
            } else {
                v * k + prev!! * (1 - k)
            }
            prev
        }
    }

    fun rsi(values: List<Double>, period: Int = 14): List<Double?> {
        val out = MutableList<Double?>(values.size) { null }
        if (values.size <= period) return out
        var gain = 0.0
        var loss = 0.0
        for (i in 1..period) {
            val d = values[i] - values[i - 1]
            if (d > 0) gain += d else loss -= d
        }
        gain /= period
        loss /= period
        out[period] = rsiOf(gain, loss)
        for (i in period + 1 until values.size) {
            val d = values[i] - values[i - 1]
            gain = (gain * (period - 1) + max(d, 0.0)) / period
            loss = (loss * (period - 1) + max(-d, 0.0)) / period
            out[i] = rsiOf(gain, loss)
        }
        return out
    }

    private fun rsiOf(gain: Double, loss: Double): Double =
        if (loss == 0.0) 100.0 else 100 - 100 / (1 + gain / loss)

    class Macd(val macd: List<Double?>, val signal: List<Double?>)

    /** MACD (12, 26) and its signal line (9). */
    fun macd(values: List<Double>): Macd {
        val fast = ema(values, 12)
        val slow = ema(values, 26)
        val macd = fast.zip(slow) { f, s -> if (f != null && s != null) f - s else null }
        val firstMacd = macd.indexOfFirst { it != null }
        val signal = MutableList<Double?>(values.size) { null }
        if (firstMacd >= 0) {
            val defined = macd.subList(firstMacd, macd.size).map { it!! }
            ema(defined, 9).forEachIndexed { i, v -> signal[firstMacd + i] = v }
        }
        return Macd(macd, signal)
    }

    // ---- deterministic noise ----

    /** Uniform in [0, 1) from (a, b, c). */
    fun unit(a: Int, b: Int, c: Long = 0): Double =
        (mix(a.toLong() * 0x9E3779B97F4A7C15uL.toLong() xor (b.toLong() shl 32) xor c) ushr 11).toDouble() /
            (1L shl 53).toDouble()

    private fun signed(a: Int, b: Int, c: Long): Double = unit(a, b, c) * 2 - 1

    /** SplitMix64's finaliser. */
    private fun mix(seed: Long): Long {
        var z = seed + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }
}

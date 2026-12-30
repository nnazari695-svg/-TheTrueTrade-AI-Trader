package com.thetruetrade.scalper

import android.content.Context
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import org.json.JSONArray
import org.json.JSONObject

internal fun balancedClassificationAccuracy(samples: List<Pair<Double, Boolean>>): Double {
    val profitable = samples.filter { it.second }
    val unprofitable = samples.filter { !it.second }
    if (profitable.isEmpty() || unprofitable.isEmpty()) return 0.0
    val sensitivity = profitable.count { it.first >= 0.5 }.toDouble() / profitable.size
    val specificity = unprofitable.count { it.first < 0.5 }.toDouble() / unprofitable.size
    return (sensitivity + specificity) / 2.0
}

/**
 * Small on-device online learner.
 * It learns from closed DEMO trades only; it never sends orders or claims a pretrained model.
 */
class AdaptiveLearningEngine(context: Context) {
    private val prefs = context.getSharedPreferences("trade_mohammad_learning_v1", Context.MODE_PRIVATE)
    private val weights = DoubleArray(FEATURE_COUNT) { i ->
        prefs.getFloat("w_$i", 0f).toDouble().let { if (it.isFinite()) it.coerceIn(-4.0, 4.0) else 0.0 }
    }
    private var bias = prefs.getFloat("bias", 0f).toDouble().let { if (it.isFinite()) it.coerceIn(-4.0, 4.0) else 0.0 }
    @Volatile var samples: Int = prefs.getInt("samples", 0).coerceAtLeast(0)
        private set
    @Volatile var wins: Int = prefs.getInt("wins", 0).coerceIn(0, samples)
        private set

    private val recentValidation = loadValidation()
    val validationSamples: Int get() = synchronized(this) { recentValidation.size }
    val validationAccuracy: Double get() = synchronized(this) { balancedClassificationAccuracy(recentValidation) }
    val isValidated: Boolean get() = learnerMayInfluence(samples, validationSamples, validationAccuracy)

    private fun loadValidation(): MutableList<Pair<Double, Boolean>> = try {
        val array = JSONArray(prefs.getString("validation_pairs", "[]") ?: "[]")
        (0 until array.length()).mapNotNull { i ->
            val item = array.optJSONObject(i) ?: return@mapNotNull null
            val prediction = item.optDouble("prediction", Double.NaN)
            if (prediction.isFinite() && prediction in 0.0..1.0) prediction to item.optBoolean("profitable") else null
        }.takeLast(50).toMutableList()
    } catch (_: Exception) { mutableListOf() }

    @Synchronized
    fun reload() {
        for (i in weights.indices) {
            weights[i] = prefs.getFloat("w_$i", 0f).toDouble()
                .let { if (it.isFinite()) it.coerceIn(-4.0, 4.0) else 0.0 }
        }
        bias = prefs.getFloat("bias", 0f).toDouble()
            .let { if (it.isFinite()) it.coerceIn(-4.0, 4.0) else 0.0 }
        samples = prefs.getInt("samples", 0).coerceAtLeast(0)
        wins = prefs.getInt("wins", 0).coerceIn(0, samples)
        recentValidation.clear()
        recentValidation.addAll(loadValidation())
    }

    @Synchronized
    fun recordOutcome(predictedProbability: Double, profitable: Boolean) {
        if (!predictedProbability.isFinite() || predictedProbability !in 0.0..1.0) return
        recentValidation.add(predictedProbability to profitable)
        while (recentValidation.size > 50) recentValidation.removeAt(0)
        val encoded = JSONArray()
        recentValidation.forEach { (prediction, outcome) ->
            encoded.put(JSONObject().put("prediction", prediction).put("profitable", outcome))
        }
        prefs.edit().putString("validation_pairs", encoded.toString()).apply()
    }

    @Synchronized
    fun probability(features: List<Double>): Double {
        if (features.size != FEATURE_COUNT || features.any { !it.isFinite() }) return 0.5
        var z = bias
        for (i in weights.indices) z += weights[i] * features[i].coerceIn(-3.0, 3.0)
        if (!z.isFinite()) return 0.5
        return 1.0 / (1.0 + exp(-z.coerceIn(-20.0, 20.0)))
    }

    @Synchronized
    fun learn(features: List<Double>, profitable: Boolean) {
        if (features.size != FEATURE_COUNT || features.any { !it.isFinite() }) return
        val x = features.map { it.coerceIn(-3.0, 3.0) }
        val error = (if (profitable) 1.0 else 0.0) - probability(x)
        val rate = 0.035 / (1.0 + samples / 250.0)
        for (i in weights.indices) {
            weights[i] = (weights[i] + rate * error * x[i] - 0.0008 * weights[i]).coerceIn(-4.0, 4.0)
        }
        bias = (bias + rate * error).coerceIn(-4.0, 4.0)
        samples += 1
        if (profitable) wins += 1
        val editor = prefs.edit().putFloat("bias", bias.toFloat()).putInt("samples", samples)
            .putInt("wins", wins)
        weights.forEachIndexed { i, value -> editor.putFloat("w_$i", value.toFloat()) }
        editor.apply()
    }

    companion object {
        const val FEATURE_COUNT = 6

        fun extract(one: List<Candle>, five: List<Candle>, fifteen: List<Candle>, side: String = "LONG"): List<Double> {
            // Train and score only from completed candles, not a moving live bar.
            val nowSeconds = System.currentTimeMillis() / 1000L
            val oneClosed = closedCandles(one, 1L, nowSeconds)
            val fiveClosed = closedCandles(five, 5L, nowSeconds)
            val fifteenClosed = closedCandles(fifteen, 15L, nowSeconds)
            if (oneClosed.size < 30 || fiveClosed.size < 30 || fifteenClosed.size < 30) return emptyList()
            if (oneClosed.last().time + 120L < nowSeconds || fiveClosed.last().time + 600L < nowSeconds || fifteenClosed.last().time + 1800L < nowSeconds) return emptyList()
            val close = oneClosed.map { it.close }
            val last = close.last().coerceAtLeast(1e-12)
            val fast = ema(close, 9)
            val slow = ema(close, 21)
            val trend = ((fast - slow) / last * 100.0).coerceIn(-3.0, 3.0)
            val momentum = ((last / close[close.lastIndex - 3] - 1.0) * 100.0).coerceIn(-3.0, 3.0)
            val rsiFeature = ((rsi(close) - 50.0) / 20.0).coerceIn(-3.0, 3.0)
            val ranges = oneClosed.takeLast(14).map { (it.high - it.low) / it.close.coerceAtLeast(1e-12) * 100.0 }
            val volatility = (ranges.average() / 2.0).coerceIn(0.0, 3.0)
            val recentVolume = oneClosed.takeLast(5).map { it.volume }.average()
            val baseVolume = oneClosed.dropLast(5).takeLast(20).map { it.volume }.average().coerceAtLeast(1e-12)
            val volumeImpulse = ((recentVolume / baseVolume) - 1.0).coerceIn(-3.0, 3.0)
            val mtf = listOf(fiveClosed, fifteenClosed).map { candles ->
                val values = candles.map { it.close }
                ((ema(values, 9) - ema(values, 21)) / values.last().coerceAtLeast(1e-12) * 100.0)
            }.average().coerceIn(-3.0, 3.0)
            // Direction-normalize features for LONG and SHORT learning.
            val direction = if (side == "SHORT") -1.0 else 1.0
            return listOf(trend * direction, momentum * direction, rsiFeature * direction, volatility, volumeImpulse * direction, mtf * direction)
        }

        private fun ema(values: List<Double>, period: Int): Double {
            val k = 2.0 / (period + 1.0)
            var value = values.take(period).average()
            values.drop(period).forEach { value += (it - value) * k }
            return value
        }

    }
}

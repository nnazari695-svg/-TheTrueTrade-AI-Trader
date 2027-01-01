package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.freqdroid.feature.common.theme.AmountPrivacy
import com.codeskraps.freqdroid.feature.common.theme.HIDDEN_AMOUNT
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

/** Rates and amounts: 3 decimals, or 8 below 1 so sub-cent prices don't collapse to 0. */
fun fmtRate(value: Double): String = formatDecimal(value, if (abs(value) < 1) 8 else 3)

/** Trade-detail precision: 6 decimals, or 8 below 1. */
fun fmt6(value: Double): String = formatDecimal(value, if (abs(value) < 1) 8 else 6)

/**
 * Plain decimal string rounded half-up to at most [maxDecimals] places, trailing
 * zeros trimmed. Scales through Long (not Int, which capped anything above ~2147
 * at 6 decimals) and never falls back to scientific notation like Double.toString.
 */
fun formatDecimal(value: Double, maxDecimals: Int): String {
    if (value.isNaN() || value.isInfinite()) return value.toString()
    val magnitude = abs(value)
    var decimals = maxDecimals
    // A Double carries ~15 significant digits; decimals beyond that are float noise.
    while (decimals > 0 && magnitude * 10.0.pow(decimals) >= 1e15) decimals--
    val scaled = floor(magnitude * 10.0.pow(decimals) + 0.5)
    if (scaled >= Long.MAX_VALUE.toDouble()) return value.toString()
    val units = scaled.toLong()
    var divisor = 1L
    repeat(decimals) { divisor *= 10 }
    val whole = units / divisor
    val fraction = (units % divisor).toString().padStart(decimals, '0').trimEnd('0')
    val body = if (fraction.isEmpty()) whole.toString() else "$whole.$fraction"
    return if (value < 0 && units != 0L) "-$body" else body
}

/**
 * Percentages, profits and other money, and ratios: always two decimals ("12.50", "0.00"). A
 * profit whose currency is at hand goes through [fmtMoney].
 */
fun fmt2(value: Double): String = value.fmtDecimals(2)

fun Double.roundTo1(): Double = floor(this * 10 + 0.5) / 10
fun Double.roundTo2(): Double = floor(this * 100 + 0.5) / 100

fun fmt4(value: Double): String = formatDecimal(value, 4)

/**
 * [formatDecimal] padded to exactly [n] decimals: 12.5 -> "12.50". Built on it rather
 * than Double.toString, which switches to scientific notation from 1e7 ("1.0E7").
 */
fun Double.fmtDecimals(n: Int): String {
    val s = formatDecimal(this, n)
    if (n <= 0 || isNaN() || isInfinite()) return s
    val dot = s.indexOf('.')
    val decimals = if (dot < 0) 0 else s.length - dot - 1
    return (if (dot < 0) "$s." else s) + "0".repeat(n - decimals)
}

/** Percent with an explicit sign and 2 decimals: "+1.20%", "-4.89%", "0.00%". */
fun fmtSignedPct(pct: Double): String {
    val body = pct.fmtDecimals(2)
    return if (body.startsWith("-") || body == "0.00") "$body%" else "+$body%"
}

private val CENT_CURRENCIES =
    setOf("USDT", "USDC", "FDUSD", "TUSD", "BUSD", "DAI", "USD", "EUR", "GBP", "CHF", "AUD", "TRY", "BRL")

/**
 * [amount] of [currency], without its name: two decimals, as [fmt2]. Only a coin's amount below 1
 * gets more, as many as show three digits (at most 8), so a small BTC profit reads "-0.00042" and
 * not "0.00". [HIDDEN_AMOUNT] in privacy mode ([AmountPrivacy]).
 */
fun fmtMoney(amount: Double, currency: String): String {
    if (AmountPrivacy.hidden) return HIDDEN_AMOUNT
    val size = abs(amount)
    if (size == 0.0 || size >= 1 || currency.isBlank() || currency.uppercase() in CENT_CURRENCIES) return fmt2(amount)
    val decimals = (2 - floor(log10(size)).toInt()).coerceIn(2, 8)
    val padded = amount.fmtDecimals(decimals)
    return if (decimals > 2) padded.trimEnd('0').trimEnd('.') else padded
}

/** [fmtMoney] with a "+" on a gain. */
fun fmtSignedMoney(amount: Double, currency: String): String {
    val body = fmtMoney(amount, currency)
    return if (body == HIDDEN_AMOUNT || body.startsWith("-") || body.none { it in '1'..'9' }) body else "+$body"
}

/**
 * How one trade, pair or day, or an average of them, reads everywhere: the percentage first, then the
 * amount, "+2.10% (20.40)". [pct] is in percent; the amount is [fmtMoney]'s, its sign only a "-".
 */
fun fmtPctMoney(pct: Double, amount: Double, currency: String): String =
    "${fmtSignedPct(pct)} (${fmtMoney(amount, currency)})"

/**
 * A money amount in two decimals, as [fmt2], with a "+" on a gain when [signed]; [HIDDEN_AMOUNT]
 * in privacy mode. For an amount whose currency isn't at hand (otherwise [fmtMoney]).
 */
fun fmtAmount2(amount: Double, signed: Boolean = false): String = when {
    AmountPrivacy.hidden -> HIDDEN_AMOUNT
    signed && amount >= 0 -> "+${fmt2(amount)}"
    else -> fmt2(amount)
}

/** What a pair's profit is in: "USDT" of "BTC/USDT" and "BTC/USDT:USDT"; "" without a quote. */
fun quoteCurrency(pair: String): String = pair.substringAfter('/', "").substringBefore(':')

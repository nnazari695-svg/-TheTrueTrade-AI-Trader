package com.codeskraps.freqdroid.feature.common.util

import com.codeskraps.freqdroid.feature.common.theme.AmountPrivacy
import com.codeskraps.freqdroid.feature.common.theme.HIDDEN_AMOUNT
import com.codeskraps.freqdroid.feature.common.ui.fmtMoney
import com.codeskraps.freqdroid.feature.common.ui.fmt2

/** An amount in one stake currency. Amounts in different currencies must never be summed. */
data class CurrencyAmount(val currency: String, val amount: Double)

/**
 * Sums [amount] per stake currency, in order of first appearance, so a USDT bot and a BTC
 * bot give two totals instead of one meaningless number.
 *
 * A blank currency means the bot's config hasn't been fetched yet. When exactly one known
 * currency exists those items are counted in it; otherwise they keep a group of their own.
 */
fun <T> totalsByCurrency(
    items: Iterable<T>,
    currency: (T) -> String,
    amount: (T) -> Double,
): List<CurrencyAmount> {
    val sums = LinkedHashMap<String, Double>()
    for (item in items) {
        val key = currency(item).trim()
        sums[key] = (sums[key] ?: 0.0) + amount(item)
    }
    val known = sums.keys.filter { it.isNotEmpty() }
    if (known.size == 1 && "" in sums) {
        val only = known.single()
        sums[only] = sums.getValue(only) + sums.getValue("")
        sums.remove("")
    }
    return sums.map { (c, a) -> CurrencyAmount(c, a) }
}

/**
 * "12.34 USDT", or "12.34 USDT · 0.01 BTC" when the totals span several currencies; each amount
 * [HIDDEN_AMOUNT] in privacy mode, whatever [format] does.
 */
fun List<CurrencyAmount>.formatTotals(format: ((Double) -> String)? = null): String =
    if (AmountPrivacy.hidden) {
        if (isEmpty()) HIDDEN_AMOUNT else joinToString(" · ") { "$HIDDEN_AMOUNT ${it.currency}".trimEnd() }
    } else if (isEmpty()) (format ?: ::fmt2)(0.0)
    else joinToString(" · ") { "${format?.invoke(it.amount) ?: fmtMoney(it.amount, it.currency)} ${it.currency}".trimEnd() }

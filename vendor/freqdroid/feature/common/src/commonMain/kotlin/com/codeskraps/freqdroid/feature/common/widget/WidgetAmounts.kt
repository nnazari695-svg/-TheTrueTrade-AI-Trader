package com.codeskraps.freqdroid.feature.common.widget

import com.codeskraps.freqdroid.feature.common.theme.AmountPrivacy
import com.codeskraps.freqdroid.feature.common.theme.HIDDEN_AMOUNT
import com.codeskraps.freqdroid.feature.common.ui.fmtMoney
import com.codeskraps.freqdroid.feature.common.util.CurrencyAmount

/**
 * "+1,234.50 USDT", "-0.00042 BTC". Decimals as [fmtMoney] has them. [signed] adds the "+".
 */
fun CurrencyAmount.widgetText(signed: Boolean, withCurrency: Boolean = true): String {
    if (AmountPrivacy.hidden) return if (withCurrency) "$HIDDEN_AMOUNT $currency".trimEnd() else HIDDEN_AMOUNT
    val number = fmtMoney(amount, currency)
    val digits = number.removePrefix("-")
    val whole = digits.substringBefore('.')
    val grouped = whole.reversed().chunked(3).joinToString(",").reversed() + digits.substring(whole.length)
    val sign = when {
        number.startsWith("-") -> "-"
        signed && digits.any { it in '1'..'9' } -> "+"
        else -> ""
    }
    return if (withCurrency) "$sign$grouped $currency".trimEnd() else sign + grouped
}

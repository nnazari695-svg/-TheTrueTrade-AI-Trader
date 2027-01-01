package com.codeskraps.freqdroid.feature.common.theme

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** What a hidden amount reads. */
const val HIDDEN_AMOUNT = "••••"

/**
 * Privacy mode (Settings → Privacy → Hide amounts, or the eye on the Bots tab): money amounts —
 * balances, stakes, coin amounts, profit in a currency — read [HIDDEN_AMOUNT]; percentages,
 * prices, counts and ratios stay.
 *
 * Compose state, read by the money formatters ([com.codeskraps.freqdroid.feature.common.ui.fmtMoney]
 * and the rest), so anything that formats an amount while composing redraws when it changes.
 * [UiPrefs] owns the stored value and keeps this in step; code outside composition that builds
 * text ahead of time watches [UiPrefs.hideAmounts] instead.
 */
object AmountPrivacy {
    var hidden: Boolean by mutableStateOf(false)
        internal set
}

/** [text], or [HIDDEN_AMOUNT] in privacy mode. For an amount formatted some other way. */
fun maskAmount(text: String): String = if (AmountPrivacy.hidden) HIDDEN_AMOUNT else text

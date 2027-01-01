package com.codeskraps.freqdroid.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class CurrencyBalance(
    val currency: String,
    val available: Double,
    val estStake: Double,
    val stake: String,
    val isPosition: Boolean
)

@Serializable
data class BalanceInfo(
    val currencies: List<CurrencyBalance> = emptyList(),
    val total: Double = 0.0,
    val stakeCurrency: String = "",
    val note: String = "",
    val startingCapitalRatio: Double = 0.0,
    /**
     * FreqTrade's starting balance (`/balance`'s `starting_capital`): what its `/profit` divides
     * by for the return, Sharpe, Sortino and drawdown. 0 when unknown (a balance cached by an older app version).
     */
    val startingCapital: Double = 0.0,
    /**
     * What the bot's currencies and positions are worth, counted as its wallet history counts them:
     * all of each, where [total] leaves out what `tradable_balance_ratio` keeps back. Null when
     * unknown (a balance cached by an older app version).
     */
    val managedTotal: Double? = null
)

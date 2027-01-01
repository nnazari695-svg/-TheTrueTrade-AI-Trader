package com.codeskraps.freqdroid.domain.model

import kotlinx.serialization.Serializable

/**
 * What FreqTrade counts as the bot's balance for its daily, weekly and monthly profit
 * (`get_total_stake_amount`): `/daily`'s first row, `starting_balance + abs_profit`. FreqTrade
 * walks back from it, taking off each period's closed profit, for every period's starting balance.
 */
@Serializable
data class TotalStake(
    /** Null when the bot doesn't send `starting_balance` (FreqTrade before 2023). */
    val amount: Double?
)

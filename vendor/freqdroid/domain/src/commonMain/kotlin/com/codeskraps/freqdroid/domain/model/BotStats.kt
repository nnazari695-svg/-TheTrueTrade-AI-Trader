package com.codeskraps.freqdroid.domain.model

data class BotStats(
    val bot: Bot,
    val status: BotStatus = BotStatus.OFFLINE,
    val isLive: Boolean = false,
    val openCount: Int = 0,
    val maxCount: Int = 0,
    val totalTrades: Int = 0,
    val openProfitRatio: Double = 0.0,
    val openProfitAbs: Double = 0.0,
    val closedProfitRatio: Double = 0.0,
    val closedProfitAbs: Double = 0.0,
    val balance: Double = 0.0,
    val stakeCurrency: String = "",
    val winningTrades: Int = 0,
    val losingTrades: Int = 0,
    /** When the bot last answered with its profit; null when it never has. */
    val updatedAtMs: Long? = null
)

/**
 * A bot's open profit as a ratio, as FreqUI's bot comparison has it: the open trades' profit
 * (with partial exits, when /status has sent it) averaged over their stakes. 0 with none open.
 */
fun openProfitRatioOf(openTrades: List<Trade>): Double {
    val stakes = openTrades.sumOf { it.stakeAmount }
    if (stakes <= 0.0) return 0.0
    return openTrades.sumOf { (it.totalProfitRatio ?: it.profitRatio) * it.stakeAmount } / stakes
}

package com.codeskraps.freqdroid.domain.analytics

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource

/** Settings key of the Usage stats switch: "true" / "false", on until the user turns it off. */
internal const val KEY_SHARE_USAGE_STATS = "share_usage_stats"

private fun SettingsLocalDataSource.shareUsageStats(): Boolean =
    getString(KEY_SHARE_USAGE_STATS, "true") != "false"

/** Whether the user shares usage stats (Settings → Privacy → Usage stats); true until turned off. */
class GetShareUsageStatsUseCase(private val settings: SettingsLocalDataSource) {
    operator fun invoke(): Boolean = settings.shareUsageStats()
}

/**
 * At start-up: hands the saved choice to [UsageStats]. Until then nothing is sent (UmamiConfig's
 * waitForConsent), so an opted-out user's first screen never slips out.
 */
class ApplyShareUsageStatsUseCase(
    private val usageStats: UsageStats,
    private val settings: SettingsLocalDataSource,
) {
    operator fun invoke() {
        usageStats.setEnabled(settings.shareUsageStats())
    }
}

/**
 * The Settings switch: saves the choice, then applies it straight away. A choice that couldn't be
 * saved isn't applied, so usage stats never disagree with what the next start will load.
 */
class SetShareUsageStatsUseCase(
    private val usageStats: UsageStats,
    private val settings: SettingsLocalDataSource,
) {
    operator fun invoke(share: Boolean) {
        settings.putString(KEY_SHARE_USAGE_STATS, share.toString())
        usageStats.setEnabled(share)
    }
}

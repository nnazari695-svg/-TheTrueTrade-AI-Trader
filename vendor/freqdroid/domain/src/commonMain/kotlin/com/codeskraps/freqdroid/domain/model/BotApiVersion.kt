package com.codeskraps.freqdroid.domain.model

import kotlin.math.roundToInt

/**
 * A bot's REST API version, from `api_version` in `/show_config`.
 *
 * FreqTrade sends it as a JSON float and counts the minor part in hundredths, so 2.50
 * arrives as `2.5` and 2.4 means 2.40, which is newer than 2.35. Splitting the text on
 * "." would read `2.5` as minor 5 and get every comparison wrong, so the value is scaled
 * to hundredths instead. That is also how FreqUI compares (`apiVersion >= minVersion`
 * on the plain float).
 */
data class BotApiVersion(val major: Int, val minor: Int) : Comparable<BotApiVersion> {

    override fun compareTo(other: BotApiVersion): Int =
        compareValuesBy(this, other, { it.major }, { it.minor })

    fun supports(feature: ApiFeature): Boolean = this >= feature.minVersion

    override fun toString(): String = "$major.${minor.toString().padStart(2, '0')}"

    companion object {
        /** `null` for a missing, zero or non-finite value (bots before API 1.1 send none). */
        fun fromApiFloat(value: Double?): BotApiVersion? {
            if (value == null || !value.isFinite() || value <= 0.0) return null
            val hundredths = (value * 100).roundToInt()
            return BotApiVersion(major = hundredths / 100, minor = hundredths % 100)
        }

        fun parse(text: String?): BotApiVersion? = fromApiFloat(text?.trim()?.toDoubleOrNull())
    }
}

/**
 * API features FreqDroid gates on, with the API version that introduced each (from the
 * changelog comment in FreqTrade's `rpc/api_server/api_v1.py`, and FreqUI's
 * `types/features.ts`).
 */
enum class ApiFeature(
    val minVersion: BotApiVersion,
    /** FreqTrade release that shipped it, when we know it; shown to the user. */
    val freqtradeRelease: String? = null
) {
    /** `DELETE /trades/{id}/open-order`. */
    CANCEL_OPEN_ORDER(BotApiVersion(2, 24)),

    /** `total_profit_abs` / `total_profit_ratio` on `/status`. */
    STATUS_TOTAL_PROFIT(BotApiVersion(2, 25)),

    /**
     * `POST /locks`. Added in 2024.4 without an API bump (2.34 bots may or may not have it), so
     * it isn't gated up front: a 404/405 from the bot turns into this requirement.
     */
    ADD_PAIR_LOCK(BotApiVersion(2, 34), freqtradeRelease = "2024.4"),

    /** `POST /pair_candles` with a `columns` filter; `GET` ignores `columns`. */
    PAIR_CANDLES_POST(BotApiVersion(2, 35)),

    /** `GET /strategy/{name}` in trade mode, with the strategy's `params`. */
    STRATEGY_PARAMETERS(BotApiVersion(2, 47), freqtradeRelease = "2026.2"),

    /** `GET /historic_balance` (FreqUI's `walletChange`). */
    HISTORIC_BALANCE(BotApiVersion(2, 48), freqtradeRelease = "2026.4"),

    /** `DELETE /backtest/history/{file}`, on a webserver. */
    BACKTEST_DELETE(BotApiVersion(2, 31)),

    /** `PATCH /backtest/history/{file}`, on a webserver. */
    BACKTEST_NOTES(BotApiVersion(2, 32)),

    /** `POST /download_data`, on a webserver. */
    DOWNLOAD_DATA(BotApiVersion(2, 41)),

    /** `prepend_data` in it: candles from before the ones there are. */
    DOWNLOAD_PREPEND(BotApiVersion(2, 46)),

    /** `strategy_params` in `POST /backtest`. */
    BACKTEST_PARAMETERS(BotApiVersion(2, 51)),

    /** `POST /pair_history`, a pair's candles from disk with a strategy's indicators, on a webserver. */
    PAIR_HISTORY(BotApiVersion(2, 35)),

    /** `POST /backtest/history/{file}/{strategy}/pair_history`: the same with the strategy saved in the result. */
    BACKTEST_PAIR_HISTORY(BotApiVersion(2, 51), freqtradeRelease = "2026.10");

    /** User-facing "Requires …" line for a bot that is too old. */
    val requirement: String
        get() = freqtradeRelease?.let { "Requires FreqTrade $it+" }
            ?: "Requires FreqTrade API $minVersion+"
}

/** Thrown when an action needs a newer bot than the one it was sent to. */
class UnsupportedApiFeatureException(
    val feature: ApiFeature,
    val botVersion: BotApiVersion?
) : Exception(
    buildString {
        append(feature.requirement)
        if (botVersion != null) append(" (bot runs API $botVersion)")
    }
)

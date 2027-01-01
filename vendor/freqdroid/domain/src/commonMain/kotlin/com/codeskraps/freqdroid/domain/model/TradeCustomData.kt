package com.codeskraps.freqdroid.domain.model

/**
 * A value the strategy stored on a trade with `trade.set_custom_data(key, value)` (a DCA count,
 * a target, a stage…), from `GET /trades/{id}/custom-data`.
 */
data class TradeCustomData(
    val key: String,
    /** The Python type FreqTrade stored it as: int, float, str, bool, dict… */
    val type: String,
    /** The value, ready to show. */
    val value: String,
    /** FreqTrade's UTC dates as they came ("2026-12-04T13:00:00", maybe with fractions or an offset). */
    val createdAt: String,
    val updatedAt: String? = null
) {
    /** When the strategy last wrote it. */
    val lastWritten: String get() = updatedAt ?: createdAt
}

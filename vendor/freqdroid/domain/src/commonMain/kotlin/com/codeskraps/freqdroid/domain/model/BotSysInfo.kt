package com.codeskraps.freqdroid.domain.model

/** The machine a bot runs on, from FreqTrade's `GET /sysinfo` (psutil). */
data class BotSysInfo(
    /** CPU use across all cores, 0–100. */
    val cpuPct: Double,
    /** Logical CPUs; null when the bot doesn't say. */
    val cpuCount: Int? = null,
    /** Load averages over 1, 5 and 15 minutes; null on bots before FreqTrade sent them. */
    val load1m: Double? = null,
    val load5m: Double? = null,
    val load15m: Double? = null,
    /** RAM in use, 0–100. */
    val ramPct: Double
)

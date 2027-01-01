package com.codeskraps.freqdroid.core.remote.dto

import com.codeskraps.freqdroid.domain.model.BotSysInfo
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * `GET /api/v1/sysinfo` (SysInfo in FreqTrade's api_schemas.py). Older bots send only `cpu_pct`
 * (per core) and `ram_pct`; newer ones add `cpu_avg`, `cpu_count` and `cpu_load_avg`, and mark
 * `cpu_pct` deprecated, so everything is optional.
 */
@Serializable
data class SysInfoDto(
    @SerialName("cpu_pct") val cpuPct: List<Double> = emptyList(),
    @SerialName("cpu_avg") val cpuAvg: Double? = null,
    @SerialName("cpu_count") val cpuCount: Int? = null,
    @SerialName("cpu_load_avg") val cpuLoadAvg: Map<String, Double> = emptyMap(),
    @SerialName("ram_pct") val ramPct: Double = 0.0
)

fun SysInfoDto.toBotSysInfo(): BotSysInfo = BotSysInfo(
    cpuPct = cpuAvg ?: if (cpuPct.isEmpty()) 0.0 else cpuPct.average(),
    cpuCount = cpuCount ?: cpuPct.size.takeIf { it > 0 },
    load1m = cpuLoadAvg["1m"],
    load5m = cpuLoadAvg["5m"],
    load15m = cpuLoadAvg["15m"],
    ramPct = ramPct
)

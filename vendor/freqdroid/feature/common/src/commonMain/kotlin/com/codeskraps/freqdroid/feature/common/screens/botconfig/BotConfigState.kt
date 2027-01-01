package com.codeskraps.freqdroid.feature.common.screens.botconfig

import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.BotSysInfo

data class BotConfigState(
    val info: BotGeneralInfo? = null,
    val isLoading: Boolean = true,
    val error: String? = null,
    /** The bot host's load; null until fetched, or when the bot doesn't serve `/sysinfo`. */
    val sysInfo: BotSysInfo? = null
)

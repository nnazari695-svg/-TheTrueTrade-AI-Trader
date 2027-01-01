package com.codeskraps.freqdroid.domain.datasource

import com.codeskraps.freqdroid.domain.model.PlotConfig
import kotlinx.coroutines.flow.Flow

/**
 * The chart's indicators, per bot: the set each bot's chart shows now (kept across launches),
 * and the templates saved on it. A bot's rows go with it (`BotLocalDataSource.deleteBot`).
 */
interface PlotConfigLocalDataSource {
    /** [botId]'s templates and the ones from before templates were per bot, by name. */
    fun observeTemplates(botId: Long): Flow<List<PlotConfig>>

    suspend fun getById(id: Long): PlotConfig?

    /** Saves [config] as [botId]'s template [PlotConfig.name], replacing one by that name. */
    suspend fun saveTemplate(botId: Long, config: PlotConfig): Long

    suspend fun deleteTemplate(id: Long)

    /** The set [botId]'s chart showed last; null when it was never changed. */
    suspend fun getActive(botId: Long): PlotConfig?

    suspend fun setActive(botId: Long, config: PlotConfig)
}

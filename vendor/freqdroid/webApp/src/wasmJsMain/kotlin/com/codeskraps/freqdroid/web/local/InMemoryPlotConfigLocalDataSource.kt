package com.codeskraps.freqdroid.web.local

import com.codeskraps.freqdroid.domain.datasource.PlotConfigLocalDataSource
import com.codeskraps.freqdroid.domain.model.PlotConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class InMemoryPlotConfigLocalDataSource : PlotConfigLocalDataSource {
    private val templates = MutableStateFlow<List<PlotConfig>>(emptyList())
    private val active = mutableMapOf<Long, PlotConfig>()
    private var nextId = 1L

    override fun observeTemplates(botId: Long): Flow<List<PlotConfig>> = templates.map { all ->
        all.filter { it.botId == null || it.botId == botId }.sortedBy { it.name.lowercase() }
    }

    override suspend fun getById(id: Long): PlotConfig? = templates.value.find { it.id == id }

    override suspend fun saveTemplate(botId: Long, config: PlotConfig): Long {
        val id = templates.value.find { it.botId == botId && it.name == config.name }?.id ?: nextId++
        templates.value = templates.value.filter { it.id != id } + config.copy(id = id, botId = botId)
        return id
    }

    override suspend fun deleteTemplate(id: Long) {
        templates.value = templates.value.filter { it.id != id }
    }

    override suspend fun getActive(botId: Long): PlotConfig? = active[botId]

    override suspend fun setActive(botId: Long, config: PlotConfig) {
        active[botId] = config
    }
}

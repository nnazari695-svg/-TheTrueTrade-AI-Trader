package com.codeskraps.freqdroid.core.local.datasource

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import com.codeskraps.freqdroid.domain.datasource.PlotConfigLocalDataSource
import com.codeskraps.freqdroid.domain.model.ChartType
import com.codeskraps.freqdroid.domain.model.IndicatorConfig
import com.codeskraps.freqdroid.domain.model.PlotConfig
import com.codeskraps.freqdroid.core.local.ioDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
private data class IndicatorConfigJson(
    val color: String? = null,
    val type: String = "LINE",
    val fillTo: String? = null,
    val fillColor: String? = null,
    val fillLabel: String? = null,
    val opacity: Float? = null,
    val lineStyle: String? = null,
    val lineWidth: Float? = null,
    val showMarkers: Boolean = false,
    val hidden: Boolean = false
)

private val json = Json { ignoreUnknownKeys = true }

private fun IndicatorConfig.toJson() = IndicatorConfigJson(
    color = color,
    type = type.name,
    fillTo = fillTo,
    fillColor = fillColor,
    fillLabel = fillLabel,
    opacity = opacity,
    lineStyle = lineStyle,
    lineWidth = lineWidth,
    showMarkers = showMarkers,
    hidden = hidden
)

private fun IndicatorConfigJson.toDomain() = IndicatorConfig(
    color = color,
    type = runCatching { ChartType.valueOf(type) }.getOrDefault(ChartType.LINE),
    fillTo = fillTo,
    fillColor = fillColor,
    fillLabel = fillLabel,
    opacity = opacity,
    lineStyle = lineStyle,
    lineWidth = lineWidth,
    showMarkers = showMarkers,
    hidden = hidden
)

private fun Map<String, IndicatorConfig>.toJsonString(): String =
    json.encodeToString(mapValues { it.value.toJson() })

private fun Map<String, Map<String, IndicatorConfig>>.subplotsToJsonString(): String =
    json.encodeToString(mapValues { (_, indicators) -> indicators.mapValues { it.value.toJson() } })

private fun String.toIndicatorMap(): Map<String, IndicatorConfig> = runCatching {
    json.decodeFromString<Map<String, IndicatorConfigJson>>(this).mapValues { it.value.toDomain() }
}.getOrDefault(emptyMap())

private fun String.toSubplotsMap(): Map<String, Map<String, IndicatorConfig>> = runCatching {
    json.decodeFromString<Map<String, Map<String, IndicatorConfigJson>>>(this)
        .mapValues { (_, indicators) -> indicators.mapValues { it.value.toDomain() } }
}.getOrDefault(emptyMap())

class PlotConfigLocalDataSourceImpl(
    private val database: FreqDroidDatabase
) : PlotConfigLocalDataSource {

    private val queries get() = database.plotConfigQueries

    override fun observeTemplates(botId: Long): Flow<List<PlotConfig>> =
        queries.selectTemplates(botId).asFlow().mapToList(ioDispatcher).map { rows ->
            rows.map { it.toDomain() }
        }

    override suspend fun getById(id: Long): PlotConfig? = withContext(ioDispatcher) {
        queries.selectById(id).executeAsOneOrNull()?.toDomain()
    }

    override suspend fun saveTemplate(botId: Long, config: PlotConfig): Long = withContext(ioDispatcher) {
        val mainJson = config.mainPlot.toJsonString()
        val subJson = config.subplots.subplotsToJsonString()
        queries.transactionWithResult {
            val existing = queries.selectIdByBotAndName(botId, config.name).executeAsOneOrNull()
            if (existing != null) {
                queries.update(mainJson, subJson, existing)
                existing
            } else {
                queries.insert(botId, config.name, mainJson, subJson)
                queries.lastInsertRowId().executeAsOne()
            }
        }
    }

    override suspend fun deleteTemplate(id: Long): Unit = withContext(ioDispatcher) {
        queries.deleteById(id)
    }

    override suspend fun getActive(botId: Long): PlotConfig? = withContext(ioDispatcher) {
        queries.selectChartPlot(botId).executeAsOneOrNull()?.let {
            PlotConfig(
                name = "",
                mainPlot = it.main_plot.toIndicatorMap(),
                subplots = it.subplots.toSubplotsMap(),
                botId = botId
            )
        }
    }

    override suspend fun setActive(botId: Long, config: PlotConfig): Unit = withContext(ioDispatcher) {
        queries.upsertChartPlot(botId, config.mainPlot.toJsonString(), config.subplots.subplotsToJsonString())
    }
}

private fun com.codeskraps.freqdroid.core.local.db.PlotConfigEntity.toDomain() = PlotConfig(
    id = id,
    name = name,
    mainPlot = main_plot.toIndicatorMap(),
    subplots = subplots.toSubplotsMap(),
    botId = bot_id
)

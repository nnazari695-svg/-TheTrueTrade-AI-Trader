package com.codeskraps.freqdroid.core.local.datasource

import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import com.codeskraps.freqdroid.core.local.secure.BotCredentials
import com.codeskraps.freqdroid.core.local.secure.FakeSecureStore
import com.codeskraps.freqdroid.domain.chart.subplotHeightsKey
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.IndicatorConfig
import com.codeskraps.freqdroid.domain.model.PlotConfig
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Per-bot plot configs on a real SQLite file: migration 8, templates, each chart's set. */
class PlotConfigLocalDataSourceTest {

    private val file = File.createTempFile("freqdroid-plot", ".db")
    private val driver: SqlDriver = JdbcSqliteDriver("jdbc:sqlite:${file.absolutePath}")

    @AfterTest
    fun tearDown() {
        driver.close()
        file.delete()
    }

    private val ema = IndicatorConfig(color = "#2196F3", lineWidth = 2f)
    private val rsi = IndicatorConfig(color = "#FF9800", hidden = true)

    private fun config(name: String) =
        PlotConfig(name = name, mainPlot = mapOf("ema" to ema), subplots = mapOf("RSI" to mapOf("rsi" to rsi)))

    @Test
    fun migration8KeepsTemplatesForEveryBot() = runTest {
        driver.execute(
            null,
            """CREATE TABLE plotConfigEntity (
                id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL UNIQUE,
                main_plot TEXT NOT NULL DEFAULT '{}',
                subplots TEXT NOT NULL DEFAULT '{}'
            )""",
            0
        )
        driver.execute(null, """INSERT INTO plotConfigEntity(id, name, main_plot) VALUES (4, 'Old', '{"ema":{"color":"#fff"}}')""", 0)

        // Up to 9 only: later migrations touch tables this test doesn't create.
        FreqDroidDatabase.Schema.migrate(driver, 8, 9)
        val source = PlotConfigLocalDataSourceImpl(FreqDroidDatabase(driver))

        val forBot1 = source.observeTemplates(1).first()
        assertEquals(listOf("Old"), forBot1.map { it.name })
        assertNull(forBot1.single().botId)
        assertEquals("#fff", forBot1.single().mainPlot["ema"]?.color)
        assertEquals(forBot1, source.observeTemplates(2).first())
        assertNull(source.getActive(1))
    }

    @Test
    fun templatesArePerBotAndANameIsReplaced() = runTest {
        FreqDroidDatabase.Schema.create(driver)
        val source = PlotConfigLocalDataSourceImpl(FreqDroidDatabase(driver))

        val id = source.saveTemplate(1, config("Trend"))
        source.saveTemplate(2, config("Trend"))
        val again = source.saveTemplate(1, config("Trend").copy(mainPlot = emptyMap()))

        assertEquals(id, again)
        val bot1 = source.observeTemplates(1).first().single()
        assertEquals(1L, bot1.botId)
        assertTrue(bot1.mainPlot.isEmpty())
        assertEquals(rsi, bot1.subplots["RSI"]?.get("rsi"))
        assertEquals(ema, source.observeTemplates(2).first().single().mainPlot["ema"])

        source.deleteTemplate(id)
        assertTrue(source.observeTemplates(1).first().isEmpty())
    }

    @Test
    fun eachBotKeepsItsChartAndDeletingTheBotDropsIt() = runTest {
        FreqDroidDatabase.Schema.create(driver)
        val db = FreqDroidDatabase(driver)
        val source = PlotConfigLocalDataSourceImpl(db)
        val settings = SettingsLocalDataSourceImpl(db, FakeSecureStore())
        val bots = BotLocalDataSourceImpl(db, BotCredentials(FakeSecureStore()))
        val a = bots.insertBot(Bot(name = "a", apiUrl = "https://a", username = "u", password = "p"))
        val b = bots.insertBot(Bot(name = "b", apiUrl = "https://b", username = "u", password = "p"))

        source.setActive(a, config("ignored"))
        source.setActive(b, PlotConfig(name = "", mainPlot = mapOf("sma" to ema)))
        source.saveTemplate(a, config("Mine"))
        settings.putString(subplotHeightsKey(a), "0.2=RSI")

        assertEquals(config("ignored").subplots, source.getActive(a)?.subplots)
        assertEquals(setOf("sma"), source.getActive(b)?.mainPlot?.keys)

        bots.deleteBot(a)
        assertNull(source.getActive(a))
        assertTrue(source.observeTemplates(a).first().isEmpty())
        assertEquals("", settings.getString(subplotHeightsKey(a), ""))
        assertEquals(setOf("sma"), source.getActive(b)?.mainPlot?.keys)
    }
}

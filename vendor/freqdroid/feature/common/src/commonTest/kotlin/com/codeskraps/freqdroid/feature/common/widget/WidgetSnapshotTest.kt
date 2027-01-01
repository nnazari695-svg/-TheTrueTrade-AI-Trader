package com.codeskraps.freqdroid.feature.common.widget

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotStats
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.feature.common.theme.ThemeMode
import com.codeskraps.freqdroid.feature.common.util.DateParts
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class WidgetSnapshotTest {

    private val today = DateParts(2026, 12, 15)
    private fun bot(id: Long, enabled: Boolean = true) =
        Bot(id = id, name = "bot$id", apiUrl = "http://secret$id", username = "user$id", password = "pass$id", isEnabled = enabled)

    private fun row(bot: Bot, status: BotStatus = BotStatus.ONLINE) = BotStats(
        bot = bot, status = status, isLive = true, openCount = 3, maxCount = 5,
        openProfitRatio = 0.0043, openProfitAbs = 12.5, balance = 1000.0, stakeCurrency = "USDT", updatedAtMs = 100,
    )

    private fun snapshot(bots: List<Bot>, stats: List<BotStats>, mode: ThemeMode = ThemeMode.SYSTEM) =
        widgetSnapshot(WidgetData(bots, stats), widgetPalette(mode, primary = null), today)

    @Test
    fun allBotsThenEachBotReadyToDraw() {
        val b = bot(1)
        val result = snapshot(listOf(b, bot(2)), listOf(row(b)))
        assertEquals(listOf(null, 1L, 2L), result.cards.map { it.botId })
        val figures = assertNotNull(result.cards[1].figures)
        assertEquals("Live", figures.state)
        assertEquals("+12.50 USDT", figures.open.text)
        assertEquals("+12.50", figures.open.number)
        assertEquals("+0.43% · 3/5 open", figures.detail)
        assertEquals(WIDGET_NOTHING_CLOSED, figures.chartLabel)
        assertEquals("Waiting for data", result.cards[2].message)
    }

    @Test
    fun aBotTurnedOffLeavesOutWhatItsTradesWouldTell() {
        val off = bot(1, enabled = false)
        val figures = assertNotNull(snapshot(listOf(off), listOf(row(off))).cards[1].figures)
        assertEquals("Off", figures.state)
        assertEquals("+0.43%", figures.detail)
        assertNull(figures.today)
        assertEquals("", figures.chartLabel)
    }

    @Test
    fun nothingToConnectToABotIsWritten() {
        val b = bot(1)
        val json = Json.encodeToString(WidgetSnapshot.serializer(), snapshot(listOf(b), listOf(row(b))))
        listOf("secret1", "user1", "pass1").forEach { assertEquals(false, it in json, it) }
    }

    @Test
    fun aChosenThemeIsTheSameDayAndNight() {
        val palette = snapshot(emptyList(), emptyList(), ThemeMode.DARK).palette
        assertEquals(palette.background.day, palette.background.night)
        assertEquals(0x12BB7B, palette.profit.day)
    }
}

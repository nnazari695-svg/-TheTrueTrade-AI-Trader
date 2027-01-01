package com.codeskraps.freqdroid.feature.common.widget

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotStats
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.util.CurrencyAmount
import com.codeskraps.freqdroid.feature.common.util.DateParts
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class WidgetContentTest {

    private val today = DateParts(2026, 12, 15)

    private fun bot(id: Long, enabled: Boolean = true) =
        Bot(id = id, name = "bot$id", apiUrl = "", username = "", password = "", isEnabled = enabled)

    private fun row(
        bot: Bot,
        currency: String = "USDT",
        open: Double = 1.0,
        live: Boolean = false,
        status: BotStatus = BotStatus.ONLINE,
        updatedAtMs: Long? = 100,
    ) = BotStats(
        bot = bot, status = status, isLive = live, openProfitAbs = open,
        balance = open * 100, stakeCurrency = currency, updatedAtMs = updatedAtMs,
    )

    private fun summary(vararg rows: BotStats) =
        widgetContent(WidgetSelection.Summary, WidgetData(rows.map { it.bot }, rows.asList()), today)

    @Test
    fun nothingPickedYet() {
        assertEquals(WidgetContent.Unconfigured, widgetContent(null, WidgetData(listOf(bot(1)), emptyList())))
    }

    @Test
    fun summaryKeepsStakeCurrenciesApart() {
        val content = assertIs<WidgetContent.Figures>(
            summary(row(bot(1), "USDT", 10.0), row(bot(2), "BTC", 0.5), row(bot(3), "USDT", 5.0))
        )
        assertEquals(listOf(CurrencyAmount("USDT", 15.0), CurrencyAmount("BTC", 0.5)), content.open)
        assertEquals(listOf(CurrencyAmount("USDT", 1500.0), CurrencyAmount("BTC", 50.0)), content.balance)
    }

    @Test
    fun summaryNeverAddsDryRunToLiveMoney() {
        val mixed = assertIs<WidgetContent.Figures>(
            summary(row(bot(1), open = 10.0, live = true), row(bot(2), open = 500.0))
        )
        assertEquals(listOf(CurrencyAmount("USDT", 10.0)), mixed.open)
        assertEquals(true, mixed.isLive)

        val dry = assertIs<WidgetContent.Figures>(summary(row(bot(1), open = 10.0), row(bot(2), open = 500.0)))
        assertEquals(listOf(CurrencyAmount("USDT", 510.0)), dry.open)
        assertEquals(false, dry.isLive)
    }

    @Test
    fun summaryLeavesOutBotsTurnedOff() {
        val content = assertIs<WidgetContent.Figures>(
            summary(row(bot(1), open = 10.0), row(bot(2, enabled = false), open = 5.0))
        )
        assertEquals(listOf(CurrencyAmount("USDT", 10.0)), content.open)
        assertEquals(WidgetContent.NoBots, summary(row(bot(1, enabled = false))))
    }

    @Test
    fun summarySaysHowManyAnswerAndHowOldTheOldestIs() {
        val content = assertIs<WidgetContent.Figures>(
            summary(row(bot(1), updatedAtMs = 900), row(bot(2), status = BotStatus.OFFLINE, updatedAtMs = 200))
        )
        assertEquals(WidgetProblem.SomeOffline(online = 1, total = 2), content.problem)
        assertEquals(200, content.updatedAtMs)
    }

    @Test
    fun oneBotKeepsItsLastFiguresAndSaysWhatIsWrong() {
        fun problem(bot: Bot, status: BotStatus) = assertIs<WidgetContent.Figures>(
            widgetContent(WidgetSelection.OneBot(bot.id), WidgetData(listOf(bot), listOf(row(bot, status = status))))
        ).problem
        assertEquals(null, problem(bot(1), BotStatus.ONLINE))
        assertEquals(WidgetProblem.Offline, problem(bot(1), BotStatus.OFFLINE))
        assertEquals(WidgetProblem.Unauthorized, problem(bot(1), BotStatus.UNAUTHORIZED))
        assertEquals(WidgetProblem.TurnedOff, problem(bot(1, enabled = false), BotStatus.ONLINE))
    }

    @Test
    fun aDeletedBotIsMissingButANewOneIsWaiting() {
        val picked = WidgetSelection.OneBot(1)
        assertEquals(WidgetContent.MissingBot, widgetContent(picked, WidgetData(listOf(bot(2)), emptyList())))
        assertEquals(WidgetContent.NoData(1, "bot1", null), widgetContent(picked, WidgetData(listOf(bot(1)), emptyList())))
    }

    @Test
    fun aBotThatNeverAnsweredIsNotShownAsZeros() {
        val silent = row(bot(1), currency = "", open = 0.0, status = BotStatus.OFFLINE, updatedAtMs = null)
        assertEquals(
            WidgetContent.NoData(1, "bot1", WidgetProblem.Offline),
            widgetContent(WidgetSelection.OneBot(1), WidgetData(listOf(bot(1)), listOf(silent))),
        )
        assertEquals(WidgetContent.NoData(null, null, WidgetProblem.SomeOffline(0, 1)), summary(silent))
    }

    private fun trade(
        botId: Long, id: Int, profit: Double, closed: String? = null, pair: String = "BTC/USDT",
        short: Boolean = false, amount: Double = 1.0,
    ) = Trade(
        botId = botId, tradeId = id, pair = pair, stakeAmount = 100.0, amount = amount,
        openDate = "2026-12-01 00:00:00", closeDate = closed, openRate = 1.0, closeRate = null,
        profitAbs = profit, profitRatio = profit / 100, isOpen = closed == null, leverage = null,
        isShort = short, enterTag = null, exitReason = null,
    )

    @Test
    fun oneBotHasTodaysProfitAndALineAddingUpTheMonth() {
        val b = bot(1)
        val content = assertIs<WidgetContent.Figures>(
            widgetContent(
                WidgetSelection.OneBot(1),
                WidgetData(
                    listOf(b), listOf(row(b)),
                    closedTrades = listOf(
                        trade(1, 1, 5.0, "2026-12-15 00:00:01"),
                        trade(1, 2, -2.0, "2026-12-14 23:59:59"),
                        trade(1, 3, 10.0, "2026-11-16 08:00:00"),
                        trade(2, 4, 99.0, "2026-12-15 08:00:00"),   // another bot's
                    ),
                ),
                today,
            )
        )
        assertEquals(listOf(CurrencyAmount("USDT", 5.0)), content.today)
        val points = assertIs<WidgetChart.Line>(content.chart).points
        assertEquals(WIDGET_CHART_DAYS + 1, points.size)
        assertEquals(listOf(0.0, 10.0), points.take(2))
        assertEquals(listOf(8.0, 13.0), points.takeLast(2))
        assertEquals("2026-11-16", widgetTradesSince(today))
    }

    @Test
    fun theSummaryChartsOnlyTheCurrencyMostBotsStake() {
        val rows = listOf(row(bot(1), "BTC"), row(bot(2)), row(bot(3)))
        val content = assertIs<WidgetContent.Figures>(
            widgetContent(
                WidgetSelection.Summary,
                WidgetData(
                    rows.map { it.bot }, rows,
                    closedTrades = listOf(
                        trade(1, 1, 0.5, "2026-12-15 01:00:00"),
                        trade(2, 1, 3.0, "2026-12-15 01:00:00"),
                        trade(3, 1, 4.0, "2026-12-15 02:00:00"),
                        trade(3, 2, -1.0, "2026-12-14 02:00:00"),
                    ),
                ),
                today,
            )
        )
        val bars = assertIs<WidgetChart.Bars>(content.chart)
        assertEquals("USDT", bars.currency)
        assertEquals(14, bars.values.size)
        assertEquals(listOf(-1.0, 7.0), bars.values.takeLast(2))
        assertEquals(listOf(CurrencyAmount("USDT", 7.0), CurrencyAmount("BTC", 0.5)), content.today)
        assertEquals(listOf("bot1", "bot2", "bot3"), content.rows.map { it.title })
    }

    @Test
    fun noChartWithoutClosedTrades() {
        assertEquals(null, assertIs<WidgetContent.Figures>(summary(row(bot(1)))).chart)
    }

    @Test
    fun oneBotListsItsPositionsLargestFirst() {
        val b = bot(1)
        val content = assertIs<WidgetContent.Figures>(
            widgetContent(
                WidgetSelection.OneBot(1),
                WidgetData(
                    listOf(b, bot(2)), listOf(row(b)),
                    openTrades = listOf(
                        trade(1, 1, 2.0), trade(1, 2, -6.0, pair = "SOL/USDT:USDT", short = true),
                        trade(1, 3, 0.0, amount = 0.0), trade(2, 1, 50.0),
                    ),
                ),
                today,
            )
        )
        assertEquals(listOf("SOL" to "Short", "BTC" to ""), content.rows.map { it.title to it.detail })
    }

    @Test
    fun amounts() {
        fun text(amount: Double, currency: String) = CurrencyAmount(currency, amount).widgetText(signed = true)
        assertEquals("+1,234.50 USDT", text(1234.5, "USDT"))
        assertEquals("-28.49 USDT", text(-28.49, "USDT"))
        assertEquals("0.00 USDT", text(0.001, "USDT"))
        assertEquals("+0.43 USDT", text(0.432, "USDT"))
        assertEquals("+0.00042 BTC", text(0.00042, "BTC"))
        assertEquals("-0.0123 BTC", text(-0.01234, "BTC"))
        assertEquals("0.00 BTC", text(0.0, "BTC"))
        assertEquals("1,234,567.00 USDT", CurrencyAmount("USDT", 1_234_567.0).widgetText(signed = false))
        assertEquals("12.00", CurrencyAmount("", 12.0).widgetText(signed = false))
    }

    @Test
    fun aBotTurnedOffDoesNotSayNothingClosedToday() {
        val off = bot(1, enabled = false)
        val content = assertIs<WidgetContent.Figures>(
            widgetContent(WidgetSelection.OneBot(1), WidgetData(listOf(off), listOf(row(off))), today)
        )
        assertEquals(emptyList(), content.today)
    }
}

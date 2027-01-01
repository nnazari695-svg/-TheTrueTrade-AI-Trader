package com.codeskraps.freqdroid.feature.common.alerts

import com.codeskraps.freqdroid.domain.model.AlertKind
import com.codeskraps.freqdroid.domain.model.BotAlert
import com.codeskraps.freqdroid.feature.common.theme.AmountPrivacy
import com.codeskraps.freqdroid.feature.common.theme.DisplayTimeZone
import com.codeskraps.freqdroid.feature.common.theme.HIDDEN_AMOUNT
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class AlertTextTest {

    @AfterTest
    fun showAmounts() {
        AmountPrivacy.hidden = false
    }

    private val exit = BotAlert(
        botId = 1, kind = AlertKind.EXIT_FILL, pair = "BTC/USDT", tradeId = 4,
        profitRatio = 0.0213, profitAmount = 2.31, currency = "USDT", reason = "stop_loss",
    )

    @Test
    fun aClosedTrade() {
        assertEquals(AlertMessage("BTC/USDT closed +2.13%", "Main · +2.31 USDT · stop loss"), alertMessage(exit, "Main"))
        // One bot: no name.
        assertEquals("+2.31 USDT · stop loss", alertMessage(exit, "Main", manyBots = false).body)
        assertEquals("BTC/USDT short partly closed +2.13%", alertMessage(exit.copy(isShort = true, partial = true), null).title)
    }

    @Test
    fun privacyModeHidesAmountsNotPercentages() {
        AmountPrivacy.hidden = true
        val message = alertMessage(exit, null)
        assertEquals("BTC/USDT closed +2.13%", message.title)
        assertEquals("$HIDDEN_AMOUNT USDT · stop loss", message.body)
    }

    @Test
    fun whileYouWereAway() {
        val alert = BotAlert(1, AlertKind.CATCH_UP, count = 3, profitAmount = -1.5, currency = "USDT")
        assertEquals(AlertMessage("While you were away: 3 trades closed", "Main · -1.50 USDT"), alertMessage(alert, "Main"))
        assertEquals("Main", alertMessage(alert.copy(profitAmount = null, currency = null), "Main").body)
    }

    @Test
    fun anEntry() {
        val alert = BotAlert(
            1, AlertKind.ENTRY_FILL, pair = "ETH/USDT", stakeAmount = 100.0, currency = "USDT", rate = 3100.5, reason = "rsi_dip",
        )
        assertEquals(AlertMessage("ETH/USDT opened", "100.00 USDT · at 3100.5 · rsi dip"), alertMessage(alert, null))
        assertEquals("ETH/USDT position increased", alertMessage(alert.copy(partial = true), null).title)
    }

    @Test
    fun locksInTheChosenZone() {
        // 2026-12-18 14:00 UTC
        val alert = BotAlert(1, AlertKind.PAIR_LOCKED, pair = "BTC/USDT", untilMs = 1_797_602_400_000, reason = "Stoploss guard")
        val message = alertMessage(alert, "Main", zone = DisplayTimeZone.UTC)
        assertEquals("BTC/USDT locked until Dec 18, 14:00 UTC", message.title)
        assertEquals("Main · Stoploss guard", message.body)
        assertEquals("Main: all pairs locked", alertMessage(BotAlert(1, AlertKind.ALL_LOCKED), "Main").title)
    }

    @Test
    fun aboutTheBot() {
        assertEquals(AlertMessage("Main", "Stopped"), alertMessage(BotAlert(1, AlertKind.STATUS, text = "stopped"), "Main"))
        // Named with only one bot too.
        assertEquals("Main isn't answering", alertMessage(BotAlert(1, AlertKind.UNREACHABLE), "Main", manyBots = false).title)
        assertEquals("Your bot isn't answering", alertMessage(BotAlert(1, AlertKind.UNREACHABLE), null).title)
        assertEquals("Main is back", alertMessage(BotAlert(1, AlertKind.BACK_ONLINE), "Main").title)
        assertEquals("Open trades left: `BTC/USDT`".plain(), "Open trades left: BTC/USDT")
    }

    @Test
    fun tomorrowMorningIsEightInTheComputersTime() {
        // 2026-12-18 22:30 UTC, an hour ahead (Madrid in winter): 23:30 there; 08:00 on the 19th there is 07:00 UTC.
        val now = 1_797_633_000_000L
        assertEquals(1_797_663_600_000L, tomorrowMorning(now) { 3_600_000L })
        // In UTC itself.
        assertEquals(1_797_667_200_000L, tomorrowMorning(now) { 0L })
    }
}

package com.codeskraps.freqdroid.core.remote.socket

import com.codeskraps.freqdroid.domain.model.AlertKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Frames as a FreqTrade 2025 dry-run bot sent them (testBot/), cut to the fields that matter. */
class BotAlertParsingTest {

    @Test
    fun aClosingExitCarriesTheWholeTrade() {
        val alert = parseBotAlert(
            3,
            """{"type": "exit_fill", "trade_id": 4, "exchange": "Binance", "pair": "XRP/USDT", "direction": "Long",
               "gain": "loss", "order_rate": 0.7505, "close_rate": 0.7505, "current_rate": null,
               "profit_amount": -3.75588795, "profit_ratio": -0.03752185, "exit_reason": "force_exit",
               "stake_currency": "USDT", "sub_trade": false, "cumulative_profit": -3.75588795,
               "final_profit_ratio": -0.037521845925855175, "is_final_exit": true}""",
            at = 42,
        )!!
        assertEquals(AlertKind.EXIT_FILL, alert.kind)
        assertEquals(3, alert.botId)
        assertEquals(42, alert.at)
        assertEquals(4, alert.tradeId)
        assertEquals("XRP/USDT", alert.pair)
        assertEquals(-0.037521845925855175, alert.profitRatio)
        assertEquals(-3.75588795, alert.profitAmount)
        assertEquals("USDT", alert.currency)
        assertEquals("force_exit", alert.reason)
        assertFalse(alert.partial)
        assertFalse(alert.isShort)
    }

    @Test
    fun aPartialExitCarriesWhatItSold() {
        val alert = parseBotAlert(
            3,
            """{"type": "exit_fill", "trade_id": 5, "pair": "ETH/USDT:USDT", "direction": "Short",
               "profit_amount": 1.5, "profit_ratio": 0.02, "cumulative_profit": 1.5, "final_profit_ratio": null,
               "is_final_exit": false, "stake_currency": "USDT", "exit_reason": "partial"}"""
        )!!
        assertTrue(alert.partial)
        assertTrue(alert.isShort)
        assertEquals(0.02, alert.profitRatio)
        assertEquals(1.5, alert.profitAmount)
    }

    @Test
    fun anEntryAlertsWhenItFills() {
        val frame = """{"trade_id": 19, "type": "%s", "enter_tag": "force_entry", "pair": "BTC/USDT",
            "direction": "Long", "open_rate": 43981.46, "stake_amount": 99.8379142, "stake_currency": "USDT",
            "sub_trade": false}"""
        assertNull(parseBotAlert(3, frame.replace("%s", "entry")))
        assertNull(parseBotAlert(3, frame.replace("%s", "exit")))
        val alert = parseBotAlert(3, frame.replace("%s", "entry_fill"))!!
        assertEquals(AlertKind.ENTRY_FILL, alert.kind)
        assertEquals(99.8379142, alert.stakeAmount)
        assertEquals(43981.46, alert.rate)
        assertEquals("force_entry", alert.reason)
    }

    @Test
    fun cancels() {
        val entry = parseBotAlert(3, """{"type":"entry_cancel","trade_id":2,"pair":"SOL/USDT","reason":"cancelled due to timeout"}""")!!
        assertEquals(AlertKind.ENTRY_CANCEL, entry.kind)
        assertEquals("cancelled due to timeout", entry.reason)
        assertEquals(AlertKind.EXIT_CANCEL, parseBotAlert(3, """{"type":"exit_cancel","trade_id":2,"pair":"SOL/USDT"}""")!!.kind)
    }

    @Test
    fun locks() {
        val pair = parseBotAlert(
            3,
            """{"type":"protection_trigger","base_currency":"BTC","id":1,"pair":"BTC/USDT","lock_time":"2026-12-18 13:00:00",
               "lock_timestamp":1797598800000,"lock_end_time":"2026-12-18 14:00:00","lock_end_timestamp":1797602400000,
               "reason":"Stoploss guard","side":"*","active":true}"""
        )!!
        assertEquals(AlertKind.PAIR_LOCKED, pair.kind)
        assertEquals("BTC/USDT", pair.pair)
        assertEquals(1797602400000, pair.untilMs)
        assertEquals("Stoploss guard", pair.reason)

        val all = parseBotAlert(3, """{"type":"protection_trigger_global","pair":"*","lock_end_timestamp":1,"reason":"Max drawdown"}""")!!
        assertEquals(AlertKind.ALL_LOCKED, all.kind)
        assertNull(all.pair)
    }

    @Test
    fun messages() {
        assertEquals("stopped", parseBotAlert(3, """{"type":"status","status":"stopped"}""")!!.text)
        assertEquals(AlertKind.WARNING, parseBotAlert(3, """{"type":"warning","status":"Open trades left"}""")!!.kind)
        assertNull(parseBotAlert(3, """{"type":"warning","status":"Dry run is enabled. All trades are simulated."}"""))
        assertEquals("hello", parseBotAlert(3, """{"type":"strategy_msg","msg":"hello"}""")!!.text)
        assertNull(parseBotAlert(3, """{"type":"startup","status":"*Exchange:* `binance`"}"""))
    }

    @Test
    fun liquidationWarning() {
        val alert = parseBotAlert(
            3,
            """{"type":"liquidation_warning","trade_id":8,"pair":"ETH/USDT:USDT","quote_currency":"USDT","direction":"Short",
               "current_rate":3100.0,"liquidation_price":3200.0,"remaining_ratio":0.03}"""
        )!!
        assertEquals(AlertKind.LIQUIDATION, alert.kind)
        assertEquals(3200.0, alert.liquidationRate)
        assertEquals(3100.0, alert.rate)
        assertTrue(alert.isShort)
    }

    @Test
    fun nothingElse() {
        assertNull(parseBotAlert(3, """{"type":"whitelist","data":["BTC/USDT"]}"""))
        assertNull(parseBotAlert(3, """{"type":"new_candle","data":["BTC/USDT","5m","spot"]}"""))
        assertNull(parseBotAlert(3, "not json"))
        assertNull(parseBotAlert(3, """{"pair":"BTC/USDT"}"""))
    }

    @Test
    fun theRealFramesStillNudge() {
        assertEquals(
            com.codeskraps.freqdroid.domain.model.BotEvent.TradesChanged(3),
            parseBotEvent(3, """{"type": "exit_fill", "trade_id": 4, "pair": "XRP/USDT"}""")
        )
    }
}

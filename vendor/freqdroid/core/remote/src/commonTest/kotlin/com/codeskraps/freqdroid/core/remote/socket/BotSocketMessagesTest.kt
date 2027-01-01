package com.codeskraps.freqdroid.core.remote.socket

import com.codeskraps.freqdroid.domain.model.BotEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** FreqTrade's websocket messages (`{"type": RPCMessageType, "data": …}`) as [BotEvent]s. */
class BotSocketMessagesTest {

    @Test
    fun tradeMessagesAreTradesChanged() {
        listOf("entry", "entry_fill", "entry_cancel", "exit", "exit_fill", "exit_cancel").forEach {
            assertEquals(BotEvent.TradesChanged(3), parseBotEvent(3, """{"type":"$it","data":{"trade_id":7,"pair":"BTC/USDT"}}"""), it)
        }
    }

    @Test
    fun stateAndProtectionMessagesAreStateChanged() {
        listOf("status", "startup", "protection_trigger", "protection_trigger_global").forEach {
            assertEquals(BotEvent.StateChanged(3), parseBotEvent(3, """{"type":"$it","data":{"status":"running"}}"""), it)
        }
    }

    @Test
    fun whitelistIsPairlistChanged() {
        assertEquals(BotEvent.PairlistChanged(3), parseBotEvent(3, """{"type":"whitelist","data":["BTC/USDT"]}"""))
    }

    @Test
    fun newCandleCarriesPairAndTimeframe() {
        assertEquals(
            BotEvent.NewCandle(3, "ETH/USDT:USDT", "5m"),
            parseBotEvent(3, """{"type":"new_candle","data":["ETH/USDT:USDT","5m","futures"]}""")
        )
        assertNull(parseBotEvent(3, """{"type":"new_candle","data":["ETH/USDT"]}"""))
    }

    @Test
    fun anythingElseIsIgnored() {
        assertNull(parseBotEvent(3, """{"type":"analyzed_df","data":{}}"""))
        assertNull(parseBotEvent(3, """{"type":"exception","data":"boom"}"""))
        assertNull(parseBotEvent(3, "not json"))
        assertNull(parseBotEvent(3, """["entry"]"""))
    }

    @Test
    fun subscribesToEveryTypeItUses() {
        val message = subscribeMessage()
        assertTrue(message.startsWith("""{"type":"subscribe","data":["""))
        SUBSCRIBED_TYPES.forEach { assertTrue("\"$it\"" in message, it) }
    }

    @Test
    fun socketUrlFollowsTheApiUrl() {
        assertEquals("wss://bot.example.com/api/v1/message/ws?token=abc", socketUrl("https://bot.example.com/", "abc"))
        assertEquals("ws://10.0.0.2:8080/ft/api/v1/message/ws?token=abc", socketUrl("http://10.0.0.2:8080/ft", "abc"))
        assertEquals("ws://bot:8080/api/v1/message/ws?token=a%2Bb%3D", socketUrl(" HTTP://bot:8080 ", "a+b="))
    }
}

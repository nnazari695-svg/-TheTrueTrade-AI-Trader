package com.codeskraps.freqdroid.domain.crash

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CrashScrubberTest {

    private fun assertGone(scrubbed: String, vararg secrets: String) {
        secrets.forEach { secret -> assertFalse(secret in scrubbed, "\"$secret\" left in: $scrubbed") }
    }

    @Test
    fun aBotUrlKeepsOnlyTheSchemeAndTheFreqTradeEndpoint() {
        assertEquals(
            "Request timeout has expired [url=https://…/api/v1/status, request_timeout=10000 ms]",
            CrashScrubber.scrub("Request timeout has expired [url=https://mybot.duckdns.org:8080/api/v1/status, request_timeout=10000 ms]"),
        )
    }

    @Test
    fun aProxyPathLoginQueryAndWhatFollowsTheEndpointGo() {
        val scrubbed = CrashScrubber.scrub(
            "GET https://alice:hunter2@home.example.net/freqtrade/bot-one/api/v1/strategy/MyAlphaStrategy?pair=BTC/USDT failed"
        )
        assertEquals("GET https://…/api/v1/strategy/…?… failed", scrubbed)
    }

    @Test
    fun theAppsOwnServersStayButTheirTokensGo() {
        assertEquals(
            "POST https://push.freqdroid.com/… returned 404",
            CrashScrubber.scrub("POST https://push.freqdroid.com/webhook/Zx8fK2pQ9wLm4nB7vR1tY6uE3sA0dC5h returned 404"),
        )
        assertEquals("https://demo.freqdroid.invalid/api/v1/ping", CrashScrubber.scrub("https://demo.freqdroid.invalid/api/v1/ping"))
    }

    @Test
    fun ntfyTopicsGoEvenOnNtfysOwnServer() {
        assertEquals("https://ntfy.sh/…", CrashScrubber.scrub("https://ntfy.sh/freqdroid-mybot/json"))
        val scrubbed = CrashScrubber.scrub("Subscription to freqdroid-my_bot on https://ntfy.example.org/freqdroid-my_bot/json?poll=1 failed")
        assertGone(scrubbed, "my_bot", "ntfy.example.org", "poll=1")
        assertTrue("freqdroid-…" in scrubbed, scrubbed)
    }

    @Test
    fun networkErrorsLoseTheHostAndAddress() {
        assertEquals(
            "Unable to resolve host \"…\": No address associated with hostname",
            CrashScrubber.scrub("Unable to resolve host \"mybot.duckdns.org\": No address associated with hostname"),
        )
        val scrubbed = CrashScrubber.scrub("Failed to connect to raspberrypi.local/192.168.1.40:8080")
        assertGone(scrubbed, "raspberrypi", "192.168.1.40")
        assertGone(CrashScrubber.scrub("java.net.UnknownHostException: freqtrade.my-house.lan"), "my-house")
        assertGone(CrashScrubber.scrub("connect to [fe80::1ff:fe23:4567:890a%wlan0]:8080 refused"), "fe80", "4567")
    }

    @Test
    fun dataClassDumpsLoseTheirContent() {
        val scrubbed = CrashScrubber.scrub(
            "No trades for Bot(id=3, name=Night owl, url=https://bot.example.com, username=alice, " +
                "plotConfig=PlotConfig(main=[ema20]), enabled=true): " +
                "Trade(tradeId=41, pair=ETH/USDT:USDT, openRate=2401.5, profitAbs=-12.3)"
        )
        assertEquals("No trades for Bot(…): Trade(…)", scrubbed)
    }

    @Test
    fun looseFieldsGo() {
        val scrubbed = CrashScrubber.scrub("401 for user=alice password=hunter2 topic=freqdroid-x token=abc")
        assertEquals("401 for user=… password=… topic=… token=…", scrubbed)
    }

    @Test
    fun responseBodiesAndTheJsonAParseFailedOnGo() {
        assertEquals(
            "Unexpected JSON token at offset 12: Expected a double at path: \$.trades[0].profit_abs\nJSON input: …",
            CrashScrubber.scrub(
                "Unexpected JSON token at offset 12: Expected a double at path: \$.trades[0].profit_abs\n" +
                    "JSON input: {\"trades\":[{\"pair\":\"BTC/USDT\",\"profit_abs\":\"x\"}]}"
            ),
        )
        assertEquals(
            "Client request(GET https://…/api/v1/balance) invalid: 500 Internal Server Error. Text: \"…\"",
            CrashScrubber.scrub(
                "Client request(GET https://bot.example.com/api/v1/balance) invalid: 500 Internal Server Error. " +
                    "Text: \"{\"currencies\":[{\"currency\":\"USDT\",\"balance\":1234.5}]}\""
            ),
        )
    }

    @Test
    fun jsonValuesGoAnywhere() {
        assertEquals(
            "bad payload {\"pair\":\"…\",\"stake_amount\":\"…\",\"is_open\":\"…\"}",
            CrashScrubber.scrub("bad payload {\"pair\":\"SOL/USDT\",\"stake_amount\":100.25,\"is_open\":true}"),
        )
    }

    @Test
    fun credentialsGo() {
        assertGone(
            CrashScrubber.scrub("Authorization: Bearer eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJhbGljZSJ9.abc123"),
            "eyJ", "alice", "abc123",
        )
        assertGone(CrashScrubber.scrub("header Authorization=Basic YWxpY2U6aHVudGVyMg=="), "YWxpY2U6aHVudGVyMg")
        assertGone(CrashScrubber.scrub("refresh with eyJhbGciOiJIUzI1NiJ9.eyJpZGVudGl0eSI6e319.c2lnbmF0dXJl failed"), "eyJ", "c2ln")
        val fcmToken = "dQw4w9WgXcQ:APA91bHun4MxP5egoKMwt2KZFBaFUH-1RYqx-hO2bZ0RsTx1Ul8A5iWkYgHt0O6UxQ"
        assertGone(CrashScrubber.scrub("FCM send failed for $fcmToken"), "APA91bHun4MxP5egoKMwt2KZFBaFUH")
        assertGone(CrashScrubber.scrub("login failed for alice@example.com"), "alice", "example.com")
    }

    @Test
    fun pairNamesGo() {
        assertEquals("No candles for … (1h) or …", CrashScrubber.scrub("No candles for BTC/USDT (1h) or 1000PEPE/USDC:USDC"))
    }

    @Test
    fun whatExplainsTheCrashStays() {
        val messages = listOf(
            "Index 3 out of bounds for length 3",
            "lateinit property api has not been initialized",
            "Serializer for class 'TradeResponse' is not found.",
            "Fields [trade_id, open_date] are required for type with serial name 'com.codeskraps.freqdroid.core.remote.dto.TradeDto', but they were missing",
            "kotlinx.coroutines.JobCancellationException: StandaloneCoroutine was cancelled",
            "Expected status 200 but was 401 Unauthorized",
            "HTTP/1.1 header parser received no bytes",
        )
        messages.forEach { message -> assertEquals(message, CrashScrubber.scrub(message)) }
    }

    @Test
    fun aBotSocketUrlLosesItsToken() {
        // The websocket's URL carries the JWT (BotSocketManager, docs/design-websocket.md).
        val scrubbed = CrashScrubber.scrub(
            "Handshake failed: wss://mybot.duckdns.org:8080/api/v1/message/ws?token=eyJhbGciOiJIUzI1NiJ9.eyJpZGVudGl0eSI6InUifQ.sig"
        )
        assertFalse("eyJ" in scrubbed, scrubbed)
        assertFalse("mybot" in scrubbed, scrubbed)
    }
}

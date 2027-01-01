package com.codeskraps.freqdroid.core.analytics.usage

import com.codeskraps.umamilib.Umami
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * What the app sends to Umami, from UmamiLib's own request (only the HTTP engine is a mock). On
 * the iOS simulator: on the JVM UmamiLib would need Android's Resources for the device details.
 */
class UmamiPayloadTest {

    private val requests = Channel<String>(Channel.UNLIMITED)

    private val usageStats = UmamiUsageStats(
        Umami.create(
            config = umamiConfig(debug = false),
            appVersion = "3.7.0",
            httpClient = HttpClient(
                MockEngine { request ->
                    requests.send("${request.url.encodedPath} ${(request.body as TextContent).text}")
                    respond("{}", HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
                }
            ),
        )
    )

    /** Everything sent within [millis], as one string. */
    private suspend fun sent(millis: Long): String = buildString {
        withTimeoutOrNull(millis) { while (true) appendLine(requests.receive()) }
    }

    @Test
    fun aPageViewAndAnEventReachUmamiWithNothingAboutTheUser() = runBlocking {
        usageStats.trackPageView("bot/chart")
        usageStats.trackEvent("bot_added", mapOf("demo" to true))
        // Nothing goes out before the saved choice is applied (waitForConsent)
        assertNull(withTimeoutOrNull(3_000) { requests.receive() })

        usageStats.setEnabled(true)
        val payload = sent(8_000)

        println("Umami requests:\n$payload")
        assertTrue("/api/batch" in payload || "/api/send" in payload, payload)
        assertTrue(UMAMI_WEBSITE_ID in payload, payload)
        assertTrue("com.codeskraps.freqdroid" in payload, payload)
        assertTrue("bot/chart" in payload, payload)
        assertTrue("bot_added" in payload, payload)
        assertTrue("\"demo\":true" in payload, payload)
        assertTrue("\"app_version\":\"3.7.0\"" in payload, payload)
        // No install id (linkSessions off)
        assertFalse("\"id\":\"" in payload, payload)
    }

    @Test
    fun anOptOutSendsNothing() = runBlocking {
        usageStats.trackPageView("bots")
        usageStats.setEnabled(false)
        usageStats.trackEvent("bot_added", mapOf("demo" to false))
        delay(3_000)

        assertNull(withTimeoutOrNull(500) { requests.receive() })
    }
}

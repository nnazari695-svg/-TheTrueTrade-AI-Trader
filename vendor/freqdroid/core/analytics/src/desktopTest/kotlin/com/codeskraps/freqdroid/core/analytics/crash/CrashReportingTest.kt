package com.codeskraps.freqdroid.core.analytics.crash

import com.sun.net.httpserver.HttpServer
import io.sentry.Breadcrumb
import io.sentry.Sentry
import io.sentry.SentryEvent
import io.sentry.SentryOptions
import io.sentry.protocol.Device
import io.sentry.protocol.SentryException
import io.sentry.protocol.User
import java.net.InetSocketAddress
import java.util.Date
import java.util.TimeZone
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.zip.GZIPInputStream
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Desktop's copy of Android's CrashReportingTest, on Sentry's JVM options. */
class CrashReportingTest {

    /** What a crash while syncing a bot could say: its host, IP, login, name and a pair. */
    private val botMessage = "Failed to connect to mybot.duckdns.org/203.0.113.7:8080 while syncing " +
        "Bot(id=1, name=Night owl, url=https://alice:hunter2@mybot.duckdns.org:8080, username=alice) for BTC/USDT"

    /** Everything the privacy policy says a report never carries. */
    private val secrets = listOf("mybot", "duckdns", "203.0.113.7", "alice", "hunter2", "Night owl", "BTC/USDT", "Zurich", "Alice's Pixel")

    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)

    @AfterTest
    fun tearDown() {
        Sentry.close()
        server.stop(0)
    }

    @Test
    fun scrubDropsTheUserTheDeviceIdsAndTheBot() {
        val event = SentryEvent().apply {
            exceptions = listOf(SentryException().apply { type = "IllegalStateException"; value = botMessage })
            user = User().apply { id = "3f6c2a0e-install-id" }
            serverName = "alices-pixel"
            breadcrumbs = listOf(Breadcrumb("Opened bot Night owl"))
            contexts.setDevice(
                Device().apply {
                    id = "3f6c2a0e-install-id"
                    name = "Alice's Pixel"
                    model = "Pixel 8"
                    locale = "de-CH"
                    timezone = TimeZone.getTimeZone("Europe/Zurich")
                    bootTime = Date()
                }
            )
        }

        scrub(event)

        assertNull(event.user)
        assertNull(event.serverName)
        assertNull(event.breadcrumbs)
        val device = assertNotNull(event.contexts.device)
        assertNull(device.id)
        assertNull(device.name)
        assertNull(device.locale)
        assertNull(device.timezone)
        assertNull(device.bootTime)
        assertEquals("Pixel 8", device.model)
        assertEquals("Failed to connect to …/…:8080 while syncing Bot(…) for …", event.exceptions!!.single().value)
    }

    @Test
    fun aCrashReachesGlitchTipScrubbed() {
        val envelopes = LinkedBlockingQueue<String>()
        server.createContext("/") { exchange ->
            val raw = exchange.requestBody.readBytes()
            val gzip = exchange.requestHeaders.getFirst("Content-Encoding") == "gzip"
            envelopes += String(if (gzip) GZIPInputStream(raw.inputStream()).readBytes() else raw)
            exchange.sendResponseHeaders(200, -1)
            exchange.close()
        }
        server.start()

        // The release options, pointed at this test server as if it were GlitchTip project 11
        val options = SentryOptions()
        configure(options, "http://public@127.0.0.1:${server.address.port}/11", "3.7.0")
        Sentry.init(options)
        Sentry.addBreadcrumb("Opened bot Night owl")
        Sentry.setUser(User().apply { id = "3f6c2a0e-install-id"; username = "alice" })
        Sentry.captureException(IllegalStateException(botMessage))
        Sentry.flush(5_000)

        val envelope = assertNotNull(envelopes.poll(10, TimeUnit.SECONDS), "no envelope reached the test server")
        println("Crash report as GlitchTip would receive it:\n$envelope")
        assertTrue("\"release\":\"3.7.0\"" in envelope, envelope)
        assertTrue("IllegalStateException" in envelope, envelope)
        assertTrue("Failed to connect to …/…:8080 while syncing Bot(…) for …" in envelope, envelope)
        assertFalse("install-id" in envelope, envelope)
        assertFalse("breadcrumbs" in envelope, envelope)
        secrets.forEach { secret -> assertFalse(secret in envelope, "\"$secret\" in $envelope") }
        // The JVM SDK would send the computer's name as server_name.
        val host = java.net.InetAddress.getLocalHost().hostName
        assertFalse("server_name" in envelope, envelope)
        assertFalse(host in envelope, "host name \"$host\" in $envelope")
    }
}

package com.codeskraps.freqdroid.core.notifications

import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.basicAuth
import io.ktor.client.request.prepareGet
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.isSuccess
import io.ktor.utils.io.readLine
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json

private val json = Json { ignoreUnknownKeys = true }

private const val RETRY_BASE_MS = 2_000L
private const val RETRY_MAX_MS  = 60_000L

/**
 * ntfy sends a `keepalive` event every 45 s by default. Twice that without a single line means
 * the connection is half-open (NAT timeout, network switch), so drop it and reconnect.
 */
internal const val NTFY_STALL_TIMEOUT_MS = 90_000L

private class NtfyStalledException : Exception("no data for ${NTFY_STALL_TIMEOUT_MS / 1000}s")

/**
 * Where to resume a subscription after a reconnect: ntfy's `since` takes a message id, or a
 * unix timestamp in seconds. Without it every message published while we were reconnecting
 * is lost. Returns [url] unchanged on the first connect.
 */
internal fun ntfyResumeUrl(url: String, lastMessageId: String?, lastEventTime: Long?): String {
    val since = lastMessageId?.takeIf { it.isNotBlank() }
        ?: lastEventTime?.takeIf { it > 0 }?.toString()
        ?: return url
    val separator = if ('?' in url) '&' else '?'
    return "$url${separator}since=$since"
}

/**
 * Streams the ntfy JSON endpoint at [url], calling [onMessage] for every
 * received "message" event. Reconnects with exponential back-off on any error,
 * stall or close, resuming from the last message so nothing is missed in between.
 * Cancels cleanly when the coroutine is cancelled.
 */
suspend fun HttpClient.streamNtfy(
    url: String,
    username: String = "",
    password: String = "",
    onMessage: (NtfyMessage) -> Unit
) {
    var retryDelayMs = RETRY_BASE_MS
    // Resume points for this subscription. Every ntfy event carries `time`; only message
    // events carry an id that `since` can resume from.
    var lastMessageId: String? = null
    var lastEventTime: Long? = null
    while (true) {
        currentCoroutineContext().ensureActive()
        val connectUrl = ntfyResumeUrl(url, lastMessageId, lastEventTime)
        Napier.d("ntfy: connecting to $connectUrl")
        var receivedAny = false
        val failed = runCatching {
            prepareGet(connectUrl) {
                // HttpTimeout plugin must be installed on the client for this to take effect.
                // The socket (idle read) timeout catches a dead TCP connection on engines that
                // honour it; the readLine watchdog below covers the rest.
                timeout { socketTimeoutMillis = NTFY_STALL_TIMEOUT_MS }
                if (username.isNotBlank() && password.isNotBlank()) basicAuth(username, password)
            }.execute { response ->
                if (!response.status.isSuccess()) {
                    Napier.e("ntfy: subscribe failed — HTTP ${response.status.value} ${response.status.description} for $url")
                    // Treat non-2xx as a failure so the retry loop backs off.
                    // Without this the loop would spin immediately on e.g. 401/403.
                    error("HTTP ${response.status.value}")
                }
                Napier.i("ntfy: connected to $url")
                val channel = response.bodyAsChannel()
                while (!channel.isClosedForRead) {
                    currentCoroutineContext().ensureActive()
                    // withTimeoutOrNull, not withTimeout: its TimeoutCancellationException is a
                    // CancellationException and would end the whole subscription.
                    var eof = false
                    val line = withTimeoutOrNull(NTFY_STALL_TIMEOUT_MS) {
                        channel.readLine().also { if (it == null) eof = true }
                    }
                    if (eof) break
                    if (line == null) throw NtfyStalledException()
                    if (line.isBlank()) continue
                    runCatching {
                        val msg = json.decodeFromString(NtfyMessage.serializer(), line)
                        // Any event (open, keepalive, message) proves the stream is healthy.
                        receivedAny = true
                        retryDelayMs = RETRY_BASE_MS
                        if (msg.time > 0) lastEventTime = msg.time
                        if (msg.event == "message") {
                            if (msg.id.isNotBlank()) lastMessageId = msg.id
                            onMessage(msg)
                        }
                    }.onFailure { if (it is CancellationException) throw it }
                }
                Napier.d("ntfy: stream closed for $url")
            }
        }.onFailure {
            if (it is CancellationException) throw it
            Napier.e("ntfy: error for $url — ${it.message}")
        }.isFailure

        // Connection dropped, stalled or failed — wait, then retry. A clean close after a
        // healthy stream reconnects at once; a server that closes straight away backs off.
        currentCoroutineContext().ensureActive()
        if (failed || !receivedAny) {
            Napier.d("ntfy: retrying in ${retryDelayMs}ms for $url")
            delay(retryDelayMs)
            retryDelayMs = (retryDelayMs * 2).coerceAtMost(RETRY_MAX_MS)
        }
    }
}

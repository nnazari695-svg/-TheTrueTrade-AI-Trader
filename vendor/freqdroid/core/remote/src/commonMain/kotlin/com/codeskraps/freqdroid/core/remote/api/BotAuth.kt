package com.codeskraps.freqdroid.core.remote.api

import com.codeskraps.freqdroid.domain.model.BotAuthException
import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.call.HttpClientCall
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.Sender
import io.ktor.client.plugins.plugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.basicAuth
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.post
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import io.ktor.util.AttributeKey
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject

/**
 * Marks a request as a FreqTrade API call for the bot at [baseUrl]. [BotAuthManager] then adds
 * `Authorization: Bearer <access>` (or Basic, for bots without `/token/login`) and handles 401s.
 *
 * Replaces the old `header("Authorization", "Basic $credentials")` line in each API method.
 */
fun HttpRequestBuilder.botAuth(baseUrl: String, username: String, password: String) {
    attributes.put(BotCredentialsKey, BotCredentials(baseUrl, username, password))
}

/** Cache key. Keyed on the values, so a changed URL or credential simply misses the cache. */
internal class BotCredentials(val baseUrl: String, val username: String, val password: String) {
    override fun equals(other: Any?): Boolean = other is BotCredentials &&
        baseUrl == other.baseUrl && username == other.username && password == other.password

    override fun hashCode(): Int = (baseUrl.hashCode() * 31 + username.hashCode()) * 31 + password.hashCode()

    // Never print the password.
    override fun toString(): String = "BotCredentials($username@$baseUrl)"
}

internal val BotCredentialsKey = AttributeKey<BotCredentials>("FreqDroidBotCredentials")
private val InstalledKey = AttributeKey<BotAuthManager>("FreqDroidBotAuthInstalled")

/**
 * Per-bot FreqTrade JWT sessions, in memory only (never persisted).
 *
 * FreqTrade (`rpc/api_server/api_auth.py`): `POST /api/v1/token/login` with Basic auth returns
 * `{access_token, refresh_token}` (15 min / 30 days); `POST /api/v1/token/refresh` with
 * `Bearer <refresh_token>` returns `{access_token}`. Every other endpoint accepts either Bearer
 * or Basic, so the password only needs to cross the network once per session.
 *
 * Flow per request: no session → log in (one login per bot even with concurrent callers) →
 * send with Bearer. On 401 → refresh → retry once; refresh fails → log in again → retry once;
 * login 401 → [BotAuthException]. Bots without the login endpoint (404/405 and similar) fall
 * back to Basic on every request, as before.
 */
internal class BotAuthManager(private val client: HttpClient) {

    private sealed interface Session {
        class Jwt(val access: String, val refresh: String) : Session
        data object Basic : Session
    }

    private class Entry {
        val mutex = Mutex()
        var session: Session? = null
    }

    private val mapLock = Mutex()
    private val entries = HashMap<BotCredentials, Entry>()

    /** Hooks into the client's send pipeline. Idempotent per client. */
    fun install(): BotAuthManager {
        val existing = client.attributes.getOrNull(InstalledKey)
        if (existing != null) return existing
        client.attributes.put(InstalledKey, this)
        client.plugin(HttpSend).intercept { request ->
            val creds = request.attributes.getOrNull(BotCredentialsKey)
            if (creds == null) execute(request) else sendAuthorized(request, creds)
        }
        return this
    }

    /** Drops the cached session so the next request logs in again (used by the connection test). */
    suspend fun forget(baseUrl: String, username: String, password: String) {
        mapLock.withLock { entries.remove(BotCredentials(baseUrl, username, password)) }
    }

    /**
     * The access token for the bot's websocket (FreqTrade accepts the JWT as `?token=`), or null
     * for bots without `/token/login`. [renew] gets a fresh one after the socket refused it.
     */
    suspend fun accessToken(baseUrl: String, username: String, password: String, renew: Boolean): String? {
        val creds = BotCredentials(baseUrl, username, password)
        val entry = entryFor(creds)
        var session = entry.current(creds)
        if (renew && session is Session.Jwt) session = entry.renew(creds, stale = session)
        return (session as? Session.Jwt)?.access
    }

    private suspend fun Sender.sendAuthorized(request: HttpRequestBuilder, creds: BotCredentials): HttpClientCall {
        val entry = entryFor(creds)
        val session = entry.current(creds)
        request.applyAuth(session, creds)
        val call = execute(request)
        if (call.response.status != HttpStatusCode.Unauthorized || session !is Session.Jwt) return call

        // Re-sending the same builder keeps the caller's execution context (cancellation).
        // FreqTrade rejects auth before running the endpoint, so a retried POST runs once.
        request.applyAuth(entry.renew(creds, stale = session), creds)
        return execute(request)
    }

    private suspend fun entryFor(creds: BotCredentials): Entry = mapLock.withLock {
        entries[creds] ?: Entry().also { created ->
            // A bot's URL is unique, so older keys for it are stale credentials.
            entries.keys.removeAll { it.baseUrl == creds.baseUrl }
            entries[creds] = created
        }
    }

    private suspend fun Entry.current(creds: BotCredentials): Session = mutex.withLock {
        session ?: login(creds).also { (s, cacheable) -> if (cacheable) session = s }.first
    }

    /** Called after a 401 on [stale]. Concurrent callers share whichever refresh/login wins. */
    private suspend fun Entry.renew(creds: BotCredentials, stale: Session.Jwt): Session = mutex.withLock {
        session?.let { if (it !== stale) return@withLock it }
        val access = refresh(creds, stale.refresh)
        if (access != null) {
            return@withLock Session.Jwt(access, stale.refresh).also { session = it }
        }
        session = null
        login(creds).also { (s, cacheable) -> if (cacheable) session = s }.first
    }

    /** Returns the session and whether it may be cached. */
    private suspend fun login(creds: BotCredentials): Pair<Session, Boolean> {
        val response = client.post("${creds.baseUrl}/api/v1/token/login") {
            basicAuth(creds.username, creds.password)
        }
        if (response.status == HttpStatusCode.Unauthorized) {
            throw BotAuthException("Unauthorized: check credentials")
        }
        if (response.status.isSuccess()) {
            val tokens = response.parseTokens()
            val access = tokens["access_token"]
            val refresh = tokens["refresh_token"]
            if (access != null && refresh != null) return Session.Jwt(access, refresh) to true
        }
        // No usable login endpoint (very old FreqTrade, or a proxy that only forwards some paths):
        // keep using Basic. A 5xx may be transient, so don't remember that answer.
        Napier.w("FreqTrade token login unavailable (HTTP ${response.status.value}), using Basic auth")
        return Session.Basic to (response.status.value < 500)
    }

    /** New access token, or null when the refresh token is rejected or the call fails. */
    private suspend fun refresh(creds: BotCredentials, refreshToken: String): String? {
        val response = client.post("${creds.baseUrl}/api/v1/token/refresh") {
            bearerAuth(refreshToken)
        }
        if (!response.status.isSuccess()) return null
        return response.parseTokens()["access_token"]
    }

    private suspend fun HttpResponse.parseTokens(): Map<String, String> {
        val text = bodyAsText()
        return try {
            Json.parseToJsonElement(text).jsonObject.mapNotNull { (key, value) ->
                (value as? JsonPrimitive)?.contentOrNull?.let { key to it }
            }.toMap()
        } catch (_: Exception) {
            // Not JSON (e.g. an HTML page from a reverse proxy): treat as "no tokens".
            emptyMap()
        }
    }

    private fun HttpRequestBuilder.applyAuth(session: Session, creds: BotCredentials) {
        headers.remove(HttpHeaders.Authorization)
        when (session) {
            is Session.Jwt -> bearerAuth(session.access)
            Session.Basic -> basicAuth(creds.username, creds.password)
        }
    }
}

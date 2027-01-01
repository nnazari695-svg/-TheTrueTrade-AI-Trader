package com.codeskraps.freqdroid.core.remote.api

import io.ktor.client.HttpClientConfig
import io.ktor.client.plugins.HttpResponseValidator

/**
 * Whether [cause] is the platform's "the request failed" thrown as something other than an
 * [Exception]. Only the browser does that: Ktor's fetch engine throws a plain [Error] for a bot
 * that can't be reached, which every `catch (e: Exception)` misses.
 */
internal expect fun isFetchFailure(cause: Throwable): Boolean

/**
 * Turns a failed fetch in the browser into a [BotConnectionException], as a failed request is an
 * exception on Android and iOS. Uncaught, it ended the SyncEngine worker that made the request,
 * and that bot wasn't fetched again until the page was reloaded.
 */
internal fun HttpClientConfig<*>.reportFetchFailures() {
    HttpResponseValidator {
        handleResponseExceptionWithRequest { cause, _ ->
            if (isFetchFailure(cause)) throw BotConnectionException(FETCH_FAILED_MESSAGE, cause)
        }
    }
}

/** The browser doesn't say which it was: the bot is down, the URL is wrong or CORS refused it. */
internal const val FETCH_FAILED_MESSAGE =
    "Could not connect — check the bot is running, its URL and its CORS settings"

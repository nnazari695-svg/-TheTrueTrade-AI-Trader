package com.codeskraps.freqdroid.core.remote.api

import io.ktor.client.HttpClient
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse

/** With the browser's real fetch, so a Ktor update that changes what it throws shows here. */
class FetchFailureTest {

    // The browser refuses this port itself, so nothing is contacted.
    private val unreachable = "http://127.0.0.1:9"

    @Test
    fun aBotThatCannotBeReachedIsAConnectionException() = runTest {
        val api = FreqTradeApi(HttpClient { reportFetchFailures() })
        val error = assertFailsWith<BotConnectionException> { api.getHealth(unreachable, "u", "p") }
        assertEquals(FETCH_FAILED_MESSAGE, error.message)
    }

    @Test
    fun otherErrorsAreLeftAlone() {
        assertFalse(isFetchFailure(Error("a bug")))
        assertFalse(isFetchFailure(IllegalStateException("an exception already")))
    }
}

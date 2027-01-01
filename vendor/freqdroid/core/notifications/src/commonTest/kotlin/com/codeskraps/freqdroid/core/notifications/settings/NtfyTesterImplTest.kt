package com.codeskraps.freqdroid.core.notifications.settings

import com.codeskraps.freqdroid.domain.ntfy.NtfyTestResult
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class NtfyTesterImplTest {

    @Test
    fun postsToTheTestTopicWithBasicAuth() = runTest {
        var url: String? = null
        var auth: String? = null
        val tester = NtfyTesterImpl(HttpClient(MockEngine { request ->
            url = request.url.toString()
            auth = request.headers[HttpHeaders.Authorization]
            respond("{}", HttpStatusCode.OK)
        }))

        assertEquals(NtfyTestResult.Sent, tester.sendTest("https://ntfy.example/", "me", "pw"))
        assertEquals("https://ntfy.example/freqdroid-test", url)
        assertEquals("Basic bWU6cHc=", auth)
    }

    @Test
    fun noLoginSendsNoAuth() = runTest {
        var auth: String? = "unset"
        val tester = NtfyTesterImpl(HttpClient(MockEngine { request ->
            auth = request.headers[HttpHeaders.Authorization]
            respond("{}", HttpStatusCode.OK)
        }))

        tester.sendTest("https://ntfy.example", "", "")

        assertNull(auth)
    }

    @Test
    fun rateLimitedCountsAsSent() = runTest {
        val tester = NtfyTesterImpl(HttpClient(MockEngine { respondError(HttpStatusCode.TooManyRequests) }))
        assertEquals(NtfyTestResult.Sent, tester.sendTest("https://ntfy.example", "", ""))
    }

    @Test
    fun aRejectionKeepsTheStatus() = runTest {
        val tester = NtfyTesterImpl(HttpClient(MockEngine { respondError(HttpStatusCode.Unauthorized) }))
        assertEquals(NtfyTestResult.Rejected(401, "Unauthorized"), tester.sendTest("https://ntfy.example", "me", "bad"))
    }

    @Test
    fun anUnreachableServerIsAFailure() = runTest {
        val tester = NtfyTesterImpl(HttpClient(MockEngine { error("no route") }))
        assertIs<NtfyTestResult.Failed>(tester.sendTest("https://ntfy.example", "", ""))
    }
}

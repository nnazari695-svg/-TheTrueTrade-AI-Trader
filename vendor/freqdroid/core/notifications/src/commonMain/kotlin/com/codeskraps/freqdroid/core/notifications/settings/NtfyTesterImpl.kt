package com.codeskraps.freqdroid.core.notifications.settings

import com.codeskraps.freqdroid.domain.ntfy.NtfyTestResult
import com.codeskraps.freqdroid.domain.ntfy.NtfyTester
import io.ktor.client.HttpClient
import io.ktor.client.request.basicAuth
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlin.coroutines.cancellation.CancellationException

/** [NtfyTester] over the ntfy `HttpClient` (`ntfyHttpClient`). */
class NtfyTesterImpl(private val httpClient: HttpClient) : NtfyTester {

    override suspend fun sendTest(serverUrl: String, username: String, password: String): NtfyTestResult =
        try {
            val response = httpClient.post("${serverUrl.trimEnd('/')}/freqdroid-test") {
                contentType(ContentType.Text.Plain)
                setBody("FreqDroid test notification")
                if (username.isNotBlank() && password.isNotBlank()) basicAuth(username, password)
            }
            val status = response.status
            // 429: rate-limited by ntfy, so the server is reachable and the login works.
            if (status.value in 200..299 || status.value == 429) NtfyTestResult.Sent
            else NtfyTestResult.Rejected(status.value, status.description)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            NtfyTestResult.Failed(e.message)
        }
}

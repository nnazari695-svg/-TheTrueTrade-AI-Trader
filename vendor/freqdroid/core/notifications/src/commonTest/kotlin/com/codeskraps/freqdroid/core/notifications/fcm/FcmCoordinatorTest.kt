package com.codeskraps.freqdroid.core.notifications.fcm

import com.codeskraps.freqdroid.domain.ntfy.FcmRegistrationState
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.domain.ntfy.NtfySettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FcmCoordinatorTest {

    private class FakeKeyStore : PushKeyStore {
        override fun publicKeyBase64() = "cHVibGljLWtleQ=="
        override fun openSealedBox(ciphertext: ByteArray): ByteArray? = null
        override var deviceToken: String? = null
        override var manageSecret: String? = null
        override var lastRegisteredFcmToken: String? = null
    }

    private class FakeTokenSource(var token: String) : PushTokenSource {
        override val platform = "ios"
        override suspend fun fetchToken() = token
        override fun onUnregistered() {}
    }

    private class FakeSettings(mode: NtfyDeliveryMode) : NtfySettings {
        override val ntfyEnabled = MutableStateFlow(true)
        override val ntfyUrl = MutableStateFlow("")
        override val ntfyUsername = MutableStateFlow("")
        override val ntfyPassword = MutableStateFlow("")
        override val ntfyDeliveryMode = MutableStateFlow(mode)
        override val ntfyPollIntervalMinutes = MutableStateFlow(60)
        override val groupAllBots = MutableStateFlow(false)
    }

    /** Answers every request with [status] and [body], and records it. */
    private class Relay(status: HttpStatusCode = HttpStatusCode.OK, body: String = """{"status":"ok"}""") {
        val requests = mutableListOf<HttpRequestData>()
        val client = HttpClient(MockEngine { request ->
            requests += request
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        })
    }

    private val keyStore = FakeKeyStore()
    private val tokens = FakeTokenSource("apns-1")

    private fun registrar(relay: Relay) =
        FcmRegistrar(keyStore, FcmRelayClient(relay.client, "https://relay.test"), tokens)

    private fun registered() = keyStore.apply {
        deviceToken = "dev-token"; manageSecret = "secret"; lastRegisteredFcmToken = "apns-1"
    }

    /**
     * Starts the coordinator as the app does at launch. Unconfined, so whatever it launches runs
     * at once, up to the relay request; then gives a request it sent time to come back.
     */
    private suspend fun TestScope.launchApp(registrar: FcmRegistrar, settings: NtfySettings) {
        val eager = CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler))
        FcmCoordinator(registrar, settings, eager)
        withContext(Dispatchers.Default) { delay(200) }
    }

    /** Waits in real time: the relay client runs its requests on its own dispatcher. */
    private suspend fun awaitUntil(condition: () -> Boolean) = withContext(Dispatchers.Default) {
        withTimeout(5_000) { while (!condition()) delay(10) }
    }

    @Test
    fun pushModeWithoutARegistrationDoesNotRegisterAtLaunch() = runTest {
        val relay = Relay()
        val registrar = registrar(relay)

        launchApp(registrar, FakeSettings(NtfyDeliveryMode.FCM_RELAY))

        assertTrue(relay.requests.isEmpty())
        assertNull(keyStore.deviceToken)
        assertEquals(FcmRegistrationState.Idle, registrar.state.value)
    }

    @Test
    fun unregisterStaysOffAfterARestartInPushMode() = runTest {
        registered()
        val relay = Relay()
        registrar(relay).unregister()
        assertEquals(HttpMethod.Delete, relay.requests.single().method)

        // The next launch, with the mode still on push.
        val registrar = registrar(relay)
        launchApp(registrar, FakeSettings(NtfyDeliveryMode.FCM_RELAY))

        assertEquals(1, relay.requests.size)
        assertNull(keyStore.deviceToken)
        assertEquals(FcmRegistrationState.Idle, registrar.state.value)
    }

    @Test
    fun aRegisteredDeviceSendsItsRotatedTokenAtLaunch() = runTest {
        registered()
        tokens.token = "apns-2"
        val relay = Relay()
        val registrar = registrar(relay)

        launchApp(registrar, FakeSettings(NtfyDeliveryMode.FCM_RELAY))
        awaitUntil { registrar.state.value is FcmRegistrationState.Registered }

        val request = relay.requests.single()
        assertEquals(HttpMethod.Put, request.method)
        assertEquals("dev-token", keyStore.deviceToken)
        assertEquals("apns-2", keyStore.lastRegisteredFcmToken)
    }

    @Test
    fun anotherModeRemovesTheRegistration() = runTest {
        registered()
        val relay = Relay()
        val registrar = registrar(relay)

        launchApp(registrar, FakeSettings(NtfyDeliveryMode.WORK_MANAGER))
        awaitUntil { keyStore.deviceToken == null }

        assertEquals(HttpMethod.Delete, relay.requests.single().method)
    }
}

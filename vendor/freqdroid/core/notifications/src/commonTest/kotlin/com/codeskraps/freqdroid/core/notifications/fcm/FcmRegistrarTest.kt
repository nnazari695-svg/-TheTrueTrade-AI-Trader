package com.codeskraps.freqdroid.core.notifications.fcm

import com.codeskraps.freqdroid.domain.ntfy.FcmRegistrationState
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FcmRegistrarTest {

    private class FakeKeyStore : PushKeyStore {
        var publicKey: String? = "cHVibGljLWtleQ=="
        var opened: ByteArray? = null
        override fun publicKeyBase64() = publicKey
        override fun openSealedBox(ciphertext: ByteArray) = opened
        override var deviceToken: String? = null
        override var manageSecret: String? = null
        override var lastRegisteredFcmToken: String? = null
    }

    private class FakeTokenSource(var token: String?, override val platform: String) : PushTokenSource {
        var unregistered = false
        override suspend fun fetchToken() = token
        override fun onUnregistered() {
            unregistered = true
        }
    }

    private class Relay(vararg responses: Pair<HttpStatusCode, String>) {
        val requests = mutableListOf<HttpRequestData>()
        private val queue = ArrayDeque(responses.toList())
        val client = HttpClient(MockEngine { request -> handle(request) })

        private fun MockRequestHandleScope.handle(request: HttpRequestData): HttpResponseData {
            requests += request
            val (status, body) = queue.removeFirst()
            return respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }

        fun body(index: Int) =
            Json.parseToJsonElement((requests[index].body as TextContent).text).jsonObject
    }

    private fun registrar(keyStore: PushKeyStore, relay: Relay, tokens: PushTokenSource) =
        FcmRegistrar(keyStore, FcmRelayClient(relay.client, "https://relay.test"), tokens)

    private val registered = HttpStatusCode.OK to """{"deviceToken":"dev-token","manageSecret":"secret"}"""

    @Test
    fun registersWithThePlatformAndKeyOfTheDevice() = runTest {
        val keyStore = FakeKeyStore()
        val relay = Relay(registered)
        val registrar = registrar(keyStore, relay, FakeTokenSource("apns-hex", "ios-sandbox"))

        assertEquals("dev-token", registrar.ensureRegistered())

        val request = relay.requests.single()
        assertEquals(HttpMethod.Post, request.method)
        assertEquals("https://relay.test/v1/register", request.url.toString())
        val body = relay.body(0)
        assertEquals("apns-hex", body["fcmToken"]!!.jsonPrimitive.content)
        assertEquals("ios-sandbox", body["platform"]!!.jsonPrimitive.content)
        assertEquals("cHVibGljLWtleQ==", body["pubkey"]!!.jsonPrimitive.content)
        assertEquals("dev-token", keyStore.deviceToken)
        assertEquals("secret", keyStore.manageSecret)
        assertEquals("apns-hex", keyStore.lastRegisteredFcmToken)
        assertEquals(FcmRegistrationState.Registered("dev-token"), registrar.state.value)
    }

    @Test
    fun sameTokenAgainDoesNotCallTheRelay() = runTest {
        val keyStore = FakeKeyStore().apply {
            deviceToken = "dev-token"; manageSecret = "secret"; lastRegisteredFcmToken = "apns-hex"
        }
        val relay = Relay()
        assertEquals("dev-token", registrar(keyStore, relay, FakeTokenSource("apns-hex", "ios")).ensureRegistered())
        assertTrue(relay.requests.isEmpty())
    }

    @Test
    fun rotatedTokenKeepsTheDeviceTokenAndSendsThePlatform() = runTest {
        val keyStore = FakeKeyStore().apply {
            deviceToken = "dev-token"; manageSecret = "secret"; lastRegisteredFcmToken = "sandbox-hex"
        }
        val relay = Relay(HttpStatusCode.OK to """{"status":"ok"}""")

        val result = registrar(keyStore, relay, FakeTokenSource("production-hex", "ios")).ensureRegistered()

        assertEquals("dev-token", result)
        val request = relay.requests.single()
        assertEquals(HttpMethod.Put, request.method)
        assertEquals("https://relay.test/v1/register/dev-token", request.url.toString())
        assertEquals("Bearer secret", request.headers[HttpHeaders.Authorization])
        assertEquals("production-hex", relay.body(0)["fcmToken"]!!.jsonPrimitive.content)
        assertEquals("ios", relay.body(0)["platform"]!!.jsonPrimitive.content)
        assertEquals("production-hex", keyStore.lastRegisteredFcmToken)
    }

    @Test
    fun relayThatForgotTheDeviceGetsAFreshRegistration() = runTest {
        val keyStore = FakeKeyStore().apply {
            deviceToken = "old-token"; manageSecret = "old-secret"; lastRegisteredFcmToken = "old-hex"
        }
        val relay = Relay(HttpStatusCode.NotFound to "{}", registered)

        assertEquals("dev-token", registrar(keyStore, relay, FakeTokenSource("new-hex", "ios")).ensureRegistered())
        assertEquals(listOf(HttpMethod.Put, HttpMethod.Post), relay.requests.map { it.method })
        assertEquals("secret", keyStore.manageSecret)
    }

    @Test
    fun failedUpdateKeepsTheWebhookUrl() = runTest {
        val keyStore = FakeKeyStore().apply {
            deviceToken = "dev-token"; manageSecret = "secret"; lastRegisteredFcmToken = "old-hex"
        }
        val relay = Relay(HttpStatusCode.ServiceUnavailable to "{}")
        val registrar = registrar(keyStore, relay, FakeTokenSource("new-hex", "ios"))

        assertNull(registrar.ensureRegistered())
        assertEquals("dev-token", keyStore.deviceToken)
        assertEquals("old-hex", keyStore.lastRegisteredFcmToken)
        assertIs<FcmRegistrationState.Failed>(registrar.state.value)
    }

    @Test
    fun noPushTokenOrNoKeyFailsWithoutRegistering() = runTest {
        val relay = Relay()
        val noToken = registrar(FakeKeyStore(), relay, FakeTokenSource(null, "ios"))
        assertNull(noToken.ensureRegistered())
        assertIs<FcmRegistrationState.Failed>(noToken.state.value)

        val noKey = registrar(FakeKeyStore().apply { publicKey = null }, relay, FakeTokenSource("hex", "ios"))
        assertNull(noKey.ensureRegistered())
        assertIs<FcmRegistrationState.Failed>(noKey.state.value)
        assertTrue(relay.requests.isEmpty())
    }

    @Test
    fun legacyDeviceClaimsItsSecretWithTheKeyStore() = runTest {
        val keyStore = FakeKeyStore().apply {
            deviceToken = "dev-token"; lastRegisteredFcmToken = "same"
            opened = "claimed-secret".encodeToByteArray()
        }
        val sealed = Base64.encode("sealed".encodeToByteArray())
        val relay = Relay(HttpStatusCode.OK to """{"sealedManageSecret":"$sealed"}""")

        registrar(keyStore, relay, FakeTokenSource("same", "android")).ensureRegistered()

        assertEquals("https://relay.test/v1/register/dev-token/claim", relay.requests.single().url.toString())
        assertEquals("claimed-secret", keyStore.manageSecret)
    }

    @Test
    fun unregisterDeletesWithTheSecretAndForgetsEverything() = runTest {
        val keyStore = FakeKeyStore().apply {
            deviceToken = "dev-token"; manageSecret = "secret"; lastRegisteredFcmToken = "hex"
        }
        val tokens = FakeTokenSource("hex", "ios")
        val relay = Relay(HttpStatusCode.OK to """{"status":"ok"}""")

        assertTrue(registrar(keyStore, relay, tokens).unregister())

        val request = relay.requests.single()
        assertEquals(HttpMethod.Delete, request.method)
        assertEquals("Bearer secret", request.headers[HttpHeaders.Authorization])
        assertNull(keyStore.deviceToken)
        assertNull(keyStore.manageSecret)
        assertNull(keyStore.lastRegisteredFcmToken)
        assertTrue(tokens.unregistered)
    }

    @Test
    fun verifyClearsADeviceTheRelayNoLongerKnows() = runTest {
        val keyStore = FakeKeyStore().apply { deviceToken = "dev-token"; manageSecret = "secret" }
        val relay = Relay(HttpStatusCode.NotFound to "{}")
        val registrar = registrar(keyStore, relay, FakeTokenSource("hex", "ios"))

        registrar.verifyRegistered()

        assertNull(keyStore.deviceToken)
        assertEquals(FcmRegistrationState.Idle, registrar.state.value)
    }
}

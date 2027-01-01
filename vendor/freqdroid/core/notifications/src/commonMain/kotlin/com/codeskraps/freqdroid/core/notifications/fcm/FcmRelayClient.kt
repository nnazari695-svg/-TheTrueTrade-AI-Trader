package com.codeskraps.freqdroid.core.notifications.fcm

import io.github.aakira.napier.Napier
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.delete
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * HTTP client for the FreqDroid push relay (push.freqdroid.com).
 *
 * Every call is forced onto [relayDispatcher] (IO on Android and iOS) so that Ktor's OkHttp
 * cleanup handler (which synchronously closes the response body — and thus reads from the
 * socket — if the user job is cancelled) never runs on the main thread.
 */
class FcmRelayClient(
    private val httpClient: HttpClient,
    private val baseUrl: String = DEFAULT_BASE_URL,
) {

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class RegisterRequest(
        val fcmToken: String,
        val platform: String,
        val pubkey: String,
    )

    @Serializable
    private data class RegisterResponse(val deviceToken: String, val manageSecret: String? = null)

    // platform: iPhones move between the APNs environments (development vs TestFlight build).
    @Serializable
    private data class UpdateRequest(val fcmToken: String, val platform: String)

    @Serializable
    private data class ClaimResponse(val sealedManageSecret: String)

    /**
     * [manageSecret] authorises updating and deleting [deviceToken]; the device token
     * alone does not (it ends up in bot configs and logs). Null only from a relay
     * older than the secret.
     */
    data class Registration(val deviceToken: String, val manageSecret: String?)

    /**
     * Register a push token (FCM's or APNs's) + X25519 public key with the relay.
     * [platform] is [PushTokenSource.platform].
     * @return the server-issued device token and manage secret, or null on failure.
     */
    suspend fun register(
        fcmToken: String,
        pubkeyBase64: String,
        platform: String,
    ): Registration? = withContext(relayDispatcher) {
        orNullOnError {
            val response = httpClient.post("$baseUrl/v1/register") {
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(
                    RegisterRequest.serializer(),
                    RegisterRequest(fcmToken, platform, pubkeyBase64),
                ))
            }
            if (response.status != HttpStatusCode.OK) return@orNullOnError null
            val body = json.decodeFromString(RegisterResponse.serializer(), response.bodyAsText())
            Registration(body.deviceToken, body.manageSecret)
        }
    }

    /**
     * Point [deviceToken] at a rotated [fcmToken], keeping the webhook URL the user
     * pasted into their bot configs.
     */
    suspend fun updateFcmToken(
        deviceToken: String,
        manageSecret: String,
        fcmToken: String,
        platform: String,
    ): UpdateResult = withContext(relayDispatcher) {
        orNullOnError {
            val response = httpClient.put("$baseUrl/v1/register/$deviceToken") {
                bearerAuth(manageSecret)
                contentType(ContentType.Application.Json)
                setBody(json.encodeToString(UpdateRequest.serializer(), UpdateRequest(fcmToken, platform)))
            }
            when (response.status.value) {
                in 200..299 -> UpdateResult.Updated
                404 -> UpdateResult.NotRegistered
                else -> UpdateResult.Failed
            }
        } ?: UpdateResult.Failed
    }

    /**
     * Ask the relay for a manage secret for a device registered before secrets
     * existed. The relay seals it to the device's public key.
     */
    suspend fun claim(deviceToken: String): ClaimResult = withContext(relayDispatcher) {
        orNullOnError {
            val response = httpClient.post("$baseUrl/v1/register/$deviceToken/claim")
            when (response.status.value) {
                in 200..299 -> ClaimResult.Claimed(
                    json.decodeFromString(ClaimResponse.serializer(), response.bodyAsText()).sealedManageSecret
                )
                404, 409 -> ClaimResult.Unavailable
                else -> ClaimResult.Failed
            }
        } ?: ClaimResult.Failed
    }

    /** [manageSecret] is null for devices registered before secrets existed. */
    suspend fun unregister(deviceToken: String, manageSecret: String?): Boolean = withContext(relayDispatcher) {
        orNullOnError {
            httpClient.delete("$baseUrl/v1/register/$deviceToken") {
                manageSecret?.let { bearerAuth(it) }
            }.status.value in 200..299
        } ?: false
    }

    /**
     * Ask the relay whether [deviceToken] is still on file. Network/server errors
     * return [VerifyResult.Unknown] so callers can fall back to the cached state
     * rather than wrongly clearing it.
     */
    suspend fun verify(deviceToken: String): VerifyResult = withContext(relayDispatcher) {
        orNullOnError {
            val response = httpClient.get("$baseUrl/v1/register/$deviceToken")
            when (response.status.value) {
                in 200..299 -> VerifyResult.Registered
                404 -> VerifyResult.NotRegistered
                else -> VerifyResult.Unknown
            }
        } ?: VerifyResult.Unknown
    }

    /**
     * Network, TLS and parse failures become null instead of propagating: callers
     * run in app-lifetime scopes with no exception handler, where an uncaught
     * IOException would kill the process (e.g. launching offline in FCM mode).
     */
    private inline fun <T> orNullOnError(block: () -> T?): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        // Type only: Ktor messages can embed the request URL, which holds the device token.
        Napier.w("FcmRelayClient: relay request failed (${e::class.simpleName})")
        null
    }

    enum class VerifyResult { Registered, NotRegistered, Unknown }

    /** [NotRegistered]: the relay no longer knows the device; register afresh. */
    enum class UpdateResult { Updated, NotRegistered, Failed }

    sealed interface ClaimResult {
        /** Base64 sealed box holding the secret; open it with the device keypair. */
        data class Claimed(val sealedSecret: String) : ClaimResult
        /** Unknown device, already claimed, or a relay without claim: no secret to get. */
        data object Unavailable : ClaimResult
        data object Failed : ClaimResult
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://push.freqdroid.com"
    }
}

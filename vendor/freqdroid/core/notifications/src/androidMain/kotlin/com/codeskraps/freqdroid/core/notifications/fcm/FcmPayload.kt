package com.codeskraps.freqdroid.core.notifications.fcm

import com.codeskraps.freqdroid.core.notifications.stripMarkdown
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive

private const val DEFAULT_TITLE = "FreqDroid"

private val payloadJson = Json { ignoreUnknownKeys = true; isLenient = true }

data class FcmParsedPayload(
    val title: String,
    /** For the system notification: [message] with `*bold*` and `` `code` `` stripped. */
    val body: String,
    /** As the webhook sent it, markers kept, for the inbox (which draws them). */
    val message: String = body,
    /** Empty when the webhook payload doesn't carry a bot identifier. */
    val botName: String,
    /** The template's literal `type`, e.g. "liquidation_warning"; null when absent. */
    val type: String? = null,
)

/**
 * Best-effort parse of a decrypted FCM payload (raw bytes from the FreqTrade webhook).
 * Mirrors the ntfy subscriber's title/body resolution so FCM and ntfy notifications
 * render identically given the same FreqTrade webhook templates.
 *
 *  - title: explicit `title` field → `bot_name` (matches ntfy's bot-name fallback) →
 *    `type` → "FreqDroid"
 *  - message: `message` → `status` → raw text, as sent (the inbox draws `*bold*` and `` `code` ``)
 *  - body: message with that markdown stripped, for the system notification
 */
fun parseFcmPayload(plaintext: ByteArray): FcmParsedPayload {
    val text = plaintext.decodeToString().trim()
    if (text.startsWith("{")) {
        runCatching {
            val obj = payloadJson.parseToJsonElement(text) as? JsonObject
            if (obj != null) {
                val explicitTitle = obj["title"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                val botName = obj["bot_name"]?.jsonPrimitive?.contentOrNull
                    ?: obj["name"]?.jsonPrimitive?.contentOrNull
                    ?: ""
                val type = obj["type"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
                val title = explicitTitle
                    ?: botName.takeIf { it.isNotBlank() }
                    ?: type
                    ?: DEFAULT_TITLE
                val rawBody = obj["message"]?.jsonPrimitive?.contentOrNull
                    ?: obj["status"]?.jsonPrimitive?.contentOrNull
                    ?: text
                return FcmParsedPayload(
                    title = title,
                    body = stripMarkdown(rawBody),
                    message = rawBody,
                    botName = botName,
                    type = type,
                )
            }
        }
    }
    return FcmParsedPayload(title = DEFAULT_TITLE, body = stripMarkdown(text), message = text, botName = "")
}

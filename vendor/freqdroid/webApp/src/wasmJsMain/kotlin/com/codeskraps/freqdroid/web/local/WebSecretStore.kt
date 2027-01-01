package com.codeskraps.freqdroid.web.local

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.js.JsAny

/** Encrypts and decrypts one secret under its name; [WebCryptoCipher] in the browser. */
interface SecretCipher {
    suspend fun encrypt(name: String, plain: String): String
    suspend fun decrypt(name: String, sealed: String): String?
}

/** AES-GCM with the browser's non-extractable key ([secretsKey]). */
class WebCryptoCipher private constructor(private val key: JsAny) : SecretCipher {
    override suspend fun encrypt(name: String, plain: String): String =
        encryptSecret(key, name, plain).await<kotlin.js.JsString>().toString()

    override suspend fun decrypt(name: String, sealed: String): String? =
        decryptSecret(key, name, sealed).await<kotlin.js.JsString?>()?.toString()

    companion object {
        /** The browser's key, or null where IndexedDB or WebCrypto isn't available (some private windows). */
        suspend fun create(): WebCryptoCipher? = try {
            WebCryptoCipher(secretsKey().await())
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            null
        }
    }
}

/**
 * The web app's passwords: kept in memory while the page is open, and encrypted into
 * [storage] (localStorage) under `freqdroid.secret.<name>` so they come back after a reload.
 *
 * Reads are synchronous (the stores above it are), so [load] decrypts everything once before
 * the app starts, and each write is encrypted in the background, one at a time in order.
 * Without a [cipher] (no IndexedDB or WebCrypto) secrets stay in memory only, as before.
 */
class WebSecretStore(
    private val storage: KeyValueStorage,
    private val cipher: SecretCipher?,
    private val scope: CoroutineScope
) {
    private val secrets = mutableMapOf<String, String>()
    private val writes = Mutex()

    /** Decrypts what was stored; one that doesn't decrypt is dropped (its key is gone). */
    suspend fun load() {
        val cipher = cipher ?: return
        storage.keys().filter { it.startsWith(PREFIX) }.forEach { storageKey ->
            val name = storageKey.removePrefix(PREFIX)
            val sealed = storage.get(storageKey) ?: return@forEach
            val plain = cipher.decrypt(name, sealed)
            if (plain != null) secrets[name] = plain else storage.remove(storageKey)
        }
    }

    fun get(name: String): String? = secrets[name]

    /** Stores [value]; an empty one deletes the secret. */
    fun put(name: String, value: String) {
        if (value.isEmpty()) secrets.remove(name) else secrets[name] = value
        val cipher = cipher ?: return
        scope.launch {
            writes.withLock {
                if (value.isEmpty()) storage.remove(PREFIX + name)
                else storage.set(PREFIX + name, cipher.encrypt(name, value))
            }
        }
    }

    fun remove(name: String) = put(name, "")

    companion object {
        const val PREFIX = "freqdroid.secret."
    }
}

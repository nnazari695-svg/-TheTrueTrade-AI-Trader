package com.codeskraps.freqdroid.core.local.secure

import com.codeskraps.freqdroid.core.local.DesktopPaths
import io.github.aakira.napier.Napier
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.attribute.PosixFilePermissions
import java.util.Base64
import java.util.Properties
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * AES-256-GCM, as on Android: the key in the OS keychain ([DesktopKeySource]), the ciphertext in
 * `secrets.properties` in [DesktopPaths.appDataDir] as `v1:<iv>:<ciphertext+tag>`, readable by
 * the user only.
 *
 * A key that's gone (another computer, the keychain entry deleted) reads the entries as
 * [SecretRead.Unreadable], and those bots ask for the password again; the next [write] makes a
 * new key and drops what the old one sealed.
 * Decrypted values are cached, because bots are read on every sync loop.
 */
class DesktopSecureStore(
    private val keySource: DesktopKeySource = DesktopKeySource.system(),
    private val file: File = File(DesktopPaths.appDataDir, "secrets.properties"),
) : SecureStore {

    private val cache = ConcurrentHashMap<String, String>()
    private val lock = Any()
    private var key: SecretKey? = null

    override fun read(key: String): SecretRead = synchronized(lock) {
        cache[key]?.let { return SecretRead.Value(it) }
        val entries = load()
        val stored = entries.getProperty(key) ?: return SecretRead.Missing
        val secretKey = try {
            loadKey()
        } catch (e: Exception) {
            Napier.w("Secure store: the keychain can't be read", e)
            return SecretRead.Unreadable // keychain locked or busy: keep the entries
        } ?: return SecretRead.Unreadable
        // No key: the entries stay. java-keyring reports a missing entry and a keychain it can't
        // read now the same way, so they're only replaced when a new key is made (write).
        try {
            decrypt(secretKey, stored).also { cache[key] = it }.let(SecretRead::Value)
        } catch (_: AEADBadTagException) {
            // Encrypted under another key: it will never open.
            entries.remove(key)
            save(entries)
            SecretRead.Unreadable
        } catch (_: IllegalArgumentException) {
            entries.remove(key)
            save(entries)
            SecretRead.Unreadable
        }
    }

    override fun write(key: String, value: String): Unit = synchronized(lock) {
        // The key first: a new one clears the file, and entries read before would come back.
        val encrypted = encrypt(loadOrCreateKey(), value)
        val entries = load()
        entries.setProperty(key, encrypted)
        save(entries)
        cache[key] = value
    }

    override fun delete(key: String): Unit = synchronized(lock) {
        cache.remove(key)
        val entries = load()
        if (entries.remove(key) != null) save(entries)
    }

    private fun loadKey(): SecretKey? =
        key ?: keySource.read()?.let { SecretKeySpec(Base64.getDecoder().decode(it), "AES") }?.also { key = it }

    private fun loadOrCreateKey(): SecretKey = loadKey() ?: run {
        val created = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        keySource.write(Base64.getEncoder().encodeToString(created.encoded))
        // Entries under an older key could never be opened again.
        save(Properties())
        cache.clear()
        created.also { key = it }
    }

    private fun encrypt(secretKey: SecretKey, value: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey) // a random 12-byte IV
        val ciphertext = cipher.doFinal(value.encodeToByteArray())
        return "$FORMAT_V1:${b64(cipher.iv)}:${b64(ciphertext)}"
    }

    private fun decrypt(secretKey: SecretKey, stored: String): String {
        val parts = stored.split(':')
        require(parts.size == 3 && parts[0] == FORMAT_V1) { "Unknown secret format" }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(TAG_BITS, unb64(parts[1])))
        return cipher.doFinal(unb64(parts[2])).decodeToString()
    }

    private fun load(): Properties = Properties().apply {
        if (file.exists()) file.inputStream().use(::load)
    }

    /** Written to a temporary file first, so a crash never leaves half a file. */
    private fun save(entries: Properties) {
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, "${file.name}.tmp")
        tmp.delete()
        tmp.createNewFile()
        ownerOnly(tmp)
        tmp.outputStream().use { entries.store(it, null) }
        Files.move(tmp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
        const val FORMAT_V1 = "v1"

        fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
        fun unb64(text: String): ByteArray = Base64.getDecoder().decode(text)
    }
}

/** rw------- where the file system has POSIX permissions (macOS, Linux); Windows' user profile is private already. */
internal fun ownerOnly(file: File) {
    runCatching { Files.setPosixFilePermissions(file.toPath(), PosixFilePermissions.fromString("rw-------")) }
}

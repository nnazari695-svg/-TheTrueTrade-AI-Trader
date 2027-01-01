package com.codeskraps.freqdroid.core.local.secure

import com.codeskraps.freqdroid.core.local.DesktopPaths
import com.github.javakeyring.Keyring
import com.github.javakeyring.PasswordAccessException
import io.github.aakira.napier.Napier
import java.io.File

/** Where [DesktopSecureStore]'s key is kept, base64. */
interface DesktopKeySource {
    /** The key, or null when there's none yet. Throws when the store can't be read now. */
    fun read(): String?
    fun write(key: String)

    /** False when the key is in a file because the system has no keychain (Settings says so). */
    val isKeychain: Boolean

    companion object {
        /**
         * The OS keychain: macOS Keychain, Windows Credential Manager, or the Secret Service
         * (GNOME Keyring, KWallet) on Linux. Without one (a minimal Linux desktop, no D-Bus), a
         * file readable only by the user, next to the secrets: that keeps passwords out of the
         * database and its backups, though not from someone who can read the user's files.
         */
        fun system(): DesktopKeySource {
            val keychain = runCatching { KeychainKeySource(Keyring.create()) }
                .onFailure { Napier.w("No keychain on this system; the secrets key is kept in a file", it) }
                .getOrNull()
            // A keychain that's there but fails at first use (Linux without an unlocked collection)
            // also falls back, so the app still opens.
            if (keychain != null && runCatching { keychain.read() }.isSuccess) return keychain
            return FileKeySource(File(DesktopPaths.appDataDir, "secrets.key"))
        }
    }
}

private class KeychainKeySource(private val keyring: Keyring) : DesktopKeySource {
    override val isKeychain = true

    override fun read(): String? = try {
        keyring.getPassword(SERVICE, ACCOUNT)
    } catch (_: PasswordAccessException) {
        null // java-keyring's "no such entry"
    }

    override fun write(key: String) = keyring.setPassword(SERVICE, ACCOUNT, key)

    private companion object {
        const val SERVICE = "FreqDroid"
        const val ACCOUNT = "secrets-key"
    }
}

internal class FileKeySource(private val file: File) : DesktopKeySource {
    override val isKeychain = false

    override fun read(): String? = file.takeIf { it.exists() }?.readText()?.trim()?.ifEmpty { null }

    override fun write(key: String) {
        file.parentFile?.mkdirs()
        file.delete()
        file.createNewFile()
        ownerOnly(file)
        file.writeText(key)
    }
}

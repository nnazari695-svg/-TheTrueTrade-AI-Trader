package com.codeskraps.freqdroid.core.local.secure

import java.io.File
import java.nio.file.Files
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DesktopSecureStoreTest {

    private val dir = Files.createTempDirectory("freqdroid-secrets").toFile()
    private val file = File(dir, "secrets.properties")
    private val keys = MemoryKeySource()

    @AfterTest
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun store() = DesktopSecureStore(keys, file)

    @Test
    fun writesReadsAndDeletes() {
        val store = store()
        assertEquals(SecretRead.Missing, store.read("bot.1"))
        store.write("bot.1", "hunter2")
        assertEquals(SecretRead.Value("hunter2"), store.read("bot.1"))
        // A new instance reads the file, not the cache.
        assertEquals(SecretRead.Value("hunter2"), store().read("bot.1"))
        store.delete("bot.1")
        assertEquals(SecretRead.Missing, store().read("bot.1"))
    }

    @Test
    fun theFileHoldsNoPlaintext() {
        store().write("bot.1", "hunter2")
        assertFalse("hunter2" in file.readText())
        assertTrue(file.readText().contains("bot.1=v1\\:"))
    }

    @Test
    fun withoutTheKeyEntriesAreUnreadableAndKept() {
        store().write("bot.1", "hunter2")
        keys.key = null
        assertEquals(SecretRead.Unreadable, store().read("bot.1"))
        assertTrue(file.readText().contains("bot.1"), "kept: the keychain may only be locked")
    }

    @Test
    fun aNewKeyDropsWhatTheOldOneSealed() {
        store().write("bot.1", "hunter2")
        keys.key = null
        store().write("bot.2", "s3cret")
        assertEquals(SecretRead.Value("s3cret"), store().read("bot.2"))
        assertEquals(SecretRead.Missing, store().read("bot.1"))
    }

    @Test
    fun anEntryUnderAnotherKeyIsDropped() {
        store().write("bot.1", "hunter2")
        val other = MemoryKeySource()
        DesktopSecureStore(other, File(dir, "other.properties")).write("x", "y")
        keys.key = other.key
        assertEquals(SecretRead.Unreadable, store().read("bot.1"))
        assertEquals(SecretRead.Missing, store().read("bot.1"))
    }

    @Test
    fun aKeyFileIsTheUsersOnly() {
        val keyFile = File(dir, "secrets.key")
        FileKeySource(keyFile).write("abc")
        assertEquals("abc", FileKeySource(keyFile).read())
        if (!System.getProperty("os.name").startsWith("Windows")) {
            assertEquals("rw-------", java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(keyFile.toPath())))
        }
    }

    private class MemoryKeySource : DesktopKeySource {
        var key: String? = null
        override val isKeychain = true
        override fun read(): String? = key
        override fun write(key: String) {
            this.key = key
        }
    }
}

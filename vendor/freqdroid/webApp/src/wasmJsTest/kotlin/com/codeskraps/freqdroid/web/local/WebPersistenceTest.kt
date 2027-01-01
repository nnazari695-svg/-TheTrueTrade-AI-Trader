package com.codeskraps.freqdroid.web.local

import com.codeskraps.freqdroid.domain.chart.subplotHeightsKey
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Reversible and name-bound, like AES-GCM with the name as additional data. */
private class FakeCipher : SecretCipher {
    override suspend fun encrypt(name: String, plain: String) = "sealed[$name]:${plain.reversed()}"
    override suspend fun decrypt(name: String, sealed: String): String? {
        val prefix = "sealed[$name]:"
        return if (sealed.startsWith(prefix)) sealed.removePrefix(prefix).reversed() else null
    }
}

class WebSecretStoreTest {
    private fun TestScope.store(storage: KeyValueStorage, cipher: SecretCipher? = FakeCipher()) =
        WebSecretStore(storage, cipher, this as CoroutineScope)

    @Test
    fun aSecretIsStoredSealedAndComesBackAfterAReload() = runTest {
        val storage = MapKeyValueStorage()
        store(storage).put("bot_password_1", "hunter2")
        advanceUntilIdle()

        val sealed = storage.get(WebSecretStore.PREFIX + "bot_password_1")
        assertNotNull(sealed)
        assertFalse("hunter2" in sealed)

        val reloaded = store(storage).apply { load() }
        assertEquals("hunter2", reloaded.get("bot_password_1"))
    }

    @Test
    fun anEmptyValueDeletesTheSecret() = runTest {
        val storage = MapKeyValueStorage()
        val secrets = store(storage)
        secrets.put("k", "v")
        secrets.put("k", "")
        advanceUntilIdle()
        assertNull(secrets.get("k"))
        assertTrue(storage.keys().isEmpty())
    }

    @Test
    fun aSecretThatDoesNotDecryptIsDropped() = runTest {
        val storage = MapKeyValueStorage()
        // Sealed under another name: as if copied from another entry, or made with another key.
        storage.set(WebSecretStore.PREFIX + "bot_password_2", "sealed[bot_password_1]:xyz")
        val secrets = store(storage).apply { load() }
        assertNull(secrets.get("bot_password_2"))
        assertTrue(storage.keys().isEmpty())
    }

    @Test
    fun withoutACipherSecretsStayInMemoryOnly() = runTest {
        val storage = MapKeyValueStorage()
        val secrets = store(storage, cipher = null)
        secrets.put("k", "v")
        advanceUntilIdle()
        assertEquals("v", secrets.get("k"))
        assertTrue(storage.keys().isEmpty())
    }
}

class WebCryptoCipherTest {
    @Test
    fun encryptsAndDecryptsWithTheBrowsersKey() = runTest {
        val cipher = assertNotNull(WebCryptoCipher.create(), "WebCrypto and IndexedDB in the test browser")
        val sealed = cipher.encrypt("bot_password_1", "hunter2")
        assertFalse("hunter2" in sealed)
        assertNotEquals(sealed, cipher.encrypt("bot_password_1", "hunter2"), "a fresh IV each time")
        assertEquals("hunter2", cipher.decrypt("bot_password_1", sealed))
        // The same key the next time the page loads.
        assertEquals("hunter2", assertNotNull(WebCryptoCipher.create()).decrypt("bot_password_1", sealed))
    }

    @Test
    fun aCiphertextUnderAnotherNameOrDamagedDoesNotDecrypt() = runTest {
        val cipher = assertNotNull(WebCryptoCipher.create())
        val sealed = cipher.encrypt("bot_password_1", "hunter2")
        assertNull(cipher.decrypt("bot_password_2", sealed))
        assertNull(cipher.decrypt("bot_password_1", "not base64!"))
        assertNull(cipher.decrypt("bot_password_1", sealed.dropLast(4) + "AAAA"))
    }
}

class WebBotLocalDataSourceTest {
    private fun TestScope.secrets(storage: KeyValueStorage) =
        WebSecretStore(storage, FakeCipher(), this as CoroutineScope)

    private fun bots(storage: KeyValueStorage, secrets: WebSecretStore) =
        WebBotLocalDataSource(storage, secrets, WebSettingsLocalDataSource(storage, secrets))

    private fun bot(name: String, password: String = "pw-$name") =
        Bot(name = name, apiUrl = "https://$name.example", username = "u", password = password, color = "#112233")

    /** The same storage opened again, as after a reload. */
    private suspend fun TestScope.reload(storage: KeyValueStorage): WebBotLocalDataSource {
        advanceUntilIdle()
        return bots(storage, secrets(storage).apply { load() })
    }

    @Test
    fun botsComeBackAfterAReloadWithTheirPasswordsAndOrder() = runTest {
        val storage = MapKeyValueStorage()
        val first = bots(storage, secrets(storage))
        val a = first.insertBot(bot("a"))
        val b = first.insertBot(bot("b"))
        first.updateBotOrder(listOf(b, a))
        first.setEnabled(a, false)

        val again = reload(storage).getBots()
        assertEquals(listOf("b", "a"), again.map { it.name })
        assertEquals(listOf("pw-b", "pw-a"), again.map { it.password })
        assertEquals(listOf(true, false), again.map { it.isEnabled })
        assertEquals("#112233", again.first().color)
        assertTrue(again.none { it.needsCredentials })
        // New ids carry on from the saved counter.
        assertEquals(3L, reload(storage).insertBot(bot("c")))
    }

    @Test
    fun aBacktestServerIsKeptApartAndSurvivesAReorder() = runTest {
        val storage = MapKeyValueStorage()
        val first = bots(storage, secrets(storage))
        val a = first.insertBot(bot("a"))
        first.insertBot(bot("tests").copy(kind = BotKind.BACKTEST))
        val b = first.insertBot(bot("b"))
        first.updateBotOrder(listOf(b, a))

        val again = reload(storage)
        assertEquals(listOf("b", "a"), again.getBots().map { it.name })
        assertEquals(listOf("b", "a"), again.getEnabledBots().map { it.name })
        assertEquals(listOf("b", "a", "tests"), again.getAllBots().map { it.name })
    }

    @Test
    fun anotherKindOrAddressForgetsWhatTheServerSentButANewNameDoesNot() = runTest {
        val storage = MapKeyValueStorage()
        val secrets = secrets(storage)
        val forgotten = mutableListOf<Long>()
        val store = WebBotLocalDataSource(storage, secrets, WebSettingsLocalDataSource(storage, secrets)) { forgotten += it }
        val id = store.insertBot(bot("a"))
        val saved = assertNotNull(store.getBotById(id))
        store.updateBot(saved.copy(name = "b"))
        assertTrue(forgotten.isEmpty())
        store.updateBot(saved.copy(kind = BotKind.BACKTEST))
        store.updateBot(saved.copy(kind = BotKind.BACKTEST, apiUrl = "https://other"))
        assertEquals(listOf(id, id), forgotten)
    }

    @Test
    fun aListSavedBeforeKindsIsAllTradingBots() = runTest {
        val storage = MapKeyValueStorage()
        storage.set("freqdroid.bots", """{"nextId":2,"bots":[{"id":1,"name":"old","apiUrl":"https://old","username":"u"}]}""")
        assertEquals(listOf(BotKind.TRADING), reload(storage).getBots().map { it.kind })
    }

    @Test
    fun theSavedListHoldsNoPassword() = runTest {
        val storage = MapKeyValueStorage()
        bots(storage, secrets(storage)).insertBot(bot("a", password = "hunter2"))
        advanceUntilIdle()
        assertTrue(storage.map.values.none { "hunter2" in it })
    }

    @Test
    fun aBotWhosePasswordIsGoneAsksForItAgain() = runTest {
        val storage = MapKeyValueStorage()
        val id = bots(storage, secrets(storage)).insertBot(bot("a"))
        advanceUntilIdle()
        storage.remove(WebSecretStore.PREFIX + "bot_password_$id")

        val back = reload(storage).getBotById(id)
        assertNotNull(back)
        assertTrue(back.needsCredentials)
        assertEquals("", back.password)

        val store = reload(storage)
        store.updateBot(back.copy(password = "new"))
        val fixed = reload(storage).getBotById(id)
        assertEquals("new", fixed?.password)
        assertEquals(false, fixed?.needsCredentials)
    }

    @Test
    fun deletingABotForgetsItsPasswordAndViewSettings() = runTest {
        val storage = MapKeyValueStorage()
        val secrets = secrets(storage)
        val settings = WebSettingsLocalDataSource(storage, secrets)
        val store = WebBotLocalDataSource(storage, secrets, settings)
        val id = store.insertBot(bot("a"))
        settings.putString(subplotHeightsKey(id), "1,2")
        store.deleteBot(id)
        advanceUntilIdle()

        assertTrue(reload(storage).getBots().isEmpty())
        assertEquals("default", settings.getString(subplotHeightsKey(id), "default"))
        assertTrue(storage.keys().none { it.startsWith(WebSecretStore.PREFIX) })
    }

    @Test
    fun aDamagedSavedListStartsEmpty() = runTest {
        val storage = MapKeyValueStorage()
        storage.set("freqdroid.bots", "{not json")
        assertTrue(reload(storage).getBots().isEmpty())
    }
}

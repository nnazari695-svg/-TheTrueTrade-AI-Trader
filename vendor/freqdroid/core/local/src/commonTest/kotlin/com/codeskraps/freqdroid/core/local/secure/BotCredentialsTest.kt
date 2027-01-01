package com.codeskraps.freqdroid.core.local.secure

import com.codeskraps.freqdroid.domain.model.Bot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BotCredentialsTest {

    private val store = FakeSecureStore()
    private val credentials = BotCredentials(store)
    private val bot = Bot(id = 7, name = "main", apiUrl = "https://bot", username = "ft", password = "")

    @Test
    fun attachesTheStoredPassword() {
        credentials.write(7, "s3cret")

        val result = credentials.attachTo(bot)

        assertEquals("s3cret", result.password)
        assertFalse(result.needsCredentials)
    }

    @Test
    fun undecryptablePasswordMarksTheBotAsNeedingCredentials() {
        store.values[BotCredentials.passwordKey(7)] = "garbage"
        store.unreadable += BotCredentials.passwordKey(7)

        val result = credentials.attachTo(bot.copy(password = "stale"))

        assertEquals("", result.password)
        assertTrue(result.needsCredentials)
    }

    @Test
    fun missingPasswordMarksTheBotAsNeedingCredentials() {
        // e.g. an iOS backup restored onto a new device: the Keychain item stays behind
        val result = credentials.attachTo(bot)

        assertEquals("", result.password)
        assertTrue(result.needsCredentials)
    }

    @Test
    fun reEnteringThePasswordClearsTheFlag() {
        store.unreadable += BotCredentials.passwordKey(7)
        assertTrue(credentials.attachTo(bot).needsCredentials)

        credentials.write(7, "new")

        val result = credentials.attachTo(bot)
        assertEquals("new", result.password)
        assertFalse(result.needsCredentials)
    }

    @Test
    fun passwordNeverAppearsInToString() {
        credentials.write(7, "s3cret")
        val text = credentials.attachTo(bot).toString() + credentials.read(7).toString()
        assertFalse("s3cret" in text, text)
    }
}

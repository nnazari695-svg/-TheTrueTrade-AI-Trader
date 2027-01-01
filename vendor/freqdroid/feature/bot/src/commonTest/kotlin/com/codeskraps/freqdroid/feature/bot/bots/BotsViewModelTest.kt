package com.codeskraps.freqdroid.feature.bot.bots

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotStats
import com.codeskraps.freqdroid.domain.model.BotStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BotsViewModelTest {

    private fun bot(id: Long, enabled: Boolean = true, needsCredentials: Boolean = false) = Bot(
        id = id,
        name = "bot$id",
        apiUrl = "http://localhost:8080",
        username = "u",
        password = "p",
        isEnabled = enabled,
        needsCredentials = needsCredentials
    )

    @Test
    fun botWithoutStatsYetIsUnknownNotOffline() {
        val items = buildBotListItems(listOf(bot(1)), stats = emptyList())
        assertNull(items.single().status)
    }

    @Test
    fun cachedStatusIsShown() {
        val b1 = bot(1)
        val b2 = bot(2)
        val items = buildBotListItems(
            listOf(b1, b2),
            listOf(BotStats(bot = b1, status = BotStatus.ONLINE), BotStats(bot = b2, status = BotStatus.OFFLINE))
        )
        assertEquals(listOf(BotStatus.ONLINE, BotStatus.OFFLINE), items.map { it.status })
    }

    @Test
    fun missingCredentialsWinsOverCachedStatus() {
        val b = bot(1, needsCredentials = true)
        val items = buildBotListItems(listOf(b), listOf(BotStats(bot = b, status = BotStatus.ONLINE)))
        assertEquals(BotStatus.UNAUTHORIZED, items.single().status)
    }

    @Test
    fun loneEnabledBotIsTheLastEnabled() {
        val bots = listOf(bot(1), bot(2, enabled = false))
        assertTrue(isLastEnabledBot(bots, 1))
    }

    @Test
    fun botIsNotLastEnabledWhenAnotherIsEnabled() {
        val bots = listOf(bot(1), bot(2))
        assertFalse(isLastEnabledBot(bots, 1))
    }

    @Test
    fun disabledBotIsNeverTheLastEnabled() {
        val bots = listOf(bot(1), bot(2, enabled = false))
        assertFalse(isLastEnabledBot(bots, 2))
    }
}

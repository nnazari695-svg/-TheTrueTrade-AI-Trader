package com.codeskraps.freqdroid.domain.sync

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotAuthException
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.domain.usecase.FakeBotLocal
import com.codeskraps.freqdroid.domain.usecase.FakeTradeLocal
import com.codeskraps.freqdroid.domain.usecase.FakeTradeRemote
import com.codeskraps.freqdroid.domain.usecase.FetchAndSaveTradesUseCase
import com.codeskraps.freqdroid.domain.usecase.SyncTradesUseCase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

class SyncFetchersTest {

    private val bot = Bot(id = 1, name = "a", apiUrl = "http://a", username = "u", password = "p")
    private val cache = FakeStatsCache()
    private val remote = FakeStatsRemote()
    private val general = run {
        val trades = FakeTradeRemote()
        val local = FakeTradeLocal()
        val sync = SyncTradesUseCase(trades, local, FakeBotLocal(listOf(bot)))
        syncFetchers(remote, cache, FetchAndSaveTradesUseCase(trades, local, sync), sync)
            .getValue(SyncKind.General)
    }

    @Test
    fun aWorkingFetchSavesTheInfoAndOnline() = runTest {
        general.fetch(bot, 5)
        assertEquals(3, cache.observeGeneralInfo(1).first()?.value?.maxOpenTrades)
        assertEquals(BotStatus.ONLINE, cache.status(1))
    }

    @Test
    fun anUnreachableBotIsOfflineAndKeepsItsInfo() = runTest {
        general.fetch(bot, 5)
        remote.failure = Exception("timeout")
        assertFailsWith<Exception> { general.fetch(bot, 6) }
        assertEquals(BotStatus.OFFLINE, cache.status(1))
        assertEquals(5, cache.observeGeneralInfo(1).first()?.fetchedAtMs)
    }

    @Test
    fun aRefusedLoginIsUnauthorized() = runTest {
        remote.failure = BotAuthException("401")
        assertFailsWith<BotAuthException> { general.fetch(bot, 5) }
        assertEquals(BotStatus.UNAUTHORIZED, cache.status(1))
    }

    @Test
    fun aBotWithoutItsPasswordIsntAsked() = runTest {
        assertFailsWith<BotAuthException> { general.fetch(bot.copy(needsCredentials = true), 5) }
        assertEquals(0, remote.calls)
        assertEquals(BotStatus.UNAUTHORIZED, cache.status(1))
        assertNull(cache.observeGeneralInfo(1).first())
    }
}

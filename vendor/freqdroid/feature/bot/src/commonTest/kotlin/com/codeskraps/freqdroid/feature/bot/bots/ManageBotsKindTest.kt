package com.codeskraps.freqdroid.feature.bot.bots

import com.codeskraps.freqdroid.domain.datasource.NoBotEvents
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.domain.sync.KindFetcher
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.domain.usecase.ObserveBotStatsUseCase
import com.codeskraps.freqdroid.domain.usecase.SetBotEnabledUseCase
import com.codeskraps.freqdroid.domain.usecase.SetBotKindUseCase
import com.codeskraps.freqdroid.feature.bot.FakeBots
import com.codeskraps.freqdroid.feature.bot.FakeServer
import com.codeskraps.freqdroid.feature.bot.FakeStatusCache
import com.codeskraps.freqdroid.feature.bot.NoTrades
import com.codeskraps.freqdroid.feature.bot.noTradeSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.test.TestScope
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Settings → Bots offering to move a bot whose server is in webserver mode now. */
@OptIn(ExperimentalCoroutinesApi::class)
class ManageBotsKindTest {

    private val dispatcher = StandardTestDispatcher()
    private val bots = FakeBots(Bot(id = 1, name = "a", apiUrl = "http://a", username = "u", password = "p"))
    private val cache = FakeStatusCache(BotStatus.OFFLINE)
    private val server = FakeServer(BotKind.BACKTEST)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel(): BotsViewModel {
        // In the background, so it fetches nothing.
        val engine = SyncEngine(
            MutableAppLifecycle(false), bots, SyncKind.entries.associateWith { KindFetcher { _, _ -> } }, NoBotEvents, backgroundScope
        )
        val sync = noTradeSync(bots)
        return BotsViewModel(
            bots, ObserveBotStatsUseCase(bots, cache, NoTrades), SetBotEnabledUseCase(bots, sync), engine, server,
            SetBotKindUseCase(bots, sync)
        )
    }

    @Test
    fun aServerStillStartingIsAskedAgainWhileTheScreenShows() = runTest(dispatcher) {
        server.failure = Exception("refused")
        val viewModel = viewModel()
        runCurrent()
        assertEquals(0, server.asked)
        viewModel.startAutoRefresh()
        runCurrent()
        assertFalse(viewModel.state.value.bots.single().nowBacktest)

        server.failure = null
        advanceTimeBy(16_000)
        assertTrue(viewModel.state.value.bots.single().nowBacktest)
        viewModel.stopAutoRefresh()
    }

    @Test
    fun nothingIsAskedOnceTheScreenIsLeftOrTheBotIsBack() = runTest(dispatcher) {
        server.failure = Exception("refused")
        val viewModel = viewModel()
        viewModel.startAutoRefresh()
        runCurrent()
        cache.status.value = BotStatus.ONLINE
        runCurrent()
        val asked = server.asked
        advanceTimeBy(60_000)
        assertEquals(asked, server.asked)

        cache.status.value = BotStatus.OFFLINE
        runCurrent()
        viewModel.stopAutoRefresh()
        val left = server.asked
        advanceTimeBy(60_000)
        assertEquals(left, server.asked)
    }

    @Test
    fun aMovedBotIsNeverInBothLists() = runTest(dispatcher) {
        val viewModel = viewModel()
        val seen = mutableListOf<List<Long>>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            viewModel.state.collect { s -> seen += s.bots.map { it.bot.id } + s.backtestServers.map { it.id } }
        }
        viewModel.startAutoRefresh()
        runCurrent()
        viewModel.moveToBacktest(1)
        runCurrent()
        assertEquals(listOf(1L), viewModel.state.value.backtestServers.map { it.id })
        assertTrue(seen.all { it.size == it.toSet().size }, "$seen")
        viewModel.stopAutoRefresh()
    }
}

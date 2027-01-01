package com.codeskraps.freqdroid.feature.backtest

import com.codeskraps.freqdroid.domain.backtest.CandleDownloader
import com.codeskraps.freqdroid.domain.backtest.DownloadProgress
import com.codeskraps.freqdroid.domain.datasource.InMemoryBotStatsCacheLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.CandleJob
import com.codeskraps.freqdroid.domain.model.CandleRequest
import com.codeskraps.freqdroid.domain.model.CandleStore
import com.codeskraps.freqdroid.domain.model.PairlistInfo
import com.codeskraps.freqdroid.domain.model.StoredCandles
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class BacktestCandlesTest {

    private val dispatcher = StandardTestDispatcher()
    private val server = Bot(id = 2, name = "tests", apiUrl = "http://t", username = "u", password = "p", kind = BotKind.BACKTEST)
    private val trading = server.copy(id = 1, name = "bot", kind = BotKind.TRADING)
    private val bots = FakeBots(trading, server)
    private val candles = FakeCandles()
    private val cache = InMemoryBotStatsCacheLocalDataSource()
    private val stored = mutableMapOf<String, String>()
    private val settings = object : SettingsLocalDataSource {
        override fun getString(key: String, default: String) = stored[key] ?: default
        override fun putString(key: String, value: String) { stored[key] = value }
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) = Unit
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.opened() = BacktestCandlesViewModel(
        bots, candles, CandleDownloader(bots, candles, settings, MutableAppLifecycle(true), backgroundScope), cache, settings, now = { 100 * 86_400_000L }
    ).also {
        it.open(2)
        runCurrent()
    }

    @Test
    fun itBeginsWithWhatsThereAndListsWhatCame() = runTest(dispatcher) {
        val viewModel = opened()
        assertEquals(CandleForm("A/U", listOf("1h")), viewModel.state.value.form)
        viewModel.edit { it.copy(pairs = "a/u B/U", range = DateRange.MONTH) }
        viewModel.start()
        runCurrent()
        assertEquals(CandleRequest(listOf("A/U", "B/U"), listOf("1h"), "19700312-"), candles.started.single())
        assertFalse(viewModel.state.value.canStart)
        candles.store = candles.store.copy(stored = candles.store.stored + StoredCandles("B/U", "1h"))
        candles.job = CandleJob.Ended
        advanceTimeBy(1_001)
        assertEquals(DownloadProgress.Finished(), viewModel.state.value.progress)
        assertEquals(listOf("A/U", "B/U"), viewModel.state.value.store?.pairs)
        // As it was last used, on the next visit.
        assertEquals("a/u B/U", opened().state.value.form.pairs)
    }

    @Test
    fun aServerThatDoesntAnswerCanBeAskedAgain() = runTest(dispatcher) {
        candles.failure = Exception("no route")
        val viewModel = opened()
        assertEquals("no route", viewModel.state.value.loadError)
        candles.failure = null
        viewModel.load()
        runCurrent()
        assertNull(viewModel.state.value.loadError)
        assertNotNull(viewModel.state.value.store)
    }

    @Test
    fun aBotsPairsAreNamedAsTheServerDoes() = runTest(dispatcher) {
        val viewModel = opened()
        viewModel.fillFrom(trading)
        runCurrent()
        assertNotNull(viewModel.state.value.fillNote)
        cache.savePairlist(1, PairlistInfo(whitelist = listOf("BTC/USDT:USDT", "ETH/USDT:USDT")), 0)
        viewModel.fillFrom(trading)
        runCurrent()
        assertEquals("BTC/USDT, ETH/USDT", viewModel.state.value.form.pairs)
        assertEquals(listOf("BTC/USDT:USDT"), CandleStore(futures = true).named(listOf("BTC/USDT", "BTC/USDT:USDT")))
    }

    @Test
    fun aFormSaysWhatsWrongWithIt() {
        val spot = CandleStore(canDownload = true)
        val good = CandleForm("BTC/USDT,ETH/USDT\n btc/usdt", listOf("5m"))
        assertTrue(good.problems(spot).none)
        assertEquals(listOf("BTC/USDT", "ETH/USDT"), good.pairList)
        assertEquals(listOf("kPEPE/USDC:USDC", "BTC/USDC:USDC"), good.copy(pairs = "kPEPE/USDC:USDC btc/usdc:usdc KPEPE/USDC:USDC").pairList)
        assertNotNull(good.copy(pairs = " , ").problems(spot).pairs)
        assertTrue("BTCUSDT" in good.copy(pairs = "BTCUSDT").problems(spot).pairs.orEmpty())
        // A whole exchange is too easily asked for.
        assertNotNull(good.copy(pairs = ".*/USDT").problems(spot).pairs)
        assertTrue("BTC/USDT:USDT" in good.problems(spot.copy(futures = true)).pairs.orEmpty())
        assertNotNull(good.copy(timeframes = emptyList()).problems(spot).timeframes)
        val dates = good.copy(range = DateRange.DATES)
        assertNotNull(dates.problems(spot).dates)
        assertNotNull(dates.copy(fromMs = 5, toMs = 5).problems(spot).dates)
        assertTrue(dates.copy(fromMs = 5).problems(spot).none)
    }

    @Test
    fun whatIsntThereIsNamed() {
        val missing = (1..7).map { StoredCandles("P$it/U", "1h") } + StoredCandles("P1/U", "5m")
        val text = missingText(DownloadProgress.Finished(missing))
        assertTrue("P1/U (1h, 5m)" in text && "and 2 more" in text)
        assertEquals("Older candles · A/U · 50%", downloadText(DownloadProgress.Running("Downloading A/U", 0.5, earlier = true)))
        assertEquals("Starting", downloadText(DownloadProgress.Running("Downloading data...")))
    }
}

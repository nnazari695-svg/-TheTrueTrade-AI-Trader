package com.codeskraps.freqdroid.feature.bot.bots

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.feature.bot.FakeBots
import com.codeskraps.freqdroid.feature.bot.FakeServer
import com.codeskraps.freqdroid.feature.bot.botsetup.BotSetupViewModel
import com.codeskraps.freqdroid.feature.bot.noTradeSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Adding or editing a bot saves what its server says it is. */
@OptIn(ExperimentalCoroutinesApi::class)
class BotSetupKindTest {

    private val dispatcher = StandardTestDispatcher()
    private val remote = FakeServer(BotKind.BACKTEST)

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(bots: FakeBots) = BotSetupViewModel(bots, noTradeSync(bots), remote)

    private fun BotSetupViewModel.fill(url: String = "http://s") {
        onNameChange("s"); onApiUrlChange(url); onUsernameChange("u"); onPasswordChange("p")
    }

    @Test
    fun savingAsksTheServerWhatItIs() = runTest(dispatcher) {
        val bots = FakeBots()
        viewModel(bots).apply { fill(); saveBot() }
        advanceUntilIdle()
        assertEquals(listOf(BotKind.BACKTEST), bots.all.value.map { it.kind })
    }

    @Test
    fun theConnectionTestsAnswerIsUsedUntilTheAddressChanges() = runTest(dispatcher) {
        val bots = FakeBots()
        val viewModel = viewModel(bots).apply { fill(); testConnection() }
        advanceUntilIdle()
        assertEquals(BotKind.BACKTEST, viewModel.state.value.detectedKind)
        viewModel.onApiUrlChange("http://other")
        assertNull(viewModel.state.value.detectedKind)

        viewModel.testConnection()
        advanceUntilIdle()
        viewModel.saveBot()
        advanceUntilIdle()
        assertEquals(2, remote.asked)
    }

    @Test
    fun aServerThatDoesNotAnswerIsStillSavedAsABot() = runTest(dispatcher) {
        val bots = FakeBots()
        remote.hangs = true
        val viewModel = viewModel(bots).apply { fill(); saveBot() }
        advanceUntilIdle()
        assertEquals(listOf(BotKind.TRADING), bots.all.value.map { it.kind })
        assertTrue(viewModel.state.value.isSaved)
    }

    @Test
    fun editingOneThatIsOffKeepsWhatItWas() = runTest(dispatcher) {
        val bots = FakeBots(Bot(id = 5, name = "s", apiUrl = "http://s", username = "u", password = "p", kind = BotKind.BACKTEST))
        remote.failure = Exception("refused")
        val viewModel = viewModel(bots).apply { loadBot(5) }
        advanceUntilIdle()
        viewModel.onNameChange("renamed")
        viewModel.saveBot()
        advanceUntilIdle()
        assertEquals(listOf("renamed" to BotKind.BACKTEST), bots.all.value.map { it.name to it.kind })
    }

    @Test
    fun aNewNameDoesNotMoveABotButAnotherLoginAsks() = runTest(dispatcher) {
        // Its server is in webserver mode now.
        val bots = FakeBots(Bot(id = 5, name = "s", apiUrl = "http://s", username = "u", password = "p"))
        val viewModel = viewModel(bots).apply { loadBot(5) }
        advanceUntilIdle()
        viewModel.onNameChange("renamed")
        viewModel.saveBot()
        advanceUntilIdle()
        assertEquals(listOf("renamed" to BotKind.TRADING), bots.all.value.map { it.name to it.kind })
        assertEquals(0, remote.asked)

        viewModel.onPasswordChange("new")
        viewModel.saveBot()
        advanceUntilIdle()
        assertEquals(listOf(BotKind.BACKTEST), bots.all.value.map { it.kind })
    }
}

package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.freqdroid.domain.datasource.TradeActionDataSource
import com.codeskraps.freqdroid.domain.model.Trade
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TradeActionHandlerTest {

    private val trade = Trade(
        botId = 1, tradeId = 7, pair = "BTC/USDT", stakeAmount = 100.0, amount = 0.001,
        openDate = "2026-10-01 12:00:00", closeDate = null, openRate = 97_000.0, closeRate = null,
        profitAbs = 1.0, profitRatio = 0.01, isOpen = true, leverage = null, isShort = false,
        enterTag = null, exitReason = null,
    )

    private class FakeActions : TradeActionDataSource {
        val calls = mutableListOf<String>()
        var failWith: String? = null
        var gate: CompletableDeferred<Unit>? = null

        private suspend fun call(name: String, result: String): String {
            calls += name
            gate?.await()
            failWith?.let { throw IllegalStateException(it) }
            return result
        }

        override suspend fun reloadTrade(botId: Long, tradeId: Int) { call("reload $botId/$tradeId", "") }
        override suspend fun deleteTrade(botId: Long, tradeId: Int) = call("delete $botId/$tradeId", "Deleted")
        override suspend fun cancelOpenOrder(botId: Long, tradeId: Int) = call("cancel $botId/$tradeId", "Cancelled")
        override suspend fun forceExitLimit(botId: Long, tradeId: Int) = error("unused")
        override suspend fun forceExitMarket(botId: Long, tradeId: Int) = error("unused")
        override suspend fun forceExitPartial(
            botId: Long, tradeId: Int, orderType: String, amount: Double, price: Double?
        ) = error("unused")
        override suspend fun forceEnter(
            botId: Long, pair: String, side: String, orderType: String, price: Double?,
            stakeAmount: Double?, entryTag: String?, leverage: Double?
        ) = error("unused")
    }

    private fun TestScope.handler(
        actions: FakeActions,
        completed: MutableList<TradeAction> = mutableListOf()
    ) = TradeActionHandler(this, actions) { completed += it }

    @Test
    fun navigatingActionsAreNotConfirmed() = runTest {
        val handler = handler(FakeActions())
        handler.requestAction(TradeAction.ForceExit(trade))
        handler.requestAction(TradeAction.Chart(trade))
        assertNull(handler.state.value.pendingAction)
    }

    @Test
    fun confirmedDeleteShowsTheBotsAnswerAndReportsCompletion() = runTest {
        val actions = FakeActions()
        val completed = mutableListOf<TradeAction>()
        val handler = handler(actions, completed)

        handler.requestAction(TradeAction.Delete(trade))
        assertEquals(TradeAction.Delete(trade), handler.state.value.pendingAction)
        handler.confirmAction()
        advanceUntilIdle()

        assertEquals(listOf("delete 1/7"), actions.calls)
        assertEquals(TradeActionState(actionResult = "Deleted"), handler.state.value)
        assertEquals(listOf<TradeAction>(TradeAction.Delete(trade)), completed)
    }

    @Test
    fun reloadHasItsOwnResultText() = runTest {
        val handler = handler(FakeActions())
        handler.requestAction(TradeAction.Reload(trade))
        handler.confirmAction()
        advanceUntilIdle()
        assertEquals("Trade reloaded", handler.state.value.actionResult)
    }

    @Test
    fun failureKeepsTheSheetOpenWithTheErrorAndSkipsCompletion() = runTest {
        val actions = FakeActions().apply { failWith = "API 2.24 needed" }
        val completed = mutableListOf<TradeAction>()
        val handler = handler(actions, completed)

        handler.requestAction(TradeAction.CancelOpenOrder(trade))
        handler.confirmAction()
        advanceUntilIdle()

        assertEquals("API 2.24 needed", handler.state.value.actionError)
        assertEquals(TradeAction.CancelOpenOrder(trade), handler.state.value.pendingAction)
        assertNull(handler.state.value.actionResult)
        assertFalse(handler.state.value.actionLoading)
        assertTrue(completed.isEmpty())
    }

    @Test
    fun retryAfterAFailureClearsTheError() = runTest {
        val actions = FakeActions().apply { failWith = "timeout" }
        val handler = handler(actions)

        handler.requestAction(TradeAction.Delete(trade))
        handler.confirmAction()
        advanceUntilIdle()
        actions.failWith = null
        handler.confirmAction()
        advanceUntilIdle()

        assertEquals(TradeActionState(actionResult = "Deleted"), handler.state.value)
    }

    @Test
    fun dismissWhileRunningIsIgnored() = runTest(StandardTestDispatcher()) {
        val actions = FakeActions().apply { gate = CompletableDeferred() }
        val handler = handler(actions)

        handler.requestAction(TradeAction.Delete(trade))
        handler.confirmAction()
        advanceUntilIdle()
        handler.dismissAction()
        assertEquals(TradeAction.Delete(trade), handler.state.value.pendingAction)
        actions.gate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals("Deleted", handler.state.value.actionResult)
    }

    @Test
    fun secondConfirmWhileRunningDoesNothing() = runTest(StandardTestDispatcher()) {
        val actions = FakeActions().apply { gate = CompletableDeferred() }
        val handler = handler(actions)

        handler.requestAction(TradeAction.Delete(trade))
        handler.confirmAction()
        advanceUntilIdle()
        assertTrue(handler.state.value.actionLoading)
        handler.confirmAction()
        actions.gate!!.complete(Unit)
        advanceUntilIdle()

        assertEquals(listOf("delete 1/7"), actions.calls)
    }
}

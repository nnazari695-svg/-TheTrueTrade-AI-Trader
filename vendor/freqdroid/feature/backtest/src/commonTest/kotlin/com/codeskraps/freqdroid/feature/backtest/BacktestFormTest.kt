package com.codeskraps.freqdroid.feature.backtest

import com.codeskraps.freqdroid.domain.model.BacktestParameter
import com.codeskraps.freqdroid.domain.model.BacktestParameter.Type
import com.codeskraps.freqdroid.domain.model.BacktestSetup
import com.codeskraps.freqdroid.domain.model.BacktestStrategy
import com.codeskraps.freqdroid.domain.model.BacktestValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BacktestFormTest {

    private val setup = BacktestSetup(listOf("S", "T"), listOf("1m", "5m", "1h"), takesParameters = true)
    private val cross = BacktestValue("cross", "\"cross\"")
    private val never = BacktestValue("never", "\"never\"")
    private val strategy = BacktestStrategy(
        "S", "5m", listOf(
            BacktestParameter("fast", "buy", Type.IntParameter, BacktestValue("8", "8")),
            BacktestParameter("gap", "buy", Type.DecimalParameter, BacktestValue("0.50", "0.5")),
            BacktestParameter("kind", "sell", Type.CategoricalParameter, cross, listOf(cross, never))
        )
    )
    private val form = BacktestForm(strategy = "S")

    // 2026-03-01 09:00 UTC
    private val now = 1_772_355_600_000L
    private fun BacktestForm.fields() = problems(setup, this@BacktestFormTest.strategy).fields.keys

    @Test
    fun whatsLeftEmptyIsLeftToTheServer() {
        val request = form.copy(range = DateRange.ALL).toRequest(setup, strategy, now)
        assertTrue(form.problems(setup, strategy).none)
        assertEquals("", request.timerange)
        assertNull(request.timeframe)
        assertNull(request.timeframeDetail)
        assertNull(request.maxOpenTrades)
        assertNull(request.stakeAmount)
        assertNull(request.startingBalance)
        assertTrue(request.parameters.isEmpty())
    }

    @Test
    fun datesAreFreqTradesTimeranges() {
        val day = 86_400_000L
        val first = 1_767_225_600_000L // 2026-01-01
        assertEquals("20260130-", form.copy(range = DateRange.MONTH).timerange(now))
        val dates = form.copy(range = DateRange.DATES)
        assertEquals("20260101-20260201", dates.copy(fromMs = first, toMs = first + 31 * day).timerange(now))
        assertEquals("20260101-", dates.copy(fromMs = first).timerange(now))
        assertEquals("-20260101", dates.copy(toMs = first).timerange(now))
        assertEquals(setOf(FormField.DATES), dates.fields())
        assertEquals(setOf(FormField.DATES), dates.copy(fromMs = first, toMs = first).fields())
    }

    @Test
    fun whatCantRunIsSaidPerField() {
        assertEquals(setOf(FormField.STRATEGY), BacktestForm().problems(setup, null).fields.keys)
        assertEquals(setOf(FormField.STRATEGY), BacktestForm(strategy = "Gone").problems(setup, null).fields.keys)
        // Longer than the strategy's own 5m, but not than a picked 1h.
        assertEquals(setOf(FormField.DETAIL), form.copy(detail = "5m").fields())
        assertEquals(emptySet(), form.copy(detail = "5m", timeframe = "1h").fields())
        assertEquals(setOf(FormField.BALANCE, FormField.STAKE), form.copy(balance = "0", stake = "lots").fields())
        assertEquals(setOf(FormField.MAX_OPEN), form.copy(maxOpen = "0").fields())
        assertEquals(setOf(FormField.MAX_OPEN), form.copy(maxOpen = "1.5").fields())
        assertEquals(emptySet(), form.copy(maxOpen = "-1", stake = "Unlimited").fields())
    }

    @Test
    fun aTimeframeWithoutCandlesIsSaidButDoesntStopARun() {
        val hourly = setup.copy(timeframes = listOf("1h"))
        // The strategy's own 5m.
        assertEquals("5m", form.timeframeWithoutCandles(hourly, strategy))
        assertTrue(form.problems(hourly, strategy).none)
        // The server's wins over the strategy's, and the form's over both.
        assertNull(form.timeframeWithoutCandles(hourly.copy(timeframe = "1h"), strategy))
        assertEquals("15m", form.timeframeWithoutCandles(setup.copy(timeframe = "15m"), strategy))
        assertNull(form.copy(timeframe = "1h").timeframeWithoutCandles(hourly, strategy))
        // Picked before, and deleted on the server since.
        assertEquals("1m", form.copy(timeframe = "1m").timeframeWithoutCandles(hourly, strategy))
        assertNull(form.timeframeWithoutCandles(setup, strategy))
        // Not known yet, or no candles at all.
        assertNull(form.timeframeWithoutCandles(hourly, null))
        assertNull(form.timeframeWithoutCandles(setup.copy(timeframes = emptyList()), strategy))
    }

    @Test
    fun numbersAreReadWithEitherSeparator() {
        val request = form.copy(balance = "1500,5", stake = "0,01", maxOpen = " 3 ").toRequest(setup, strategy, now)
        assertEquals(1500.5, request.startingBalance)
        assertEquals("0.01", request.stakeAmount)
        assertEquals(3, request.maxOpenTrades)
        assertEquals("unlimited", form.copy(stake = "Unlimited").toRequest(setup, strategy, now).stakeAmount)
    }

    @Test
    fun onlyChangedParametersAreSent() {
        val changed = form.copy(parameters = mapOf("fast" to "8", "gap" to "0,75", "kind" to "\"never\""))
        val sent = changed.toRequest(setup, strategy, now).parameters.associate { it.parameter.name to it.value.json }
        assertEquals(mapOf("gap" to "0.75", "kind" to "\"never\""), sent)
        assertEquals(setOf("fast"), form.copy(parameters = mapOf("fast" to "1.5")).problems(setup, strategy).parameters.keys)
        // Its choices changed since.
        assertEquals(setOf("kind"), form.copy(parameters = mapOf("kind" to "\"gone\"")).problems(setup, strategy).parameters.keys)
        // An older server doesn't take them, and another strategy hasn't got them.
        assertTrue(changed.toRequest(setup.copy(takesParameters = false), strategy, now).parameters.isEmpty())
        assertTrue(changed.copy(strategy = "T").toRequest(setup, strategy, now).parameters.isEmpty())
    }
}

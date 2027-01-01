package com.codeskraps.freqdroid.domain.backtest

import com.codeskraps.freqdroid.domain.model.BacktestParameter
import com.codeskraps.freqdroid.domain.model.BacktestParameterChoice
import com.codeskraps.freqdroid.domain.model.BacktestStrategy
import com.codeskraps.freqdroid.domain.model.BacktestValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class StrategyPrintTest {

    private fun v(json: String) = BacktestValue(json, json)
    private fun print(code: String, vararg parameters: Pair<String, String>) =
        StrategyPrint("S", code, parameters.associate { it.first to v(it.second) })

    @Test
    fun aCopyHasTheSameMarkAndAnEditAnother() {
        val source = "class S:\n    a = 1\n"
        assertEquals(codePrint(source), codePrint("\uFEFFclass S:\r\n    a = 1  \r\n\r\n"))
        assertNotEquals(codePrint(source), codePrint("class S:\n    a = 2\n"))
        // Indentation is code in Python.
        assertNotEquals(codePrint(source), codePrint("class S:\n  a = 1\n"))
        assertEquals("", codePrint("\n"))
        // It's kept between versions of the app, so it can't change.
        assertEquals("af63dc4c8601ec8c-1", codePrint("a"))
    }

    @Test
    fun numbersAreTheSameHoweverWritten() {
        assertTrue(v("3").isSameAs(v("3.0")))
        assertTrue(v("0.30000000000000004").isSameAs(v("0.3")))
        assertTrue(v("0.0").isSameAs(v("0")))
        assertFalse(v("0.3").isSameAs(v("0.301")))
        assertFalse(v("\"3\"").isSameAs(v("3")))
        assertFalse(v("3").isSameAs(null))
        assertTrue(null.isSameAs(null))
    }

    @Test
    fun whatDiffersIsNamedWithBothValues() {
        val match = print("x", "a" to "1", "b" to "2").compareTo(print("x", "a" to "1", "b" to "3", "c" to "4"))
        assertEquals(true, match.sameCode)
        assertEquals(listOf(ParameterDifference("b", v("2"), v("3")), ParameterDifference("c", null, v("4"))), match.parameters)
        assertFalse(match.isSame)
        assertTrue(print("x", "a" to "1").compareTo(print("x", "a" to "1.0")).isSame)
    }

    @Test
    fun whatIsntKnownIsntCalledTheSame() {
        val old = StrategyPrint("S")
        assertEquals(StrategyMatch(null, null), old.compareTo(old))
        assertFalse(old.compareTo(old).isSame)
    }

    @Test
    fun aRunsOwnParametersCount() {
        val fast = BacktestParameter("fast", "buy", BacktestParameter.Type.IntParameter, v("8"))
        val strategy = BacktestStrategy("S", parameters = listOf(fast), code = "x")
        assertEquals("5", strategy.print(listOf(BacktestParameterChoice(fast, v("5")))).parameters?.get("fast")?.json)
        assertEquals("8", strategy.print().parameters?.get("fast")?.json)
        assertNull(strategy.copy(saysParameters = false).print().parameters)
    }
}

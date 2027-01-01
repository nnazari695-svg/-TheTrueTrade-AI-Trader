package com.codeskraps.freqdroid.feature.dashboard.backtest

import com.codeskraps.freqdroid.domain.backtest.StrategyPrint
import com.codeskraps.freqdroid.domain.model.BacktestValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CompareStrategiesTest {

    private fun column(strategy: String, code: String, rsi: String? = "30", asItRan: Boolean = true) = CompareColumn(
        strategy = strategy,
        ran = ColumnStrategy(StrategyPrint(strategy, code, rsi?.let { mapOf("rsi" to BacktestValue(it, it)) }), asItRan)
    )

    private fun compare(vararg columns: CompareColumn) = compareStrategies(columns.toList(), columns.indices.map { "c$it" })

    @Test
    fun theSameIsSaidOnce() {
        val same = compare(column("S", "x"), column("S", "x"))
        assertEquals(StrategyComparison(notes = listOf("The strategy's code and parameters are the same. Files it imports aren't compared.")), same)
    }

    @Test
    fun anotherVersionIsWarnedOf() {
        val differ = compare(column("S", "x"), column("S", "y"), column("S", "x"))
        assertEquals(listOf("Version A", "Version B", "Version A"), differ.differences.single().values.map { it?.value })
        assertTrue("compare different versions" in differ.warnings.single())
        // Today's file isn't what an old run was made with.
        val guess = compare(column("S", "x"), column("S", "y", asItRan = false))
        assertTrue("may not" in guess.warnings.single())
    }

    @Test
    fun aParameterThatDiffersIsARow() {
        val differ = compare(column("S", "x"), column("S", "x", rsi = "32"))
        assertEquals("rsi", differ.differences.single().name)
        assertEquals(listOf("30", "32"), differ.differences.single().values.map { it?.value })
        assertTrue(differ.warnings.isEmpty())
    }

    @Test
    fun theSameValueReadsTheSame() {
        val differ = compare(column("S", "x", rsi = "0.3"), column("S", "x", rsi = "0.10"), column("S", "x", rsi = "0.30"))
        assertEquals(listOf("0.30", "0.10", "0.30"), differ.differences.single().values.map { it?.value })
    }

    @Test
    fun otherStrategiesArentComparedWithEachOther() {
        assertEquals(StrategyComparison(), compare(column("S", "x"), column("T", "y")))
        val mixed = compare(column("S", "x"), column("T", "z"), column("S", "y"))
        assertEquals(listOf("Version A", null, "Version B"), mixed.differences.single().values.map { it?.value })
    }

    @Test
    fun whatIsntKnownOrMayHaveChangedIsSaid() {
        val gone = CompareColumn(strategy = "S", ran = ColumnStrategy(null, asItRan = false))
        val unknown = compare(column("S", "x"), gone).notes.single()
        assertTrue("isn't known for c1" in unknown)
        val old = compare(column("S", "x"), column("S", "x", rsi = null)).notes.single()
        assertTrue("parameters aren't known for c1" in old)
        val today = compare(column("S", "x"), column("S", "x", asItRan = false)).notes
        assertTrue(today.size == 2 && "(c1)" in today[1])
    }

    @Test
    fun oneStillAskedOrThatFailedToOpen() {
        val asked = compare(column("S", "x"), CompareColumn(strategy = "S"))
        assertTrue(asked.notes.single().startsWith("Comparing"))
        assertEquals(StrategyComparison(), compare(column("S", "x"), CompareColumn(strategy = "S", error = "gone")))
    }
}

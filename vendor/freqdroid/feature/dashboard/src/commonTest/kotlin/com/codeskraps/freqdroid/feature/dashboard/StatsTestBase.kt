package com.codeskraps.freqdroid.feature.dashboard

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest

/** Points `Dispatchers.Main` (the ViewModels' `viewModelScope`) at the test scheduler. */
@OptIn(ExperimentalCoroutinesApi::class)
internal abstract class StatsTestBase {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUpMain() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDownMain() = Dispatchers.resetMain()

    /** Runs [body] with a [StatsRig] over [bots], on the same scheduler as `Dispatchers.Main`. */
    protected fun statsTest(
        vararg bots: com.codeskraps.freqdroid.domain.model.Bot,
        body: suspend TestScope.(StatsRig) -> Unit
    ) = runTest(dispatcher) { body(StatsRig(this, bots.toList())) }
}

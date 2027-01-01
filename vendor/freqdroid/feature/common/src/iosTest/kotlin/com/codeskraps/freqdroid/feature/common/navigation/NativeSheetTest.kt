package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.runtime.AbstractApplier
import androidx.compose.runtime.BroadcastFrameClock
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/** What the shell is asked to show as the user closes a sheet. */
class NativeSheetTest {
    private val shown = mutableListOf<NativeSheet>()
    private val presenter = object : SheetPresenter {
        override fun present(sheet: NativeSheet) { shown += sheet }
        override fun close(sheet: NativeSheet) { shown -= sheet }
    }

    @Test
    fun aSheetTheScreenKeepsIsShownAgain() = runSheet(screenCloses = false) { first ->
        assertEquals(1, shown.size)
        assertEquals(false, shown.single() === first)
    }

    @Test
    fun aSheetTheScreenClosesStaysClosed() = runSheet(screenCloses = true) { assertEquals(0, shown.size) }

    /** Shows a sheet, closes it as the user would and runs [check] once it could have come back. */
    private fun runSheet(screenCloses: Boolean, check: (first: NativeSheet) -> Unit) = runBlocking {
        val clock = BroadcastFrameClock()
        val recomposer = Recomposer(coroutineContext + clock)
        val running = launch(clock) { recomposer.runRecomposeAndApplyChanges() }
        var open by mutableStateOf(true)
        val composition = Composition(NoNodes, recomposer)
        composition.setContent {
            CompositionLocalProvider(LocalSheetPresenter provides presenter) {
                if (open) PlatformSheet("Stop", onDismiss = { if (screenCloses) open = false }) {}
            }
        }
        val first = shown.single()
        presenter.close(first)
        first.dismissed()
        repeat(80) {
            Snapshot.sendApplyNotifications()
            delay(10)
            clock.sendFrame(it * 10_000_000L)
        }
        check(first)
        composition.dispose()
        recomposer.cancel()
        running.cancelAndJoin()
    }

    private object NoNodes : AbstractApplier<Unit>(Unit) {
        override fun insertTopDown(index: Int, instance: Unit) = Unit
        override fun insertBottomUp(index: Int, instance: Unit) = Unit
        override fun move(from: Int, to: Int, count: Int) = Unit
        override fun remove(index: Int, count: Int) = Unit
        override fun onClear() = Unit
    }
}

package com.codeskraps.freqdroid.feature.dashboard.scope

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.viewstate.ChartWindow
import com.codeskraps.freqdroid.domain.viewstate.chartWindow
import com.codeskraps.freqdroid.domain.viewstate.putChartWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** A drag moves the window many times a second: it's saved once it settles. */
private const val SAVE_DELAY_MS = 400L

/**
 * A Stats chart's range selector window, saved per scope (All or one bot) under [keyFor]'s key,
 * so the chart opens on the stretch the user left it on, after restarts and as new points come.
 * The owner calls [flush] in `onDispose`, so a drag just before leaving is kept.
 */
internal class SavedChartWindow(
    private val settings: SettingsLocalDataSource,
    private val scope: CoroutineScope,
    private val keyFor: (botId: Long?) -> String
) {
    private var key: String? = null
    private var window = ChartWindow.ALL
    private var pending: Pair<String, ChartWindow>? = null
    private var saveJob: Job? = null

    /** The [start, end] indices into [timestamps] of the window saved for [botId]. */
    fun indicesFor(botId: Long?, timestamps: List<Long>): Pair<Int, Int> {
        val k = keyFor(botId)
        if (k != key) {
            flush()
            key = k
            window = settings.chartWindow(k)
        }
        return window.indicesIn(timestamps)
    }

    /** The user moved the selector to [start]..[end] over [timestamps]. */
    fun update(timestamps: List<Long>, start: Int, end: Int) {
        val k = key ?: return
        window = ChartWindow.of(timestamps, start, end)
        pending = k to window
        saveJob?.cancel()
        saveJob = scope.launch {
            delay(SAVE_DELAY_MS)
            flush()
        }
    }

    fun flush() {
        saveJob?.cancel()
        saveJob = null
        pending?.let { (k, w) -> settings.putChartWindow(k, w) }
        pending = null
    }
}

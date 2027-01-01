package com.codeskraps.freqdroid.shared.widget

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.usecase.ObserveBotStatsUseCase
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import com.codeskraps.freqdroid.feature.common.widget.WidgetData
import com.codeskraps.freqdroid.feature.common.widget.WidgetSnapshot
import com.codeskraps.freqdroid.feature.common.widget.widgetPalette
import com.codeskraps.freqdroid.feature.common.widget.widgetSnapshot
import com.codeskraps.freqdroid.feature.common.widget.widgetTradesSince
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import platform.Foundation.NSUserDefaults
import kotlin.time.Duration.Companion.seconds

/** Keep in sync with Swift `SnapshotStore` (FreqDroidWidget/WidgetSnapshot.swift). */
internal const val APP_GROUP_SUITE = "group.com.codeskraps.freqdroid"
private const val SNAPSHOT_KEY = "freqdroid.widget.snapshot.v2"
/** Up to 4.6.0, for a widget that never shipped. It had the bots' URLs. */
private const val OLD_SNAPSHOT_KEY = "freqdroid.widget.snapshot"

/** In front, the bots are fetched every few seconds; the widgets can't be seen then. */
private val WRITE_EVERY = 15.seconds

/**
 * Writes what the widgets show ([WidgetSnapshot]) into the app group, where the Swift widget
 * extension reads it without linking the Kotlin framework, and has Swift reload the widgets
 * ([WidgetBridge.onSnapshotUpdatedCallback]) when it changed.
 */
class IosWidgetSnapshotWriter(
    private val bots: BotLocalDataSource,
    private val observeBotStats: ObserveBotStatsUseCase,
    private val trades: TradeLocalDataSource,
    private val uiPrefs: UiPrefs,
    private val bridge: WidgetBridge,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val writing = Mutex()

    init {
        // Privacy mode too: the snapshot carries the amounts as text, masked when it's on.
        combine(data(), uiPrefs.themeMode, uiPrefs.primaryColor, uiPrefs.hideAmounts) { data, theme, primary, hide ->
            listOf(data, theme, primary, hide)
        }
            .distinctUntilChanged()
            .conflate()
            .onEach {
                write()
                delay(WRITE_EVERY)
            }
            .launchIn(scope)
    }

    private fun data(): Flow<WidgetData> = combine(
        bots.observeBots(),
        observeBotStats(),
        trades.observeOpenTrades(),
        trades.observeClosedTradesSince(widgetTradesSince()),
        ::WidgetData,
    )

    /** Writes what's cached now. Done when it's saved: iOS may suspend the app right after. */
    suspend fun write() = writing.withLock {
        val palette = widgetPalette(uiPrefs.themeMode.value, uiPrefs.primaryColor.value)
        val json = Json.encodeToString(WidgetSnapshot.serializer(), widgetSnapshot(data().first(), palette))
        val group = NSUserDefaults(suiteName = APP_GROUP_SUITE)
        group.removeObjectForKey(OLD_SNAPSHOT_KEY)
        if (group.stringForKey(SNAPSHOT_KEY) != json) {
            group.setObject(json, forKey = SNAPSHOT_KEY)
            bridge.onSnapshotUpdatedCallback?.invoke()
        }
    }
}

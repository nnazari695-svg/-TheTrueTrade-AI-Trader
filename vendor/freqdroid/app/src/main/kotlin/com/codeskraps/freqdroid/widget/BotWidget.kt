package com.codeskraps.freqdroid.widget

import android.content.Context
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.datastore.preferences.core.Preferences
import androidx.glance.GlanceId
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.currentState
import androidx.glance.state.PreferencesGlanceStateDefinition
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.usecase.ObserveBotStatsUseCase
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import com.codeskraps.freqdroid.feature.common.widget.WidgetData
import com.codeskraps.freqdroid.feature.common.widget.WidgetSelection
import com.codeskraps.freqdroid.feature.common.widget.widgetContent
import com.codeskraps.freqdroid.feature.common.widget.widgetPalette
import com.codeskraps.freqdroid.feature.common.widget.widgetTradesSince
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Glance app-widget showing either all bots or one bot. What it shows is decided
 * by [widgetContent].
 *
 * The cached rows are collected inside the composition: Glance keeps a widget's session for some
 * 45 seconds, and an update in that time recomposes without running [provideGlance] again, so rows
 * read before [provideContent] would stay as they were. After that, [WidgetRefreshCoordinator]
 * starts a new session when the rows change.
 */
class BotWidget : GlanceAppWidget(), KoinComponent {

    private val botLocal: BotLocalDataSource by inject()
    private val observeBotStats: ObserveBotStatsUseCase by inject()
    private val trades: TradeLocalDataSource by inject()
    private val uiPrefs: UiPrefs by inject()

    override val stateDefinition = PreferencesGlanceStateDefinition

    /** The real size: the layout and the charts' bitmaps depend on it. */
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val appWidgetId = GlanceAppWidgetManager(context).getAppWidgetId(id)
        val rows = combine(
            botLocal.observeBots(),
            observeBotStats(),
            trades.observeOpenTrades(),
            trades.observeClosedTradesSince(widgetTradesSince()),
            ::WidgetData
        ).distinctUntilChanged()
        val initial = rows.first()

        provideContent {
            val data by remember { rows }.collectAsState(initial)
            val themeMode by uiPrefs.themeMode.collectAsState()
            val primary by uiPrefs.primaryColor.collectAsState()
            BotWidgetContent(
                context = context,
                appWidgetId = appWidgetId,
                content = widgetContent(currentState<Preferences>().selection(), data),
                colors = remember(themeMode, primary) { WidgetColors(widgetPalette(themeMode, primary)) }
            )
        }
    }
}

private fun Preferences.selection(): WidgetSelection? = when (this[BotWidgetPrefs.KEY_SELECTION_KIND]) {
    BotWidgetPrefs.SELECTION_SUMMARY -> WidgetSelection.Summary
    BotWidgetPrefs.SELECTION_BOT -> this[BotWidgetPrefs.KEY_SELECTION_BOT_ID]?.let { WidgetSelection.OneBot(it) }
    else -> null
}

/** One-shot helper to mark a freshly-configured widget as ready and push its state. */
internal suspend fun writeWidgetSelection(
    context: Context,
    id: GlanceId,
    kind: String,
    botId: Long?
) {
    updateAppWidgetState(context, PreferencesGlanceStateDefinition, id) { prefs ->
        prefs.toMutablePreferences().apply {
            set(BotWidgetPrefs.KEY_SELECTION_KIND, kind)
            if (botId != null) set(BotWidgetPrefs.KEY_SELECTION_BOT_ID, botId)
            else remove(BotWidgetPrefs.KEY_SELECTION_BOT_ID)
            set(BotWidgetPrefs.KEY_CONFIGURED, true)
        }.toPreferences()
    }
}

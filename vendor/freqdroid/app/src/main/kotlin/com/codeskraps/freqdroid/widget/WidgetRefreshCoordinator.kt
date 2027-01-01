package com.codeskraps.freqdroid.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import androidx.glance.appwidget.updateAll
import com.codeskraps.freqdroid.domain.datasource.TradeLocalDataSource
import com.codeskraps.freqdroid.domain.ntfy.PushWidgetRefresh
import com.codeskraps.freqdroid.domain.usecase.ObserveBotStatsUseCase
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import com.codeskraps.freqdroid.feature.common.widget.widgetTradesSince
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

private const val WORK_TAG_PERIODIC = "freqdroid_widget_refresh"
private const val WORK_TAG_PUSH = "freqdroid_widget_refresh_push"
private const val REFRESH_INTERVAL_MINUTES = 15L

/**
 * App-lifetime singleton that keeps the [BotWidget] in sync:
 *
 * - While a widget is placed, runs [WidgetRefreshWorker] every 15 minutes (the WorkManager
 *   minimum) to fetch the bots even if the app hasn't been opened, less often with the screen
 *   off. Without one nothing runs.
 * - Runs it at once when the push relay delivers a bot's message ([onPush]).
 * - Observes what the widget shows, the app's theme and privacy mode at app scope and calls
 *   [BotWidget.updateAll] on every distinct change, so what the app fetches
 *   reaches the widget.
 */
class WidgetRefreshCoordinator(
    private val context: Context,
    observeBotStats: ObserveBotStatsUseCase,
    trades: TradeLocalDataSource,
    uiPrefs: UiPrefs,
) : PushWidgetRefresh {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    init {
        // Also stops the work that versions up to 4.6.0 scheduled on every phone.
        scope.launch { if (hasWidgets()) startPeriodic() else stopPeriodic() }

        // The same as BotWidget draws, and the theme. The day is the one at launch: later ones only add days.
        combine(
            observeBotStats(),
            trades.observeOpenTrades(),
            trades.observeClosedTradesSince(widgetTradesSince()),
            // Privacy mode with the theme: the widget's amounts read •••• when it's on.
            combine(uiPrefs.themeMode, uiPrefs.hideAmounts, ::Pair),
            uiPrefs.primaryColor,
        ) { stats, open, closed, themeAndPrivacy, primary -> listOf(stats, open, closed, themeAndPrivacy, primary) }
            .distinctUntilChanged()
            .drop(1) // skip the initial replay on subscribe
            .onEach {
                Napier.d("WidgetRefreshCoordinator: data or theme changed, refreshing widget")
                BotWidget().updateAll(context)
            }
            .launchIn(scope)
    }

    fun stopPeriodic() {
        WorkManager.getInstance(context).cancelUniqueWork(WORK_TAG_PERIODIC)
    }

    private fun hasWidgets(): Boolean =
        AppWidgetManager.getInstance(context)
            ?.getAppWidgetIds(ComponentName(context, BotWidgetReceiver::class.java))
            ?.isNotEmpty() == true

    fun startPeriodic() {
        val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(
            REFRESH_INTERVAL_MINUTES, TimeUnit.MINUTES
        )
            .setConstraints(networkConstraints())
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_TAG_PERIODIC,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    /** Replaces one still waiting or fetching, so a burst of pushes ends in one fetch after the last. */
    override fun onPush() {
        if (!hasWidgets()) return
        val request = OneTimeWorkRequestBuilder<WidgetRefreshWorker>()
            .setInputData(workDataOf(WidgetRefreshWorker.KEY_PUSH to true))
            .setConstraints(networkConstraints())
            .apply {
                // Runs with the phone idle too. Before Android 12 it would need a notification of its own.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                }
            }
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK_TAG_PUSH, ExistingWorkPolicy.REPLACE, request)
    }

    private fun networkConstraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()
}

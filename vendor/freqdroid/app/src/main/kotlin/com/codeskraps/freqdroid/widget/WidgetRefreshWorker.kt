package com.codeskraps.freqdroid.widget

import android.content.Context
import android.os.PowerManager
import androidx.core.content.edit
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.codeskraps.freqdroid.domain.ntfy.PUSH_WIDGET_REFRESH_DELAY
import com.codeskraps.freqdroid.domain.usecase.RefreshWidgetsUseCase
import com.codeskraps.freqdroid.domain.usecase.isWidgetRefreshDue
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Periodic worker that refreshes cached bot stats and then pokes all installed
 * [BotWidget] instances to re-render. Scheduled by [WidgetRefreshCoordinator].
 *
 * With the screen off it fetches about once an hour ([isWidgetRefreshDue]). It re-renders all the
 * same, which needs no network: "Today" starts again at midnight UTC.
 *
 * After a push ([KEY_PUSH]) it fetches whatever the screen: the user is about to look.
 */
class WidgetRefreshWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams), KoinComponent {

    private val refreshWidgets: RefreshWidgetsUseCase by inject()
    private val prefs get() = applicationContext.getSharedPreferences("widget_refresh", Context.MODE_PRIVATE)

    override suspend fun doWork(): Result = try {
        val afterPush = inputData.getBoolean(KEY_PUSH, false)
        if (afterPush) delay(PUSH_WIDGET_REFRESH_DELAY)
        val now = System.currentTimeMillis()
        val screenOn = applicationContext.getSystemService(PowerManager::class.java).isInteractive
        if (afterPush || isWidgetRefreshDue(screenOn, lastMs = prefs.getLong(KEY_LAST, 0), nowMs = now)) {
            refreshWidgets()
            prefs.edit { putLong(KEY_LAST, now) }
        } else {
            Napier.d("WidgetRefreshWorker: screen off, not fetching")
        }
        BotWidget().updateAll(applicationContext)
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (t: Throwable) {
        Napier.w("WidgetRefreshWorker failed: ${t.message}")
        Result.retry()
    }

    companion object {
        /** Input: a push started this run. */
        const val KEY_PUSH = "push"

        /** When a run last fetched. */
        private const val KEY_LAST = "last_fetch_ms"
    }
}

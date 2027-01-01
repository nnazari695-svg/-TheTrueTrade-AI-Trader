package com.codeskraps.freqdroid.ntfy

import android.content.Context
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.domain.ntfy.NtfySettings
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import java.util.concurrent.TimeUnit

private const val WORK_TAG = "freqdroid_ntfy_poll"
private const val WORK_TAG_IMMEDIATE = "freqdroid_ntfy_poll_now"
private const val FALLBACK_POLL_MINUTES = 15

/**
 * App-lifetime singleton that translates the user's chosen [NtfyDeliveryMode]
 * into concrete Android components:
 *
 * - [NtfyDeliveryMode.FOREGROUND_SERVICE] → starts [NtfyForegroundService] (SSE)
 * - [NtfyDeliveryMode.WORK_MANAGER] → schedules [NtfyPollWorker] at the chosen interval
 *
 * Whenever the settings change (enabled toggle, mode, interval), the previous
 * mechanism is cancelled and the new one is started.
 *
 * Live mode falls back to polling while the foreground service can't run — Android 15+
 * caps dataSync services at 6h per 24h, and API 31+ refuses to start one from the
 * background — and resumes the service the next time the app comes to the foreground.
 *
 * Note: [NtfyOrchestrator] still manages the in-process [NtfySubscriber] for the
 * foreground-service case; this coordinator focuses solely on the Android-level
 * lifecycle management.
 */
class NtfyDeliveryCoordinator(
    private val context: Context,
    ntfySettings: NtfySettings
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    @Volatile private var lastMode: NtfyDeliveryMode? = null
    @Volatile private var lastInterval: Int = -1
    @Volatile private var pollingFallback = false

    init {
        combine(
            ntfySettings.ntfyEnabled,
            ntfySettings.ntfyDeliveryMode,
            ntfySettings.ntfyPollIntervalMinutes,
            ntfySettings.ntfyUrl
        ) { enabled, mode, interval, url ->
            Triple(enabled && url.isNotBlank(), mode, interval)
        }.onEach { (active, mode, intervalMinutes) ->
            Napier.d("NtfyDeliveryCoordinator: active=$active mode=$mode interval=${intervalMinutes}m")
            // Only on leaving live mode, not whenever the service stops: see LiveBudgetAlarm.schedule.
            if (!active || mode != NtfyDeliveryMode.FOREGROUND_SERVICE) LiveBudgetAlarm.cancel(context)
            if (!active) {
                stopAll()
                lastMode = null
                lastInterval = -1
            } else {
                when (mode) {
                    NtfyDeliveryMode.FCM_RELAY -> {
                        // FCM is push-driven; no ntfy SSE or polling needed.
                        // FcmCoordinator handles relay registration separately.
                        if (lastMode != NtfyDeliveryMode.FCM_RELAY) stopAll()
                    }
                    NtfyDeliveryMode.FOREGROUND_SERVICE -> {
                        if (lastMode != NtfyDeliveryMode.FOREGROUND_SERVICE) {
                            stopAll()
                            startForegroundService(intervalMinutes)
                        }
                    }
                    NtfyDeliveryMode.WORK_MANAGER -> {
                        val switchingFromOtherMode = lastMode != null && lastMode != NtfyDeliveryMode.WORK_MANAGER
                        if (switchingFromOtherMode) {
                            // User switched from foreground service → work manager
                            stopAll()
                            scheduleWorkManager(intervalMinutes, replace = true)
                            fireImmediatePoll()
                        } else if (lastMode == null) {
                            // Cold start — ensure periodic work exists without cancelling
                            // any already-scheduled run. KEEP preserves the existing timer.
                            stopForegroundService()
                            scheduleWorkManager(intervalMinutes, replace = false)
                        } else if (lastInterval != intervalMinutes) {
                            // Interval changed — reschedule
                            scheduleWorkManager(intervalMinutes, replace = true)
                            fireImmediatePoll()
                        }
                    }
                }
                lastMode = mode
                lastInterval = intervalMinutes
            }
        }.launchIn(scope)

        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                // Foregrounding resets the dataSync time budget and lifts the background-start ban.
                if (lastMode != NtfyDeliveryMode.FOREGROUND_SERVICE) return
                if (pollingFallback) {
                    Napier.d("NtfyDeliveryCoordinator: app foregrounded, resuming live mode")
                    stopAll()
                }
                // Also when it's still running: the service restarts its own stop clock.
                startForegroundService(lastInterval)
            }
        })
    }

    /** Called by [NtfyForegroundService] and [LiveBudgetReceiver] when Android's dataSync time budget is (nearly) spent. */
    fun onForegroundServiceTimedOut() {
        Napier.w("NtfyDeliveryCoordinator: foreground service timed out, polling until next foreground")
        fallBackToPolling(lastInterval)
    }

    private fun fallBackToPolling(intervalMinutes: Int) {
        pollingFallback = true
        scheduleWorkManager(intervalMinutes.takeIf { it > 0 } ?: FALLBACK_POLL_MINUTES, replace = false)
    }

    private fun stopAll() {
        pollingFallback = false
        WorkManager.getInstance(context).cancelUniqueWork(WORK_TAG)
        WorkManager.getInstance(context).cancelUniqueWork(WORK_TAG_IMMEDIATE)
        stopForegroundService()
    }

    private fun stopForegroundService() {
        context.stopService(NtfyForegroundService.stopIntent(context))
    }

    private fun startForegroundService(intervalMinutes: Int) {
        val intent = NtfyForegroundService.startIntent(context)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                ContextCompat.startForegroundService(context, intent)
            } else {
                context.startService(intent)
            }
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (API 31+): the process was started in
            // the background, e.g. by a widget refresh or a sticky restart.
            Napier.w("NtfyDeliveryCoordinator: can't start foreground service from background, polling instead")
            fallBackToPolling(intervalMinutes)
        }
    }

    private fun scheduleWorkManager(intervalMinutes: Int, replace: Boolean = false) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = PeriodicWorkRequestBuilder<NtfyPollWorker>(
            intervalMinutes.toLong(), TimeUnit.MINUTES
        )
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            WORK_TAG,
            if (replace) ExistingPeriodicWorkPolicy.UPDATE else ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    private fun fireImmediatePoll() {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val immediate = OneTimeWorkRequestBuilder<NtfyPollWorker>()
            .setConstraints(constraints)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            WORK_TAG_IMMEDIATE,
            ExistingWorkPolicy.REPLACE,
            immediate
        )
    }
}

package com.codeskraps.freqdroid.shared

import com.codeskraps.freqdroid.core.notifications.IosBgPollTask
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.domain.ntfy.NtfySettings
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Task identifier registered in Info.plist and BGTaskScheduler. The widgets refresh in the same
 * task (BackgroundRefresh.swift): iOS lets an app queue one refresh only.
 */
const val IOS_NTFY_BG_TASK_ID = "com.codeskraps.freqdroid.ntfypoll"

/**
 * App-lifetime coordinator that watches ntfy settings and notifies Swift whenever
 * the BGAppRefreshTask scheduling should change.
 *
 * @param onScheduleChanged callback invoked on every relevant settings change.
 *   [active] = true when ntfy is enabled, false when it should be unscheduled (also while
 *   the push relay delivers instead).
 *   [intervalSeconds] = desired interval in seconds.
 */
class IosNtfyDeliveryCoordinator(
    private val ntfySettings: NtfySettings,
    private val bgPollTask: IosBgPollTask,
    private val onScheduleChanged: (active: Boolean, intervalSeconds: Double) -> Unit
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var lastActive: Boolean? = null
    private var lastInterval: Int = -1

    init {
        scope.launch {
            schedule().collect { (active, intervalMinutes) ->
                val intervalSeconds = intervalMinutes * 60.0
                Napier.d("IosNtfyDeliveryCoordinator: active=$active interval=${intervalSeconds}s")

                if (active != lastActive || intervalMinutes != lastInterval) {
                    onScheduleChanged(active, intervalSeconds)
                    lastActive = active
                    lastInterval = intervalMinutes
                }
            }
        }
    }

    /** Whether ntfy is polled in the background, and every how many minutes. */
    private fun schedule(): Flow<Pair<Boolean, Int>> = combine(
        ntfySettings.ntfyEnabled,
        ntfySettings.ntfyUrl,
        ntfySettings.ntfyPollIntervalMinutes,
        ntfySettings.ntfyDeliveryMode
    ) { enabled, url, intervalMinutes, mode ->
        (enabled && url.isNotBlank() && mode != NtfyDeliveryMode.FCM_RELAY) to intervalMinutes
    }

    /** For the background task, which also runs for the widgets alone. */
    suspend fun performScheduledPoll() {
        if (schedule().first().first) performPoll()
    }

    suspend fun performPoll() = bgPollTask.performPoll()
}

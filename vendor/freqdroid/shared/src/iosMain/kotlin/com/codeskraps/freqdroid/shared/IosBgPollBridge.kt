package com.codeskraps.freqdroid.shared

import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.feature.bot.main.NtfyDeepLink
import com.codeskraps.freqdroid.feature.bot.main.NtfyDeepLinkStore
import com.codeskraps.freqdroid.shared.push.IosPushInbox
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Swift-callable bridge for BGAppRefreshTask integration and notification tap deep-linking.
 *
 * Swift cannot call Kotlin suspend functions directly; this wraps [IosNtfyDeliveryCoordinator]
 * in a coroutine so BGAppRefreshTask can trigger a poll via a plain callback-style API.
 *
 * Usage (Swift):
 * ```swift
 * sharedBridge.performScheduledPoll { success in task.setTaskCompleted(success: success) }
 * sharedBridge.handleNotificationTap()
 * ```
 */
class IosBgPollBridge {
    internal var coordinator: IosNtfyDeliveryCoordinator? = null
    internal var deepLinkStore: NtfyDeepLinkStore? = null
    internal var engine: SyncEngine? = null
    internal var pushInbox: IosPushInbox? = null
    internal var lifecycle: MutableAppLifecycle? = null
    var onScheduleChangedCallback: ((Boolean, Double) -> Unit)? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /**
     * The scene went active or to the background: starts or stops the sync engine, which opens or
     * closes the bots' websockets with it.
     */
    fun setForeground(active: Boolean) {
        lifecycle?.setForeground(active)
    }

    fun performPoll(completion: (Boolean) -> Unit) = poll(completion) { performPoll() }

    /** [performPoll] if ntfy is polled in the background: not while the push relay delivers instead. */
    fun performScheduledPoll(completion: (Boolean) -> Unit) = poll(completion) { performScheduledPoll() }

    private fun poll(completion: (Boolean) -> Unit, work: suspend IosNtfyDeliveryCoordinator.() -> Unit) {
        scope.launch {
            try {
                coordinator?.work()
                completion(true)
            } catch (_: Exception) {
                completion(false)
            }
        }
    }

    fun performTradeSync(completion: (Boolean) -> Unit) {
        scope.launch {
            try {
                // Closed trades the app missed while it was away (a close bumps what depends on it).
                engine?.refreshEnabled(listOf(SyncKind.ClosedTrades))
                completion(true)
            } catch (_: Exception) {
                completion(false)
            }
        }
    }

    /**
     * Files the pushes the Notification Service Extension decrypted into the inbox. Swift calls
     * it when the app becomes active and when a push arrives or is tapped.
     */
    fun importPushInbox(completion: (Boolean) -> Unit) {
        scope.launch {
            try {
                pushInbox?.importPending()
                completion(true)
            } catch (_: Exception) {
                completion(false)
            }
        }
    }

    /** Called from Swift's UNUserNotificationCenterDelegate when the user taps a notification. */
    fun handleNotificationTap() {
        deepLinkStore?.post(NtfyDeepLink.Notifications)
    }
}

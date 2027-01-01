package com.codeskraps.freqdroid.core.notifications.fcm

import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.domain.ntfy.NtfySettings
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/**
 * App-lifetime singleton. Watches the user's chosen [NtfyDeliveryMode]: keeps an existing
 * push relay registration current while the mode is [NtfyDeliveryMode.FCM_RELAY], and removes
 * any registration otherwise.
 *
 * It never registers a device on its own. A registration starts only when the user taps
 * Register & Save (which calls [FcmRegistrar.ensureRegistered] itself), so one the user
 * removed with Unregister stays removed after a restart, even with the mode still on push.
 * For a registered device it sends a rotated push token, or claims a manage secret, at start.
 *
 * The relay only holds devices whose user chose push-relay delivery (privacy policy). Before
 * 3.3.1 every install registered on its first FCM token, whatever the mode, so this also
 * cleans those up. Switching back to FCM later registers afresh, with a new webhook URL.
 *
 * The mode's first value is the persisted one (SettingsRepository reads it when created), so an FCM
 * user is never unregistered by a default at start-up.
 */
class FcmCoordinator(
    private val registrar: FcmRegistrar,
    settings: NtfySettings,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {

    init {
        settings.ntfyDeliveryMode
            .onEach { mode ->
                if (mode == NtfyDeliveryMode.FCM_RELAY) {
                    if (registrar.isRegistered) {
                        Napier.d("FcmCoordinator: mode=FCM_RELAY, refreshing registration")
                        scope.launch { registrar.ensureRegistered() }
                    }
                } else if (registrar.isRegistered) {
                    Napier.d("FcmCoordinator: mode=$mode, removing relay registration")
                    scope.launch { registrar.unregister() }
                }
            }
            .launchIn(scope)
    }
}

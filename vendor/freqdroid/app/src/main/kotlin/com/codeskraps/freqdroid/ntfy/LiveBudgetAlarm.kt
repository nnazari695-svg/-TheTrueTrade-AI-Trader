package com.codeskraps.freqdroid.ntfy

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.SystemClock
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Stops [NtfyForegroundService] before Android does. Android 15+ gives dataSync services 6h per
 * 24h, reset when the app comes to the foreground, and kills an app whose service is still
 * running after that.
 *
 * An alarm rather than a Handler: a Handler's clock stands still while the device sleeps, so on
 * an idle phone it ran hours late (GlitchTip, 4.10.0 on Android 17). The alarm counts sleep and
 * wakes the device. It is inexact (an exact one needs a permission) and Android may deliver it up
 * to an hour late, hence 4.5h.
 */
object LiveBudgetAlarm {
    private const val STOP_AFTER_MS = (4 * 60 + 30) * 60 * 1000L

    /**
     * Sets the alarm. With [restart] false an alarm already waiting keeps its time: a service
     * Android restarted in the background goes on spending the same budget.
     */
    fun schedule(context: Context, restart: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        if (!restart && pendingIntent(context, PendingIntent.FLAG_NO_CREATE) != null) return
        val operation = pendingIntent(context, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
            AlarmManager.ELAPSED_REALTIME_WAKEUP,
            SystemClock.elapsedRealtime() + STOP_AFTER_MS,
            operation,
        )
    }

    fun cancel(context: Context) {
        val operation = pendingIntent(context, PendingIntent.FLAG_NO_CREATE) ?: return
        context.getSystemService(AlarmManager::class.java).cancel(operation)
        operation.cancel()
    }

    /** One shot, so that once it has fired [schedule] no longer finds it waiting. */
    private fun pendingIntent(context: Context, flag: Int): PendingIntent? =
        PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, LiveBudgetReceiver::class.java),
            flag or PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE,
        )
}

/** [LiveBudgetAlarm] went off: stop the service and poll until the app is opened again. */
class LiveBudgetReceiver : BroadcastReceiver(), KoinComponent {
    private val deliveryCoordinator: NtfyDeliveryCoordinator by inject()

    override fun onReceive(context: Context, intent: Intent?) {
        context.stopService(NtfyForegroundService.stopIntent(context))
        deliveryCoordinator.onForegroundServiceTimedOut()
    }
}

package com.codeskraps.freqdroid.ntfy

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import org.koin.android.ext.android.inject

/**
 * Foreground service that keeps the app process alive so the [NtfyOrchestrator]'s
 * SSE subscription is maintained even when the app is in the background.
 *
 * Shows a minimal persistent status bar notification as required by Android.
 * Started and stopped by [NtfyDeliveryCoordinator].
 */
class NtfyForegroundService : Service() {

    private val deliveryCoordinator: NtfyDeliveryCoordinator by inject()

    companion object {
        const val FOREGROUND_NOTIF_ID = 9001
        const val FOREGROUND_CHANNEL_ID = "freqdroid_ntfy_fg"
        private const val FOREGROUND_CHANNEL_NAME = "FreqDroid Live Notifications"

        fun startIntent(context: Context): Intent =
            Intent(context, NtfyForegroundService::class.java)

        fun stopIntent(context: Context): Intent =
            Intent(context, NtfyForegroundService::class.java)
    }

    override fun onCreate() {
        super.onCreate()
        createForegroundChannel()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(FOREGROUND_NOTIF_ID, buildForegroundNotification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                startForeground(FOREGROUND_NOTIF_ID, buildForegroundNotification())
            }
        } catch (e: IllegalStateException) {
            // ForegroundServiceStartNotAllowedException (API 31+): a sticky restart from the
            // background, or the dataSync budget is already spent.
            handOverToPolling()
        }
    }

    /**
     * A start with the app in front (the coordinator sends one each time it comes there) restarts
     * the clock, as it does Android's budget. One in the background, such as a sticky restart, doesn't.
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val inFront = ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
        LiveBudgetAlarm.schedule(this, restart = inFront)
        return START_STICKY
    }

    /**
     * Android 15+ caps dataSync foreground services at 6h per 24h. The service must stop
     * within seconds of this call or the system crashes the app, so stop first, then hand
     * over to polling. [LiveBudgetAlarm] normally stops it well before this.
     */
    override fun onTimeout(startId: Int, fgsType: Int) {
        handOverToPolling()
    }

    private fun handOverToPolling() {
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        runCatching { deliveryCoordinator.onForegroundServiceTimedOut() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildForegroundNotification(): Notification =
        NotificationCompat.Builder(this, FOREGROUND_CHANNEL_ID)
            .setSmallIcon(com.codeskraps.freqdroid.R.drawable.ic_notification)
            .setContentTitle("FreqDroid")
            .setContentText("Listening for bot notifications")
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setOngoing(true)
            .build()

    private fun createForegroundChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                FOREGROUND_CHANNEL_ID,
                FOREGROUND_CHANNEL_NAME,
                NotificationManager.IMPORTANCE_MIN
            )
            channel.setShowBadge(false)
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }
}

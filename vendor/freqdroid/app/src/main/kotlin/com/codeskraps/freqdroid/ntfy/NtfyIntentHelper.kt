package com.codeskraps.freqdroid.ntfy

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.codeskraps.freqdroid.MainActivity

/**
 * Builds a [PendingIntent] that opens the in-app notifications screen when the
 * user taps an ntfy notification.
 */
object NtfyIntentHelper {

    const val EXTRA_NAV      = "ntfy_nav"

    const val NAV_NOTIFICATIONS = "notifications"

    /** Returns a [PendingIntent] that opens the notifications screen. */
    fun buildPendingIntent(
        context: Context,
        requestCode: Int
    ): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_NAV, NAV_NOTIFICATIONS)
        }

        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}

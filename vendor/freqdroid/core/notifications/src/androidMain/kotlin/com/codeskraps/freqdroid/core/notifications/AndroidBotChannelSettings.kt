package com.codeskraps.freqdroid.core.notifications

import android.content.Context
import android.content.Intent
import android.provider.Settings
import com.codeskraps.freqdroid.domain.ntfy.BotChannelSettings

/** Settings → Apps → FreqDroid → Notifications → a bot's channel, or the all-bots one ([BotNotificationChannels]). */
class AndroidBotChannelSettings(private val context: Context) : BotChannelSettings {

    // Create the channel first: deep-linking to one that doesn't exist yet shows the
    // app-level page instead of the channel's row.
    override fun open(botName: String) = openChannel(BotNotificationChannels.ensureChannel(context, botName))

    override fun openAllBots() = openChannel(BotNotificationChannels.ensureAllBotsChannel(context))

    private fun openChannel(channelId: String) {
        val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

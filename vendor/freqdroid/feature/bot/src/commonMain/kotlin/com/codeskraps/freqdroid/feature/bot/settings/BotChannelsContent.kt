package com.codeskraps.freqdroid.feature.bot.settings

import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel

/** Settings → Per-bot Notifications: a row per bot that opens its system notification channel. */
@Composable
fun BotChannelsContent() {
    val viewModel = rememberViewModel<BotChannelsViewModel>()
    val bots by viewModel.bots.collectAsState()
    val openBotChannelSettings = rememberBotChannelSettingsLauncher()

    ProvideChrome(ScreenChrome(title = "Per-bot Notifications"))

    Column(modifier = Modifier.fillMaxSize()) {
        Text(
            text = "Each bot has its own system notification channel. Open one to mute it, change importance, or pick a custom sound.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )

        if (bots.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "No bots configured",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 12.dp,
                    top = 4.dp,
                    end = 12.dp,
                    bottom = 4.dp + LocalBottomBarPadding.current
                )
            ) {
                items(bots, key = { it.id }) { bot ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { openBotChannelSettings(bot.name) }
                    ) {
                        ListItem(
                            headlineContent = { Text(bot.name) },
                            trailingContent = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                                    contentDescription = "Open system settings"
                                )
                            }
                        )
                    }
                }
            }
        }
    }
}

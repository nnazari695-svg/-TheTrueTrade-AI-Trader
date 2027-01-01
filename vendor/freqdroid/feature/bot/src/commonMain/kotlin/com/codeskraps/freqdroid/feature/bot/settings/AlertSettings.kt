package com.codeskraps.freqdroid.feature.bot.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.alerts.AlertPrefs
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.AlertGroup
import com.codeskraps.freqdroid.feature.common.alerts.BrowserNotifications
import com.codeskraps.freqdroid.feature.common.alerts.PAUSE_HOUR_MS
import com.codeskraps.freqdroid.feature.common.alerts.tomorrowMorning
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.feature.common.util.formatBotTime
import com.codeskraps.freqdroid.feature.common.util.getPlatform
import com.codeskraps.freqdroid.feature.common.util.localUtcOffsetMs
import kotlinx.coroutines.launch
import org.koin.compose.getKoin
import org.koin.compose.koinInject

/**
 * Settings → Alerts, on desktop and the web (docs/alerts.md): what the bots' live connections
 * say, with nothing to set up. Which kinds, which bots, a pause, and on the web the browser's
 * notifications for a hidden tab.
 */
@Composable
internal fun AlertSettings(header: @Composable () -> Unit) {
    val prefs: AlertPrefs = koinInject()
    val uiPrefs: UiPrefs = koinInject()
    val botSource: BotLocalDataSource = koinInject()
    val koin = getKoin()
    val browser = remember { koin.getOrNull<BrowserNotifications>() }
    val enabled by prefs.enabled.collectAsState()
    val groups by prefs.groups.collectAsState()
    val muted by prefs.mutedBots.collectAsState()
    val pausedUntil by prefs.pausedUntil.collectAsState()
    val browserOn by prefs.browserNotifications.collectAsState()
    val zone by uiPrefs.timeZone.collectAsState()
    val bots by remember { botSource.observeBots() }.collectAsState(emptyList())
    val isDesktop = remember { getPlatform().isDesktop }
    val hasTray = remember { getPlatform().hasTray }
    val scope = rememberCoroutineScope()
    var browserPermission by remember { mutableStateOf(browser?.permission()) }

    header()
    SwitchRow(
        title = "Alerts",
        subtitle = if (isDesktop && hasTray) {
            "Trades, locks and bot problems as they happen, from each bot's live connection. " +
                "While FreqDroid runs, its window closed too; nothing to set up."
        } else if (isDesktop) {
            // No tray (GNOME without AppIndicator): closing the window quits, so alerts are
            // pop-ups in the window while it's open.
            "Trades, locks and bot problems as they happen, from each bot's live connection, " +
                "while FreqDroid's window is open. Nothing to set up."
        } else {
            "Trades, locks and bot problems as they happen, from each bot's live connection, " +
                "while this tab is open. Nothing to set up."
        },
        checked = enabled,
        onChange = prefs::setEnabled,
    )
    if (!enabled) return

    val now = currentTimeMillis()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 4.dp, bottom = 8.dp),
    ) {
        if (pausedUntil > now) {
            Text(
                "Paused until ${formatBotTime(pausedUntil, zone)}",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            TextButton(onClick = prefs::resume) { Text("Resume") }
        } else {
            Text("Pause", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            OutlinedButton(onClick = { prefs.pauseUntil(currentTimeMillis() + PAUSE_HOUR_MS) }) { Text("1 hour") }
            OutlinedButton(onClick = { prefs.pauseUntil(tomorrowMorning(currentTimeMillis(), localUtcOffsetMs())) }) {
                Text("Until tomorrow")
            }
        }
    }

    AlertGroup.entries.forEach { group ->
        SwitchRow(
            title = group.label(),
            subtitle = group.description(),
            checked = group in groups,
            onChange = { prefs.setGroup(group, it) },
        )
    }

    val enabledBots = bots.filter { it.isEnabled }
    if (enabledBots.size > 1) {
        Text(
            "Bots",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
        )
        enabledBots.forEach { bot ->
            SwitchRow(
                title = bot.name,
                subtitle = if (bot.id in muted) "Muted" else "Alerts on",
                checked = bot.id !in muted,
                onChange = { prefs.setMuted(bot.id, !it) },
            )
        }
    }

    if (browser != null && browserPermission != "unsupported") {
        SwitchRow(
            title = "Browser notifications",
            subtitle = when {
                browserOn && browserPermission == "denied" ->
                    "Blocked: allow notifications for this site in the browser's settings"
                else -> "Also while this tab is in the background or minimised"
            },
            checked = browserOn && browserPermission == "granted",
            onChange = { on ->
                if (!on) prefs.setBrowserNotifications(false)
                else scope.launch {
                    val granted = browser.requestPermission()
                    browserPermission = browser.permission()
                    prefs.setBrowserNotifications(true)
                    if (!granted) browserPermission = "denied"
                }
            },
        )
    }
}

private fun AlertGroup.label(): String = when (this) {
    AlertGroup.EXITS -> "Trades closed"
    AlertGroup.BOT -> "Bot problems"
    AlertGroup.PROTECTIONS -> "Protections"
    AlertGroup.CANCELS -> "Cancelled orders"
    AlertGroup.ENTRIES -> "Trades opened"
    AlertGroup.STRATEGY -> "Strategy messages"
}

private fun AlertGroup.description(): String = when (this) {
    AlertGroup.EXITS -> "Profit and exit reason, partial exits too"
    AlertGroup.BOT -> "Stopped, warnings, liquidation risk, not answering"
    AlertGroup.PROTECTIONS -> "A pair locked, or all trading paused"
    AlertGroup.CANCELS -> "Entries and exits that timed out or were cancelled"
    AlertGroup.ENTRIES -> "Every entry that fills"
    AlertGroup.STRATEGY -> "What the strategy sends with send_msg"
}

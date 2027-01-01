package com.codeskraps.freqdroid.feature.bot.settings

import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.domain.analytics.GetShareUsageStatsUseCase
import com.codeskraps.freqdroid.domain.analytics.SetShareUsageStatsUseCase
import com.codeskraps.freqdroid.domain.ntfy.FcmRegistrationState
import com.codeskraps.freqdroid.domain.ntfy.FcmStatus
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.feature.common.theme.DisplayTimeZone
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.feature.common.util.localUtcOffsetMs
import com.codeskraps.freqdroid.feature.common.util.utcOffsetLabel
import com.codeskraps.freqdroid.feature.common.theme.ChartMarkerPlacement
import com.codeskraps.freqdroid.feature.common.theme.ThemeMode
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import com.codeskraps.freqdroid.feature.common.util.AppLinks
import com.codeskraps.freqdroid.feature.common.util.appVersionLabel
import com.codeskraps.freqdroid.feature.common.util.getPlatform
import com.codeskraps.freqdroid.feature.common.util.urlHost
import kotlinx.coroutines.launch
import com.codeskraps.freqdroid.domain.settings.SettingsRepository
import org.koin.compose.koinInject

/** Settings: bots, appearance, chart, notifications, privacy and credits; sub-screens are pushed as routes. */
@Composable
fun SettingsContent() {
    val navigator = LocalAppNavigator.current
    val uiPrefs: UiPrefs = koinInject()
    val themeMode by uiPrefs.themeMode.collectAsState()
    val primaryColor by uiPrefs.primaryColor.collectAsState()
    val timeZone by uiPrefs.timeZone.collectAsState()
    val markerPlacement by uiPrefs.chartMarkerPlacement.collectAsState()
    val hideAmounts by uiPrefs.hideAmounts.collectAsState()
    val settings: SettingsRepository = koinInject()
    val ntfyEnabled by settings.ntfyEnabled.collectAsState()
    val ntfyUrl by settings.ntfyUrl.collectAsState()
    val deliveryMode by settings.ntfyDeliveryMode.collectAsState()
    val groupAllBots by settings.groupAllBots.collectAsState()
    val fcmStatus: FcmStatus = koinInject()
    val fcmState by fcmStatus.state.collectAsState()
    val isIos = remember { getPlatform().isIos }
    val isWeb = remember { getPlatform().isWeb }
    val isDesktop = remember { getPlatform().isDesktop }
    val openAllBotsChannelSettings = rememberAllBotsChannelSettingsLauncher()
    val uriHandler = LocalUriHandler.current
    val getShareUsageStats: GetShareUsageStatsUseCase = koinInject()
    val setShareUsageStats: SetShareUsageStatsUseCase = koinInject()
    var shareUsageStats by remember { mutableStateOf(getShareUsageStats()) }

    ProvideChrome(ScreenChrome(title = "Settings"))

    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = LocalBottomBarPadding.current)
        ) {
            // ---- Bots ----
            Text(
                text = "Bots",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
            HorizontalDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { navigator.push(AppRoute.ManageBots) }
                    .padding(horizontal = 16.dp, vertical = 16.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Manage bots", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        text = "Add, edit, reorder, turn on or off",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null)
            }

            // ---- Appearance ----
            Text(
                text = "Appearance",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
            HorizontalDivider()
            ThemeSelector(
                current = themeMode,
                onSelect = { uiPrefs.setThemeMode(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp)
            )
            Text(
                text = "Time zone",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)
            )
            Text(
                text = "Trade, order and lock times, and the chart's time axis",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            TimeZoneSelector(
                current = timeZone,
                onSelect = { uiPrefs.setTimeZone(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)
            )

            // ---- Chart ----
            Text(
                text = "Chart",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
            HorizontalDivider()
            Text(
                text = "Buys and sells",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)
            )
            Text(
                text = markerPlacement.description(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            MarkerPlacementSelector(
                current = markerPlacement,
                onSelect = { uiPrefs.setChartMarkerPlacement(it) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)
            )

            // Desktop and the web hear the bots themselves: Alerts. Phones get push: Notifications.
            if (isWeb || isDesktop) AlertSettings(header = { SettingsSectionHeader("Alerts") })
            if (!isWeb && !isDesktop) {
                // ---- Notifications ----
                Text(
                    text = "Notifications",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
                HorizontalDivider()
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "Enable notifications",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    Switch(
                        checked = ntfyEnabled,
                        onCheckedChange = { settings.setNtfyEnabled(it) }
                    )
                }
                if (ntfyEnabled) {
                    val isFcm = deliveryMode == NtfyDeliveryMode.FCM_RELAY
                    val (statusText, statusColor) = when {
                        isFcm && fcmState is FcmRegistrationState.Registered ->
                            (if (isIos) "Registered (push relay)" else "Registered (FCM)") to
                                MaterialTheme.colorScheme.primary
                        isFcm ->
                            "Not registered" to MaterialTheme.colorScheme.onSurfaceVariant
                        ntfyUrl.isBlank() ->
                            "Not configured" to MaterialTheme.colorScheme.onSurfaceVariant
                        else ->
                            ntfyUrl to MaterialTheme.colorScheme.onSurface
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = statusColor,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { navigator.push(AppRoute.NtfySettings) }) {
                            Text("Edit")
                        }
                    }
                    if (!isFcm) {
                        Text(
                            text = "Topics: freqdroid-<bot-name> per bot",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                    }
                    // Applies to the next alert; the whole row toggles, as Usage stats below.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .toggleable(
                                value = groupAllBots,
                                role = Role.Switch,
                                onValueChange = { settings.setGroupAllBots(it) }
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                            Text(
                                text = "One group for all bots",
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Text(
                                text = if (isIos) {
                                    "One stack in Notification Center for every bot, instead of one per bot"
                                } else {
                                    "One notification icon and bundle for every bot, instead of one per bot"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = groupAllBots, onCheckedChange = null)
                    }
                    // Under the switch, the setup it chooses: Android's one shared channel while
                    // grouped, otherwise one channel per bot. iPhone has no per-channel settings.
                    if (!isIos) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = if (groupAllBots) "Notifications for all bots" else "Per-bot notifications",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Text(
                                    text = if (groupAllBots) {
                                        "Mute or change importance for every bot at once"
                                    } else {
                                        "Mute or change importance for individual bots"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            TextButton(
                                onClick = {
                                    if (groupAllBots) openAllBotsChannelSettings()
                                    else navigator.push(AppRoute.BotChannels)
                                }
                            ) {
                                Text("Open")
                            }
                        }
                    }
                }
                // Before turning them on too: the guide covers the FreqTrade side.
                LinkRow(
                    title = "Setup guide",
                    subtitle = "Connecting FreqTrade's webhooks to FreqDroid",
                    onClick = { uriHandler.openUri(AppLinks.NOTIFICATIONS_GUIDE) }
                )
            }

            // ---- Personalisation ----
            Text(
                text = "Personalisation",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )
            HorizontalDivider()
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Primary Colour",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = if (primaryColor != null) "Custom colour set" else "Default teal",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(onClick = { navigator.push(AppRoute.ColourSettings) }) {
                    Text("Edit")
                }
            }

            // ---- Security ----
            SecuritySettings(header = { SettingsSectionHeader("Security") })

            // ---- Privacy ----
            SettingsSectionHeader("Privacy")
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = hideAmounts,
                        role = Role.Switch,
                        onValueChange = { uiPrefs.setHideAmounts(it) }
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(
                        text = "Hide amounts",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Balances, stakes and profit in your currency show as ••••. " +
                            "Percentages and prices stay. Also the eye above the balance.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = hideAmounts, onCheckedChange = null)
            }
            // Applies at once; the whole row toggles, so the switch itself takes no clicks
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .toggleable(
                        value = shareUsageStats,
                        role = Role.Switch,
                        onValueChange = { share ->
                            setShareUsageStats(share)
                            shareUsageStats = share
                        }
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Column(modifier = Modifier.weight(1f).padding(end = 16.dp)) {
                    Text(
                        text = "Usage stats",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Anonymous counts of screens opened and bots added. " +
                            "Never your bots, logins, notifications or trades.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = shareUsageStats, onCheckedChange = null)
            }
            LinkRow(
                title = "Privacy policy",
                subtitle = urlHost(AppLinks.PRIVACY_POLICY),
                onClick = { uriHandler.openUri(AppLinks.PRIVACY_POLICY) }
            )

            // ---- About ----
            SettingsSectionHeader("About")
            LinkRow(
                title = "FreqDroid",
                subtitle = appVersionLabel(),
                onClick = { uriHandler.openUri(AppLinks.WEBSITE) }
            )

            // ---- Credits ----
            SettingsSectionHeader("Credits")
            LinkRow(
                title = "FreqTrade",
                subtitle = "The trading bot this app is a client for · GPL-3.0",
                onClick = { uriHandler.openUri(AppLinks.FREQTRADE) }
            )
            LinkRow(
                title = "FreqUI",
                subtitle = "FreqTrade's web UI, where the colour theme comes from · GPL-3.0",
                onClick = { uriHandler.openUri(AppLinks.FREQUI) }
            )
            LinkRow(
                title = "ntfy",
                subtitle = "Notifications from your own server · Apache 2.0 / GPL-2.0",
                onClick = { uriHandler.openUri(AppLinks.NTFY) }
            )
            LinkRow(
                title = "Open-source libraries",
                subtitle = "Kotlin, Compose Multiplatform, Ktor, Koin, Navigation 3, SQLDelight, " +
                    "libsodium and more · Apache 2.0, MIT, ISC and others",
                onClick = { uriHandler.openUri(AppLinks.SOURCE_CODE) }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeZoneSelector(
    current: DisplayTimeZone,
    onSelect: (DisplayTimeZone) -> Unit,
    modifier: Modifier = Modifier
) {
    val phoneOffset = remember { utcOffsetLabel(localUtcOffsetMs()(currentTimeMillis())) }
    val options = listOf(DisplayTimeZone.LOCAL, DisplayTimeZone.UTC)
    // The phone's offset only when it isn't UTC already, so the two buttons don't read the same.
    val labels  = listOf(if (phoneOffset == "UTC") "Phone" else "Phone ($phoneOffset)", "UTC")

    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        options.forEachIndexed { index, zone ->
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                selected = current == zone,
                onClick  = { onSelect(zone) },
                label    = { Text(labels[index]) }
            )
        }
    }
}

private fun ChartMarkerPlacement.description(): String = when (this) {
    ChartMarkerPlacement.OFF -> "Not shown on the chart"
    ChartMarkerPlacement.CANDLE -> "Below the candle for a buy, above it for a sell"
    ChartMarkerPlacement.FILL_PRICE -> "On the candle, pointing at the price it filled at"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MarkerPlacementSelector(
    current: ChartMarkerPlacement,
    onSelect: (ChartMarkerPlacement) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = listOf(ChartMarkerPlacement.OFF, ChartMarkerPlacement.CANDLE, ChartMarkerPlacement.FILL_PRICE)
    val labels  = listOf("Off", "Candle", "Fill price")

    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        options.forEachIndexed { index, placement ->
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                selected = current == placement,
                onClick  = { onSelect(placement) },
                label    = { Text(labels[index]) }
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ThemeSelector(
    current: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val options = listOf(ThemeMode.SYSTEM, ThemeMode.LIGHT, ThemeMode.DARK)
    val labels  = listOf("System", "Light", "Dark")

    SingleChoiceSegmentedButtonRow(modifier = modifier) {
        options.forEachIndexed { index, mode ->
            SegmentedButton(
                shape = SegmentedButtonDefaults.itemShape(index = index, count = options.size),
                selected = current == mode,
                onClick  = { onSelect(mode) },
                label    = { Text(labels[index]) }
            )
        }
    }
}

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
    )
    HorizontalDivider()
}

/** A two-line row that opens an external page when tapped. */
@Composable
private fun LinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

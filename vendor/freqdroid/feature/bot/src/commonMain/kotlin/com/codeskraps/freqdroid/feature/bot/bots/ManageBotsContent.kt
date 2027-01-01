package com.codeskraps.freqdroid.feature.bot.bots

import com.codeskraps.freqdroid.feature.common.ui.ConfirmSheet
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.parseColorOrNull
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.HourglassEmpty
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.theme.freqCardColors
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.ChromeAction
import com.codeskraps.freqdroid.feature.common.navigation.ChromeIcon
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel

/** Settings → Bots: the list of bots, their order and whether each is on; adding and editing push the setup screen. */
@Composable
fun ManageBotsContent() {
    val navigator = LocalAppNavigator.current
    val viewModel = rememberViewModel<BotsViewModel>()
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    var deletingId by rememberSaveable { mutableStateOf<Long?>(null) }

    ProvideChrome(
        ScreenChrome(
            title = "Bots",
            items = listOf(
                ChromeAction(ChromeIcon.Add, "Add bot", onClick = { navigator.push(AppRoute.BotSetup()) })
            )
        )
    )

    // Re-check every bot while we're on screen; restarts on returning from the setup screen.
    LifecycleResumeEffect(Unit) {
        viewModel.startAutoRefresh()
        onPauseOrDispose { viewModel.stopAutoRefresh() }
    }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.snackbarMessageShown()
        }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState, Modifier.padding(bottom = LocalBottomBarPadding.current)) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (state.bots.isEmpty() && state.backtestServers.isEmpty()) {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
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
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalBottomBarPadding.current),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Headings only with both kinds to tell apart, or none to trade.
                    val headings = state.backtestServers.isNotEmpty()
                    if (headings && state.bots.isNotEmpty()) item("trading") { SectionHeading("Trading") }
                    itemsIndexed(state.bots, key = { _, item -> item.bot.id }) { index, item ->
                        BotCard(
                            item = item,
                            isFirst = index == 0,
                            isLast = index == state.bots.lastIndex,
                            onToggle = { viewModel.toggleEnabled(item.bot.id, it) },
                            onDelete = { deletingId = item.bot.id },
                            onEdit = { navigator.push(AppRoute.BotSetup(item.bot.id)) },
                            onMoveUp = { viewModel.moveUp(item.bot.id) },
                            onMoveDown = { viewModel.moveDown(item.bot.id) },
                            onMoveToBacktest = { viewModel.moveToBacktest(item.bot.id) }
                        )
                    }
                    if (headings) item("backtest") { SectionHeading("Backtest servers") }
                    items(state.backtestServers, key = { "server-${it.id}" }) { bot ->
                        BacktestServerCard(
                            bot = bot,
                            onEdit = { navigator.push(AppRoute.BotSetup(bot.id)) },
                            onDelete = { deletingId = bot.id }
                        )
                    }
                }
            }
        }
    }

    state.bots.find { it.bot.id == deletingId }?.let { item ->
        ConfirmSheet(
            title = "Delete Bot",
            message = "Remove ${item.bot.name} from FreqDroid, with its login, trade history and chart settings? " +
                "The bot itself keeps running.",
            confirmLabel = "Delete",
            onConfirm = {
                deletingId = null
                viewModel.deleteBot(item.bot.id)
            },
            onDismiss = { deletingId = null },
            destructive = true
        )
    }
    state.backtestServers.find { it.id == deletingId }?.let { bot ->
        ConfirmSheet(
            title = "Delete Backtest Server",
            message = "Remove ${bot.name} from FreqDroid, with its login? The server and its backtests stay.",
            confirmLabel = "Delete",
            onConfirm = {
                deletingId = null
                viewModel.deleteBot(bot.id)
            },
            onDismiss = { deletingId = null },
            destructive = true
        )
    }
}

@Composable
private fun SectionHeading(text: String) = Text(
    text = text,
    style = MaterialTheme.typography.titleSmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    modifier = Modifier.padding(start = 4.dp, top = 8.dp)
)

/** A server that only runs backtests: nothing syncs from it, so there's no switch and no order. */
@Composable
private fun BacktestServerCard(bot: Bot, onEdit: () -> Unit, onDelete: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth(), colors = freqCardColors()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(bot.name, style = MaterialTheme.typography.titleSmall)
                Text(
                    text = if (bot.needsCredentials) "Re-enter password" else bot.apiUrl,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (bot.needsCredentials) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            IconButton(onClick = onEdit) {
                Icon(Icons.Default.Edit, contentDescription = "Edit backtest server", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            IconButton(
                onClick = onDelete,
                colors = IconButtonDefaults.iconButtonColors(contentColor = MaterialTheme.colorScheme.error)
            ) {
                Icon(Icons.Default.Delete, contentDescription = "Delete backtest server")
            }
        }
    }
}

@Composable
private fun BotCard(
    item: BotListItem,
    isFirst: Boolean,
    isLast: Boolean,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit,
    onEdit: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onMoveToBacktest: () -> Unit
) {
    val enabled = item.bot.isEnabled
    val contentAlpha = if (enabled) 1f else 0.4f

    val statusIcon = when (item.status) {
        BotStatus.ONLINE -> Icons.Default.CheckCircle
        BotStatus.UNAUTHORIZED -> Icons.Default.Block
        BotStatus.OFFLINE -> Icons.Default.WifiOff
        null -> Icons.Default.HourglassEmpty
    }
    val statusColor = when (item.status) {
        BotStatus.ONLINE -> ColorProfit
        BotStatus.UNAUTHORIZED -> MaterialTheme.colorScheme.error
        BotStatus.OFFLINE -> ColorLoss
        null -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val statusLabel = when (item.status) {
        BotStatus.ONLINE -> "Online"
        BotStatus.UNAUTHORIZED -> if (item.bot.needsCredentials) "Re-enter password" else "Unauthorized"
        BotStatus.OFFLINE -> "Offline"
        null -> "Checking…"
    }

    Card(modifier = Modifier.fillMaxWidth(), colors = freqCardColors()) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Up / Down arrows on the left
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    if (!isFirst) {
                        IconButton(onClick = onMoveUp, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Default.ArrowUpward,
                                contentDescription = "Move up",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.size(36.dp))
                    }
                    if (!isLast) {
                        IconButton(onClick = onMoveDown, modifier = Modifier.size(36.dp)) {
                            Icon(
                                Icons.Default.ArrowDownward,
                                contentDescription = "Move down",
                                modifier = Modifier.size(18.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        Spacer(modifier = Modifier.size(36.dp))
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Main content
                Column(modifier = Modifier.weight(1f)) {
                    // Top row: status icon · name · status label
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = statusIcon,
                            contentDescription = statusLabel,
                            tint = statusColor.copy(alpha = contentAlpha),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = item.bot.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha)
                        )
                        Text(
                            text = if (enabled) statusLabel else "Disabled",
                            style = MaterialTheme.typography.bodySmall,
                            color = (if (enabled) statusColor else MaterialTheme.colorScheme.onSurfaceVariant)
                                .copy(alpha = contentAlpha)
                        )
                    }

                    Text(
                        text = item.bot.apiUrl,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
                        modifier = Modifier.padding(top = 2.dp)
                    )

                    if (item.nowBacktest) {
                        Text(
                            text = "This server is in webserver mode now: it runs backtests and doesn't trade.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp, end = 12.dp)
                        )
                        FilledTonalButton(onClick = onMoveToBacktest) { Text("Move to Backtest") }
                    }

                    // Action row: switch (left) · edit · delete (right)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Stays enabled even for the last enabled bot: a disabled checked switch
                        // reads as off. Turning that one off is refused with a snackbar instead.
                        Switch(
                            checked = enabled,
                            onCheckedChange = onToggle
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        IconButton(onClick = onEdit) {
                            Icon(
                                Icons.Default.Edit,
                                contentDescription = "Edit bot",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onDelete,
                            colors = IconButtonDefaults.iconButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            )
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete bot")
                        }
                    }
                }
            }
            // The bot's colour (Add/Edit Bot), else the theme's primary, as its badge on Pairs.
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 14.dp, end = 14.dp)
                    .size(12.dp)
                    .background(
                        (parseColorOrNull(item.bot.color) ?: MaterialTheme.colorScheme.primary).copy(alpha = contentAlpha),
                        CircleShape
                    )
            )
        }
    }
}

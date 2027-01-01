package com.codeskraps.freqdroid.feature.dashboard.notifications

import com.codeskraps.freqdroid.feature.common.navigation.SheetAction
import com.codeskraps.freqdroid.feature.common.navigation.PlatformSheet
import androidx.compose.material3.CardDefaults
import com.codeskraps.freqdroid.feature.common.navigation.markedOpen
import com.codeskraps.freqdroid.feature.common.navigation.LocalPaneDetail
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.NotificationItem
import com.codeskraps.freqdroid.domain.ntfy.WebhookAlert
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.theme.freqCardColors
import com.codeskraps.freqdroid.feature.common.ui.parseNotificationMarkdown
import com.codeskraps.freqdroid.feature.common.ui.botColor
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import com.codeskraps.freqdroid.feature.common.util.formatDateLabel
import com.codeskraps.freqdroid.feature.common.util.formatEpochMillis
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.material3.TextButton
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.codeskraps.freqdroid.domain.ntfy.NotificationCategory
import com.codeskraps.freqdroid.feature.common.navigation.ChromeAction
import com.codeskraps.freqdroid.feature.common.navigation.ChromeIcon
import kotlinx.coroutines.launch

/** The notification list; [botName] starts it filtered to that bot (from the bot screen). */
@Composable
fun NotificationsContent(botName: String?) {
    val navigator = LocalAppNavigator.current
    val viewModel = rememberViewModel<NotificationViewModel>()
    val state by viewModel.state.collectAsState()
    val scope = rememberCoroutineScope()

    var showTypeSheet by rememberSaveable { mutableStateOf(false) }
    ProvideChrome(
        ScreenChrome(
            title = "Notifications",
            // Only once a notification has a type: until then there's nothing to filter by.
            items = if (state.typeFilterAvailable) {
                listOf(ChromeAction(ChromeIcon.Filter, "Filter by type", onClick = { showTypeSheet = true }))
            } else {
                emptyList()
            },
        )
    )
    if (showTypeSheet && state.typeFilterAvailable) {
        TypeFilterSheet(
            categories = state.categories,
            hidden = state.hiddenCategories,
            onToggle = viewModel::setCategoryShown,
            onShowAll = viewModel::showAllCategories,
            onDismiss = { showTypeSheet = false },
        )
    }

    // Once: coming back from a trade must keep the filter the user picked since.
    var filterApplied by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(botName) {
        if (botName != null && !filterApplied) viewModel.setBotFilter(botName)
        filterApplied = true
    }

    // Drives the visibility-gated auto-clearAll() collector and the
    // mark-all-read-on-pause behaviour in the ViewModel.
    LifecycleResumeEffect(Unit) {
        viewModel.onResume()
        onPauseOrDispose { viewModel.onPause() }
    }

    // The notification whose trade is open beside the list, marked there; its trade is only
    // known once it's tapped (resolveTradeLink).
    var opened by remember { mutableStateOf<Pair<Long, AppRoute>?>(null) }
    val paneDetail = LocalPaneDetail.current
    NotificationList(
        state = state,
        openedId = opened?.takeIf { it.second == paneDetail }?.first,
        onLoadMore = viewModel::loadMore,
        onBotFilter = viewModel::setBotFilter,
        onShowAllTypes = viewModel::showAllCategories,
        onNotificationClick = { notification ->
            scope.launch {
                val (botId, tradeId) = viewModel.resolveTradeLink(notification) ?: return@launch
                val route = AppRoute.TradeDetail(botId, tradeId)
                opened = notification.id to route
                navigator.push(route)
            }
        }
    )
}

@Composable
private fun NotificationList(
    state: NotificationState,
    openedId: Long?,
    onLoadMore: () -> Unit,
    onBotFilter: (String?) -> Unit,
    onShowAllTypes: () -> Unit,
    onNotificationClick: (NotificationItem) -> Unit
) {
    val hidden = state.effectiveHidden
    Column(modifier = Modifier.fillMaxSize()) {
        // Hide the filter when there's only one bot — there's nothing to filter by.
        if (state.bots.size > 1) {
            BotFilterRow(
                bots = state.bots,
                selectedBotName = state.selectedBotName,
                onSelect = onBotFilter
            )
        }

        if (hidden.isNotEmpty()) {
            HiddenTypesBar(hidden = hidden, onShowAll = onShowAllTypes)
        }

        if (state.isLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        when {
            state.notifications.isEmpty() && !state.isLoading -> {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (hidden.isEmpty()) "No notifications" else "Nothing to show",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (hidden.isNotEmpty()) {
                        Text(
                            text = "The types you've hidden are the only ones here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        TextButton(onClick = onShowAllTypes) { Text("Show all types") }
                    }
                }
            }
            else -> {
                val listState = rememberLazyListState()
                val reachedBottom by remember {
                    derivedStateOf {
                        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()
                        lastVisible != null &&
                            lastVisible.index >= listState.layoutInfo.totalItemsCount - 3
                    }
                }
                LaunchedEffect(reachedBottom) {
                    if (reachedBottom) onLoadMore()
                }

                // By name: a notification keeps the bot's name, not its id. One from before a
                // rename matches no bot and keeps the theme's colour.
                val colorByName = remember(state.bots) { state.bots.associate { it.name to it.color } }
                // Today's messages need no date over them; earlier days get a divider.
                val todayLabel = formatDateLabel(currentTimeMillis())
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + LocalBottomBarPadding.current)
                ) {
                    val notifications = state.notifications
                    notifications.forEachIndexed { index, notification ->
                        val dateLabel = formatDateLabel(notification.receivedAt)
                        val prevDateLabel = if (index > 0) {
                            formatDateLabel(notifications[index - 1].receivedAt)
                        } else null

                        if (dateLabel != todayLabel && dateLabel != prevDateLabel) {
                            item(key = "date_$index") {
                                DateDivider(dateLabel)
                            }
                        }

                        item(key = notification.id) {
                            Box(Modifier.markedOpen(notification.id == openedId, CardDefaults.shape)) {
                                NotificationCard(
                                    notification,
                                    botColor = botColor(colorByName[notification.botName]),
                                    onClick = { onNotificationClick(notification) }
                                )
                            }
                        }
                    }
                    if (state.isLoadingMore) {
                        item {
                            Box(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BotFilterRow(
    bots: List<Bot>,
    selectedBotName: String?,
    onSelect: (String?) -> Unit
) {
    // The screen's own background, as on the other bot selector (BotFilterRow in :feature:common).
    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(key = "filter_all") {
            SelectorChip(text = "All", selected = selectedBotName == null, onClick = { onSelect(null) })
        }
        items(bots, key = { it.id }) { bot ->
            SelectorChip(text = bot.name, selected = selectedBotName == bot.name, onClick = { onSelect(bot.name) })
        }
    }
}

@Composable
private fun DateDivider(dateLabel: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        HorizontalDivider(modifier = Modifier.weight(1f))
        Text(
            text = dateLabel,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 12.dp)
        )
        HorizontalDivider(modifier = Modifier.weight(1f))
    }
}

@Composable
private fun NotificationCard(notification: NotificationItem, botColor: Color, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = freqCardColors(),
        onClick = onClick
    ) {
        Row(modifier = Modifier.height(IntrinsicSize.Min)) {
            if (!notification.isRead) {
                val urgent = WebhookAlert.isLiquidationWarning(notification.message, notification.title)
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .width(4.dp)
                        .clip(RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp))
                        .background(
                            if (urgent) MaterialTheme.colorScheme.error else botColor
                        )
                )
            }
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // A title that is the bot's name (the usual `bot_name`-only template) takes
                    // the bot's colour, as the name line below does when the title is something else.
                    val titleIsBot = notification.botName == notification.title
                    Text(
                        text = notification.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = if (titleIsBot) botColor else Color.Unspecified,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = formatEpochMillis(notification.receivedAt),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (notification.botName.isNotEmpty() && notification.botName != notification.title) {
                    Text(
                        text = notification.botName,
                        style = MaterialTheme.typography.labelSmall,
                        color = botColor,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                Text(
                    text = parseNotificationMarkdown(notification.message),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
    }
}


/** Says what the type filter leaves out, with a way back to everything. */
@Composable
private fun HiddenTypesBar(hidden: Set<NotificationCategory>, onShowAll: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Hiding " + hidden.sortedBy { it.ordinal }.joinToString(", ") { it.label.lowercase() },
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onShowAll) { Text("Show all") }
        }
    }
}

/** One switch per category the stored notifications fall in; the choice is remembered. */
@Composable
private fun TypeFilterSheet(
    categories: Set<NotificationCategory>,
    hidden: Set<NotificationCategory>,
    onToggle: (NotificationCategory, Boolean) -> Unit,
    onShowAll: () -> Unit,
    onDismiss: () -> Unit,
) {
    PlatformSheet(
        title = "Show in the list",
        onDismiss = onDismiss,
        action = SheetAction("Show all", enabled = (hidden intersect categories).isNotEmpty(), onClick = onShowAll)
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 24.dp)) {
            categories.sortedBy { it.ordinal }.forEach { category ->
                val shown = category !in hidden
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .toggleable(value = shown, role = Role.Switch, onValueChange = { onToggle(category, it) })
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(category.label, style = MaterialTheme.typography.bodyLarge)
                        Text(
                            category.detail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = shown, onCheckedChange = null)
                }
            }
            Text(
                text = "Types come from the webhook: add \"type\": \"{type}\" to each FCM event. " +
                    "Notifications without one are under Other. Hidden types still arrive as notifications.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp)
            )
        }
    }
}

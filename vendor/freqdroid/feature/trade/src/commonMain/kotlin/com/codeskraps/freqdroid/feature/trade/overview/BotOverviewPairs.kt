package com.codeskraps.freqdroid.feature.trade.overview

import com.codeskraps.freqdroid.feature.common.ui.quoteCurrency
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedMoney
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.navigation.LocalPaneDetail
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import androidx.compose.foundation.layout.PaddingValues
import com.codeskraps.freqdroid.feature.common.ui.PairText
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.compose.foundation.clickable
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import com.codeskraps.freqdroid.feature.common.ui.LockPairSheet
import com.codeskraps.freqdroid.feature.common.ui.AddBlacklistSheet
import com.codeskraps.freqdroid.feature.common.ui.ConfirmSheet
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.PairLock
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.ui.PairlistRow
import com.codeskraps.freqdroid.feature.common.ui.PairlistSectionHeader
import com.codeskraps.freqdroid.feature.common.util.formatBotTime
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone

/**
 * Pairs: the whitelist with each pair's open trade and lock, the blacklist (add, remove), the
 * locks (delete) and the pairlist methods. A pair opens its chart.
 */
@Composable
internal fun PairsPage(state: BotOverviewState, onOpenChart: (String) -> Unit, actions: PairActions) {
    val info = state.pairlistInfo
    val items = remember(info.whitelist, state.openTrades, state.pairLocks) {
        buildPairItems(info.whitelist, state.openTrades, state.pairLocks)
    }
    var showAddDialog by remember { mutableStateOf(false) }
    var pendingRemoval by remember { mutableStateOf<String?>(null) }
    var pendingLock by remember { mutableStateOf<PairLock?>(null) }
    var showLockSheet by remember { mutableStateOf(false) }
    val divider = MaterialTheme.colorScheme.outlineVariant

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current)
    ) {
        item {
            PairlistSectionHeader("Whitelist (${info.whitelist.size})")
            HorizontalDivider()
        }
        if (items.isEmpty()) {
            item { PairlistRow(text = "Empty", muted = true) }
        } else {
            items(items, key = { "pair_${it.pair}" }) { item ->
                val open = (LocalPaneDetail.current as? AppRoute.Chart)?.pair == item.pair
                Box(if (open) Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)) else Modifier) {
                    PairOverviewRow(item, onClick = { onOpenChart(item.pair) })
                }
                HorizontalDivider(color = divider)
            }
        }

        item {
            PairlistSectionHeader(
                title = "Blacklist (${info.blacklist.size})",
                trailing = {
                    IconButton(onClick = { showAddDialog = true }, enabled = !state.isMutatingPairs) {
                        Icon(Icons.Default.Add, contentDescription = "Add to blacklist")
                    }
                }
            )
            HorizontalDivider()
        }
        if (info.blacklist.isEmpty()) {
            item { PairlistRow(text = "Empty", muted = true) }
        } else {
            items(info.blacklist, key = { "black_$it" }) { pair ->
                PairlistRow(
                    text = pair,
                    isPair = true,
                    trailing = {
                        IconButton(onClick = { pendingRemoval = pair }, enabled = !state.isMutatingPairs) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Remove from blacklist",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
                HorizontalDivider(color = divider)
            }
        }

        item {
            PairlistSectionHeader(
                title = "Locks (${state.pairLocks.size})",
                trailing = {
                    IconButton(onClick = { showLockSheet = true }, enabled = !state.isMutatingPairs) {
                        Icon(Icons.Default.Add, contentDescription = "Lock a pair")
                    }
                }
            )
            HorizontalDivider()
        }
        if (state.pairLocks.isEmpty()) {
            item { PairlistRow(text = "No active locks", muted = true) }
        } else {
            item { PairLockHeaderRow() }
            items(state.pairLocks, key = { "lock_${it.id}" }) { lock ->
                PairLockRow(lock, deleteEnabled = !state.isMutatingPairs, onDelete = { pendingLock = lock })
                HorizontalDivider(color = divider)
            }
        }

        if (info.methods.isNotEmpty()) {
            item {
                PairlistSectionHeader("Methods")
                HorizontalDivider()
            }
            items(info.methods) { method ->
                PairlistRow(text = method)
                HorizontalDivider(color = divider)
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showAddDialog) {
        AddBlacklistSheet(
            isLoading = state.isMutatingPairs,
            onConfirm = { pair ->
                showAddDialog = false
                actions.addToBlacklist(pair)
            },
            onDismiss = { showAddDialog = false }
        )
    }
    pendingRemoval?.let { pair ->
        ConfirmSheet(
            title = "Remove from blacklist",
            message = "Remove $pair from the blacklist?",
            confirmLabel = "Remove",
            destructive = true,
            onConfirm = { pendingRemoval = null; actions.removeFromBlacklist(pair) },
            onDismiss = { pendingRemoval = null }
        )
    }
    if (showLockSheet) {
        LockPairSheet(
            whitelist = info.whitelist,
            canShort = state.generalInfo?.shortAllowed == true,
            isLoading = state.isMutatingPairs,
            onConfirm = { pair, side, duration, reason ->
                showLockSheet = false
                actions.addLock(pair, side, duration, reason)
            },
            onDismiss = { showLockSheet = false }
        )
    }
    pendingLock?.let { lock ->
        ConfirmSheet(
            title = "Delete lock",
            message = "Delete the lock on ${lock.pair}? The bot can trade it again right away.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = { pendingLock = null; actions.deleteLock(lock.id) },
            onDismiss = { pendingLock = null }
        )
    }
}

internal data class OverviewPairItem(
    val pair: String,
    val openTradeCount: Int,
    val profitPct: Double,
    val profitAbs: Double,
    val isLocked: Boolean,
) {
    val hasOpenTrade: Boolean get() = openTradeCount > 0
}

/**
 * The whitelist in FreqTrade's order, untouched: that order is the bot's trade priority (the pairlist
 * handlers rank it, and the bot fills its open-trade slots from the top). Pairs with an open trade
 * that are off the whitelist follow it, oldest trade first, so every position stays reachable.
 */
internal fun buildPairItems(
    whitelist: List<String>,
    open: List<Trade>,
    locks: List<PairLock>
): List<OverviewPairItem> {
    val lockedPairs = locks.filter { it.active }.map { it.pair }.toSet()
    val offWhitelist = open.sortedBy { it.openDate }.map { it.pair }.filter { it !in whitelist }
    return (whitelist + offWhitelist).distinct().map { pair ->
        val openForPair = open.filter { it.pair == pair }
        OverviewPairItem(
            pair = pair,
            openTradeCount = openForPair.size,
            profitPct = openForPair.sumOf { it.profitRatio * 100.0 },
            profitAbs = openForPair.sumOf { it.profitAbs },
            isLocked = pair in lockedPairs,
        )
    }
}

@Composable
private fun PairOverviewRow(item: OverviewPairItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(
                        color = if (item.hasOpenTrade) ColorProfit
                        else MaterialTheme.colorScheme.outlineVariant,
                        shape = CircleShape
                    )
            )
            PairText(
                pair = item.pair,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (item.hasOpenTrade) FontWeight.SemiBold else FontWeight.Normal
            )
            if (item.isLocked) {
                Icon(
                    Icons.Default.Lock,
                    contentDescription = "Locked",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
        if (item.hasOpenTrade) {
            val profitColor = if (item.profitPct >= 0) ColorProfit else ColorLoss
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = fmtSignedPct(item.profitPct),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = profitColor
                )
                Text(
                    text = fmtSignedMoney(item.profitAbs, quoteCurrency(item.pair)),
                    style = MaterialTheme.typography.bodySmall,
                    color = profitColor
                )
            }
        }
    }
}

@Composable
private fun PairLockHeaderRow() {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = "Pair",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1.2f)
        )
        Text(
            text = "Until",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1.4f)
        )
        Text(
            text = "Reason",
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1.4f)
        )
        Spacer(Modifier.size(40.dp))
    }
}

@Composable
private fun PairLockRow(lock: PairLock, deleteEnabled: Boolean, onDelete: () -> Unit) {
    val zone = rememberDisplayTimeZone()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(modifier = Modifier.weight(1.2f)) {
            PairText(
                pair = lock.pair,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
            if (lock.side != "*") {
                Text(
                    text = lock.side,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Text(
            text = formatBotTime(lock.lockEndTime, zone, seconds = false),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            modifier = Modifier.weight(1.4f)
        )
        Text(
            text = lock.reason.ifBlank { "—" },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            modifier = Modifier.weight(1.4f)
        )
        IconButton(onClick = onDelete, enabled = deleteEnabled, modifier = Modifier.size(40.dp)) {
            Icon(
                Icons.Default.Delete,
                contentDescription = "Delete lock",
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

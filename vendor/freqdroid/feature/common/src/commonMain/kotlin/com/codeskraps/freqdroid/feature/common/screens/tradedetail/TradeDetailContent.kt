package com.codeskraps.freqdroid.feature.common.screens.tradedetail

import com.codeskraps.freqdroid.feature.common.ui.quoteCurrency
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import com.codeskraps.freqdroid.feature.common.ui.fmtMoney
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.PairText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CandlestickChart
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.TradeCustomData
import com.codeskraps.freqdroid.domain.model.TradeDetail
import com.codeskraps.freqdroid.domain.model.TradeOrder
import com.codeskraps.freqdroid.domain.model.grouped
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.ui.TradeAction
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.TradeActionSheets
import com.codeskraps.freqdroid.feature.common.ui.fmt6
import com.codeskraps.freqdroid.feature.common.ui.rememberTradeActionDispatcher
import com.codeskraps.freqdroid.feature.common.ui.fmtRate
import com.codeskraps.freqdroid.feature.common.util.tradeDuration
import kotlin.math.roundToInt
import com.codeskraps.freqdroid.feature.common.util.formatBotTime
import com.codeskraps.freqdroid.feature.common.util.parseDateToEpochMs
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone

/**
 * One trade, open or closed: its general figures, the trade actions, fees, stoploss, futures
 * details and orders. An open trade has every action; a closed one has Chart.
 */
@Composable
fun TradeDetailContent(botId: Long, tradeId: Int) {
    val navigator = LocalAppNavigator.current
    val viewModel = rememberViewModel<TradeDetailViewModel>()
    val state by viewModel.state.collectAsState()
    val actionState by viewModel.tradeActions.state.collectAsState()
    val onAction = rememberTradeActionDispatcher(viewModel.tradeActions)

    LaunchedEffect(botId, tradeId) {
        viewModel.load(botId, tradeId)
    }
    // A deleted trade has nothing left to show: leave once its result is read.
    LaunchedEffect(state.deleted, actionState.actionResult) {
        if (state.deleted && actionState.actionResult == null) navigator.pop()
    }

    val detail = state.detail
    ProvideChrome(ScreenChrome(title = detail?.pair ?: "Trade Detail", titleIsPair = detail != null))

    val retry = { viewModel.load(botId, tradeId) }
    when {
        // The cached copy shows while the bot's loads, and stays, with a notice, if it can't.
        detail != null -> {
            TradeDetailBody(
                detail = detail,
                customData = state.customData,
                strategyDataExpanded = state.strategyDataExpanded,
                onStrategyDataExpanded = viewModel::setStrategyDataExpanded,
                actions = detailActions(tradeOf(botId, tradeId, detail), detail, onAction),
                notice = state.error?.takeIf { state.isCached && !state.isLoading }?.let { error ->
                    { CachedNotice(error, onRetry = retry) }
                }
            )
        }
        state.isLoading -> {
            FreqDroidSpinner(Modifier.fillMaxSize())
        }
        state.error != null -> {
            TradeUnavailable(state.error.orEmpty(), onRetry = retry)
        }
    }
    TradeActionSheets(viewModel.tradeActions)
}

/** Above a cached trade: the bot couldn't be reached, so this is the copy the app keeps. */
@Composable
private fun CachedNotice(error: String, onRetry: () -> Unit) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Showing the saved copy", style = MaterialTheme.typography.labelLarge)
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            TextButton(onClick = onRetry) { Text("Retry") }
        }
    }
}

/** No copy of the trade on the device, and the bot's couldn't be fetched. */
@Composable
private fun TradeUnavailable(error: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "Couldn't load this trade",
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center
        )
        Text(
            text = error,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp)
        )
        TextButton(onClick = onRetry, modifier = Modifier.padding(top = 8.dp)) { Text("Retry") }
    }
}

/** One button of the Actions row. */
private class DetailAction(
    val label: String,
    val icon: ImageVector,
    val onClick: () -> Unit,
    val destructive: Boolean = false
)

private fun detailActions(
    trade: Trade,
    detail: TradeDetail,
    onAction: (TradeAction) -> Unit
): List<DetailAction> = buildList {
    val chart = DetailAction("Chart", Icons.Default.CandlestickChart, { onAction(TradeAction.Chart(trade)) })
    if (!detail.isOpen) {
        add(chart)
        return@buildList
    }
    // The chart screen's Trade icon (ChromeIcon.Trade): it opens the same ticket.
    add(DetailAction("Trade", Icons.Default.SwapHoriz, { onAction(TradeAction.ForceExit(trade)) }))
    add(chart)
    if (detail.hasOpenOrders) {
        add(
            DetailAction(
                "Cancel order",
                Icons.Default.Cancel,
                { onAction(TradeAction.CancelOpenOrder(trade)) },
                destructive = true
            )
        )
    }
    add(DetailAction("Reload", Icons.Default.Refresh, { onAction(TradeAction.Reload(trade)) }))
    add(DetailAction("Delete", Icons.Default.Delete, { onAction(TradeAction.Delete(trade)) }, destructive = true))
}

/** The trade's actions side by side as icons (named for screen readers), sharing the width equally. */
@Composable
private fun ActionsRow(actions: List<DetailAction>) {
    Row(modifier = Modifier.fillMaxWidth()) {
        actions.forEach { action ->
            val tint = if (action.destructive) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.primary
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = action.onClick)
                    .padding(vertical = 10.dp),
                contentAlignment = Alignment.Center
            ) {
                Icon(action.icon, contentDescription = action.label, tint = tint)
            }
        }
    }
}

private fun tradeOf(botId: Long, tradeId: Int, detail: TradeDetail) = Trade(
    botId = botId,
    tradeId = tradeId,
    pair = detail.pair,
    stakeAmount = detail.stakeAmount,
    amount = detail.amount,
    openDate = detail.openDate,
    closeDate = detail.closeDate,
    openRate = detail.openRate,
    closeRate = detail.closeRate,
    profitAbs = detail.profitAbs,
    profitRatio = detail.profitRatio,
    isOpen = detail.isOpen,
    leverage = detail.leverage,
    isShort = detail.isShort,
    enterTag = detail.enterTag,
    exitReason = detail.exitReason
)

@Composable
private fun TradeDetailBody(
    detail: TradeDetail,
    customData: List<TradeCustomData>,
    strategyDataExpanded: Boolean,
    onStrategyDataExpanded: (Boolean) -> Unit,
    actions: List<DetailAction>,
    modifier: Modifier = Modifier,
    notice: (@Composable () -> Unit)? = null
) {
    val zone = rememberDisplayTimeZone()
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .padding(bottom = LocalBottomBarPadding.current),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        notice?.invoke()
        SectionHeader("General")
        DetailGroup {
            DetailRow("Trade Id", detail.tradeId.toString())
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                DetailLabel("Pair")
                PairText(pair = detail.pair, style = MaterialTheme.typography.bodyMedium)
            }
        }
        DetailGroup {
            DetailRow("Open date", formatBotTime(detail.openDate, zone, seconds = true))
            detail.closeDate?.let { DetailRow("Close date", formatBotTime(it, zone, seconds = true)) }
            tradeDuration(detail.openDate, detail.closeDate)?.let { DetailRow("Duration", it) }
        }
        val exitReason = detail.exitReason.takeIf { !detail.isOpen }
        if (detail.enterTag != null || exitReason != null) {
            DetailGroup {
                detail.enterTag?.let { DetailRow("Entry tag", it) }
                exitReason?.let { DetailRow("Exit reason", it) }
            }
        }
        DetailGroup {
            val leverageLabel = detail.leverage?.let { " (${it.toInt()}x)" } ?: ""
            DetailRow("Total Stake", "${maskAmount(fmt6(detail.stakeAmount))} ${stakeCurrency(detail.pair)}$leverageLabel")
            DetailRow("Amount", maskAmount(fmtRate(detail.amount)))
        }
        DetailGroup {
            DetailRow("Open Rate", fmt6(detail.openRate))
            if (detail.isOpen) {
                detail.currentRate?.let { DetailRow("Current Rate", fmt6(it)) }
            }
            detail.closeRate?.let { DetailRow("Close Rate", fmt6(it)) }
        }
        val profitColor = if (detail.profitRatio >= 0) ColorProfit else ColorLoss
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            DetailLabel(if (detail.isOpen) "Open Profit" else "Close Profit")
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${fmtPct(detail.profitRatio)}%",
                    color = profitColor,
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "(${fmtMoney(detail.profitAbs, quoteCurrency(detail.pair))})",
                    color = profitColor,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
        // Differs from the open profit only once part of the position has been exited.
        val totalAbs = detail.totalProfitAbs
        if (detail.isOpen && totalAbs != null && kotlin.math.abs(totalAbs - detail.profitAbs) > 1e-9) {
            val totalColor = if (totalAbs >= 0) ColorProfit else ColorLoss
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                DetailLabel("Total Profit (incl. partial exits)")
                Column(horizontalAlignment = Alignment.End) {
                    detail.totalProfitRatio?.let {
                        Text(
                            text = "${fmtPct(it)}%",
                            color = totalColor,
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                    Text(
                        text = "(${fmtMoney(totalAbs, quoteCurrency(detail.pair))})",
                        color = totalColor,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        }

        // The row sits closer to its dividers than the sections' 16dp spacing.
        if (actions.isNotEmpty()) Column {
            HorizontalDivider()
            ActionsRow(actions)
            HorizontalDivider()
        }

        SectionHeader("Details")
        detail.minRate?.let { DetailRow("Min Rate", fmt6(it)) }
        detail.maxRate?.let { DetailRow("Max Rate", fmt6(it)) }
        if (detail.feeOpenCost != null || detail.feeOpen != null) {
            val feePct = detail.feeOpen?.let { " (${fmtPct3(it)}%)" } ?: ""
            val currency = detail.feeOpenCurrency?.let { " $it" } ?: ""
            DetailRow(
                "Fees open",
                "${detail.feeOpenCost?.let { maskAmount(fmt6(it)) } ?: "—"}$currency$feePct"
            )
        }
        if (detail.feeCloseCost != null || detail.feeClose != null) {
            val feePct = detail.feeClose?.let { " (${fmtPct3(it)}%)" } ?: ""
            val currency = detail.feeCloseCurrency?.let { " $it" } ?: ""
            DetailRow(
                "Fees close",
                "${detail.feeCloseCost?.let { maskAmount(fmt6(it)) } ?: "—"}$currency$feePct"
            )
        }

        // A backtest's trades come without a stop.
        val hasStoploss = listOf(
            detail.stopLossRatio, detail.stopLossAbs, detail.initialStopLossRatio, detail.initialStopLossAbs, detail.openTradeValue
        ).any { it != null }
        if (hasStoploss) {
            HorizontalDivider()

            SectionHeader("Stoploss")
            if (detail.stopLossRatio != null || detail.stopLossAbs != null) {
                DetailRow(
                    "Stoploss",
                    "${detail.stopLossRatio?.let { fmtPct(it) } ?: "—"}% | ${detail.stopLossAbs?.let { fmt6(it) } ?: "—"}"
                )
            }
            if (detail.isOpen) {
                detail.stoplossCurrentDistRatio?.let { DetailRow("Distance to stoploss", "${fmtPct(it)}%") }
            }
            detail.openTradeValue?.let { DetailRow("At risk", maskAmount(fmt6(it))) }
            if (detail.initialStopLossRatio != null || detail.initialStopLossAbs != null) {
                DetailRow(
                    "Initial Stoploss",
                    "${detail.initialStopLossRatio?.let { fmtPct(it) } ?: "—"}% | ${detail.initialStopLossAbs?.let { fmt6(it) } ?: "—"}"
                )
            }
        }

        if (detail.tradingMode != null && detail.tradingMode != "spot") {
            HorizontalDivider()
            SectionHeader("Futures/Margin")
            val direction = if (detail.isShort) "short" else "long"
            val lev = detail.leverage?.let { " - ${it.toInt()}x" } ?: ""
            DetailRow("Direction", "$direction$lev")
            // Settled in the pair's settle currency ("BTC/USDT:USDT"), positive when received.
            val settle = detail.pair.substringAfter(':', detail.pair.substringAfter('/', ""))
            detail.fundingFees?.let {
                val sign = if (it > 0) "+" else ""
                DetailRow("Funding fees", "${maskAmount("$sign${fmt6(it)}")} $settle".trimEnd())
            }
            detail.interestRate?.let { DetailRow("Interest rate", it.toString()) }
            DetailRow("Liquidation Price", detail.liquidationPrice?.let { fmt6(it) } ?: "N/A")
        }

        if (customData.isNotEmpty()) {
            HorizontalDivider()
            // It can run long: a tap on the header folds it, on every trade, across restarts.
            CollapsibleSectionHeader(
                title = "Strategy data [${customData.size}]",
                expanded = strategyDataExpanded,
                onToggle = { onStrategyDataExpanded(!strategyDataExpanded) }
            )
            if (strategyDataExpanded) {
                customData.forEach { StrategyDataRow(it.key, it.value) }
                // Strategies rewrite these as the trade runs: say how fresh the newest is.
                customData.maxOf { parseDateToEpochMs(it.lastWritten) ?: 0L }
                    .takeIf { it > 0L }
                    ?.let {
                        Text(
                            text = "Updated ${formatBotTime(it, zone)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
            }
        }

        HorizontalDivider()

        // Working orders apart from executed ones, as the Bot screen keeps Open orders apart from
        // Positions. Each order keeps its number in the trade.
        val groups = detail.orders.grouped()
        var first = true
        listOf(
            "Open orders" to groups.open,
            "Filled orders" to groups.filled,
            "Cancelled orders" to groups.cancelled
        ).forEach { (title, orders) ->
            if (orders.isEmpty()) return@forEach
            if (!first) HorizontalDivider()
            first = false
            SectionHeader("$title [${orders.size}]")
            orders.forEachIndexed { i, (index, order) ->
                OrderRow(index + 1, order)
                if (i < orders.lastIndex) Spacer(modifier = Modifier.height(8.dp))
            }
        }
        if (first) SectionHeader("Orders [0]")
    }
}

@Composable
private fun SectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary
    )
}

/** A [SectionHeader] the whole width of which opens and closes its section, with a chevron. */
@Composable
private fun CollapsibleSectionHeader(title: String, expanded: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = if (expanded) "Collapse" else "Expand", onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.weight(1f)) { SectionHeader(title) }
        Icon(
            imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
    }
}

@Composable
private fun DetailLabel(label: String) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** Rows that belong together, closer to each other than to the rest of their section. */
@Composable
private fun DetailGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        DetailLabel(label)
        Text(text = value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** A key and what the strategy stored; a long value (a dict, a list) wraps under its own width. */
@Composable
private fun StrategyDataRow(key: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth()) {
        DetailLabel(key)
        Spacer(Modifier.width(12.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun OrderRow(index: Int, order: TradeOrder) {
    val zone = rememberDisplayTimeZone()
    val dateStr = order.listedTimestamp?.let { formatBotTime(it, zone) } ?: ""
    Column {
        Text(
            text = "(#$index)  $dateStr",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val sideColor = if (order.side.lowercase() == "buy") ColorProfit else ColorLoss
            Text(
                text = order.side,
                color = sideColor,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium
            )
            Text("for", style = MaterialTheme.typography.bodySmall)
            Text(fmt6(order.safePrice), style = MaterialTheme.typography.bodySmall)
            Text(
                "|",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                // An open order part-filled shows how far it got; a closed one what executed.
                text = when {
                    order.isOpen && order.filled > 0.0 -> "${maskAmount(fmtRate(order.filled))} / ${maskAmount(fmtRate(order.amount))}"
                    order.isOpen || order.isCancelledUnfilled -> maskAmount(fmtRate(order.amount))
                    else -> maskAmount(fmtRate(order.filled))
                },
                style = MaterialTheme.typography.bodySmall
            )
            order.orderTag?.let {
                Text(
                    "|",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ---- Formatting helpers ----

private fun fmtPct(ratio: Double): String = fmt2(ratio * 100)

/** A fee rate: three decimals, since many are like 0.075 %. */
private fun fmtPct3(ratio: Double): String {
    val pct = (ratio * 100000).roundToInt() / 1000.0
    return pct.toString()
}

private fun stakeCurrency(pair: String): String {
    val parts = pair.split("/", ":")
    return if (parts.size >= 2) parts[1].split(":").first() else ""
}

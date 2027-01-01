package com.codeskraps.freqdroid.feature.trade.overview

import com.codeskraps.freqdroid.feature.common.navigation.openBeside
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import androidx.compose.material3.CardDefaults
import com.codeskraps.freqdroid.feature.common.sort.ClosedSortField
import com.codeskraps.freqdroid.feature.common.sort.ClosedTradeFilter
import com.codeskraps.freqdroid.feature.common.sort.ClosedTradesSortFilterSheet
import com.codeskraps.freqdroid.feature.common.sort.FillFilter
import com.codeskraps.freqdroid.feature.common.sort.FillSortField
import com.codeskraps.freqdroid.feature.common.sort.FillsSortFilterSheet
import com.codeskraps.freqdroid.feature.common.sort.ListSort
import com.codeskraps.freqdroid.feature.common.sort.OrderSortField
import com.codeskraps.freqdroid.feature.common.sort.PositionSortField
import com.codeskraps.freqdroid.feature.common.sort.SortFilterBar
import com.codeskraps.freqdroid.feature.common.sort.SortRow
import com.codeskraps.freqdroid.feature.common.sort.sortedClosed
import com.codeskraps.freqdroid.feature.common.sort.sortedFills
import com.codeskraps.freqdroid.feature.common.theme.dividerColor
import androidx.compose.foundation.layout.PaddingValues
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.domain.model.OpenOrder
import com.codeskraps.freqdroid.domain.model.fillDetails
import com.codeskraps.freqdroid.domain.model.key
import com.codeskraps.freqdroid.domain.model.positions
import com.codeskraps.freqdroid.feature.common.ui.ClosedTradeCard
import com.codeskraps.freqdroid.feature.common.ui.FillRow
import com.codeskraps.freqdroid.feature.common.ui.OpenTradeCard
import com.codeskraps.freqdroid.feature.common.ui.OpenOrderRow

/**
 * One tab's page in the pager: its own list, so only the rows on screen are composed and a long
 * list scrolls inside the page once the header above the tabs is gone.
 */
@Composable
internal fun TabPage(
    tab: OverviewTab,
    state: BotOverviewState,
    controls: ListControls,
    positions: List<Trade>,
    orders: List<OpenOrder>,
    stakeCurrency: String,
    onOpenTrade: (botId: Long, tradeId: Int) -> Unit,
    onOpenChart: (pair: String) -> Unit,
    pairActions: PairActions
) {
    val divider = dividerColor()
    if (tab == OverviewTab.PAIRS) {
        PairsPage(state = state, onOpenChart = onOpenChart, actions = pairActions)
        return
    }
    val fills = remember(state.fills, controls.fillSort, controls.fillFilter) {
        if (tab == OverviewTab.FILLS) state.fills.sortedFills(controls.fillSort, controls.fillFilter) else emptyList()
    }
    // Open trades change every second with the price; only these fields matter to the fills.
    val openFees = state.openTrades.map { Triple(it.tradeId, it.feeOpenRate, it.feeCloseRate) }
    val fillDetails = remember(tab, state.fills, state.closedTrades, openFees) {
        if (tab == OverviewTab.FILLS) state.fills.fillDetails(state.openTrades + state.closedTrades) else emptyMap()
    }
    val closed = remember(state.closedTrades, controls.closedSort, controls.closedFilter) {
        if (tab == OverviewTab.CLOSED_TRADES) state.closedTrades.sortedClosed(controls.closedSort, controls.closedFilter) else emptyList()
    }
    var showSheet by remember { mutableStateOf(false) }
    // As the Bots tab, the screen is full screen: the pages scroll behind the bottom bar.
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current)
    ) {
        when (tab) {
            OverviewTab.POSITIONS -> {
                if (positions.isEmpty()) {
                    item { EmptyTab("No open positions") }
                } else {
                    item { SortRow(controls.positionSort, PositionSortField.entries, controls.onPositionSort) }
                    items(positions, key = { it.tradeId }) { trade ->
                        Box(
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                .openBeside(AppRoute.TradeDetail(trade.botId, trade.tradeId), CardDefaults.shape)
                        ) {
                            OpenTradeCard(
                                trade = trade,
                                onClick = { onOpenTrade(trade.botId, trade.tradeId) }
                            )
                        }
                    }
                }
            }
            OverviewTab.ORDERS -> {
                if (orders.isEmpty()) {
                    item { EmptyTab("No open orders") }
                } else {
                    item { SortRow(controls.orderSort, OrderSortField.entries, controls.onOrderSort) }
                    items(orders, key = { "${it.tradeId}_${it.orderId}" }) { order ->
                        Box(Modifier.openBeside(AppRoute.TradeDetail(order.botId, order.tradeId))) {
                            OpenOrderRow(
                                order = order,
                                onClick = { onOpenTrade(order.botId, order.tradeId) }
                            )
                        }
                        HorizontalDivider(color = divider)
                    }
                }
            }
            OverviewTab.FILLS -> {
                if (state.fills.isEmpty()) {
                    item { EmptyTab("No fills yet") }
                } else {
                    item {
                        SortFilterBar(
                            sort = controls.fillSort,
                            filterActive = controls.fillFilter.isActive,
                            shown = fills.size,
                            total = state.fills.size,
                            onOpen = { showSheet = true },
                            onClear = { controls.onFillFilter(FillFilter()) }
                        )
                    }
                    if (fills.isEmpty()) item { EmptyTab("No fills match") }
                    items(fills.take(FILLS_DISPLAY_CAP), key = { "${it.tradeId}_${it.orderId}" }) { fill ->
                        Box(Modifier.openBeside(AppRoute.TradeDetail(fill.botId, fill.tradeId))) {
                            FillRow(
                                fill = fill,
                                details = fillDetails[fill.key],
                                stakeCurrency = stakeCurrency,
                                onClick = { onOpenTrade(fill.botId, fill.tradeId) }
                            )
                        }
                        HorizontalDivider(color = divider)
                    }
                }
            }
            OverviewTab.CLOSED_TRADES -> {
                if (state.closedTrades.isEmpty()) {
                    item { EmptyTab("No closed trades") }
                } else {
                    item {
                        SortFilterBar(
                            sort = controls.closedSort,
                            filterActive = controls.closedFilter.isActive,
                            shown = closed.size,
                            total = state.closedTrades.size,
                            onOpen = { showSheet = true },
                            onClear = { controls.onClosedFilter(ClosedTradeFilter()) }
                        )
                    }
                    if (closed.isEmpty()) item { EmptyTab("No closed trades match") }
                    items(closed.take(CLOSED_TRADES_DISPLAY_CAP), key = { it.tradeId }) { trade ->
                        Box(
                            Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                                .openBeside(AppRoute.TradeDetail(trade.botId, trade.tradeId), CardDefaults.shape)
                        ) {
                            ClosedTradeCard(trade = trade, onClick = { onOpenTrade(trade.botId, trade.tradeId) })
                        }
                    }
                }
            }
            OverviewTab.PAIRS -> Unit
        }
        item { Spacer(Modifier.height(16.dp)) }
    }

    if (showSheet && tab == OverviewTab.FILLS) {
        FillsSortFilterSheet(
            sort = controls.fillSort,
            filter = controls.fillFilter,
            onSortChange = controls.onFillSort,
            onFilterChange = controls.onFillFilter,
            onDismiss = { showSheet = false }
        )
    }
    if (showSheet && tab == OverviewTab.CLOSED_TRADES) {
        val trades = state.closedTrades
        ClosedTradesSortFilterSheet(
            sort = controls.closedSort,
            filter = controls.closedFilter,
            exitReasons = remember(trades) { trades.mapNotNull { it.exitReason?.takeIf(String::isNotBlank) }.distinct().sorted() },
            enterTags = remember(trades) { trades.mapNotNull { it.enterTag?.takeIf(String::isNotBlank) }.distinct().sorted() },
            hasShorts = remember(trades) { trades.any { it.isShort } },
            onSortChange = controls.onClosedSort,
            onFilterChange = controls.onClosedFilter,
            onDismiss = { showSheet = false }
        )
    }
}

/** The tabs' sort orders (saved, shared with the Pairs tab) and filters, and how to change them. */
internal class ListControls(
    val positionSort: ListSort<PositionSortField>,
    val orderSort: ListSort<OrderSortField>,
    val fillSort: ListSort<FillSortField>,
    val closedSort: ListSort<ClosedSortField>,
    val fillFilter: FillFilter,
    val closedFilter: ClosedTradeFilter,
    val onPositionSort: (ListSort<PositionSortField>) -> Unit,
    val onOrderSort: (ListSort<OrderSortField>) -> Unit,
    val onFillSort: (ListSort<FillSortField>) -> Unit,
    val onClosedSort: (ListSort<ClosedSortField>) -> Unit,
    val onFillFilter: (FillFilter) -> Unit,
    val onClosedFilter: (ClosedTradeFilter) -> Unit
)

@Composable
internal fun rememberListControls(viewModel: BotOverviewViewModel): ListControls {
    val sorts = viewModel.sorts
    val positionSort by sorts.positions.collectAsState()
    val orderSort by sorts.orders.collectAsState()
    val fillSort by sorts.fills.collectAsState()
    val closedSort by sorts.closed.collectAsState()
    val fillFilter by viewModel.fillFilter.collectAsState()
    val closedFilter by viewModel.closedFilter.collectAsState()
    return ListControls(
        positionSort, orderSort, fillSort, closedSort, fillFilter, closedFilter,
        onPositionSort = sorts::setPositions,
        onOrderSort = sorts::setOrders,
        onFillSort = sorts::setFills,
        onClosedSort = sorts::setClosed,
        onFillFilter = viewModel::setFillFilter,
        onClosedFilter = viewModel::setClosedFilter
    )
}

@Composable
private fun EmptyTab(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(120.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

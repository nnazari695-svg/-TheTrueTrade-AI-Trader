package com.codeskraps.freqdroid.feature.common.sort

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.viewstate.ViewStateKeys
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The lists' sort orders, kept in settings across restarts and shared live: the Bot screen's
 * Positions and Open Orders orders also order the Pairs tab's positions and waiting entries.
 * The same for every bot. One per app (a Koin single).
 */
class ListSortStore(private val settings: SettingsLocalDataSource) {
    private val _positions = MutableStateFlow(load(ViewStateKeys.SORT_POSITIONS, DefaultSorts.positions))
    private val _orders = MutableStateFlow(load(ViewStateKeys.SORT_ORDERS, DefaultSorts.orders))
    private val _fills = MutableStateFlow(load(ViewStateKeys.SORT_FILLS, DefaultSorts.fills))
    private val _closed = MutableStateFlow(load(ViewStateKeys.SORT_CLOSED, DefaultSorts.closed))

    val positions: StateFlow<ListSort<PositionSortField>> = _positions.asStateFlow()
    val orders: StateFlow<ListSort<OrderSortField>> = _orders.asStateFlow()
    val fills: StateFlow<ListSort<FillSortField>> = _fills.asStateFlow()
    val closed: StateFlow<ListSort<ClosedSortField>> = _closed.asStateFlow()

    fun setPositions(sort: ListSort<PositionSortField>) = save(ViewStateKeys.SORT_POSITIONS, _positions, sort)
    fun setOrders(sort: ListSort<OrderSortField>) = save(ViewStateKeys.SORT_ORDERS, _orders, sort)
    fun setFills(sort: ListSort<FillSortField>) = save(ViewStateKeys.SORT_FILLS, _fills, sort)
    fun setClosed(sort: ListSort<ClosedSortField>) = save(ViewStateKeys.SORT_CLOSED, _closed, sort)

    private inline fun <reified F> load(key: String, default: ListSort<F>): ListSort<F> where F : Enum<F>, F : SortField =
        ListSort.decode(settings.getString(key, ""), default)

    private fun <F> save(key: String, flow: MutableStateFlow<ListSort<F>>, sort: ListSort<F>) where F : Enum<F>, F : SortField {
        flow.value = sort
        settings.putString(key, sort.encode())
    }
}

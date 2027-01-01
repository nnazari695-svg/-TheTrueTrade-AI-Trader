package com.codeskraps.freqdroid.feature.dashboard.balance

import androidx.compose.foundation.layout.PaddingValues
import com.codeskraps.freqdroid.feature.common.ui.fmtAmount2
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.codeskraps.freqdroid.domain.model.BalanceInfo
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorPending
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.ui.CurrencyRowItem
import com.codeskraps.freqdroid.feature.common.ui.DonutChartSection
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.balanceSlices
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.fmtRate

/**
 * The Stats tab's Balance chip: each currency's share of the bots in scope, merged per stake
 * currency (totals in different stake currencies can't be summed).
 */
@Composable
internal fun BalancePage(viewModel: BalanceViewModel) {
    val state by viewModel.state.collectAsState()

    LifecycleResumeEffect(Unit) {
        viewModel.startAutoSync()
        onPauseOrDispose { viewModel.stopAutoSync() }
    }

    when {
        state.isLoading -> FreqDroidSpinner(Modifier.fillMaxSize())
        state.error != null -> {
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.Center) {
                Text(state.error.orEmpty(), color = MaterialTheme.colorScheme.error)
            }
        }
        else -> BalanceContent(state = state)
    }
}

@Composable
private fun BalanceContent(state: BalanceState) {
    val balances = state.balances.ifEmpty { listOf(BalanceInfo()) }
    val showCurrencyHeaders = balances.size > 1
    val pendingColor = ColorPending

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomBarPadding.current)
    ) {
        // Bots with different stake currencies get one section each: their totals can't be summed.
        balances.forEachIndexed { sectionIndex, balance ->
            balanceSection(
                balance,
                inOpenOrders = state.openOrderStake[balance.stakeCurrency.trim()] ?: 0.0,
                showHeader = showCurrencyHeaders,
                isFirst = sectionIndex == 0,
                pendingColor = pendingColor
            )
        }
    }
}

private fun LazyListScope.balanceSection(balance: BalanceInfo, inOpenOrders: Double, showHeader: Boolean, isFirst: Boolean, pendingColor: Color) {
    val currencies = balance.currencies.filter { it.estStake > 0.0 }
    val totalEstStake = currencies.sumOf { it.estStake }.takeIf { it > 0.0 } ?: 1.0

    if (showHeader) {
        item {
            if (!isFirst) Spacer(Modifier.height(16.dp))
            Text(
                text = balance.stakeCurrency.ifBlank { "Unknown currency" },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
            )
        }
    }

    item {
        DonutChartSection(
            currencies = currencies,
            totalEstStake = totalEstStake,
            total = balance.total,
            stakeCurrency = balance.stakeCurrency,
            startingCapitalRatio = balance.startingCapitalRatio,
            inOpenOrders = inOpenOrders
        )
    }

    item {
        HorizontalDivider()
        CurrencyRowItem(currency = "Currency", available = "Available", estStake = "in ${balance.stakeCurrency}", isHeader = true, color = null)
        HorizontalDivider()
    }

    // In the donut's order and colours: the stake currency first, the open orders last.
    items(balanceSlices(currencies, balance.stakeCurrency, inOpenOrders, pendingColor)) { slice ->
        val item = slice.currency
        CurrencyRowItem(
            currency = item?.currency ?: "In open orders",
            available = item?.let { maskAmount(fmtRate(it.available)) }.orEmpty(),
            estStake = fmtAmount2(slice.amount),
            isHeader = false,
            color = slice.color
        )
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    }

    if (currencies.isNotEmpty()) {
        item {
            val pctColor = if (balance.startingCapitalRatio >= 0) ColorProfit else ColorLoss
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = "Total", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1.5f))
                Text(text = "${fmt2(balance.startingCapitalRatio * 100)}%", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = pctColor, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
                Text(text = fmtAmount2(balance.total), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, textAlign = TextAlign.End, modifier = Modifier.weight(1f))
            }
            HorizontalDivider()
        }
    }
}

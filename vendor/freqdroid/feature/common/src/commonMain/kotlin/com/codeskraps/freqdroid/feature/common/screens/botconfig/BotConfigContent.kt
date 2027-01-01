package com.codeskraps.freqdroid.feature.common.screens.botconfig

import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.ui.fmtAmount2
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.domain.model.BotGeneralInfo
import com.codeskraps.freqdroid.domain.model.BotSysInfo
import kotlin.math.roundToInt
import com.codeskraps.freqdroid.feature.common.theme.freqCardColors
import com.codeskraps.freqdroid.feature.common.ui.FreqDroidSpinner
import com.codeskraps.freqdroid.feature.common.ui.MetricRow
import com.codeskraps.freqdroid.feature.common.ui.fmt2
import com.codeskraps.freqdroid.feature.common.ui.formatDecimal

/** The bot's FreqTrade config, read-only: strategy, exchange, risk and features. */
@Composable
fun BotConfigContent(botId: Long) {
    val viewModel = rememberViewModel<BotConfigViewModel>()
    val state by viewModel.state.collectAsState()
    LaunchedEffect(botId) {
        viewModel.setBotById(botId)
    }

    ProvideChrome(ScreenChrome(title = "Config"))

    val loadedInfo = state.info
    when {
        state.isLoading && loadedInfo == null -> {
            FreqDroidSpinner(Modifier.fillMaxSize())
        }
        loadedInfo == null -> {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    state.error ?: "No data",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        else -> {
            val info = loadedInfo
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp)
                    .padding(bottom = LocalBottomBarPadding.current),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                state.error?.let { err ->
                    Text(
                        text = err,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                ConfigSection("Strategy") { StrategySection(info) }
                ConfigSection("Exchange") { ExchangeSection(info) }
                ConfigSection("Risk") { RiskSection(info) }
                ConfigSection("Features") { FeaturesSection(info) }
                state.sysInfo?.let { sys -> ConfigSection("Host") { HostSection(sys) } }
            }
        }
    }
}

@Composable
private fun ConfigSection(title: String, content: @Composable () -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 4.dp)
        )
        Card(modifier = Modifier.fillMaxWidth(), colors = freqCardColors()) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun StrategySection(info: BotGeneralInfo) {
    if (info.strategy.isNotBlank()) MetricRow("Strategy", info.strategy)
    if (info.botName.isNotBlank()) MetricRow("Bot name", info.botName)
    if (info.freqtradeVersion.isNotBlank()) MetricRow("Freqtrade", info.freqtradeVersion)
    if (info.timeframe.isNotBlank()) {
        val tf = if (info.timeframeMin > 0) "${info.timeframe} (${info.timeframeMin} min)" else info.timeframe
        MetricRow("Timeframe", tf)
    }
    if (info.runmode.isNotBlank()) MetricRow("Runmode", info.runmode)
    MetricRow("State", info.botState.ifBlank { "—" })
}

@Composable
private fun ExchangeSection(info: BotGeneralInfo) {
    if (info.exchange.isNotBlank()) MetricRow("Exchange", info.exchange + if (info.demoTrading) " (Demo)" else "")
    if (info.tradingMode.isNotBlank()) {
        val mode = buildString {
            append(info.tradingMode)
            if (info.marginMode.isNotBlank()) append(" (${info.marginMode})")
        }
        MetricRow("Trading mode", mode)
    }
    MetricRow("Mode", if (info.isLive) "Live" else "Dry run")
    if (info.stakeCurrency.isNotBlank()) MetricRow("Stake currency", info.stakeCurrency)
}

@Composable
private fun RiskSection(info: BotGeneralInfo) {
    if (info.stakeAmount.isNotBlank()) MetricRow("Stake amount", if (info.stakeAmount.toDoubleOrNull() != null) maskAmount(info.stakeAmount) else info.stakeAmount)
    val maxStr = if (info.maxOpenTrades == -1) "unlimited" else info.maxOpenTrades.toString()
    MetricRow("Max open trades", maxStr)
    info.availableCapital?.let {
        MetricRow("Available capital", "${fmtAmount2(it)} ${info.stakeCurrency}".trim())
    }
    info.stoploss?.let { MetricRow("Stoploss", "${fmt2(it * 100)}%") }
    if (info.trailingStop) {
        MetricRow("Trailing stop", "Enabled")
        info.trailingStopPositive?.let {
            MetricRow("Trailing stop positive", "${fmt2(it * 100)}%")
        }
        info.trailingStopPositiveOffset?.let {
            MetricRow("Trailing stop offset", "${fmt2(it * 100)}%")
        }
        if (info.trailingOnlyOffsetIsReached) {
            MetricRow("Only after offset", "Yes")
        }
    }
}

@Composable
private fun FeaturesSection(info: BotGeneralInfo) {
    MetricRow("Force entry", boolStr(info.forceEntryEnable))
    MetricRow("Short allowed", boolStr(info.shortAllowed))
    MetricRow("Stoploss on exchange", boolStr(info.stoplossOnExchange))
    MetricRow("Position adjustment", boolStr(info.positionAdjustmentEnable))
    MetricRow("Custom stoploss", boolStr(info.useCustomStoploss))
}

/** The machine the bot runs on, as FreqUI's System info: CPU, load averages, RAM. */
@Composable
private fun HostSection(sys: BotSysInfo) {
    MetricRow("CPU", hostCpu(sys))
    hostLoad(sys)?.let { MetricRow("Load 1 / 5 / 15 min", it) }
    MetricRow("RAM", "${sys.ramPct.roundToInt()} %")
}

/** "12 % of 4 cores", or "12 %" when the bot doesn't say how many. */
internal fun hostCpu(sys: BotSysInfo): String {
    val pct = "${sys.cpuPct.roundToInt()} %"
    val cores = sys.cpuCount ?: return pct
    return if (cores == 1) "$pct of 1 core" else "$pct of $cores cores"
}

/** "0.42 / 0.38 / 0.30"; null when the bot sends no load averages. */
internal fun hostLoad(sys: BotSysInfo): String? {
    val loads = listOf(sys.load1m, sys.load5m, sys.load15m)
    if (loads.all { it == null }) return null
    return loads.joinToString(" / ") { load -> load?.let { formatDecimal(it, 2) } ?: "–" }
}

private fun boolStr(b: Boolean): String = if (b) "Enabled" else "Disabled"

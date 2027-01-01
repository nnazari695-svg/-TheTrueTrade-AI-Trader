package com.codeskraps.freqdroid.feature.common.screens.trade

import com.codeskraps.freqdroid.feature.common.navigation.SheetSize
import com.codeskraps.freqdroid.feature.common.navigation.PlatformSheet
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import androidx.compose.foundation.clickable
import kotlin.math.roundToInt
import com.codeskraps.freqdroid.feature.common.ui.PairText
import com.codeskraps.freqdroid.feature.common.ui.SelectorChip
import com.codeskraps.freqdroid.feature.common.ui.DotSlider
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.ui.semantics.Role
import com.codeskraps.freqdroid.feature.common.ui.SearchField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.navigation.rememberViewModel
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.feature.common.ui.MessageSheet

/**
 * Entering or exiting a trade: the bot and pair pickers (the bot's when [botId] is null), the
 * Enter/Exit toggle and the form. All arguments null opens it on the first bot. Pops once the
 * result dialog is dismissed.
 */
@Composable
fun TradeContent(botId: Long?, pair: String?, tradeId: Int?, mode: TradeMode) {
    val navigator = LocalAppNavigator.current
    val viewModel = rememberViewModel<TradeViewModel>()
    val state by viewModel.state.collectAsState()
    // Without a botId the screen shows a bot picker.
    LaunchedEffect(botId, pair, tradeId, mode) {
        viewModel.initialize(botId, pair, tradeId, mode)
    }

    ProvideChrome(ScreenChrome(title = "Trade"))

    TradeForm(
        state = state,
        onPickBot = { viewModel.pickBot(it) },
        onPickPair = { viewModel.selectPair(it) },
        onSetMode = { viewModel.setMode(it) },
        onSetOrderType = { viewModel.setOrderType(it) },
        onSetPrice = { viewModel.setPrice(it) },
        onSetSide = { viewModel.setSide(it) },
        onSetStakeAmount = { viewModel.setStakeAmount(it) },
        onSetEntryTag = { viewModel.setEntryTag(it) },
        onSetLeverage = { viewModel.setLeverage(it) },
        onSetAmount = { viewModel.setAmount(it) },
        onAmountPercent = { viewModel.setAmountPercent(it) },
        onPricePercent = { viewModel.setPricePercent(it) },
        onExecute = { viewModel.execute() },
        onResultDismiss = {
            viewModel.dismissResult()
            navigator.pop()
        }
    )
}

@Composable
private fun TradeForm(
    state: TradeUiState,
    onPickBot: (Bot) -> Unit,
    onPickPair: (String) -> Unit,
    onSetMode: (TradeMode) -> Unit,
    onSetOrderType: (String) -> Unit,
    onSetPrice: (String) -> Unit,
    onSetSide: (String) -> Unit,
    onSetStakeAmount: (String) -> Unit,
    onSetEntryTag: (String) -> Unit,
    onSetLeverage: (String) -> Unit,
    onSetAmount: (String) -> Unit,
    onAmountPercent: (Int) -> Unit,
    onPricePercent: (Int) -> Unit,
    onExecute: () -> Unit,
    onResultDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
            .padding(bottom = LocalBottomBarPadding.current),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // ── Bot picker ────────────────────────────────────
        if (state.showBotPicker) {
            BotPicker(
                bots = state.bots,
                selected = state.selectedBot,
                isLoading = state.isLoadingBots,
                onSelect = onPickBot
            )
        } else {
            state.selectedBot?.let {
                Text(
                    text = "Bot: ${it.name}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ── Pair picker ────────────────────────────────────
        if (state.selectedBot != null) {
            PairPicker(
                selected = state.selectedPair,
                options = state.pairOptions,
                isLoading = state.isLoadingPairs,
                onSelect = onPickPair
            )
        }

        // ── Mode toggle ─────────────────────────────────────
        if (state.selectedPair != null) {
            ModeToggle(
                mode = state.mode,
                canEnter = state.canEnter,
                canExit = state.canExit,
                onSetMode = onSetMode
            )
        }

        // ── Form ────────────────────────────────────────────
        when {
            state.selectedPair == null -> Unit
            state.mode == TradeMode.ENTER -> EnterForm(
                state = state,
                onSetSide = onSetSide,
                onSetOrderType = onSetOrderType,
                onSetPrice = onSetPrice,
                onSetStakeAmount = onSetStakeAmount,
                onSetEntryTag = onSetEntryTag,
                onSetLeverage = onSetLeverage
            )
            state.mode == TradeMode.EXIT -> ExitForm(
                state = state,
                onSetAmount = onSetAmount,
                onAmountPercent = onAmountPercent,
                onSetOrderType = onSetOrderType,
                onSetPrice = onSetPrice,
                onPricePercent = onPricePercent
            )
            else -> Unit
        }

        state.error?.let {
            Text(it, color = MaterialTheme.colorScheme.error)
        }

        if (state.selectedPair != null) {
            val modeAllowed = when (state.mode) {
                TradeMode.ENTER -> state.canEnter
                TradeMode.EXIT -> state.canExit
                TradeMode.AUTO -> false
            }
            Button(
                onClick = onExecute,
                enabled = !state.isExecuting && modeAllowed && executeEnabled(state),
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    disabledContainerColor = if (state.isExecuting)
                        MaterialTheme.colorScheme.primary
                    else ButtonDefaults.buttonColors().disabledContainerColor,
                    disabledContentColor = if (state.isExecuting)
                        MaterialTheme.colorScheme.onPrimary
                    else ButtonDefaults.buttonColors().disabledContentColor
                )
            ) {
                if (state.isExecuting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Text(if (state.mode == TradeMode.ENTER) "Force Enter" else "Force Exit")
                }
            }
        }
    }

    state.result?.let { result ->
        MessageSheet(
            title = "Trade",
            message = result,
            onDismiss = onResultDismiss
        )
    }
}

private fun executeEnabled(state: TradeUiState): Boolean = when (state.mode) {
    TradeMode.ENTER -> state.selectedPair?.isNotBlank() == true
    TradeMode.EXIT -> (state.amount.toDoubleOrNull() ?: 0.0) > 0.0
    TradeMode.AUTO -> false
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BotPicker(
    bots: List<Bot>,
    selected: Bot?,
    isLoading: Boolean,
    onSelect: (Bot) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded,
        onExpandedChange = { expanded = it }
    ) {
        OutlinedTextField(
            value = selected?.name ?: if (isLoading) "Loading bots…" else "Select a bot",
            onValueChange = {},
            readOnly = true,
            label = { Text("Bot") },
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable)
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            bots.forEach { bot ->
                DropdownMenuItem(
                    text = { Text(bot.name) },
                    onClick = {
                        expanded = false
                        onSelect(bot)
                    }
                )
            }
        }
    }
}

/**
 * The pair, as a read-only field: a tap opens [PairSheet] (a whitelist can be long, so the
 * sheet has a search field). Nothing opens while the pairs load or when there are none.
 */
@Composable
private fun PairPicker(
    selected: String?,
    options: List<String>,
    isLoading: Boolean,
    onSelect: (String) -> Unit
) {
    var sheetOpen by remember { mutableStateOf(false) }

    Box {
        OutlinedTextField(
            value = selected ?: "",
            onValueChange = {},
            readOnly = true,
            label = {
                Text(
                    when {
                        isLoading -> "Loading pairs…"
                        options.isEmpty() -> "No pairs available"
                        else -> "Pair"
                    }
                )
            },
            trailingIcon = { Icon(Icons.Default.ArrowDropDown, contentDescription = null) },
            modifier = Modifier.fillMaxWidth()
        )
        // Over the field: a read-only text field keeps its taps to itself.
        Box(
            Modifier
                .matchParentSize()
                .clickable(
                    enabled = options.isNotEmpty(),
                    role = Role.DropdownList,
                    onClickLabel = "Choose a pair"
                ) { sheetOpen = true }
        )
    }

    if (sheetOpen) {
        PairSheet(
            selected = selected,
            options = options,
            onSelect = {
                sheetOpen = false
                onSelect(it)
            },
            onDismiss = { sheetOpen = false }
        )
    }
}

/** The bot's pairs to pick from, searchable, [selected] ticked. */
@Composable
private fun PairSheet(
    selected: String?,
    options: List<String>,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(options, query) {
        if (query.isBlank()) options else options.filter { it.contains(query.trim(), ignoreCase = true) }
    }
    // A long list gets a search field and the sheet's full height, so it doesn't shrink
    // under the finger while the results narrow down.
    val searchable = options.size > 8
    if (!searchable) {
        PlatformSheet("Pair", onDismiss) {
            Column(Modifier.padding(bottom = 24.dp)) {
                options.forEach { PairRow(it, it == selected, onClick = { onSelect(it) }) }
            }
        }
        return
    }
    PlatformSheet("Pair", onDismiss, SheetSize.Full) {
        Column(Modifier.fillMaxHeight()) {
            SearchField(query = query, onQueryChange = { query = it }, placeholder = "Search pairs")
            LazyColumn(contentPadding = PaddingValues(bottom = 24.dp + LocalBottomBarPadding.current)) {
                items(shown, key = { it }) { pair -> PairRow(pair, pair == selected, onClick = { onSelect(pair) }) }
                if (shown.isEmpty()) {
                    item {
                        Text(
                            "No pairs match",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PairRow(pair: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        PairText(pair, modifier = Modifier.weight(1f))
        if (selected) {
            Icon(Icons.Default.Check, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ModeToggle(
    mode: TradeMode,
    canEnter: Boolean,
    canExit: Boolean,
    onSetMode: (TradeMode) -> Unit
) {
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        SegmentedButton(
            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
            selected = mode == TradeMode.ENTER,
            enabled = canEnter,
            onClick = { onSetMode(TradeMode.ENTER) }
        ) { Text("Enter") }
        SegmentedButton(
            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
            selected = mode == TradeMode.EXIT,
            enabled = canExit,
            onClick = { onSetMode(TradeMode.EXIT) }
        ) { Text("Exit") }
    }
    if (!canEnter && mode == TradeMode.ENTER) {
        Text(
            "Force entry is disabled on this bot. Enable force_entry_enable in config to use Enter.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error
        )
    }
    if (!canExit && mode == TradeMode.EXIT) {
        Text(
            "No open trade for this pair.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun EnterForm(
    state: TradeUiState,
    onSetSide: (String) -> Unit,
    onSetOrderType: (String) -> Unit,
    onSetPrice: (String) -> Unit,
    onSetStakeAmount: (String) -> Unit,
    onSetEntryTag: (String) -> Unit,
    onSetLeverage: (String) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Side
        Text("Side", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectorChip(
                text = "Long",
                selected = state.side == "long",
                onClick = { onSetSide("long") }
            )
            if (state.shortAllowed) {
                SelectorChip(
                    text = "Short",
                    selected = state.side == "short",
                    onClick = { onSetSide("short") }
                )
            }
        }

        // Order type
        Text("Order Type", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectorChip(
                text = "Market",
                selected = state.orderType == "market",
                onClick = { onSetOrderType("market") }
            )
            SelectorChip(
                text = "Limit",
                selected = state.orderType == "limit",
                onClick = { onSetOrderType("limit") }
            )
        }
        if (state.orderType == "limit") {
            OutlinedTextField(
                value = state.price,
                onValueChange = onSetPrice,
                label = { Text("Price") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
        }

        // Stake amount
        OutlinedTextField(
            value = state.stakeAmount,
            onValueChange = onSetStakeAmount,
            label = { Text("Stake amount (optional)") },
            placeholder = { Text("Bot default") },
            supportingText = if (state.stakeCurrency.isNotBlank()) {
                { Text(state.stakeCurrency) }
            } else null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        // Entry tag
        OutlinedTextField(
            value = state.entryTag,
            onValueChange = onSetEntryTag,
            label = { Text("Entry tag") },
            modifier = Modifier.fillMaxWidth()
        )

        // Leverage (futures only)
        if (state.tradingMode == "futures") {
            OutlinedTextField(
                value = state.leverage,
                onValueChange = onSetLeverage,
                label = { Text("Leverage (optional)") },
                placeholder = { Text("Strategy default") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ExitForm(
    state: TradeUiState,
    onSetAmount: (String) -> Unit,
    onAmountPercent: (Int) -> Unit,
    onSetOrderType: (String) -> Unit,
    onSetPrice: (String) -> Unit,
    onPricePercent: (Int) -> Unit
) {
    val detail = state.tradeDetail
    if (state.isLoadingTradeDetail || detail == null) {
        Box(modifier = Modifier.fillMaxWidth().padding(8.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
        }
        return
    }
    val maxAmount = detail.amount
    val currentRate = detail.displayRate
    val amountDouble = state.amount.toDoubleOrNull() ?: 0.0
    val estimatedValue = amountDouble * currentRate

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PairText(
            pair = detail.pair,
            prefix = "Trade #${detail.tradeId} — ",
            style = MaterialTheme.typography.titleSmall
        )
        Text(
            text = "Total amount: ${maskAmount(fmtAmount(maxAmount))}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        OutlinedTextField(
            value = state.amount,
            onValueChange = onSetAmount,
            label = { Text("Amount") },
            supportingText = {
                val stakeCurrency = detail.pair.split("/", ":").getOrElse(1) { "" }.split(":").first()
                Text("Estimated: ~${maskAmount(fmtDecimal(estimatedValue, 2))} $stakeCurrency")
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.fillMaxWidth()
        )

        if (maxAmount > 0) {
            // As Hyprr's close sheets: the dot slider, the share of the trade on its right.
            val fraction = (amountDouble / maxAmount).toFloat().coerceIn(0f, 1f)
            Row(verticalAlignment = Alignment.CenterVertically) {
                DotSlider(
                    value = fraction,
                    onValueChange = { f -> onSetAmount(fmtShareOf(f * maxAmount, maxAmount)) },
                    valueRange = 0f..1f,
                    dotValues = listOf(0f, 0.25f, 0.5f, 0.75f, 1f),
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = "${(fraction * 100).roundToInt()} %",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.End,
                    modifier = Modifier.width(56.dp).padding(end = 4.dp)
                )
            }
        }

        QuickPickRow(
            values = listOf(25, 50, 75, 100),
            label = { "$it%" },
            onPick = onAmountPercent
        )

        Text("Order Type", style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SelectorChip(
                text = "Market",
                selected = state.orderType == "market",
                onClick = { onSetOrderType("market") }
            )
            SelectorChip(
                text = "Limit",
                selected = state.orderType == "limit",
                onClick = { onSetOrderType("limit") }
            )
        }
        if (state.orderType == "limit") {
            OutlinedTextField(
                value = state.price,
                onValueChange = onSetPrice,
                label = { Text("Price") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )
            // From the current rate.
            QuickPickRow(
                values = listOf(-5, -2, -1, 1, 2, 5),
                label = { if (it > 0) "+$it%" else "\u2212${-it}%" },
                onPick = onPricePercent
            )
        }
    }
}

/**
 * A row of quick values (25% of the amount, −2% on the price): equal-width outlined pills with
 * a one-line label. Material's OutlinedButton pads its label by 24 dp a side, which wrapped
 * "−5%" onto three lines on iPhone; these keep the label on one line at any text size that fits.
 */
@Composable
private fun QuickPickRow(values: List<Int>, label: (Int) -> String, onPick: (Int) -> Unit) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        values.forEach { value ->
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(36.dp)
                    .clip(CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                    .clickable(role = Role.Button) { onPick(value) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label(value),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }
    }
}

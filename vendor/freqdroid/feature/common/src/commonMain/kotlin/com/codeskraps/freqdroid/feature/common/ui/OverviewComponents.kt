package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.background
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.Fill
import com.codeskraps.freqdroid.domain.model.FillDetails
import com.codeskraps.freqdroid.domain.model.OpenOrder
import com.codeskraps.freqdroid.domain.model.OrderKind
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorPending
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.util.formatBotTime
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone

/** Single key/value row used by the Overview stats list. Auto-divides via callers. */
@Composable
fun OverviewStatRow(
    label: String,
    value: String,
    valueColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = valueColor,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * Stake used + progress bar: the positions' stake and what the open entry orders hold, as the
 * bot can't stake either again.
 *
 * @param used stake in filled positions (stakeAmount of open trades with a fill)
 * @param available total stake budget; null/non-positive hides the percentage and bar.
 * @param inOrders stake the open entry orders hold (waiting first entries, DCA or ladder steps).
 *   Counted in the total and the percentage, drawn as a lighter segment after [used], with a caption.
 */
@Composable
fun StakeUsedRow(
    used: Double,
    available: Double?,
    inOrders: Double = 0.0
) {
    val total = available ?: 0.0
    val usedTotal = used + inOrders
    val ratio = if (total > 0.0) (used / total).coerceIn(0.0, 1.0) else 0.0
    val withOrdersRatio = if (total > 0.0) (usedTotal / total).coerceIn(0.0, 1.0) else 0.0
    val barColor = when {
        withOrdersRatio > 0.8 -> ColorLoss
        withOrdersRatio > 0.5 -> Color(0xFFFFAB40)
        // The theme's colour, not profit green: using stake isn't a gain.
        else -> MaterialTheme.colorScheme.primary
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Stake Used",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
            val rightLabel = if (total > 0.0) {
                "${fmtAmount2(usedTotal)} (${fmt2(withOrdersRatio * 100)}%)"
            } else {
                fmtAmount2(usedTotal)
            }
            Text(
                text = rightLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Medium
            )
        }
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f))
        ) {
            if (inOrders > 0.0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(withOrdersRatio.toFloat())
                        .height(4.dp)
                        .background(ColorPending.copy(alpha = 0.45f), RoundedCornerShape(2.dp))
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth(ratio.toFloat())
                    .height(4.dp)
                    .background(barColor, RoundedCornerShape(2.dp))
            )
        }
        if (inOrders > 0.0) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "incl. ${fmtAmount2(inOrders)} in open orders",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
            )
        }
    }
}

/** LONG vs SHORT distribution by stake across [openTrades]; trades still waiting to enter don't count. */
@Composable
fun PositionDistributionRow(openTrades: List<Trade>) {
    val positions = openTrades.filterNot { it.isPendingEntry }
    val longStake = positions.filterNot { it.isShort }.sumOf { it.stakeAmount }
    val shortStake = positions.filter { it.isShort }.sumOf { it.stakeAmount }
    val total = longStake + shortStake
    val longPct = if (total > 0.0) longStake / total * 100.0 else 0.0
    val shortPct = if (total > 0.0) shortStake / total * 100.0 else 0.0
    val longFraction = if (total > 0.0) (longStake / total).toFloat() else 0f

    val baseColor = if (total > 0.0) ColorLoss else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Text(
            text = "Position Distribution",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
        )
        Spacer(Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(baseColor)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(longFraction)
                    .height(4.dp)
                    .background(ColorProfit)
            )
        }
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "LONG ${fmt2(longPct)}%",
                style = MaterialTheme.typography.labelSmall,
                color = ColorProfit,
                fontWeight = FontWeight.Medium
            )
            Text(
                text = "${fmt2(shortPct)}% SHORT",
                style = MaterialTheme.typography.labelSmall,
                color = ColorLoss,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

/**
 * One fill: what it did to the position, its direction and pair, its tag and time, and the amount
 * @ price. Under that the profit it took on a trim or exit ([details]), else what it was worth.
 */
@Composable
fun FillRow(
    fill: Fill,
    details: FillDetails?,
    stakeCurrency: String = "",
    onClick: (() -> Unit)? = null
) {
    val zone = rememberDisplayTimeZone()
    val profit = details?.profitAbs
    OrderRow(
        kind = details?.kind ?: if (fill.isEntry) OrderKind.ENTRY else OrderKind.EXIT,
        isShort = fill.isShort,
        pair = fill.pair,
        tag = fill.orderTag,
        facts = listOfNotNull(fill.orderTimestamp?.let { formatBotTime(it, zone, seconds = false) }),
        amount = "${maskAmount(fmt4(fill.amount))} @ ${fmtRate(fill.safePrice)}",
        result = if (profit != null) {
            // The percentage first and no currency, as the trade cards have it.
            val money = fmtSignedMoney(profit, quoteCurrency(fill.pair))
            details.profitRatio?.let { "${fmtSignedPct(it * 100)} ($money)" } ?: money
        } else {
            "${fmtAmount2(fill.amount * fill.safePrice)} $stakeCurrency".trimEnd()
        },
        resultColor = when {
            profit == null -> null
            profit < 0.0 -> ColorLoss
            else -> ColorProfit
        },
        onClick = onClick
    )
}

/**
 * A resting order on an open trade: what it will do to the position, its direction and pair, its
 * tag, trade and time, what's left @ its price, and how far the price has to move to fill.
 * [onClick] opens its trade, where Cancel order is.
 */
@Composable
fun OpenOrderRow(
    order: OpenOrder,
    onClick: (() -> Unit)? = null
) {
    val zone = rememberDisplayTimeZone()
    OrderRow(
        kind = order.kind,
        isShort = order.isShort,
        pair = order.pair,
        tag = order.orderTag,
        facts = listOfNotNull(
            "#${order.tradeId}",
            order.orderTimestamp?.let { formatBotTime(it, zone, seconds = false) }
        ),
        amount = "${maskAmount(fmt4(order.remaining))} @ ${fmtRate(order.price)}",
        result = order.distanceRatio?.let { "${fmtSignedPct(it * 100)} to fill" },
        onClick = onClick
    )
}

/** The two-line row Fills and Open Orders share. A long [tag] is cut so the [facts] still fit. */
@Composable
private fun OrderRow(
    kind: OrderKind,
    isShort: Boolean,
    pair: String,
    tag: String?,
    facts: List<String>,
    amount: String,
    result: String?,
    resultColor: Color? = null,
    onClick: (() -> Unit)?
) {
    val muted = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f)
    val isEntry = kind == OrderKind.ENTRY || kind == OrderKind.ADD
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (isEntry) ColorProfit else ColorLoss)
                )
                Text(
                    text = kind.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1
                )
                Text(
                    text = if (isShort) "Short" else "Long",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = if (isShort) ColorLoss else ColorProfit,
                    maxLines = 1
                )
                PairText(
                    pair = pair,
                    modifier = Modifier.weight(1f, fill = false),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            Row {
                val shownTag = tag?.takeIf { it.isNotBlank() }
                if (shownTag != null) {
                    Text(
                        text = shownTag,
                        modifier = Modifier.weight(1f, fill = false),
                        style = MaterialTheme.typography.labelSmall,
                        color = muted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = (listOfNotNull(shownTag?.let { "" }) + facts).joinToString(" · "),
                    style = MaterialTheme.typography.labelSmall,
                    color = muted,
                    maxLines = 1
                )
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(text = amount, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            if (result != null) {
                Text(
                    text = result,
                    style = MaterialTheme.typography.labelSmall,
                    color = resultColor ?: muted,
                    maxLines = 1
                )
            }
        }
    }
}

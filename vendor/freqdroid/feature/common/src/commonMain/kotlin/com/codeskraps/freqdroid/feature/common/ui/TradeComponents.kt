package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.clickable
import com.codeskraps.freqdroid.feature.common.theme.maskAmount
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.domain.model.Trade
import com.codeskraps.freqdroid.feature.common.theme.ColorLoss
import com.codeskraps.freqdroid.feature.common.theme.ColorProfit
import com.codeskraps.freqdroid.feature.common.theme.freqCardColors
import com.codeskraps.freqdroid.feature.common.util.tradeDuration
import com.codeskraps.freqdroid.feature.common.util.formatBotTime
import com.codeskraps.freqdroid.feature.common.theme.rememberDisplayTimeZone

@Composable
fun TradeLabelValue(label: String, value: String, labelColor: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = labelColor)
        Text(text = value, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
fun OpenTradeCard(
    trade: Trade,
    onClick: () -> Unit,
    botName: String? = null
) {
    val zone = rememberDisplayTimeZone()
    val profitColor = if (trade.profitRatio >= 0) ColorProfit else ColorLoss
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= WIDE_TRADE_CARD) {
            WideTradeCard(
                trade = trade,
                onClick = onClick,
                botName = botName,
                rate = trade.currentRate ?: trade.closeRate,
                rateLabel = "Current",
                dates = formatBotTime(trade.openDate, zone) to tradeDuration(trade.openDate, null),
                notes = null
            )
            return@BoxWithConstraints
        }
        Card(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
            colors = freqCardColors()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = trade.tradeId.toString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = muted
                        )
                        Text("|", style = MaterialTheme.typography.bodySmall, color = muted)
                        Text(
                            text = if (trade.isShort) "Short" else "Long",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = if (trade.isShort) ColorLoss else ColorProfit
                        )
                        if (botName != null) {
                            Text("|", style = MaterialTheme.typography.bodySmall, color = muted)
                            Text(text = botName, style = MaterialTheme.typography.bodySmall, color = muted)
                        }
                    }
                    PairText(
                        pair = trade.pair,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TradeLabelValue("Amt", maskAmount(fmtRate(trade.amount)), muted)
                    val leverageStr = trade.leverage?.let { " (${it.toInt()}x)" } ?: ""
                    TradeLabelValue("Stake", "${maskAmount(fmtRate(trade.stakeAmount))}$leverageStr", muted)
                    TradeLabelValue("Open", fmtRate(trade.openRate), muted)
                    (trade.currentRate ?: trade.closeRate)?.let { TradeLabelValue("Current", fmtRate(it), muted) }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${fmt2(trade.profitRatio * 100)}%",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = profitColor
                    )
                    Text(
                        text = "  (${fmtMoney(trade.profitAbs, quoteCurrency(trade.pair))})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = profitColor
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = formatBotTime(trade.openDate, zone),
                        style = MaterialTheme.typography.bodySmall,
                        color = muted
                    )
                    tradeDuration(trade.openDate, null)?.let { duration ->
                        Text(
                            text = duration,
                            style = MaterialTheme.typography.bodySmall,
                            color = muted
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ClosedTradeCard(trade: Trade, onClick: () -> Unit, botName: String? = null) {
    val zone = rememberDisplayTimeZone()
    val profitColor = if (trade.profitRatio >= 0) ColorProfit else ColorLoss
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= WIDE_TRADE_CARD) {
            WideTradeCard(
                trade = trade,
                onClick = onClick,
                botName = botName,
                rate = trade.closeRate,
                rateLabel = "Close",
                dates = formatBotTime(trade.openDate, zone, withZone = trade.closeDate == null) to
                    trade.closeDate?.let { formatBotTime(it, zone) },
                notes = trade.exitReason.orEmpty(),
                notes2 = tradeDuration(trade.openDate, trade.closeDate)
            )
            return@BoxWithConstraints
        }
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick),
            colors = freqCardColors()
        ) {
            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = trade.tradeId.toString(),
                            style = MaterialTheme.typography.bodySmall,
                            color = muted
                        )
                        Text(text = "|", style = MaterialTheme.typography.bodySmall, color = muted)
                        val direction = if (trade.isShort) "Short" else "Long"
                        val dirColor = if (trade.isShort) ColorLoss else ColorProfit
                        Text(
                            text = direction,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = dirColor
                        )
                        if (botName != null) {
                            Text(text = "|", style = MaterialTheme.typography.bodySmall, color = muted)
                            Text(
                                text = botName,
                                style = MaterialTheme.typography.bodySmall,
                                color = muted
                            )
                        }
                    }
                    PairText(
                        pair = trade.pair,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    TradeLabelValue("Amt", maskAmount(fmtRate(trade.amount)), muted)
                    val leverageStr = trade.leverage?.let { " (${it.toInt()}x)" } ?: ""
                    TradeLabelValue("Stake", "${maskAmount(fmtRate(trade.stakeAmount))}$leverageStr", muted)
                    TradeLabelValue("Open", fmtRate(trade.openRate), muted)
                    trade.closeRate?.let { TradeLabelValue("Close", fmtRate(it), muted) }
                }

                HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${fmt2(trade.profitRatio * 100)}%",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = profitColor
                    )
                    Text(
                        text = "  (${fmtMoney(trade.profitAbs, quoteCurrency(trade.pair))})",
                        style = MaterialTheme.typography.bodyMedium,
                        color = profitColor
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        // In UTC, the mark once, after the close date on the same row.
                        text = formatBotTime(trade.openDate, zone, withZone = trade.closeDate == null),
                        style = MaterialTheme.typography.bodySmall,
                        color = muted
                    )
                    trade.closeDate?.let {
                        Text(
                            text = formatBotTime(it, zone),
                            style = MaterialTheme.typography.bodySmall,
                            color = muted
                        )
                    }
                }
                val exitReason = trade.exitReason
                val duration = tradeDuration(trade.openDate, trade.closeDate)
                if (exitReason != null || duration != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = exitReason ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = muted
                        )
                        if (duration != null) {
                            Text(
                                text = duration,
                                style = MaterialTheme.typography.bodySmall,
                                color = muted
                            )
                        }
                    }
                }
            }
        }
    }
}

/** From this width a trade card is one row: the same fields side by side instead of stacked. */
private val WIDE_TRADE_CARD: Dp = 680.dp

/**
 * [OpenTradeCard] and [ClosedTradeCard] on a wide screen: one row of columns, each a label or
 * value over a second line, so a card is about a third as tall. [dates] is the open date and the
 * line beneath it (time open, or the close date); [notes] and [notes2] are the next column's lines.
 */
@Composable
private fun WideTradeCard(
    trade: Trade,
    onClick: () -> Unit,
    botName: String?,
    rate: Double?,
    rateLabel: String,
    dates: Pair<String, String?>,
    /** Null for no notes column (open trades), so the others share its room. */
    notes: String?,
    notes2: String? = null
) {
    val profitColor = if (trade.profitRatio >= 0) ColorProfit else ColorLoss
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val small = MaterialTheme.typography.bodySmall

    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = freqCardColors()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1.3f)) {
                PairText(
                    pair = trade.pair,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(trade.tradeId.toString(), style = small, color = muted, maxLines = 1)
                    Text(
                        text = if (trade.isShort) "Short" else "Long",
                        style = small,
                        fontWeight = FontWeight.Medium,
                        color = if (trade.isShort) ColorLoss else ColorProfit,
                        maxLines = 1
                    )
                    if (botName != null) {
                        Text(botName, style = small, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            WideCell("Amt", maskAmount(fmtRate(trade.amount)), muted)
            val leverageStr = trade.leverage?.let { " (${it.toInt()}x)" } ?: ""
            WideCell("Stake", "${maskAmount(fmtRate(trade.stakeAmount))}$leverageStr", muted)
            WideCell("Open", fmtRate(trade.openRate), muted)
            WideCell(rateLabel, rate?.let(::fmtRate) ?: "–", muted)
            Column(Modifier.weight(1.4f)) {
                Text(dates.first, style = small, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(dates.second ?: "", style = small, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (notes != null) Column(Modifier.weight(1.1f)) {
                Text(notes, style = small, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(notes2 ?: "", style = small, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                Text(
                    text = "${fmt2(trade.profitRatio * 100)}%",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = profitColor,
                    maxLines = 1
                )
                Text(
                    text = fmtMoney(trade.profitAbs, quoteCurrency(trade.pair)),
                    style = small,
                    color = profitColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End
                )
            }
        }
    }
}

@Composable
private fun RowScope.WideCell(label: String, value: String, labelColor: Color) {
    Column(Modifier.weight(1.1f)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = labelColor, maxLines = 1)
        Text(value, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min

/**
 * The bot workspace: on a screen this wide, a bot's screen shows its summary, its chart and its
 * trades at once (`BotOverviewContent` in `:feature:trade`, the panes in `:feature:bot`'s `TwoPane.kt`).
 *
 * The summary's width until it's dragged ([workspaceSummarySplit]). The widths a workspace needs
 * count with this one, so a dragged divider never changes which layout a window gets.
 */
val BotWorkspaceSummaryWidth = 340.dp

/** The chart and the trade tabs' narrowest, beside the summary. */
val BotWorkspaceMinChartWidth = 560.dp

/** How wide a bot's screen must be to be a workspace. */
val BotWorkspaceMinWidth = BotWorkspaceSummaryWidth + 1.dp + BotWorkspaceMinChartWidth

/**
 * The chart and the trade tabs' narrowest with a trade (or the logs, the config) open beside the
 * workspace: a list pane's width, which the trade tabs fit. It keeps the workspace, and a trade's
 * Chart on its chart, on a tablet in landscape (about 1200 dp beside the rail).
 */
val BotWorkspaceMinChartWidthBesideDetail = 400.dp

/** How wide a bot's screen must be to stay a workspace with a detail open beside it. */
val BotWorkspaceMinWidthBesideDetail = BotWorkspaceSummaryWidth + 1.dp + BotWorkspaceMinChartWidthBesideDetail

/**
 * A trade, the logs or the config, opened beside the workspace, until it's dragged
 * ([workspaceDetailSplit]).
 */
val BotWorkspaceDetailWidth = 440.dp

/** The summary's narrowest (a small phone's width, which its rows fit) and widest. */
private val SummaryMinWidth = 300.dp
private val SummaryMaxWidth = 520.dp

/** A detail's narrowest (a phone's width, as it's a phone's screen) and widest. */
private val DetailMinWidth = 360.dp
private val DetailMaxWidth = 640.dp

/** The chart's lowest, with its bar, and the trades' under it, with their chips. */
private val ChartMinHeight = 260.dp
private val TradesMinHeight = 220.dp

/** About what the chips between the chart and the trades take. */
private val TradeChipsHeight = 56.dp

/** The chart's part of the height it shares with the trades' list, until it's dragged. */
private const val CHART_SHARE = 0.58f

/**
 * The summary beside the chart in a workspace [width] wide: [saved] is the width it was dragged
 * to, if it was. The chart keeps its narrowest, which is less with a detail open beside.
 */
fun workspaceSummarySplit(width: Dp, besideDetail: Boolean, saved: Dp?): PaneSplit {
    val chartMin = if (besideDetail) BotWorkspaceMinChartWidthBesideDetail else BotWorkspaceMinChartWidth
    return PaneSplit.of(
        min = SummaryMinWidth,
        max = min(SummaryMaxWidth, width - 1.dp - chartMin),
        default = BotWorkspaceSummaryWidth,
        saved = saved
    )
}

/**
 * What's open on the right in an area [width] wide: [saved] is the width it was dragged to, if
 * it was. What it's beside (the workspace, or a chart with its order form) keeps [besideMin].
 */
fun workspaceDetailSplit(width: Dp, besideMin: Dp, saved: Dp?): PaneSplit = PaneSplit.of(
    min = DetailMinWidth,
    max = min(DetailMaxWidth, width - 1.dp - besideMin),
    default = BotWorkspaceDetailWidth,
    saved = saved
)

/**
 * The chart over the trades in a workspace [height] high: [savedShare] is the part of the height
 * it was dragged to, if it was (a part, so it suits another window too).
 */
fun workspaceChartSplit(height: Dp, savedShare: Float?): PaneSplit = PaneSplit.of(
    min = ChartMinHeight,
    max = height - 1.dp - TradesMinHeight,
    default = (height - 1.dp - TradeChipsHeight).coerceAtLeast(0.dp) * CHART_SHARE,
    saved = savedShare?.let { height * it }
)

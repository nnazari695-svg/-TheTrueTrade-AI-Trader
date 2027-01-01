package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * What the pane beside a list shows (null: nothing beside it, or a phone), so the list can mark
 * the row that opened it ([openBeside]). Provided by the two-pane scenes in `TwoPane.kt`.
 */
val LocalPaneDetail = compositionLocalOf<AppRoute?> { null }

/**
 * Whether the window has room for a list and its detail side by side, so a list keeps one
 * open ([KeepDetailOpen]: Bots and Pairs). False on a phone.
 */
val LocalPanesFit = compositionLocalOf { false }

/**
 * Marks the row that opened [route] while the pane beside the list shows it: an outline in the
 * primary colour around a card ([shape]: the card's), a tint behind a plain row (no [shape]).
 */
@Composable
fun Modifier.openBeside(route: AppRoute, shape: Shape? = null): Modifier =
    markedOpen(LocalPaneDetail.current == route, shape)

/** [openBeside]'s mark when [open]: for a row whose route is only known once it's clicked. */
@Composable
fun Modifier.markedOpen(open: Boolean, shape: Shape? = null): Modifier {
    if (!open) return this
    val primary = MaterialTheme.colorScheme.primary
    return if (shape != null) border(2.dp, primary, shape) else background(primary.copy(alpha = 0.12f))
}

/**
 * The bot workspace's chart, shared with the pane beside it: a trade's Chart there shows its pair
 * on the workspace's chart rather than a chart over both. The workspace [attach]es while it shows
 * its chart; the detail's navigator asks [show].
 */
class WorkspaceChart {
    private var botId: Long? = null
    private var onShow: ((String) -> Unit)? = null

    /** The workspace of [botId] shows a pair with [show] until the returned function is called. */
    fun attach(botId: Long, show: (String) -> Unit): () -> Unit {
        this.botId = botId
        onShow = show
        return {
            if (onShow === show) {
                this.botId = null
                onShow = null
            }
        }
    }

    /** Shows [pair] on the chart of [botId]'s workspace; false when no such workspace is beside. */
    fun show(botId: Long, pair: String): Boolean {
        val show = onShow ?: return false
        if (this.botId != botId || pair.isEmpty()) return false
        show(pair)
        return true
    }
}

/** The [WorkspaceChart] of the workspace beside a detail; null when there's none. */
val LocalWorkspaceChart = staticCompositionLocalOf<WorkspaceChart?> { null }

/**
 * Which visit to the tab this is: a new number each time the user comes to it from another tab, the
 * same after a rotation or on the way back from a screen opened over it. For what a tab forgets
 * once the user leaves it (the Stats grid's open card).
 */
val LocalTabVisit = compositionLocalOf { 0 }

package com.codeskraps.freqdroid.feature.common.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.seconds

/**
 * Whether this pane is a tab's own detail, always there beside its list ([KeepDetailOpen]): its
 * bar has no back arrow, also with something it opened beside it, which has its own. Provided by `PaneScene`; the iPad's `DetailPane` has no close button.
 */
val LocalPaneStaysOpen = compositionLocalOf { false }

/** How long [KeepDetailOpen] waits for a slow or unreachable bot before it takes the first row there is. */
private val MAX_WAIT = 3.seconds

/**
 * With room for two panes ([LocalPanesFit]), keeps one of [routes] (the list's rows, in order)
 * open beside the list, so a wide window always shows both: the one last shown when it's still
 * listed (coming back from another tab), else the first, once the rows have [settled].
 *
 * [replaces] is for a detail whose row went away for good (its bot was deleted or turned off):
 * the first row takes its place, or nothing when there are no rows. A list that only filters its
 * rows (Pairs' search) leaves the detail.
 */
@Composable
fun KeepDetailOpen(routes: List<AppRoute>, settled: Boolean, replaces: (AppRoute) -> Boolean = { false }) {
    val navigator by rememberUpdatedState(LocalAppNavigator.current)
    val rows by rememberUpdatedState(routes)
    val detail = LocalPaneDetail.current
    var lastPath by rememberSaveable { mutableStateOf<String?>(null) }
    LaunchedEffect(detail, routes) { if (detail != null && detail in routes) lastPath = detail.path }

    val last = lastPath?.let { path -> routes.firstOrNull { it.path == path } }
    val open = LocalPanesFit.current && detail == null && routes.isNotEmpty()
    LaunchedEffect(open, settled, last) {
        if (!open) return@LaunchedEffect
        if (last == null && !settled) delay(MAX_WAIT)
        (last ?: rows.firstOrNull())?.let { navigator.push(it) }
    }

    val gone = settled && detail != null && detail !in routes && replaces(detail)
    LaunchedEffect(gone) {
        if (!gone) return@LaunchedEffect
        val first = rows.firstOrNull()
        if (first != null) navigator.push(first) else navigator.pop()
    }
}

package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Tabs as a row of chips that scrolls sideways and keeps the selected one in view, so it
 * follows a swipe in [TabPager]. Each tab is a [SelectorChip].
 *
 * The row moves only as far as the selected chip needs, and at once unless the chip is off
 * screen: a press on a scrolling list only stops the scroll, so while the row animated to the
 * chip just tapped, a quick tap on the next chip was lost (seen on iPhone).
 */
@Composable
fun TabChipRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    /** Space above the chips; Stats passes 0 under its bot row so every gap is the chips' own 16dp. */
    topPadding: Dp = 8.dp
) {
    val rowState = rememberLazyListState()
    LaunchedEffect(selectedIndex) {
        if (selectedIndex !in labels.indices) return@LaunchedEffect
        val layout = rowState.layoutInfo
        val chip = layout.visibleItemsInfo.firstOrNull { it.index == selectedIndex }
        if (chip == null) {
            rowState.animateScrollToItem(selectedIndex)
        } else {
            val delta = revealDelta(
                start = chip.offset,
                end = chip.offset + chip.size,
                viewportStart = layout.viewportStartOffset,
                viewportEnd = layout.viewportEndOffset
            )
            if (delta != 0) rowState.scrollBy(delta.toFloat())
        }
    }
    LazyRow(
        state = rowState,
        modifier = modifier
            .fillMaxWidth()
            // Nothing under the chips: what's below starts right after them (the Bot screen's
            // sort rows, Stats' pages).
            .padding(start = 12.dp, end = 12.dp, top = topPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        itemsIndexed(labels) { index, label ->
            SelectorChip(text = label, selected = index == selectedIndex, onClick = { onSelect(index) })
        }
    }
}

/**
 * How far to scroll a row so the item between [start] and [end] is fully inside the viewport:
 * 0 when it already is, negative to bring in its start, positive its end (the start wins when
 * the item is wider than the viewport).
 */
internal fun revealDelta(start: Int, end: Int, viewportStart: Int, viewportEnd: Int): Int = when {
    start < viewportStart -> start - viewportStart
    end > viewportEnd -> minOf(end - viewportEnd, start - viewportStart)
    else -> 0
}

/**
 * Pages you swipe between, kept in step with [selectedIndex] both ways: a tap on a chip animates
 * here, and a swipe reports the page through [onPageChange] as soon as it passes halfway, so the
 * chips follow the finger. Pages it passes while animating to a tapped tab aren't reported (they
 * would re-target the animation). Each page fills the pager; give it its own scrolling list.
 * [beyondViewportPageCount] pages on each side stay composed; use 0 when a page syncs while
 * it's composed, so only the page on screen (and the one a swipe is revealing) does.
 *
 * With [wrap], a swipe past the last page comes to the first and back past the first to the last
 * (the pager runs over [WrapLaps] copies of the pages, starting in the middle). A tapped tab
 * still slides the way the chips are ordered, within the current lap.
 */
@Composable
fun TabPager(
    pageCount: Int,
    selectedIndex: Int,
    onPageChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    beyondViewportPageCount: Int = 1,
    wrap: Boolean = false,
    page: @Composable (Int) -> Unit
) {
    val wraps = wrap && pageCount > 1
    val selected = selectedIndex.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
    val pagerState = rememberPagerState(
        initialPage = if (wraps) WrapLaps / 2 * pageCount + selected else selected
    ) { if (wraps) pageCount * WrapLaps else pageCount }
    val realPage = { virtual: Int -> if (wraps) virtual % pageCount else virtual }
    var animatingToTab by remember { mutableStateOf(false) }

    LaunchedEffect(selectedIndex) {
        val current = pagerState.currentPage
        if (realPage(current) != selectedIndex || pagerState.currentPageOffsetFraction != 0f) {
            animatingToTab = true
            try {
                pagerState.animateScrollToPage(current - realPage(current) + selectedIndex)
            } finally {
                // Also on cancel: the user grabbed the pager, and their swipe leads again.
                animatingToTab = false
            }
        }
    }
    LaunchedEffect(pagerState.currentPage) {
        val real = realPage(pagerState.currentPage)
        if (!animatingToTab && real != selectedIndex) {
            onPageChange(real)
        }
    }

    HorizontalPager(
        state = pagerState,
        modifier = modifier.fillMaxSize().notWithoutWidth(),
        verticalAlignment = Alignment.Top,
        beyondViewportPageCount = beyondViewportPageCount,
        key = { it }
    ) { index -> page(realPage(index)) }
}

/**
 * Not measured while it has no width, as in a pane that's closing: every page would fit, and the
 * [WrapLaps] copies would all be built (the web app ran out of memory).
 */
private fun Modifier.notWithoutWidth(): Modifier = layout { measurable, constraints ->
    if (constraints.maxWidth == 0) return@layout layout(0, constraints.minHeight) {}
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { placeable.place(0, 0) }
}

/** Copies of the pages a wrapping [TabPager] runs over: far more than anyone swipes through. */
private const val WrapLaps = 1000

/**
 * For a [TabPager] inside a scrolling [outer] list (header, then sticky tabs, then the pager):
 * the outer list scrolls first until the header is gone, then the page's own list; on the way
 * back the page's list scrolls to its top first, then the outer list brings the header back.
 */
@Composable
fun rememberOuterFirstScroll(outer: LazyListState): NestedScrollConnection = remember(outer) {
    object : NestedScrollConnection {
        override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
            if (available.y < 0f && outer.canScrollForward) {
                val consumed = outer.dispatchRawDelta(-available.y)
                return Offset(0f, -consumed)
            }
            return Offset.Zero
        }

        override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
            if (available.y > 0f && outer.canScrollBackward) {
                val outerConsumed = outer.dispatchRawDelta(-available.y)
                return Offset(0f, -outerConsumed)
            }
            return Offset.Zero
        }
    }
}

package com.codeskraps.freqdroid.feature.dashboard.chart

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Two charts that go together by time, each with its own zoom: 100 candles of 5m are 8 of 1h, so they
 * can't share an axis. The second marks what the first shows ([marked]) and keeps it in view; dragging
 * the second takes the first along by as much time. Epoch ms.
 */
@Stable
internal class ChartLink(
    /** The time at the first's right edge; null while there's no chart to see. */
    private val firstEdge: () -> Long?,
    private val endFirstAt: (Long) -> Unit,
    private val showOnSecond: (LongRange) -> Unit,
    /** The backtest's trade the first was brought to, with some room around it. */
    private val trade: () -> LongRange? = { null }
) {
    /** What the first shows. */
    var marked by mutableStateOf<LongRange?>(null)
        private set

    /**
     * Where the second has dragged the first's right edge, past its candles too: it comes back when the
     * drag does. Null once the first moved by itself, and the second is the one to follow.
     */
    var pulledTo by mutableStateOf<Long?>(null)
        private set

    /** Each one's crosshair, for the other to show. */
    var firstCrosshair by mutableStateOf<Long?>(null)
    var secondCrosshair by mutableStateOf<Long?>(null)

    /** The part of [marked] the second has to have: the picked trade, as finer candles don't fit all of it. */
    val wanted: LongRange?
        get() {
            val all = marked ?: return null
            val picked = trade() ?: return all
            return if (picked.first > all.last || picked.last < all.first) all
            else maxOf(picked.first, all.first)..minOf(picked.last, all.last)
        }

    /** The place of the run the first is on its way to for [pulledTo] ([RunPosition.place]). */
    private var jumpedTo: Int? = null

    /** The first has [range] in view, whoever brought it there. */
    fun firstShows(range: LongRange) {
        marked = range
        if (pulledTo == null) secondOpened()
    }

    /** The user dragged or zoomed the first. */
    fun firstMoved() {
        pulledTo = null
    }

    /** The user dragged or zoomed the second, with these times at its edges before and after. */
    fun secondMoved(from: LongRange, to: LongRange) {
        val left = to.first - from.first
        val right = to.last - from.last
        // A zoom moves the edges apart or together, and leaves the first alone.
        if (left == 0L || right == 0L || (left > 0) != (right > 0)) return
        val edge = firstEdge()
        val at = (pulledTo ?: edge ?: return) + right
        pulledTo = at
        // With none on screen the move would wait for the next chart, and that can be a trade picked since.
        if (edge != null) endFirstAt(at)
    }

    /** The first holds other candles than before: [pulledTo] can be among them now. */
    fun firstSlid() {
        pulledTo?.let(endFirstAt)
    }

    /** To [pulledTo] by another place of the run, which [jump] gives when it isn't held. */
    fun jumpFirst(jump: (Long) -> Int?) {
        // Dragged on while that place loads, it's in there now: still on its way.
        jump(pulledTo ?: return)?.let { jumpedTo = it }
    }

    /** The first is another chart now, at [place] of a run: brought to a trade or other candles by the user, or by [jumpFirst]. */
    fun firstOpened(place: Int?) {
        if (place != null && place == jumpedTo) pulledTo?.let(endFirstAt) else pulledTo = null
        jumpedTo = null
    }

    /** The second holds other candles than before: what the first shows can be among them now. */
    fun secondSlid() {
        if (pulledTo == null) secondOpened()
    }

    /** The second is another chart now. */
    fun secondOpened() {
        val all = marked ?: return
        showOnSecond(all)
        wanted?.takeIf { it != all }?.let(showOnSecond)
    }
}

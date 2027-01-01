package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The least a divider must be able to move to be draggable: with less, dragging it changes next to nothing. */
internal val MinPaneTravel = 80.dp

/**
 * Where the divider between two panes is: the first pane's [size], and the [range] it can be
 * dragged in, null when the window leaves too little room for that to be worth it.
 */
data class PaneSplit(val size: Dp, val range: ClosedRange<Dp>?) {
    /** The first pane's split when this one is the second's, in [room] with the 1 dp divider between them. */
    fun ofTheOther(room: Dp): PaneSplit {
        val both = room - 1.dp
        return PaneSplit(both - size, range?.let { both - it.endInclusive..both - it.start })
    }

    companion object {
        /**
         * [saved] (the size it was dragged to) within [min] to [max]. With less than
         * [MinPaneTravel] between them the pane is its [default] whatever was saved, so nobody
         * is left with a size they can't change; the saved one is back with the room for it.
         */
        fun of(min: Dp, max: Dp, default: Dp, saved: Dp?): PaneSplit =
            if (max - min < MinPaneTravel) PaneSplit(default, null)
            else PaneSplit((saved ?: default).coerceIn(min, max), min..max)
    }
}

package com.codeskraps.freqdroid.domain.viewstate

/**
 * A range selector's window, kept by the times at its edges rather than by point indices, so it
 * covers the same stretch after new points arrive. A null edge follows the data: a null
 * [startMs] is "from the first point" and a null [endMs] "up to the newest". A window over all
 * the points is both null ([ALL]) and stays over all of them as the bot trades.
 */
data class ChartWindow(val startMs: Long? = null, val endMs: Long? = null) {

    /**
     * The inclusive [first, second] indices into [timestamps] (ascending) this window covers,
     * at least one point apart when there are two or more points.
     */
    fun indicesIn(timestamps: List<Long>): Pair<Int, Int> {
        if (timestamps.size <= 1) return 0 to 0
        val last = timestamps.lastIndex
        var start = startMs?.let { ms -> timestamps.indexOfFirst { it >= ms }.takeIf { it >= 0 } ?: last } ?: 0
        var end = endMs?.let { ms -> timestamps.indexOfLast { it <= ms }.coerceAtLeast(0) } ?: last
        if (end <= start) {
            end = (start + 1).coerceAtMost(last)
            start = end - 1
        }
        return start to end
    }

    fun encode(): String = "${startMs ?: ""},${endMs ?: ""}"

    companion object {
        val ALL = ChartWindow()

        /** The window from [start] to [end] (inclusive indices into [timestamps]). */
        fun of(timestamps: List<Long>, start: Int, end: Int): ChartWindow = ChartWindow(
            startMs = if (start > 0) timestamps.getOrNull(start) else null,
            endMs = if (end < timestamps.lastIndex) timestamps.getOrNull(end) else null
        )

        /** [encode]'s text back; [ALL] for anything else. */
        fun decode(text: String): ChartWindow {
            val parts = text.split(',')
            if (parts.size != 2) return ALL
            return ChartWindow(parts[0].toLongOrNull(), parts[1].toLongOrNull())
        }
    }
}

package com.codeskraps.freqdroid.domain.model

sealed class ChartAnnotation {
    abstract val color: String?
    abstract val label: String?

    data class Area(
        val startMs: Long?,
        val endMs: Long?,
        val yStart: Double?,
        val yEnd: Double?,
        override val color: String? = null,
        override val label: String? = null
    ) : ChartAnnotation()

    data class Line(
        val startMs: Long?,
        val endMs: Long?,
        val yStart: Double?,
        val yEnd: Double?,
        val width: Float = 2f,
        val lineStyle: String = "solid",
        override val color: String? = null,
        override val label: String? = null
    ) : ChartAnnotation()

    data class Point(
        val xMs: Long?,
        val y: Double?,
        val size: Float = 10f,
        val shape: String = "circle",
        override val color: String? = null,
        override val label: String? = null
    ) : ChartAnnotation()
}

package com.codeskraps.freqdroid.domain.model

/** Where an indicator is drawn: on the price chart, or in the panel named [Panel.Sub.name]. */
sealed interface Panel {
    data object Main : Panel
    data class Sub(val name: String) : Panel
}

/** One indicator of a set, with where it is. */
data class PlacedIndicator(val panel: Panel, val column: String, val config: IndicatorConfig)

val PlotConfig.isEmpty: Boolean
    get() = mainPlot.isEmpty() && subplots.values.all { it.isEmpty() }

/** Every indicator, price chart first, then each panel in order. */
val PlotConfig.indicators: List<PlacedIndicator>
    get() = mainPlot.map { (column, c) -> PlacedIndicator(Panel.Main, column, c) } +
        subplots.flatMap { (panel, cols) -> cols.map { (column, c) -> PlacedIndicator(Panel.Sub(panel), column, c) } }

/** The columns to fetch: hidden ones too, so showing one again needs no refetch. */
val PlotConfig.columns: Set<String>
    get() = mainPlot.keys + subplots.values.flatMap { it.keys }

/** What the chart draws: hidden indicators left out, and a panel with none shown gone. */
fun PlotConfig.visible(): PlotConfig = copy(
    mainPlot = mainPlot.filterValues { !it.hidden },
    subplots = subplots.mapValues { (_, cols) -> cols.filterValues { !it.hidden } }
        .filterValues { it.isNotEmpty() }
)

fun PlotConfig.indicator(panel: Panel, column: String): IndicatorConfig? = when (panel) {
    Panel.Main -> mainPlot[column]
    is Panel.Sub -> subplots[panel.name]?.get(column)
}

/** [column] added to [panel] (a new panel when there's none by that name), or restyled there. */
fun PlotConfig.withIndicator(panel: Panel, column: String, config: IndicatorConfig): PlotConfig = when (panel) {
    Panel.Main -> copy(mainPlot = mainPlot + (column to config))
    is Panel.Sub -> copy(subplots = subplots + (panel.name to (subplots[panel.name].orEmpty() + (column to config))))
}

/** [column] restyled with [change]; unchanged when it isn't in [panel]. */
fun PlotConfig.updateIndicator(panel: Panel, column: String, change: (IndicatorConfig) -> IndicatorConfig): PlotConfig {
    val current = indicator(panel, column) ?: return this
    return withIndicator(panel, column, change(current))
}

/** [column] off [panel]; a panel left with nothing goes too. */
fun PlotConfig.withoutIndicator(panel: Panel, column: String): PlotConfig = when (panel) {
    Panel.Main -> copy(mainPlot = mainPlot - column)
    is Panel.Sub -> {
        val left = subplots[panel.name].orEmpty() - column
        copy(subplots = if (left.isEmpty()) subplots - panel.name else subplots + (panel.name to left))
    }
}

/** Where [strategy] draws [column], if it does: the first place the sheet offers. */
fun PlotConfig?.placeOf(column: String): Panel? {
    if (this == null) return null
    if (column in mainPlot) return Panel.Main
    return subplots.entries.firstOrNull { column in it.value }?.let { Panel.Sub(it.key) }
}

// ── Indicators: the columns that belong together ──

/**
 * An indicator as the sheet shows it: the columns of one [tag] drawn in one [panel] (macd,
 * macdsignal and macdhist; bb_lowerband, bb_middleband and bb_upperband).
 */
data class IndicatorGroup(val tag: String, val panel: Panel, val members: List<PlacedIndicator>) {
    val columns: List<String> get() = members.map { it.column }
    val hidden: Boolean get() = members.all { it.config.hidden }
}

/**
 * Each of [columns] by the indicator it belongs to, in first-seen order. A column's tag is what
 * comes before its first '_' (bb_lowerband: bb), else the column itself; a column that is
 * another column's tag plus letters joins it (macdsignal and macdhist join macd), so ema20 and
 * ema200 stay apart.
 */
fun groupByTag(columns: Collection<String>): Map<String, List<String>> {
    fun baseTag(column: String): String =
        column.substringBefore('_').takeIf { it.isNotEmpty() && '_' in column } ?: column
    val tags = columns.map(::baseTag).toSet()
    fun tag(column: String): String {
        val base = baseTag(column)
        return tags.filter { it != base && base.startsWith(it) && base.drop(it.length).all(Char::isLetter) }
            .minByOrNull { it.length } ?: base
    }
    return columns.distinct().groupBy(::tag)
}

/** The chart's indicators: per panel (the price chart first), its columns by tag. */
val PlotConfig.groups: List<IndicatorGroup>
    get() {
        val tagOf = groupByTag(columns.toList()).flatMap { (tag, cols) -> cols.map { it to tag } }.toMap()
        return indicators.groupBy { it.panel to tagOf.getValue(it.column) }
            .map { (key, members) -> IndicatorGroup(key.second, key.first, members) }
    }

/** Every column of [group] off the chart; a panel left with nothing goes too. */
fun PlotConfig.withoutGroup(group: IndicatorGroup): PlotConfig =
    group.columns.fold(this) { plot, column -> plot.withoutIndicator(group.panel, column) }

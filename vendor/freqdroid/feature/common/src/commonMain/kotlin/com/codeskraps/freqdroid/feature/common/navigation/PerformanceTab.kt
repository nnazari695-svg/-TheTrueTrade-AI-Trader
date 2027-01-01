package com.codeskraps.freqdroid.feature.common.navigation

import kotlinx.serialization.Serializable

/**
 * Stats → Performance's tabs, what its rows are: pairs, entry tags, exit reasons, or both tags
 * ("enter exit"). In `:feature:common` as a [AppRoute.PerformanceRow] argument.
 */
@Serializable
enum class PerformanceTab { PERFORMANCE, ENTRIES, EXITS, MIX_TAG }

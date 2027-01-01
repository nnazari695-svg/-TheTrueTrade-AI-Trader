@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.codeskraps.freqdroid.feature.common.util

private fun jsNewDate(epochMs: Double): JsAny = js("new Date(epochMs)")
private fun jsGetDate(d: JsAny): Int = js("d.getDate()")
private fun jsGetMonth(d: JsAny): Int = js("d.getMonth()")
private fun jsGetHours(d: JsAny): Int = js("d.getHours()")
private fun jsGetMinutes(d: JsAny): Int = js("d.getMinutes()")
private fun jsGetTimezoneOffset(d: JsAny): Int = js("d.getTimezoneOffset()")

actual fun formatEpochMillis(epochMs: Long): String {
    val d = jsNewDate(epochMs.toDouble())
    val day = jsGetDate(d).toString().padStart(2, '0')
    val month = (jsGetMonth(d) + 1).toString().padStart(2, '0')
    val hours = jsGetHours(d).toString().padStart(2, '0')
    val minutes = jsGetMinutes(d).toString().padStart(2, '0')
    return "$day/$month $hours:$minutes"
}

private val SHORT_MONTHS = arrayOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
)

actual fun formatDateLabel(epochMs: Long): String {
    val d = jsNewDate(epochMs.toDouble())
    val day = jsGetDate(d).toString().padStart(2, '0')
    val month = SHORT_MONTHS[jsGetMonth(d)]
    return "$day $month"
}

// getTimezoneOffset is UTC minus local, in minutes.
actual fun localUtcOffsetMs(): (epochMs: Long) -> Long =
    { epochMs -> -jsGetTimezoneOffset(jsNewDate(epochMs.toDouble())) * 60_000L }

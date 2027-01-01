package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.ui.graphics.Color
import com.codeskraps.freqdroid.domain.model.LogEntry

/** The Logs screen's colours: a dark terminal in either theme, a colour per level. */
object LogColors {
    val background = Color(0xFF121212)
    /** Every other line, for the eye to follow a long one across. */
    val stripe = Color(0x0AFFFFFF)
    val default = Color(0xFFCFD8DC)

    private val byLevel = mapOf(
        "ERROR" to Color(0xFFEF5350),
        "CRITICAL" to Color(0xFFEF5350),
        "WARNING" to Color(0xFFFFB74D),
        "WARN" to Color(0xFFFFB74D),
        "INFO" to Color(0xFF81C784),
        "DEBUG" to Color(0xFF90A4AE),
    )

    fun forLevel(level: String): Color = byLevel[level.uppercase()] ?: default
}

/**
 * One log line as the screen shows it: time (to the second), level padded to 7, logger,
 * message. Shown as plain text, so nothing in it from the bot is interpreted.
 */
fun logLine(entry: LogEntry): String =
    "${entry.timestamp.take(19)}  ${entry.level.padEnd(7)}  ${entry.logger}  ${entry.message}"

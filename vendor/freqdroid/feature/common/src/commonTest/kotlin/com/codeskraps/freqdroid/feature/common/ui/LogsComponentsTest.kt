package com.codeskraps.freqdroid.feature.common.ui

import com.codeskraps.freqdroid.domain.model.LogEntry
import kotlin.test.Test
import kotlin.test.assertEquals

class LogsComponentsTest {

    @Test
    fun aLineIsTimeLevelLoggerMessage() {
        val entry = LogEntry(
            timestamp = "2026-12-03 10:42:50,123",
            level = "INFO",
            logger = "freqtrade.worker",
            message = "Bot heartbeat. PID=1, version='2026.11', state='RUNNING'",
        )
        assertEquals(
            "2026-12-03 10:42:50  INFO     freqtrade.worker  Bot heartbeat. PID=1, version='2026.11', state='RUNNING'",
            logLine(entry)
        )
    }

    @Test
    fun markupFromTheBotIsKeptAsText() {
        val entry = LogEntry(timestamp = "<img src=x>", level = "<b>", logger = "<i>", message = "a & \"b\" <script>")
        assertEquals("<img src=x>  <b>      <i>  a & \"b\" <script>", logLine(entry))
    }

    @Test
    fun levelColours() {
        assertEquals(LogColors.forLevel("ERROR"), LogColors.forLevel("error"))
        assertEquals(LogColors.forLevel("WARN"), LogColors.forLevel("WARNING"))
        assertEquals(LogColors.default, LogColors.forLevel("TRACE"))
    }
}

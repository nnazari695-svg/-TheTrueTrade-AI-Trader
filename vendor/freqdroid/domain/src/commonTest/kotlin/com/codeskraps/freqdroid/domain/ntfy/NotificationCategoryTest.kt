package com.codeskraps.freqdroid.domain.ntfy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class NotificationCategoryTest {

    @Test
    fun everyWebhookEventHasACategory() {
        // FreqTrade's RPCMessageType values a webhook can carry.
        val events = listOf(
            "entry", "entry_fill", "entry_cancel", "exit", "exit_fill", "exit_cancel",
            "protection_trigger", "protection_trigger_global", "status", "startup", "warning",
            "exception", "strategy_msg", "liquidation_warning",
        )
        events.forEach { assertNotEquals(NotificationCategory.Other, NotificationCategory.of(it), it) }
        assertEquals(NotificationCategory.Exits, NotificationCategory.of("EXIT_FILL"))
        // Types a strategy message can carry ("type": "{msg.kind}").
        assertEquals(NotificationCategory.Entries, NotificationCategory.of("add_fill"))
        assertEquals(NotificationCategory.Exits, NotificationCategory.of("trim_fill"))
        assertEquals(NotificationCategory.Other, NotificationCategory.of("new_candle"))
        assertEquals(NotificationCategory.Other, NotificationCategory.of(null))
    }

    @Test
    fun hiddenSetRoundTrips() {
        val hidden = setOf(NotificationCategory.Strategy, NotificationCategory.Entries)
        assertEquals("Entries,Strategy", NotificationCategory.encode(hidden))
        assertEquals(hidden, NotificationCategory.decode("Entries,Strategy,Gone"))
        assertEquals(emptySet(), NotificationCategory.decode(""))
    }

    @Test
    fun eventTypeComesFromTheTemplateOrTheText() {
        assertEquals("exit_fill", WebhookAlert.eventType("Trade closed (#3)", type = " Exit_Fill "))
        assertEquals("liquidation_warning", WebhookAlert.eventType("Liquidation warning (#4)\n..."))
        assertNull(WebhookAlert.eventType("Trade opened (#5)", type = ""))
    }
}

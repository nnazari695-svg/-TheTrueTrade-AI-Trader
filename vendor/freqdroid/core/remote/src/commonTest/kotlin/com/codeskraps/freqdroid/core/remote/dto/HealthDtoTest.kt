package com.codeskraps.freqdroid.core.remote.dto

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HealthDtoTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true; coerceInputValues = true }

    @Test
    fun decodesUpstreamHealth() {
        // rpc.health(): ISO strings plus *_ts epoch seconds.
        val health = json.decodeFromString(
            HealthDto.serializer(),
            """
            {"last_process": "2026-10-28 09:15:03+00:00", "last_process_loc": "2026-10-28 10:15:03",
             "last_process_ts": 1761642903,
             "bot_start": "2026-10-01 00:00:00+00:00", "bot_start_loc": "2026-10-01 01:00:00",
             "bot_start_ts": 1759276800,
             "bot_startup": "2026-10-27 12:00:00+00:00", "bot_startup_ts": 1761566400}
            """.trimIndent()
        ).toBotHealth()
        assertEquals(1761642903L, health.lastProcessTs)
        assertEquals(1759276800L, health.botStartTs)
    }

    @Test
    fun freshBotHasNulls() {
        val health = json.decodeFromString(
            HealthDto.serializer(),
            """{"last_process": null, "last_process_ts": null, "bot_start_ts": null}"""
        ).toBotHealth()
        assertNull(health.lastProcessTs)
        assertNull(health.botStartTs)
    }
}

package com.codeskraps.freqdroid.core.notifications

import com.codeskraps.freqdroid.domain.model.Bot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BotColorArgbTest {

    @Test
    fun parsesHexToOpaqueArgb() {
        assertEquals(0xFFE91E63.toInt(), parseArgb("#E91E63"))
        assertEquals(0xFF2196F3.toInt(), parseArgb("2196f3"))
        assertEquals(0x802196F3.toInt(), parseArgb("#802196F3"))
    }

    @Test
    fun notAColourIsNull() {
        assertNull(parseArgb(null))
        assertNull(parseArgb("#FFF"))
        assertNull(parseArgb("#GG0000"))
        assertNull(parseArgb("red"))
    }

    @Test
    fun onlyBotsWithAColourAreMapped() {
        val bots = listOf(
            Bot(name = "A", apiUrl = "", username = "", password = "", color = "#4CAF50"),
            Bot(name = "B", apiUrl = "", username = "", password = ""),
        )
        assertEquals(mapOf("A" to 0xFF4CAF50.toInt()), colorsByName(bots))
    }
}

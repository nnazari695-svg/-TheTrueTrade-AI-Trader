package com.codeskraps.freqdroid.feature.bot.botsetup

import com.codeskraps.freqdroid.feature.common.ui.BOT_PALETTE
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class NextBotColorTest {

    @Test
    fun firstBotKeepsTheDefault() {
        assertNull(nextBotColor(emptyList()))
    }

    @Test
    fun takesTheFirstColourNoBotHas() {
        assertEquals(BOT_PALETTE[0], nextBotColor(listOf(null)))
        assertEquals(BOT_PALETTE[1], nextBotColor(listOf(null, BOT_PALETTE[0].lowercase())))
        assertEquals(BOT_PALETTE[0], nextBotColor(listOf(BOT_PALETTE[1], BOT_PALETTE[2])))
    }

    @Test
    fun cyclesOnceEveryColourIsTaken() {
        val all = BOT_PALETTE.toList()
        assertEquals(BOT_PALETTE[all.size % BOT_PALETTE.size], nextBotColor(all))
    }
}

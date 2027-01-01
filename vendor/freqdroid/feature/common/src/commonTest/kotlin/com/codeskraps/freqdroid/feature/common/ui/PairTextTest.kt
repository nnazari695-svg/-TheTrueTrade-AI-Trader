package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.ui.graphics.Color
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PairTextTest {

    @Test
    fun theQuoteFromTheSlashIsStyled() {
        val text = pairAnnotated("BTC/USDT:USDT", Color.Gray, prefix = "ENTRY  ")
        assertEquals("ENTRY  BTC/USDT:USDT", text.text)
        val span = text.spanStyles.single()
        assertEquals("/USDT:USDT", text.text.substring(span.start, span.end))
        assertEquals(Color.Gray, span.item.color)
    }

    @Test
    fun aNameWithoutAQuoteIsLeftAlone() {
        assertTrue(pairAnnotated("BNB.*", Color.Gray).spanStyles.isEmpty())
        assertTrue(pairAnnotated("/USDT", Color.Gray).spanStyles.isEmpty())
    }
}

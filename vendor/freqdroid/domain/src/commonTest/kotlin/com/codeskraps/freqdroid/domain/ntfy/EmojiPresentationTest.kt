package com.codeskraps.freqdroid.domain.ntfy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame

class EmojiPresentationTest {

    @Test
    fun addsSelectorAfterTextDefaultEmoji() {
        assertEquals(
            "✳️ *Hyperliquid:* Exited XMR (#96)",
            EmojiPresentation.colourise("✳ *Hyperliquid:* Exited XMR (#96)")
        )
        assertEquals("⚠️ Stoploss", EmojiPresentation.colourise("⚠ Stoploss"))
        assertEquals("ends ✔️", EmojiPresentation.colourise("ends ✔"))
    }

    @Test
    fun leavesSelectedAndColourEmojiAlone() {
        val already = "✳️ done, ⚠︎ text on purpose"
        assertEquals(already, EmojiPresentation.colourise(already))
        val plain = "🚀 Rocket ❌ loss ✓ *bold* #42 1.5%"
        assertSame(plain, EmojiPresentation.colourise(plain))
    }

    @Test
    fun keepsSkinToneOnItsBase() {
        val pointing = "☝🏻 up"
        assertEquals(pointing, EmojiPresentation.colourise(pointing))
    }
}

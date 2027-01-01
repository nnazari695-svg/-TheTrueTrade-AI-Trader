package com.codeskraps.freqdroid.domain.ntfy

/**
 * Makes emoji in a webhook message draw in colour.
 *
 * FreqTrade builds its messages with Python's `\N{...}` names, which give the bare code point:
 * `\N{EIGHT SPOKED ASTERISK}` is U+2733 without the U+FE0F variation selector. Characters like
 * that (✳ ⚠ ✔ ☀ ❤ …) default to text presentation, so Android and iOS draw them as monochrome
 * glyphs. Telegram adds the selector itself; this does the same for the notification feed and
 * the OS notifications.
 */
object EmojiPresentation {

    private const val VS15 = '︎' // text presentation, the sender asked for it
    private const val VS16 = '️' // emoji presentation

    /**
     * BMP characters with Emoji=Yes and Emoji_Presentation=No (Unicode emoji-data), less the
     * ones that read as plain text in a message: ASCII (`#`, `*` and digits, which only become
     * emoji as keycaps), © ® ™, arrows, and 〰 〽.
     */
    private val TEXT_DEFAULT: Set<Char> = buildSet {
        fun add(vararg codes: Int) = codes.forEach { add(it.toChar()) }
        fun range(from: Int, to: Int) = (from..to).forEach { add(it.toChar()) }
        add(0x203C, 0x2049, 0x2139, 0x2328, 0x23CF)
        range(0x23ED, 0x23EF); range(0x23F1, 0x23F2); range(0x23F8, 0x23FA)
        add(0x24C2); range(0x25AA, 0x25AB); add(0x25B6, 0x25C0); range(0x25FB, 0x25FC)
        range(0x2600, 0x2604); add(0x260E, 0x2611, 0x2618, 0x261D, 0x2620)
        range(0x2622, 0x2623); add(0x2626, 0x262A); range(0x262E, 0x262F); range(0x2638, 0x263A)
        add(0x2640, 0x2642); range(0x265F, 0x2660); add(0x2663); range(0x2665, 0x2666)
        add(0x2668, 0x267B, 0x267E, 0x2692); range(0x2694, 0x2697); add(0x2699)
        range(0x269B, 0x269C); add(0x26A0, 0x26A7); range(0x26B0, 0x26B1); add(0x26C8, 0x26CF)
        add(0x26D1, 0x26D3, 0x26E9); range(0x26F0, 0x26F1); add(0x26F4); range(0x26F7, 0x26F9)
        add(0x2702); range(0x2708, 0x2709); range(0x270C, 0x270D); add(0x270F, 0x2712, 0x2714)
        add(0x2716, 0x271D, 0x2721); range(0x2733, 0x2734); add(0x2744, 0x2747)
        range(0x2763, 0x2764); add(0x3297, 0x3299)
    }

    /** [text] with U+FE0F after each text-default emoji that has no variation selector yet. */
    fun colourise(text: String): String {
        if (text.none { it in TEXT_DEFAULT }) return text
        return buildString(text.length + 8) {
            for (i in text.indices) {
                val c = text[i]
                append(c)
                if (c in TEXT_DEFAULT && needsSelector(text, i + 1)) append(VS16)
            }
        }
    }

    private fun needsSelector(text: String, next: Int): Boolean {
        if (next >= text.length) return true
        val n = text[next]
        if (n == VS15 || n == VS16) return false
        // A skin-tone modifier (U+1F3FB–1F3FF) must follow its base directly: ☝🏻.
        val skinTone = n == '\uD83C' && next + 1 < text.length && text[next + 1] in '\uDFFB'..'\uDFFF'
        return !skinTone
    }
}

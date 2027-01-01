package com.codeskraps.freqdroid.core.notifications

import com.codeskraps.freqdroid.domain.ntfy.EmojiPresentation

// `*bold*` (FreqTrade, Telegram) or `**bold**` (a hand-written template).
private val BOLD_REGEX = Regex("""(\*\*?)([^*]+)\1""")
private val CODE_REGEX = Regex("""`([^`]+)`""")

/**
 * Strips markdown-style formatting (`*bold*`, `**bold**` and `` `code` ``) from notification
 * messages, returning plain text suitable for OS notification display, with emoji in colour
 * ([EmojiPresentation]).
 */
fun stripMarkdown(text: String): String =
    EmojiPresentation.colourise(text).replace(BOLD_REGEX) { it.groupValues[2] }
        .replace(CODE_REGEX) { it.groupValues[1] }

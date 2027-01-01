package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.codeskraps.freqdroid.domain.ntfy.EmojiPresentation

// `*bold*` (FreqTrade, Telegram) or `**bold**` (a hand-written template), and `code`.
private val MARKUP_REGEX = Regex("""(\*\*?)([^*]+)\1|`([^`]+)`""")

/**
 * Parses simple markdown-style formatting (`*bold*`, `**bold**` and `` `code` ``) into
 * an [AnnotatedString] for display in Compose Text composables, with emoji in colour
 * ([EmojiPresentation]).
 */
fun parseNotificationMarkdown(message: String): AnnotatedString = buildAnnotatedString {
    val text = EmojiPresentation.colourise(message)
    var cursor = 0
    for (match in MARKUP_REGEX.findAll(text)) {
        append(text.substring(cursor, match.range.first))
        val bold = match.groupValues[2]
        val code = match.groupValues[3]
        if (bold.isNotEmpty()) {
            withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(bold) }
        } else {
            withStyle(SpanStyle(fontFamily = FontFamily.Monospace)) { append(code) }
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        append(text.substring(cursor))
    }
}

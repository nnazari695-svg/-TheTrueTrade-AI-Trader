package com.codeskraps.freqdroid.feature.common.ui

import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.em

/**
 * A pair as the app draws it everywhere: the base ("BTC") in the text's own style and the quote
 * ("/USDT", or "/USDT:USDT" on futures) a quarter smaller, in normal weight and dimmed, as the
 * Pairs tab has it. [prefix] goes before the pair in the base's style ("ENTRY  "). A name
 * without a `/` (a blacklist pattern like "BNB.*") is drawn as it is.
 */
fun pairAnnotated(pair: String, quoteColor: Color, prefix: String = ""): AnnotatedString =
    buildAnnotatedString {
        append(prefix)
        val slash = pair.indexOf('/')
        if (slash <= 0) {
            append(pair)
        } else {
            append(pair.substring(0, slash))
            withStyle(SpanStyle(color = quoteColor, fontSize = 0.75.em, fontWeight = FontWeight.Normal)) {
                append(pair.substring(slash))
            }
        }
    }

/** The quote's colour: the text colour at 40 %, as on the Pairs tab. */
@Composable
fun pairQuoteColor(): Color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.4f)

/** [pair] drawn with [pairAnnotated], one line, ellipsised. */
@Composable
fun PairText(
    pair: String,
    modifier: Modifier = Modifier,
    style: TextStyle = LocalTextStyle.current,
    fontWeight: FontWeight? = null,
    color: Color = Color.Unspecified,
    prefix: String = ""
) {
    Text(
        text = pairAnnotated(pair, pairQuoteColor(), prefix),
        modifier = modifier,
        style = style,
        fontWeight = fontWeight,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

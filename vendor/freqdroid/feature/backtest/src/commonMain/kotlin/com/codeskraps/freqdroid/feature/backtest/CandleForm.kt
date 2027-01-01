package com.codeskraps.freqdroid.feature.backtest

import com.codeskraps.freqdroid.domain.model.CandleRequest
import com.codeskraps.freqdroid.domain.model.CandleStore
import com.codeskraps.freqdroid.domain.model.timeframeMinutes
import kotlinx.serialization.Serializable

/**
 * The download form as it's filled in, kept per server.
 *
 * @property pairs as typed, with spaces, commas or line breaks between them.
 * @property fromMs for [DateRange.DATES], a UTC midnight.
 * @property toMs the same for the end; null for up to now.
 */
@Serializable
data class CandleForm(
    val pairs: String = "",
    val timeframes: List<String> = emptyList(),
    val range: DateRange = DateRange.QUARTER,
    val fromMs: Long? = null,
    val toMs: Long? = null
) {
    /** In capitals when typed without any; otherwise as it is, for names such as "kPEPE/USDC:USDC". */
    val pairList: List<String>
        get() = pairs.split(Regex("[\\s,;]+")).filter { it.isNotEmpty() }
            .map { if (it.any(Char::isUpperCase)) it else it.uppercase() }.distinctBy { it.lowercase() }
}

/** What stops the form from downloading; null for what doesn't. */
data class CandleProblems(val pairs: String? = null, val timeframes: String? = null, val dates: String? = null) {
    val none: Boolean get() = pairs == null && timeframes == null && dates == null
}

/** The ones to pick from, with whatever else the server has. */
internal fun CandleStore.timeframeChoices(): List<String> =
    (listOf("1m", "5m", "15m", "30m", "1h", "4h", "1d") + timeframes).distinct().sortedBy { timeframeMinutes(it) ?: Int.MAX_VALUE }

/** "BTC/USDT" or, for futures, "BTC/USDT:USDT". FreqTrade skips a name it doesn't know without a word. */
private val PAIR = Regex("[^/:*]+/[^/:*]+(:[^/:*]+)?")

internal fun CandleForm.problems(store: CandleStore): CandleProblems {
    val wrong = pairList.filter { !PAIR.matches(it) }
    val spot = pairList.filter { ':' !in it }
    return CandleProblems(
        pairs = when {
            pairList.isEmpty() -> "Name at least one pair"
            wrong.isNotEmpty() -> "Not a pair: ${wrong.take(3).joinToString(", ")}"
            store.futures && spot.isNotEmpty() -> "A futures pair is written like ${spot.first().asFutures()}"
            else -> null
        },
        timeframes = if (timeframes.isEmpty()) "Pick at least one" else null,
        dates = when {
            range != DateRange.DATES -> null
            fromMs == null -> "Pick a start"
            toMs != null && fromMs >= toMs -> "The end has to be after the start"
            else -> null
        }
    )
}

/** What the server is asked for; only of a form without [problems]. */
internal fun CandleForm.toRequest(nowMs: Long) = CandleRequest(pairList, timeframes, range.timerange(fromMs, toMs, nowMs))

private fun String.asFutures(): String = "$this:${substringAfter('/')}"

/** A bot's [pairs] as this server names them: its bots can trade spot and the server futures, or the other way round. */
internal fun CandleStore.named(pairs: List<String>): List<String> = pairs.map { pair ->
    when {
        futures && ':' !in pair -> pair.asFutures()
        !futures -> pair.substringBefore(':')
        else -> pair
    }
}.distinct()

package com.codeskraps.freqdroid.core.notifications

import com.codeskraps.freqdroid.domain.model.Bot

/** Each bot with a colour, by name, as ARGB ints for the system notification's tint. */
fun colorsByName(bots: List<Bot>): Map<String, Int> =
    bots.mapNotNull { bot -> parseArgb(bot.color)?.let { bot.name to it } }.toMap()

/** "#RRGGBB" (or "#AARRGGBB") to an ARGB int; null when it isn't one. */
fun parseArgb(hex: String?): Int? {
    val digits = hex?.removePrefix("#") ?: return null
    if (digits.any { it.digitToIntOrNull(16) == null }) return null
    val value = digits.toLongOrNull(16) ?: return null
    return when (digits.length) {
        6 -> (0xFF000000L or value).toInt()
        8 -> value.toInt()
        else -> null
    }
}

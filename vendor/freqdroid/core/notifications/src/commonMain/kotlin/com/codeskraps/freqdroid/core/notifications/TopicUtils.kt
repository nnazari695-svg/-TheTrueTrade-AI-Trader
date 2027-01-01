package com.codeskraps.freqdroid.core.notifications

/**
 * Derives an ntfy topic name from [botName]: lowercased, spaces replaced with hyphens,
 * non-alphanumeric characters (except hyphens) stripped, prefixed with "freqdroid-".
 * Returns null if the sanitised bot name portion is blank (bot name had no usable characters).
 */
fun sanitiseTopic(botName: String): String? {
    val sanitised = botName.lowercase()
        .replace(' ', '-')
        .filter { it.isLetterOrDigit() || it == '-' }
        .trim('-')
    return if (sanitised.isBlank()) null else "freqdroid-$sanitised"
}

package com.codeskraps.freqdroid.domain.util

/**
 * True when [url] is plain `http://` to a host that looks reachable from the internet, i.e. the
 * FreqTrade password, tokens and trading commands would cross networks unencrypted.
 *
 * Private/local hosts don't warn: 10/8, 172.16/12, 192.168/16, 127/8, 169.254/16, 100.64/10
 * (CGNAT, which in practice means Tailscale or a similar VPN), ::1, fc00::/7, fe80::/10,
 * `localhost`, `*.local`, `*.lan`, `*.home.arpa`, `*.ts.net`, and plain hostnames without dots.
 * Incomplete input (no host yet) doesn't warn either.
 */
fun isCleartextToPublicHost(url: String): Boolean {
    val trimmed = url.trim()
    if (!trimmed.startsWith("http://", ignoreCase = true)) return false
    val host = hostOf(trimmed.substring("http://".length)) ?: return false
    return !isPrivateHost(host)
}

private fun hostOf(rest: String): String? {
    val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        .substringAfterLast('@')
    val host = if (authority.startsWith("[")) {
        authority.substringAfter('[').substringBefore(']')
    } else {
        authority.substringBefore(':')
    }
    return host.trimEnd('.').lowercase().ifEmpty { null }
}

private val localSuffixes = listOf(".local", ".lan", ".home.arpa", ".localhost", ".ts.net")

private fun isPrivateHost(host: String): Boolean {
    if (':' in host) return isPrivateIpv6(host)
    parseIpv4(host)?.let { return isPrivateIpv4(it) }
    if ('.' !in host) return true // "localhost", "raspberrypi", other LAN names
    return localSuffixes.any { host.endsWith(it) }
}

private fun parseIpv4(host: String): IntArray? {
    val parts = host.split('.')
    if (parts.size != 4) return null
    val octets = parts.map { part ->
        if (part.isEmpty() || part.length > 3 || !part.all { it.isDigit() }) return null
        part.toInt().takeIf { it in 0..255 } ?: return null
    }
    return octets.toIntArray()
}

private fun isPrivateIpv4(o: IntArray): Boolean = when {
    o[0] == 10 -> true
    o[0] == 127 -> true
    o[0] == 0 -> true
    o[0] == 172 && o[1] in 16..31 -> true
    o[0] == 192 && o[1] == 168 -> true
    o[0] == 169 && o[1] == 254 -> true
    o[0] == 100 && o[1] in 64..127 -> true
    else -> false
}

private fun isPrivateIpv6(host: String): Boolean {
    val h = host.substringBefore('%') // zone id, e.g. fe80::1%wlan0
    if (h == "::1") return true
    // IPv4-mapped (::ffff:192.168.1.2)
    if (h.startsWith("::ffff:")) parseIpv4(h.removePrefix("::ffff:"))?.let { return isPrivateIpv4(it) }
    val first = h.substringBefore(':').ifEmpty { return false }.toIntOrNull(16) ?: return false
    return first and 0xfe00 == 0xfc00 || // fc00::/7 unique local
        first and 0xffc0 == 0xfe80 // fe80::/10 link local
}

package com.codeskraps.freqdroid.domain.crash

/**
 * Takes what could identify you, your bots or your trading out of a crash message, keeping what
 * explains the crash: the exception's wording, status codes, the FreqTrade endpoint, the app's own
 * servers. Plain string work, so it's unit tested on every platform (`CrashScrubberTest`); Android's
 * `CrashReporting` (`:core:analytics`) and the iOS app's (`CrashReporting.swift`) run every event
 * message and exception value through it before a report leaves the phone.
 *
 * Removed: response bodies and the JSON a parse failed on; data-class dumps (`Bot(…)`,
 * `Trade(…)`), `key=value` fields and JSON values; credentials (auth headers, Bearer / Basic, JWTs,
 * logins in URLs, long tokens such as push tokens); bot URLs (host, port and any path before
 * FreqTrade's `/api/v1/<endpoint>`), queries, other host names, IP addresses and e-mail addresses;
 * ntfy topics (`freqdroid-<bot>`) and pair names (`BTC/USDT`, `ETH/USDT:USDT`).
 *
 * Over-redaction is fine: a crash never needs any of these to be fixed. Add a pattern here, with a
 * test, when a report in GlitchTip shows something new.
 */
object CrashScrubber {
    private const val GONE = "…"

    /**
     * Servers that tell nothing about you: the app's own (the push relay, the website, the demo
     * bot's `demo.freqdroid.invalid`), ntfy's public server, and Firebase.
     */
    private val knownHosts = listOf("freqdroid.com", "freqdroid.invalid", "codeskraps.com", "ntfy.sh", "googleapis.com")

    /** First labels of Kotlin, Java and Apple names, which look like host names but aren't. */
    private val packagePrefixes = setOf(
        "com", "org", "net", "io", "kotlin", "kotlinx", "java", "javax", "android", "androidx",
        "okhttp3", "okio", "app", "cafe", "dalvik", "sun", "platform", "NSURLErrorDomain",
    )

    /**
     * Everything after a response body (Ktor's `Text: "…`) or the JSON kotlinx.serialization failed
     * on (`JSON input: …`): both are the bot's answer, with trades, pairs and balances.
     */
    private val responseBody = Regex("""(Text: ")[\s\S]*""")
    private val jsonInput = Regex("""(JSON input: )[\s\S]*""")

    /** A data class's `toString()`: `Bot(id=1, name=…)`. Its whole content goes, nested ones too. */
    private val dataClass = Regex("""\b([A-Z]\w*)\((?=\s*\w+=)""")

    /**
     * Loose fields that hold a bot, a credential, a topic or trade data (`user=alice`). A value runs
     * to the next `, field=`, a whitespace or the bracket that closes it. Not URLs (`url=…`): the
     * [url] rule scrubs those and keeps the endpoint.
     */
    private val field = Regex(
        """(?i)\b(name|botName|username|user|password|pass|token|accessToken|access_token|refreshToken|""" +
            """refresh_token|topic|deviceToken|fcmToken|pushToken|manageSecret|secret|publicKey|devicePubkey|""" +
            """pair|pairs|strategy)=""",
    )
    private val nextField = Regex(""", \w+=""")

    /** Any JSON value: `"pair":"BTC/USDT"`, `"profit_abs":12.5`. */
    private val jsonValue = Regex(
        """("(?:[^"\\]|\\.)*"\s*:\s*)("(?:[^"\\]|\\.)*"|-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?|true|false)""",
    )

    private val header = Regex("""(?i)\b(authorization|proxy-authorization|cookie|set-cookie|x-api-key)(\s*[:=]\s*)[^\r\n,}\]]+""")
    private val authScheme = Regex("""(?i)\b(bearer|basic)\s+[A-Za-z0-9._~+/=-]+""")

    /** A web address: scheme, authority (maybe with a login), path and query. */
    private val url = Regex("""\b([a-zA-Z][a-zA-Z0-9+.-]*://)([^\s/?#'"<>)\]]+)([^\s?#'"<>)\],]*)(\?[^\s'"<>)\],]*)?""")

    /** A host in a network error: `Unable to resolve host "…"`, `Failed to connect to …/1.2.3.4`. */
    private val networkHost = Regex("""((?:resolve host|connect to|hostname) "?)([A-Za-z0-9.-]+)""")

    /** Something that looks like a host name (`mybot.duckdns.org`), but not `com.example.Class`. */
    private val hostName = Regex("""(?<![\w.@/-])((?:[A-Za-z0-9-]+\.)+([A-Za-z][A-Za-z0-9-]*))(?![\w-])""")

    private val email = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)*\.[A-Za-z]{2,}""")
    private val jwt = Regex("""\beyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]*""")

    /** Push tokens, API keys, ids: 32+ letters and digits in a row (mixed, so no plain words). */
    private val opaque = Regex("""[A-Za-z0-9_-]{32,}""")

    /** ntfy topics are `freqdroid-<bot name>`. */
    private val ntfyTopic = Regex("""\bfreqdroid-[A-Za-z0-9_.-]+""")

    /** Spot and futures pairs: `BTC/USDT`, `ETH/USDT:USDT`, `1000PEPE/USDC`. */
    private val pair = Regex("""\b[A-Z0-9]{2,20}/[A-Z0-9]{2,10}(?::[A-Z0-9]{2,10})?\b""")

    private val ipv4 = Regex("""(?<![\w.])\d{1,3}(?:\.\d{1,3}){3}(?![\w.])""")
    private val ipv6 = Regex(
        """(?<![\w:])(?:(?:[0-9a-fA-F]{1,4}:){7}[0-9a-fA-F]{1,4}|""" +
            """(?:[0-9a-fA-F]{1,4}(?::[0-9a-fA-F]{1,4})*)?::(?:[0-9a-fA-F]{1,4}(?::[0-9a-fA-F]{1,4})*)?)""" +
            """(?:%\w+)?(?![\w:])""",
    )

    private fun isKnownHost(host: String): Boolean =
        knownHosts.any { known -> host.equals(known, ignoreCase = true) || host.endsWith(".$known", ignoreCase = true) }

    /** Keeps a known server (and its port); a login, or a bot's own address, goes. */
    private fun scrubAuthority(authority: String): String =
        if ('@' !in authority && isKnownHost(authority.substringBefore(':'))) authority else GONE

    /**
     * Keeps FreqTrade's endpoint (`/api/v1/status`) but not the path a reverse proxy puts the bot
     * under, nor anything after the endpoint (a strategy name, a trade id). Other paths (ntfy
     * topics, the relay's webhook tokens) go.
     */
    private fun scrubPath(path: String): String {
        val api = path.indexOf("/api/v1/")
        return when {
            api >= 0 -> {
                val endpoint = path.substring(api + "/api/v1/".length)
                "/api/v1/" + endpoint.substringBefore('/') + if ('/' in endpoint) "/$GONE" else ""
            }
            path.isEmpty() || path == "/" -> path
            else -> "/$GONE"
        }
    }

    private fun isHostLike(match: MatchResult): Boolean {
        val host = match.groupValues[1]
        val first = host.substringBefore('.')
        val last = match.groupValues[2]
        return when {
            first in packagePrefixes -> false
            // `SomeClass.method`, `Foo.kt`: class names start upper case, hosts are written lower case
            last.first().isUpperCase() || first.first().isUpperCase() -> false
            last.length < 2 -> false
            isKnownHost(host) -> false
            else -> true
        }
    }

    /** Replaces each data class's content with `…`, counting brackets so nested ones go too. */
    private fun scrubDataClasses(text: String): String {
        val out = StringBuilder()
        var pos = 0
        while (true) {
            val match = dataClass.find(text, pos) ?: break
            out.append(text, pos, match.range.last + 1).append(GONE)
            val close = closingBracket(text, match.range.last + 1)
            if (close < 0) return out.toString()
            out.append(')')
            pos = close + 1
        }
        return out.append(text, pos, text.length).toString()
    }

    private fun closingBracket(text: String, start: Int): Int {
        var depth = 0
        for (i in start until text.length) {
            when (text[i]) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> if (depth == 0) return if (text[i] == ')') i else -1 else depth--
            }
        }
        return -1
    }

    private fun scrubFields(text: String): String {
        val out = StringBuilder()
        var pos = 0
        while (true) {
            val match = field.find(text, pos) ?: break
            val start = match.range.last + 1
            out.append(text, pos, start).append(GONE)
            pos = valueEnd(text, start)
        }
        return out.append(text, pos, text.length).toString()
    }

    private fun valueEnd(text: String, start: Int): Int {
        var depth = 0
        var i = start
        while (i < text.length) {
            when (text[i]) {
                '(', '[', '{' -> depth++
                ')', ']', '}' -> if (depth == 0) return i else depth--
                ',' -> if (depth == 0 && nextField.matchesAt(text, i)) return i
                ' ', '\n', '\t' -> if (depth == 0) return i
            }
            i++
        }
        return text.length
    }

    // Bodies first (they'd otherwise be scrubbed piece by piece), then data classes and fields (a
    // value inside one would otherwise keep the comma that ends it), then what is left anywhere.
    fun scrub(text: String): String = text
        .replace(responseBody) { match -> "${match.groupValues[1]}$GONE\"" }
        .replace(jsonInput) { match -> "${match.groupValues[1]}$GONE" }
        .let(::scrubDataClasses)
        .let(::scrubFields)
        .replace(jsonValue) { match -> "${match.groupValues[1]}\"$GONE\"" }
        .replace(header) { match -> "${match.groupValues[1]}${match.groupValues[2]}$GONE" }
        .replace(authScheme) { match -> "${match.groupValues[1]} $GONE" }
        .replace(url) { match ->
            val (scheme, authority, path, query) = match.destructured
            scheme + scrubAuthority(authority) + scrubPath(path) + if (query.isEmpty()) "" else "?$GONE"
        }
        .replace(networkHost) { match ->
            val (prefix, host) = match.destructured
            prefix + if (isKnownHost(host)) host else GONE
        }
        .replace(email, GONE)
        .replace(hostName) { match -> if (isHostLike(match)) GONE else match.value }
        .replace(jwt, GONE)
        .replace(opaque) { match -> if (match.value.any(Char::isDigit) && match.value.any(Char::isLetter)) GONE else match.value }
        .replace(ntfyTopic, "freqdroid-$GONE")
        .replace(pair, GONE)
        .replace(ipv4, GONE)
        .replace(ipv6, GONE)
}

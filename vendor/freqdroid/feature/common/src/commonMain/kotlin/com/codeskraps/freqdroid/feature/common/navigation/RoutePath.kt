package com.codeskraps.freqdroid.feature.common.navigation

import com.codeskraps.freqdroid.feature.common.screens.trade.TradeMode

/**
 * The route as an address, for the web app's address bar (after `#`, `BrowserNavHistory` in
 * `:feature:bot`): `/`, `/pairs`, `/bot/3/chart?pair=BTC%2FUSDT`. [routeFromPath] reads it back.
 *
 * Unlike [AppRoute.page] it carries ids, a pair and a bot name, so it never goes to usage stats
 * (the hosted copy's Umami leaves the hash out, `webApp/hosted/umami.html`).
 */
val AppRoute.path: String
    get() = when (this) {
        AppRoute.Bots -> "/"
        AppRoute.Pairs -> "/pairs"
        AppRoute.Stats -> "/stats"
        AppRoute.Backtest -> "/backtest"
        is AppRoute.Bot -> "/bot/$botId"
        is AppRoute.Chart -> "/bot/$botId/chart" + query("pair" to pair.ifEmpty { null })
        is AppRoute.Trade -> "/trade" + query(
            "bot" to botId?.toString(),
            "pair" to pair,
            "trade" to tradeId?.toString(),
            "mode" to mode.takeIf { it != TradeMode.AUTO }?.name?.lowercase()
        )
        is AppRoute.TradeDetail -> "/bot/$botId/trade/$tradeId"
        is AppRoute.Logs -> "/bot/$botId/logs"
        is AppRoute.BotConfig -> "/bot/$botId/config"
        is AppRoute.BotSetup -> if (botId == null) "/bots/add" else "/bot/$botId/edit"
        is AppRoute.Notifications -> "/notifications" + query("bot" to botName)
        is AppRoute.PerformanceRow -> "/stats/performance" + query(
            "tab" to tab.name.lowercase(),
            "label" to label,
            "bot" to botId?.toString(),
            "period" to period.ifEmpty { null },
            "currency" to currency.ifEmpty { null }
        )
        is AppRoute.BacktestResult -> "/backtest/$serverId/result" + query("file" to file, "strategy" to strategy)
        is AppRoute.BacktestRow -> "/backtest/$serverId/performance" + query(
            "file" to file,
            "strategy" to strategy,
            "tab" to tab.name.lowercase(),
            "label" to label,
            "period" to period.ifEmpty { null },
            "currency" to currency.ifEmpty { null }
        )
        is AppRoute.BacktestTrade -> "/backtest/$serverId/trade/$tradeId" + query("file" to file, "strategy" to strategy)
        is AppRoute.BacktestChart -> "/backtest/$serverId/chart" + query(
            "file" to file, "strategy" to strategy, "pair" to pair, "trade" to tradeId?.toString()
        )
        is AppRoute.BacktestNew -> "/backtest/$serverId/new" + query("bot" to botId?.toString(), "from" to fromMs?.toString())
        is AppRoute.BacktestCandles -> "/backtest/$serverId/candles"
        is AppRoute.BacktestCompare -> "/backtest/compare" + query(
            "runs" to runs.joinToString(",") { "${it.serverId}:${encodeComponent(it.file)}:${encodeComponent(it.strategy)}" },
            "bot" to botId?.toString()
        )
        AppRoute.Settings -> "/settings"
        AppRoute.ManageBots -> "/settings/bots"
        AppRoute.NtfySettings -> "/settings/notifications"
        AppRoute.BotChannels -> "/settings/bot-channels"
        AppRoute.ColourSettings -> "/settings/colour"
    }

/** The route at [path] (as [AppRoute.path] writes it), or null when it names none. */
fun routeFromPath(path: String): AppRoute? {
    val (pathPart, queryPart) = path.substringBefore('?') to path.substringAfter('?', "")
    val params = queryPart.split('&').filter { it.isNotEmpty() }.associate {
        decodeComponent(it.substringBefore('=')) to decodeComponent(it.substringAfter('=', ""))
    }
    val parts = pathPart.split('/').filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> AppRoute.Bots
        parts.size == 1 -> when (parts[0]) {
            "pairs" -> AppRoute.Pairs
            "stats" -> AppRoute.Stats
            "backtest" -> AppRoute.Backtest
            "settings" -> AppRoute.Settings
            "notifications" -> AppRoute.Notifications(params["bot"])
            "trade" -> AppRoute.Trade(
                botId = params["bot"]?.toLongOrNull(),
                pair = params["pair"],
                tradeId = params["trade"]?.toIntOrNull(),
                mode = TradeMode.entries.firstOrNull { it.name.equals(params["mode"], ignoreCase = true) } ?: TradeMode.AUTO
            )
            else -> null
        }
        parts[0] == "bots" && parts.size == 2 && parts[1] == "add" -> AppRoute.BotSetup()
        parts[0] == "stats" && parts.size == 2 && parts[1] == "performance" -> {
            val tab = PerformanceTab.entries.firstOrNull { it.name.equals(params["tab"], ignoreCase = true) }
            val label = params["label"]
            if (tab == null || label.isNullOrEmpty()) null
            else AppRoute.PerformanceRow(tab, label, params["bot"]?.toLongOrNull(), params["period"].orEmpty(), params["currency"].orEmpty())
        }
        parts == listOf("backtest", "compare") -> {
            val runs = params["runs"].orEmpty().split(',').mapNotNull { run ->
                val of = run.split(':')
                val serverId = of[0].toLongOrNull()
                if (of.size != 3 || serverId == null || of[1].isEmpty() || of[2].isEmpty()) null
                else BacktestRef(serverId, decodeComponent(of[1]), decodeComponent(of[2]))
            }.distinct().take(MAX_COMPARED)
            if (runs.isEmpty()) null else AppRoute.BacktestCompare(runs, params["bot"]?.toLongOrNull())
        }
        parts[0] == "backtest" -> {
            val serverId = parts[1].toLongOrNull()
            if (serverId != null && parts.size == 3 && parts[2] == "new") {
                return AppRoute.BacktestNew(serverId, params["bot"]?.toLongOrNull(), params["from"]?.toLongOrNull())
            }
            if (serverId != null && parts.size == 3 && parts[2] == "candles") return AppRoute.BacktestCandles(serverId)
            val file = params["file"].orEmpty()
            val strategy = params["strategy"].orEmpty()
            if (serverId == null || file.isEmpty() || strategy.isEmpty()) return null
            when (parts.getOrNull(2)) {
                "result" -> AppRoute.BacktestResult(serverId, file, strategy).takeIf { parts.size == 3 }
                "trade" -> parts.getOrNull(3)?.toIntOrNull()?.let { AppRoute.BacktestTrade(serverId, file, strategy, it) }
                "chart" -> params["pair"]?.takeIf { it.isNotEmpty() && parts.size == 3 }
                    ?.let { AppRoute.BacktestChart(serverId, file, strategy, it, params["trade"]?.toIntOrNull()) }
                "performance" -> {
                    val tab = PerformanceTab.entries.firstOrNull { it.name.equals(params["tab"], ignoreCase = true) }
                    val label = params["label"]
                    if (tab == null || label.isNullOrEmpty()) null
                    else AppRoute.BacktestRow(serverId, file, strategy, tab, label, params["period"].orEmpty(), params["currency"].orEmpty())
                }
                else -> null
            }
        }
        parts[0] == "settings" && parts.size == 2 -> when (parts[1]) {
            "bots" -> AppRoute.ManageBots
            "notifications" -> AppRoute.NtfySettings
            "bot-channels" -> AppRoute.BotChannels
            "colour" -> AppRoute.ColourSettings
            else -> null
        }
        parts[0] == "bot" -> {
            val botId = parts.getOrNull(1)?.toLongOrNull() ?: return null
            when {
                parts.size == 2 -> AppRoute.Bot(botId)
                parts.size == 3 -> when (parts[2]) {
                    "chart" -> AppRoute.Chart(botId, params["pair"].orEmpty())
                    "logs" -> AppRoute.Logs(botId)
                    "config" -> AppRoute.BotConfig(botId)
                    "edit" -> AppRoute.BotSetup(botId)
                    else -> null
                }
                parts.size == 4 && parts[2] == "trade" -> parts[3].toIntOrNull()?.let { AppRoute.TradeDetail(botId, it) }
                else -> null
            }
        }
        else -> null
    }
}

/** The browser tab's title for the route, without the bot's name (see [titleWith]). */
val AppRoute.title: String get() = titleWith(botName = null)

/**
 * The browser tab's title for the route: what it shows, the bot's name when it's one bot's
 * ([botName], when known), then "FreqDroid": "Alpha · FreqDroid", "BTC/USDT · Alpha · FreqDroid".
 * Ids stay out; a pair is in it, as it's what a chart shows. The hosted copy's Umami never gets
 * it (`webApp/hosted/umami.html` sends "FreqDroid").
 */
fun AppRoute.titleWith(botName: String?): String {
    val what = when (this) {
        AppRoute.Bots -> null
        AppRoute.Pairs -> "Pairs"
        AppRoute.Stats -> "Stats"
        AppRoute.Backtest -> "Backtest"
        is AppRoute.Bot -> null
        is AppRoute.Chart -> pair.ifEmpty { "Chart" }
        is AppRoute.Trade -> "Trade"
        is AppRoute.TradeDetail -> "Trade"
        is AppRoute.Logs -> "Logs"
        is AppRoute.BotConfig -> "Config"
        is AppRoute.BotSetup -> if (botId == null) "Add bot" else "Edit bot"
        is AppRoute.Notifications -> "Notifications"
        is AppRoute.PerformanceRow -> label
        is AppRoute.BacktestResult -> strategy
        is AppRoute.BacktestRow -> "$label · $strategy"
        is AppRoute.BacktestTrade -> "Trade · $strategy"
        is AppRoute.BacktestChart -> "$pair · $strategy"
        is AppRoute.BacktestCompare -> "Compare backtests"
        is AppRoute.BacktestNew -> "New backtest"
        is AppRoute.BacktestCandles -> "Candles"
        AppRoute.Settings -> "Settings"
        AppRoute.ManageBots -> "Bots"
        AppRoute.NtfySettings -> "Notification server"
        AppRoute.BotChannels -> "Per-bot notifications"
        AppRoute.ColourSettings -> "Primary colour"
    }
    val bot = botName?.takeIf { it.isNotBlank() && titleBotId != null }
    val parts = when {
        this is AppRoute.Bot -> listOf(bot ?: "Bot")
        else -> listOfNotNull(what, bot)
    }
    return (parts + "FreqDroid").joinToString(" · ")
}

/** The bot a route is about, whose name goes in its title; null for the rest. */
val AppRoute.titleBotId: Long?
    get() = when (this) {
        is AppRoute.Bot -> botId
        is AppRoute.Chart -> botId
        is AppRoute.Trade -> botId
        is AppRoute.TradeDetail -> botId
        is AppRoute.Logs -> botId
        is AppRoute.BotConfig -> botId
        is AppRoute.BotSetup -> botId
        is AppRoute.PerformanceRow -> botId
        else -> null
    }

private fun query(vararg params: Pair<String, String?>): String {
    val present = params.filter { it.second != null }
    if (present.isEmpty()) return ""
    return present.joinToString("&", prefix = "?") { (k, v) -> "$k=${encodeComponent(v!!)}" }
}

/** Percent-encodes everything but letters, digits and `-._~` (as UTF-8). */
internal fun encodeComponent(value: String): String = buildString {
    for (byte in value.encodeToByteArray()) {
        val c = byte.toInt() and 0xFF
        val ch = c.toChar()
        if (ch in 'A'..'Z' || ch in 'a'..'z' || ch in '0'..'9' || ch in "-._~") append(ch)
        else {
            append('%')
            append(HEX[c shr 4])
            append(HEX[c and 0xF])
        }
    }
}

/** Reverses [encodeComponent]; a `+` is a space, and a broken escape is kept as it is. */
internal fun decodeComponent(value: String): String {
    val bytes = ArrayList<Byte>(value.length)
    var i = 0
    while (i < value.length) {
        val ch = value[i]
        val hex = if (ch == '%' && i + 2 <= value.lastIndex) value.substring(i + 1, i + 3).toIntOrNull(16) else null
        when {
            hex != null -> { bytes.add(hex.toByte()); i += 3 }
            ch == '+' -> { bytes.add(' '.code.toByte()); i++ }
            else -> { ch.toString().encodeToByteArray().forEach { bytes.add(it) }; i++ }
        }
    }
    return bytes.toByteArray().decodeToString()
}

/** How many backtests and bots [AppRoute.BacktestCompare] shows at most: more columns can't be read. */
const val MAX_COMPARED = 4

private const val HEX = "0123456789ABCDEF"

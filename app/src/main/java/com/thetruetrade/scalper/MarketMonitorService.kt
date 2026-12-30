package com.thetruetrade.scalper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import io.github.centrifugal.centrifuge.Client
import io.github.centrifugal.centrifuge.EventListener
import io.github.centrifugal.centrifuge.Options
import io.github.centrifugal.centrifuge.Subscription
import io.github.centrifugal.centrifuge.SubscriptionEventListener
import io.github.centrifugal.centrifuge.SubscriptionOptions
import org.json.JSONArray
import org.json.JSONObject

/**
 * Background safety monitor for an already-open DEMO position.
 * It never places exchange orders. Android may still stop this service due to OS limits.
 */
class MarketMonitorService : Service() {
    @Volatile private var running = false
    @Volatile private var manualCloseTargetKey: String? = null
    private var worker: Thread? = null
    @Volatile private var realtimeClient: Client? = null
    @Volatile private var realtimeSymbol: String = ""
    @Volatile private var realtimePrice: Double = 0.0
    @Volatile private var realtimePriceAt: Long = 0L
    private val candleLock = Any()
    private val realtimeCandles = mutableListOf<Candle>()

    override fun onCreate() {
        super.onCreate()
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "پایش معاملات دمو", NotificationManager.IMPORTANCE_LOW)
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_CLOSE_DEMO_POSITION) {
            val symbol = intent.getStringExtra(EXTRA_POSITION_SYMBOL).orEmpty()
            val openedAt = intent.getLongExtra(EXTRA_POSITION_OPENED_AT, 0L)
            manualCloseTargetKey = if (symbol.isNotBlank() && openedAt > 0L) "$symbol:$openedAt" else null
        }
        val notification: Notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("Trade Mohammad")
                .setContentText("پایش حد ضرر و حد سود موقعیت دمو فعال است")
                .setSmallIcon(android.R.drawable.ic_menu_info_details)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Trade Mohammad")
                .setContentText("پایش حد ضرر و حد سود موقعیت دمو فعال است")
                .setSmallIcon(android.R.drawable.ic_menu_info_details)
                .setOngoing(true)
                .build()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        if (worker?.isAlive != true) {
            running = true
            worker = Thread({ monitorLoop() }, "TradeMohammad-PositionMonitor").also { it.start() }
        }
        return START_STICKY
    }

    private fun monitorLoop() {
        val prefs = getSharedPreferences("trade_mohammad_v2", MODE_PRIVATE)
        val learner = AdaptiveLearningEngine(this)
        var missingPositionChecks = 0
        var lastMarketFetch = 0L
        var lastCandleFetch = 0L
        var latestMarkets = emptyList<Market>()
        var latestMarketFetch = 0L
        var latestCandles = emptyList<Candle>()
        var nextCandleFrom = 0L
        var historicalExitPrice: Double? = null
        var monitoredPositionKey = ""

        while (running && !Thread.currentThread().isInterrupted) {
            try {
                val raw = prefs.getString("open_position", null)
                if (raw.isNullOrBlank()) {
                    // Allow the Activity's preference write to land immediately after service start.
                    if (++missingPositionChecks > 10) {
                        stopSelf()
                        break
                    }
                    Thread.sleep(500L)
                    continue
                }
                missingPositionChecks = 0
                val parsedPosition = parsePosition(raw)
                if (parsedPosition == null) {
                    prefs.edit().remove("open_position").apply()
                    stopSelf()
                    break
                }
                val position = parsedPosition
                // Migrate older saved positions once so their opening timestamp stays stable
                // across service restarts and the historical-candle cursor does not keep resetting.
                val storedOpenedAt = try { JSONObject(raw).optLong("openedAtMillis", 0L) } catch (_: Exception) { 0L }
                if (storedOpenedAt <= 0L || !position.feePercentAtOpen.isFinite() || !position.slippagePercentAtOpen.isFinite()) {
                    try {
                        val migrated = JSONObject(raw)
                            .put("openedAtMillis", position.openedAtMillis)
                            .put("feePercentAtOpen", position.feePercentAtOpen.takeIf { it.isFinite() } ?: prefs.getFloat("fee_percent", 0.1f).toDouble().coerceIn(0.0, 1.0))
                            .put("slippagePercentAtOpen", position.slippagePercentAtOpen.takeIf { it.isFinite() } ?: prefs.getFloat("slippage_percent", 0.05f).toDouble().coerceIn(0.0, 0.5))
                        prefs.edit().putString("open_position", migrated.toString()).commit()
                    } catch (_: Exception) { }
                }
                val positionKey = position.symbol + ":" + position.openedAtMillis
                if (positionKey != monitoredPositionKey) {
                    monitoredPositionKey = positionKey
                    val openedSecond = position.openedAtMillis / 1000L
                    nextCandleFrom = ((openedSecond + 59L) / 60L) * 60L
                    historicalExitPrice = null
                    latestCandles = emptyList()
                    lastCandleFetch = 0L
                    // A manual close is bound to its exact position key; never transfer it to a new trade.
                }
                ensureRealtime(position.symbol)
                val now = System.currentTimeMillis()
                if (now - lastMarketFetch >= 15000L) {
                    val received = fetchMarkets()
                    if (received.isNotEmpty()) {
                        latestMarkets = received
                        latestMarketFetch = System.currentTimeMillis()
                    }
                    lastMarketFetch = now
                }
                if (nextCandleFrom == 0L) {
                    val openedSecond = position.openedAtMillis / 1000L
                    nextCandleFrom = ((openedSecond + 59L) / 60L) * 60L
                }
                if (now - lastCandleFetch >= 60000L) {
                    val nowSecond = now / 1000L
                    // Nobitex UDF returns at most 500 bars per request. Page from the
                    // first full minute after entry so long-running positions don't lose
                    // older stop/target touches when the latest 240 bars roll forward.
                    val pageEnd = minOf(nowSecond, nextCandleFrom + 499L * 60L)
                    if (pageEnd > nextCandleFrom) {
                        val page = fetchCandlesRange(position.symbol, "1", nextCandleFrom, pageEnd)
                        val completedPage = page.filter { it.time >= nextCandleFrom && it.time + 60L <= nowSecond }
                        if (historicalExitPrice == null) {
                            historicalExitPrice = resolveDemoExitPrice(position, null, false, completedPage)
                        }
                        if (completedPage.isNotEmpty()) {
                            latestCandles = mergeCandles(latestCandles, completedPage)
                            // Re-fetch the still-forming last bar on the next poll instead
                            // of advancing past it and permanently missing its final OHLC.
                            nextCandleFrom = nextCompletedCandleCursor(nextCandleFrom, completedPage)
                        }
                    }
                    lastCandleFetch = System.currentTimeMillis()
                }
                val wsCandles = synchronized(candleLock) { realtimeCandles.toList() }
                if (wsCandles.isNotEmpty()) latestCandles = mergeCandles(latestCandles, wsCandles)
                val wsFresh = realtimePriceAt > 0L && System.currentTimeMillis() - realtimePriceAt <= 20000L
                val restFresh = latestMarketFetch > 0L && System.currentTimeMillis() - latestMarketFetch <= 35000L
                if (wsFresh || restFresh) {
                    val live = if (wsFresh) realtimePrice else latestMarkets.firstOrNull { it.symbol == position.symbol }?.price
                    val completedCandles = latestCandles.filter { it.time + 60L <= System.currentTimeMillis() / 1000L }
                    val manualCloseForPosition = manualCloseTargetKey == positionKey
                    val exit = if (manualCloseForPosition) live?.takeIf { it.isFinite() && it > 0.0 }
                        else historicalExitPrice ?: resolveDemoExitPrice(position, live, wsFresh || restFresh, completedCandles)
                    if (exit != null) {
                        val quoteRate = quoteToUsdtRate(position.symbol, latestMarkets)
                        if (quoteRate > 0.0) {
                            val fee = position.feePercentAtOpen.takeIf { it.isFinite() && it in 0.0..1.0 }
                                ?: prefs.getFloat("fee_percent", 0.1f).toDouble().coerceIn(0.0, 1.0)
                            val slip = position.slippagePercentAtOpen.takeIf { it.isFinite() && it in 0.0..0.5 }
                                ?: prefs.getFloat("slippage_percent", 0.05f).toDouble().coerceIn(0.0, 0.5)
                            val settlement = calculateDemoSettlement(position, exit, fee, slip, quoteRate)
                            val balance = (prefs.getString("demo_balance", "1000.0")?.toDoubleOrNull() ?: 1000.0)
                                .takeIf { it.isFinite() && it >= 0.0 } ?: 1000.0
                            val net = settlement.netPnlUsdt.coerceAtLeast(-balance)
                            val closedAt = System.currentTimeMillis()
                            val history = try {
                                JSONArray(prefs.getString("trade_history", "[]") ?: "[]")
                            } catch (_: Exception) { JSONArray() }
                            history.put(JSONObject()
                                .put("symbol", position.symbol).put("side", position.side)
                                .put("entry", position.entry).put("exit", settlement.exitPrice)
                                .put("pnl", settlement.grossPnlUsdt).put("feeUsdt", settlement.feeUsdt).put("netPnlUsdt", net)
                                .put("closedAtMillis", closedAt)
                                .put("durationMillis", (closedAt - position.openedAtMillis).coerceAtLeast(0L)))
                            while (history.length() > 500) history.remove(0)
                            // Persist settlement and clear the position atomically in one preference edit.
                            prefs.edit()
                                .putString("demo_balance", (balance + net).toString())
                                .putString("trade_history", history.toString())
                                .remove("open_position")
                                .apply()
                            learner.recordOutcome(position.modelPrediction, net > 0.0)
                            if (position.features.isNotEmpty()) learner.learn(position.features, net > 0.0)
                            if (manualCloseForPosition) manualCloseTargetKey = null
                            sendBroadcast(Intent(ACTION_POSITION_CLOSED).setPackage(packageName))
                            stopSelf()
                            break
                        }
                    }
                }
                Thread.sleep(5000L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                break
            } catch (_: Exception) {
                try { Thread.sleep(5000L) } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    break
                }
            }
        }
    }

    private fun ensureRealtime(symbol: String) {
        if (realtimeSymbol == symbol && realtimeClient != null) return
        closeRealtime()
        realtimeSymbol = symbol
        realtimePrice = 0.0
        realtimePriceAt = 0L
        synchronized(candleLock) { realtimeCandles.clear() }
        try {
            val options = Options().apply { setName("Trade Mohammad Android") }
            val client = Client("wss://ws.nobitex.ir/connection/websocket", options, object : EventListener() {})
            val candleSub = client.newSubscription(
                "public:candle-$symbol-1", SubscriptionOptions(), object : SubscriptionEventListener() {
                    override fun onPublication(sub: Subscription, event: io.github.centrifugal.centrifuge.PublicationEvent) {
                        try {
                            val j = JSONObject(String(event.data, Charsets.UTF_8))
                            val candle = Candle(
                                j.getLong("t"), j.getDouble("o"), j.getDouble("h"),
                                j.getDouble("l"), j.getDouble("c"), j.optDouble("v", 0.0)
                            )
                            if (candle.time > 0L && candle.open.isFinite() && candle.high.isFinite() &&
                                candle.low.isFinite() && candle.close.isFinite() && candle.open > 0.0 &&
                                candle.high >= maxOf(candle.open, candle.close) &&
                                candle.low <= minOf(candle.open, candle.close)) {
                                synchronized(candleLock) {
                                    val index = realtimeCandles.indexOfFirst { it.time == candle.time }
                                    if (index >= 0) realtimeCandles[index] = candle else realtimeCandles.add(candle)
                                    realtimeCandles.sortBy { it.time }
                                    while (realtimeCandles.size > 240) realtimeCandles.removeAt(0)
                                }
                            }
                        } catch (_: Exception) { }
                    }
                }
            )
            val tickerSub = client.newSubscription(
                "public:market-stats-$symbol", SubscriptionOptions(), object : SubscriptionEventListener() {
                    override fun onPublication(sub: Subscription, event: io.github.centrifugal.centrifuge.PublicationEvent) {
                        try {
                            val j = JSONObject(String(event.data, Charsets.UTF_8))
                            val price = j.optString("latest").toDoubleOrNull()
                            if (price != null && price.isFinite() && price > 0.0) {
                                realtimePrice = price
                                realtimePriceAt = System.currentTimeMillis()
                            }
                        } catch (_: Exception) { }
                    }
                }
            )
            realtimeClient = client
            client.connect()
            candleSub.subscribe()
            tickerSub.subscribe()
        } catch (_: Exception) {
            closeRealtime()
        }
    }

    private fun closeRealtime() {
        val old = realtimeClient
        realtimeClient = null
        realtimeSymbol = ""
        if (old != null) try { old.close(1000L) } catch (_: Exception) { }
    }

    private fun parsePosition(raw: String): DemoPosition? = try {
        val j = JSONObject(raw)
        val a = j.optJSONArray("features") ?: JSONArray()
        val p = DemoPosition(
            j.getString("symbol"), j.getString("side"), j.getDouble("entry"),
            j.getDouble("stop"), j.getDouble("target"), j.getDouble("quantity"),
            (0 until a.length()).map { a.getDouble(it) },
            j.optLong("openedAtMillis", System.currentTimeMillis()),
            j.optDouble("modelPrediction", 0.5)
        )
        p.takeIf {
            it.symbol.isNotBlank() && (it.side == "LONG" || it.side == "SHORT") &&
                it.entry.isFinite() && it.stop.isFinite() && it.target.isFinite() &&
                it.quantity.isFinite() && it.entry > 0.0 && it.stop > 0.0 &&
                it.target > 0.0 && it.quantity > 0.0 && it.features.all { v -> v.isFinite() } &&
                (if (it.side == "LONG") it.stop < it.entry && it.target > it.entry
                 else it.stop > it.entry && it.target < it.entry)
        }
    } catch (_: Exception) { null }

    override fun onTimeout(startId: Int, fgsType: Int) {
        running = false
        closeRealtime()
        worker?.interrupt()
        stopSelf(startId)
    }

    override fun onDestroy() {
        running = false
        worker?.interrupt()
        worker = null
        closeRealtime()
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_POSITION_CLOSED = "com.thetruetrade.scalper.POSITION_CLOSED"
        const val ACTION_CLOSE_DEMO_POSITION = "com.thetruetrade.scalper.CLOSE_DEMO_POSITION"
        const val EXTRA_POSITION_SYMBOL = "position_symbol"
        const val EXTRA_POSITION_OPENED_AT = "position_opened_at"
        const val CHANNEL_ID = "trade_mohammad_monitor"
        const val NOTIFICATION_ID = 2401
    }
}

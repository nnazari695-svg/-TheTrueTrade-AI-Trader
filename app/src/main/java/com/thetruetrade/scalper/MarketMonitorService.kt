package com.thetruetrade.scalper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import org.json.JSONArray
import org.json.JSONObject

/**
 * Background safety monitor for an already-open DEMO position.
 * It never places exchange orders. Android may still stop this service due to OS limits.
 */
class MarketMonitorService : Service() {
    @Volatile private var running = false
    private var worker: Thread? = null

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
        var lastMarketFetch = 0L
        var lastCandleFetch = 0L
        var latestMarkets = emptyList<Market>()
        var latestMarketFetch = 0L
        var latestCandles = emptyList<Candle>()

        while (running && !Thread.currentThread().isInterrupted) {
            try {
                val raw = prefs.getString("open_position", null)
                if (raw.isNullOrBlank()) {
                    stopSelf()
                    break
                }
                val parsedPosition = parsePosition(raw)
                if (parsedPosition == null) {
                    prefs.edit().remove("open_position").apply()
                    stopSelf()
                    break
                }
                val position = parsedPosition
                val now = System.currentTimeMillis()
                if (now - lastMarketFetch >= 10000L) {
                    val received = fetchMarkets()
                    if (received.isNotEmpty()) {
                        latestMarkets = received
                        latestMarketFetch = System.currentTimeMillis()
                    }
                    lastMarketFetch = now
                }
                if (now - lastCandleFetch >= 15000L) {
                    val openedSecond = position.openedAtMillis / 1000L
                    val nowSecond = now / 1000L
                    val firstFullMinute = ((openedSecond + 59L) / 60L) * 60L
                    latestCandles = fetchCandles(position.symbol, "1")
                        .filter { it.time >= firstFullMinute && it.time + 60L <= nowSecond }
                    lastCandleFetch = System.currentTimeMillis()
                }
                if (latestMarketFetch > 0L && System.currentTimeMillis() - latestMarketFetch <= 30000L) {
                    val live = latestMarkets.firstOrNull { it.symbol == position.symbol }?.price
                    val exit = resolveDemoExitPrice(position, live, true, latestCandles)
                    if (exit != null) {
                        val quoteRate = quoteToUsdtRate(position.symbol, latestMarkets)
                        if (quoteRate > 0.0) {
                            val fee = prefs.getFloat("fee_percent", 0.1f).toDouble().coerceIn(0.0, 1.0)
                            val slip = prefs.getFloat("slippage_percent", 0.05f).toDouble().coerceIn(0.0, 0.5)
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
                                .put("pnl", settlement.grossPnlUsdt).put("feeUsdt", settlement.feeUsdt)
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
        worker?.interrupt()
        stopSelf(startId)
    }

    override fun onDestroy() {
        running = false
        worker?.interrupt()
        worker = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_POSITION_CLOSED = "com.thetruetrade.scalper.POSITION_CLOSED"
        const val CHANNEL_ID = "trade_mohammad_monitor"
        const val NOTIFICATION_ID = 2401
    }
}

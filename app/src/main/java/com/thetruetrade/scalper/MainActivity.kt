package com.thetruetrade.scalper

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

private val Bg = Color(0xFF090D16)
private val Panel = Color(0xFF141C2B)
private val Accent = Color(0xFF42D6B2)
private val Muted = Color(0xFF91A0B7)
private val Up = Color(0xFF37D69A)
private val Down = Color(0xFFFF647C)

data class Market(val symbol: String, val label: String, val price: String = "—", val change: String = "در انتظار داده")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TradeApp() }
    }
}

@Composable
fun TradeApp() {
    var selected by remember { mutableStateOf("BTCIRT") }
    var markets by remember { mutableStateOf(listOf(
        Market("BTCIRT", "بیت‌کوین / تومان"),
        Market("USDTIRT", "تتر / تومان"),
        Market("ETHIRT", "اتریوم / تومان"),
        Market("DOGEIRT", "دوج‌کوین / تومان")
    )) }
    var connection by remember { mutableStateOf("در حال دریافت داده بازار…") }
    var demoCount by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (isActive) {
            val updated = markets.map { market ->
                val result = withContext(Dispatchers.IO) { fetchOrderbook(market.symbol) }
                if (result != null) market.copy(price = "%,.0f".format(result), change = "قیمت لحظه‌ای") else market
            }
            markets = updated
            connection = if (updated.any { it.price != "—" }) "داده عمومی نوبیتکس دریافت شد" else "اتصال برقرار نشد؛ دوباره تلاش می‌کنیم"
            delay(15_000)
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        background = Bg, surface = Panel, primary = Accent, onBackground = Color.White,
        onSurface = Color.White
    )) {
        Column(
            Modifier.fillMaxSize().background(Bg).padding(18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Column {
                    Text("TheTrueTrade", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Bold)
                    Text("اسکالپر | نسخه آزمایشی", color = Muted, fontSize = 12.sp)
                }
                Surface(color = Color(0xFF173B36), shape = RoundedCornerShape(20.dp)) {
                    Text(" DEMO ", color = Accent, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), fontWeight = FontWeight.Bold)
                }
            }
            Spacer(Modifier.height(18.dp))
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("وضعیت بازار", color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(connection, color = if (connection.contains("دریافت شد")) Up else Color(0xFFFFC56B), fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(8.dp))
                    Text("به‌روزرسانی خودکار هر ۱۵ ثانیه", color = Muted, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("بازارهای منتخب", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(8.dp))
            LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp), modifier = Modifier.weight(1f)) {
                items(markets.size) { index ->
                    val market = markets[index]
                    Card(
                        onClick = { selected = market.symbol },
                        colors = CardDefaults.cardColors(containerColor = if (selected == market.symbol) Color(0xFF1B3040) else Panel),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(market.label, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text(market.symbol, color = Muted, fontSize = 11.sp)
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(market.price, color = Accent, fontWeight = FontWeight.Bold)
                                Text(market.change, color = Muted, fontSize = 10.sp)
                            }
                        }
                    }
                }
            }
            Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(16.dp)) {
                    Text("موتور سیگنال", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                    Spacer(Modifier.height(5.dp))
                    Text("در حال حاضر فقط قیمت عمومی بازار نمایش داده می‌شود.", color = Muted, fontSize = 12.sp)
                    Text("سیگنال و معامله آزمایشی تا تکمیل دریافت کندل و آزمون استراتژی غیرفعال است.", color = Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(onClick = { demoCount = 0 }, modifier = Modifier.fillMaxWidth()) {
                        Text("شروع شمارش معاملات دمو: $demoCount / 20")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text("بدون اتصال به حساب و بدون ثبت سفارش واقعی", color = Muted, fontSize = 10.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

private fun fetchOrderbook(symbol: String): Double? {
    return try {
        val connection = (URL("https://api.nobitex.ir/v2/orderbook/$symbol").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 7000
            readTimeout = 7000
            setRequestProperty("User-Agent", "TheTrueTrade-Android")
        }
        val text = connection.inputStream.bufferedReader().use { it.readText() }
        connection.disconnect()
        val json = JSONObject(text)
        val bids = json.optJSONArray("bids")
        val asks = json.optJSONArray("asks")
        if (bids == null || asks == null || bids.length() == 0 || asks.length() == 0) null
        else {
            val bid = bids.getJSONArray(0).optString(0).toDoubleOrNull()
            val ask = asks.getJSONArray(0).optString(0).toDoubleOrNull()
            if (bid != null && ask != null) (bid + ask) / 2.0 else null
        }
    } catch (_: Exception) { null }
}

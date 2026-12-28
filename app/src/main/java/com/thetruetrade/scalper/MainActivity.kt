package com.thetruetrade.scalper

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private val Bg = Color(0xFF090A0D)
private val Panel = Color(0xFF17191F)
private val Gold = Color(0xFFE2B95E)
private val Muted = Color(0xFF9A9DA7)
private val Green = Color(0xFF36C98F)
private val Red = Color(0xFFEF6475)

data class Market(val symbol: String, val label: String, val price: Double, val change: Double, val volume: Double)
data class Candle(val time: Long, val open: Double, val high: Double, val low: Double, val close: Double, val volume: Double)
data class Signal(val side: String, val score: Int, val entry: Double, val stop: Double, val target: Double, val reason: String)
data class DemoPosition(val symbol: String, val side: String, val entry: Double, val stop: Double, val target: Double, val amount: Double)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { TradeMohammadApp() }
    }
}

@Composable
fun TradeMohammadApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("trade_mohammad", Context.MODE_PRIVATE) }
    var owner by remember { mutableStateOf(prefs.getString("owner", "") ?: "") }
    var nameInput by remember { mutableStateOf("") }
    var askName by remember { mutableStateOf(owner.isBlank()) }
    var markets by remember { mutableStateOf(emptyList<Market>()) }
    var selected by remember { mutableStateOf("BTCIRT") }
    var candles by remember { mutableStateOf(emptyList<Candle>()) }
    var signal by remember { mutableStateOf<Signal?>(null) }
    var connection by remember { mutableStateOf("در حال اتصال به نوبیتکس…") }
    var tab by remember { mutableIntStateOf(0) }
    var timeframe by remember { mutableStateOf("15") }
    var autoDemo by remember { mutableStateOf(false) }
    var position by remember { mutableStateOf<DemoPosition?>(null) }
    var balance by remember { mutableDoubleStateOf(1000.0) }
    var totalTrades by remember { mutableIntStateOf(0) }
    var wins by remember { mutableIntStateOf(0) }
    var riskPercent by remember { mutableFloatStateOf(1f) }
    var voiceEnabled by remember { mutableStateOf(true) }
    var speechRate by remember { mutableFloatStateOf(1f) }
    val ttsState = remember { mutableStateOf<TextToSpeech?>(null) }

    DisposableEffect(context) {
        val engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsState.value?.language = Locale("fa", "IR")
                ttsState.value?.setSpeechRate(speechRate)
            }
        }
        ttsState.value = engine
        onDispose { engine.stop(); engine.shutdown(); ttsState.value = null }
    }

    fun speak(message: String) {
        if (voiceEnabled) {
            ttsState.value?.setSpeechRate(speechRate)
            ttsState.value?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "trade_notice")
        }
    }

    val speechResult = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val phrase = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.lowercase(Locale.ROOT) ?: ""
        when {
            phrase.contains("توقف") || phrase.contains("stop") -> { autoDemo = false; speak("حالت معامله خودکار متوقف شد.") }
            phrase.contains("خودکار") || phrase.contains("auto") -> { autoDemo = true; speak("معامله آزمایشی خودکار فعال شد.") }
            phrase.contains("سیگنال") || phrase.contains("signal") -> { autoDemo = false; tab = 2; speak("حالت فقط سیگنال فعال شد.") }
            phrase.contains("بازار") || phrase.contains("market") -> { tab = 1; speak("فهرست بازارها را باز کردم.") }
            phrase.contains("گزارش") || phrase.contains("report") -> { tab = 3; speak("گزارش معاملات را باز کردم.") }
            else -> speak("فرمان را متوجه نشدم. بگو حالت خودکار، فقط سیگنال، توقف یا گزارش.")
        }
    }
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "fa-IR")
                putExtra(RecognizerIntent.EXTRA_PROMPT, "فرمانت را بگو")
            }
            speechResult.launch(intent)
        } else speak("برای فرمان صوتی باید اجازه میکروفون را فعال کنی.")
    }

    LaunchedEffect(owner) {
        if (owner.isNotBlank()) {
            delay(700)
            speak("سلام " + owner + " جان! خوش اومدی. آماده‌ای بازار رو با هم بررسی کنیم؟")
        }
    }

    LaunchedEffect(Unit) {
        while (isActive) {
            val result = withContext(Dispatchers.IO) { fetchMarkets() }
            if (result.isNotEmpty()) {
                markets = result
                if (result.none { it.symbol == selected }) selected = result.first().symbol
                connection = "اتصال برقرار است؛ " + result.size + " بازار دریافت شد"
            } else connection = "دریافت بازار ناموفق بود؛ تلاش مجدد"
            delay(30_000)
        }
    }

    LaunchedEffect(selected) {
        while (isActive) {
            val data = withContext(Dispatchers.IO) {
                val one = async { fetchCandles(selected, "1") }
                val five = async { fetchCandles(selected, "5") }
                val fifteen = async { fetchCandles(selected, "15") }
                Triple(one.await(), five.await(), fifteen.await())
            }
            candles = when (timeframe) { "1" -> data.first; "5" -> data.second; else -> data.third }
            signal = analyze(data.first, data.second, data.third)
            val live = markets.firstOrNull { it.symbol == selected }?.price ?: candles.lastOrNull()?.close ?: 0.0
            val current = position
            if (current != null && live > 0) {
                val hitStop = if (current.side == "LONG") live <= current.stop else live >= current.stop
                val hitTarget = if (current.side == "LONG") live >= current.target else live <= current.target
                if (hitStop || hitTarget) {
                    val pnl = if (current.side == "LONG") (live - current.entry) / current.entry else (current.entry - live) / current.entry
                    balance += current.amount * pnl
                    totalTrades += 1
                    if (pnl > 0) wins += 1
                    position = null
                    speak(if (hitTarget) "معامله دمو به حد سود رسید و بسته شد." else "حد ضرر فعال شد و معامله دمو بسته شد.")
                }
            }
            val fresh = signal
            if (autoDemo && position == null && fresh != null && fresh.side != "WAIT" && fresh.score >= 72) {
                val riskCash = balance * (riskPercent.toDouble() / 100.0)
                val size = riskCash * fresh.entry / max(abs(fresh.entry - fresh.stop), 0.0000001)
                position = DemoPosition(selected, fresh.side, fresh.entry, fresh.stop, fresh.target, min(size, balance * 3.0))
                speak("فرصت مناسب پیدا شد. معامله دمو " + (if (fresh.side == "LONG") "لانگ" else "شورت") + " باز شد.")
            }
            delay(25_000)
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(background = Bg, surface = Panel, primary = Gold, secondary = Gold, onBackground = Color.White, onSurface = Color.White)) {
        Column(Modifier.fillMaxSize().background(Bg)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column {
                    Text("TRADE MOHAMMAD", color = Gold, fontSize = 21.sp, fontWeight = FontWeight.Black)
                    Text("AI MARKET TERMINAL  •  NOBITEX", color = Muted, fontSize = 9.sp)
                }
                Surface(color = Color(0xFF2C2414), shape = RoundedCornerShape(20.dp)) {
                    Text("DEMO", color = Gold, modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp), fontWeight = FontWeight.Bold)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Text(connection, color = if (connection.contains("برقرار")) Green else Gold, fontSize = 11.sp)
                TextButton(onClick = { micPermission.launch(Manifest.permission.RECORD_AUDIO) }) { Text("🎙 فرمان صوتی", color = Gold, fontSize = 11.sp) }
            }
            when (tab) {
                0 -> Dashboard(markets, selected, { selected = it }, candles, timeframe, { timeframe = it }, signal, position, balance, totalTrades, wins, autoDemo, { autoDemo = it }, { s ->
                    if (s != null && s.side != "WAIT" && position == null) {
                        position = DemoPosition(selected, s.side, s.entry, s.stop, s.target, balance * 0.25)
                        speak("معامله دمو با دستور شما باز شد.")
                    }
                })
                1 -> MarketsPage(markets, selected, { selected = it })
                2 -> SignalPage(selected, signal, candles, timeframe, { timeframe = it }, { speak(it) })
                3 -> ReportsPage(balance, totalTrades, wins, position)
                else -> SettingsPage(owner, riskPercent, { riskPercent = it }, autoDemo, { autoDemo = it }, voiceEnabled, { voiceEnabled = it }, speechRate, { speechRate = it }, { speak(it) })
            }
            NavigationBar(containerColor = Color(0xFF111318), contentColor = Gold) {
                val labels = listOf("خانه", "بازار", "تحلیل", "گزارش", "تنظیمات")
                val icons = listOf("⌂", "◈", "⌁", "▤", "⚙")
                labels.forEachIndexed { index, label ->
                    NavigationBarItem(selected = tab == index, onClick = { tab = index }, icon = { Text(icons[index], color = if (tab == index) Gold else Muted, fontSize = 18.sp) }, label = { Text(label, fontSize = 10.sp) }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Gold, selectedTextColor = Gold, indicatorColor = Color(0xFF302617), unselectedTextColor = Muted))
                }
            }
        }
    }

    if (askName) {
        AlertDialog(
            onDismissRequest = { },
            containerColor = Panel,
            title = { Text("به Trade Mohammad خوش اومدی", color = Gold) },
            text = {
                Column {
                    Text("دوست داری دستیار با چه اسمی صدات کنه؟", color = Color.White)
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(value = nameInput, onValueChange = { nameInput = it }, label = { Text("نام دلخواه") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val clean = nameInput.trim()
                    if (clean.isNotBlank()) {
                        owner = clean
                        prefs.edit().putString("owner", clean).apply()
                        askName = false
                    }
                }) { Text("ذخیره", color = Gold) }
            }
        )
    }
}

@Composable
private fun Dashboard(
    markets: List<Market>, selected: String, onSelect: (String) -> Unit, candles: List<Candle>,
    timeframe: String, onTimeframe: (String) -> Unit, signal: Signal?, position: DemoPosition?,
    balance: Double, trades: Int, wins: Int, autoDemo: Boolean, onAuto: (Boolean) -> Unit,
    onOpenSignal: (Signal?) -> Unit
) {
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp).padding(bottom = 4.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricCard("موجودی دمو", String.format(Locale.US, "%.2f USDT", balance), Modifier.weight(1f))
            MetricCard("معاملات بسته", trades.toString(), Modifier.weight(1f))
            MetricCard("درصد برد", if (trades == 0) "—" else String.format(Locale.US, "%.0f%%", wins * 100.0 / trades), Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
            Text("نمودار بازار", color = Color.White, fontWeight = FontWeight.Bold)
            Text(selected, color = Gold, fontWeight = FontWeight.Bold)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(vertical = 7.dp)) {
            listOf("1", "5", "15").forEach { tf ->
                FilterChip(selected = timeframe == tf, onClick = { onTimeframe(tf) }, label = { Text(tf + "m") }, colors = FilterChipDefaults.filterChipColors(selectedContainerColor = Color(0xFF3A2D17), selectedLabelColor = Gold))
            }
        }
        CandleChart(candles.takeLast(55), Modifier.fillMaxWidth().height(170.dp))
        Spacer(Modifier.height(9.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().padding(13.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("تحلیل چندتایم‌فریمی", color = Color.White, fontWeight = FontWeight.Bold)
                    SignalBadge(signal?.side ?: "در انتظار")
                }
                Spacer(Modifier.height(7.dp))
                Text(signal?.reason ?: "در انتظار دریافت کندل‌های کافی از نوبیتکس…", color = Muted, fontSize = 11.sp)
                if (signal != null && signal.side != "WAIT") {
                    Text("امتیاز: " + signal.score + "/100", color = Gold, fontWeight = FontWeight.Bold)
                    Text("ورود: " + formatPrice(signal.entry) + "   حدضرر: " + formatPrice(signal.stop), color = Color.White, fontSize = 11.sp)
                    Text("حدسود: " + formatPrice(signal.target), color = Green, fontSize = 11.sp)
                    OutlinedButton(onClick = { onOpenSignal(signal) }, modifier = Modifier.fillMaxWidth()) { Text("باز کردن معامله دمو با دستور من", color = Gold) }
                }
            }
        }
        Spacer(Modifier.height(9.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.padding(13.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("معامله خودکار دمو", color = Color.White, fontWeight = FontWeight.Bold)
                        Text("فقط با داده واقعی؛ بدون سفارش واقعی", color = Muted, fontSize = 10.sp)
                    }
                    Switch(checked = autoDemo, onCheckedChange = onAuto, colors = SwitchDefaults.colors(checkedThumbColor = Gold, checkedTrackColor = Color(0xFF65502A)))
                }
                Text(if (position == null) "موقعیت بازی فعال نیست" else "موقعیت باز: " + position.symbol + " / " + position.side, color = if (position == null) Muted else Gold, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun MetricCard(title: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier, colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(13.dp)) {
        Column(Modifier.padding(10.dp)) {
            Text(title, color = Muted, fontSize = 9.sp)
            Text(value, color = Gold, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun MarketsPage(markets: List<Market>, selected: String, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        Text("تمام بازارهای قابل دریافت", color = Gold, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.padding(vertical = 10.dp))
        LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp)) {
            items(markets, key = { it.symbol }) { market ->
                Card(modifier = Modifier.fillMaxWidth().clickable { onSelect(market.symbol) }, colors = CardDefaults.cardColors(containerColor = if (market.symbol == selected) Color(0xFF302617) else Panel), shape = RoundedCornerShape(12.dp)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Column {
                            Text(market.symbol, color = Color.White, fontWeight = FontWeight.Bold)
                            Text(market.label, color = Muted, fontSize = 10.sp)
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(formatPrice(market.price), color = Gold, fontWeight = FontWeight.Bold)
                            Text(String.format(Locale.US, "%+.2f%%", market.change), color = if (market.change >= 0) Green else Red, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SignalPage(symbol: String, signal: Signal?, candles: List<Candle>, timeframe: String, onTimeframe: (String) -> Unit, speak: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(14.dp)) {
        Text("تحلیل هوشمند بازار", color = Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text(symbol + " • داده‌های کندلی زنده نوبیتکس", color = Muted, fontSize = 11.sp)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("1", "5", "15").forEach { tf -> FilterChip(selected = timeframe == tf, onClick = { onTimeframe(tf) }, label = { Text(tf + " دقیقه") }) }
        }
        CandleChart(candles.takeLast(70), Modifier.fillMaxWidth().height(210.dp))
        Spacer(Modifier.height(12.dp))
        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(15.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("نتیجه تحلیل", color = Color.White, fontWeight = FontWeight.Bold)
                    SignalBadge(signal?.side ?: "در انتظار")
                }
                Text(signal?.reason ?: "هنوز داده کافی برای تحلیل دریافت نشده است.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                if (signal != null && signal.side != "WAIT") {
                    Text("امتیاز تحلیلی: " + signal.score + "/100", color = Gold)
                    Text("ورود " + formatPrice(signal.entry), color = Color.White)
                    Text("حد ضرر " + formatPrice(signal.stop), color = Red)
                    Text("حد سود " + formatPrice(signal.target), color = Green)
                }
                TextButton(onClick = { speak(signal?.reason ?: "هنوز داده کافی برای تحلیل ندارم.") }) { Text("خواندن نتیجه با صدا", color = Gold) }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("این نسخه از قواعد تکنیکال استفاده می‌کند؛ مدل یادگیری ماشین اختصاصی هنوز آموزش ندیده است.", color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun ReportsPage(balance: Double, trades: Int, wins: Int, position: DemoPosition?) {
    Column(Modifier.fillMaxSize().padding(15.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("گزارش معاملات دمو", color = Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        MetricCard("موجودی فعلی", String.format(Locale.US, "%.2f USDT", balance), Modifier.fillMaxWidth())
        MetricCard("معاملات بسته‌شده", trades.toString(), Modifier.fillMaxWidth())
        MetricCard("معاملات موفق", wins.toString(), Modifier.fillMaxWidth())
        MetricCard("نرخ برد", if (trades == 0) "هنوز داده‌ای نیست" else String.format(Locale.US, "%.1f%%", wins * 100.0 / trades), Modifier.fillMaxWidth())
        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(14.dp)) {
                Text("وضعیت فعلی", color = Gold, fontWeight = FontWeight.Bold)
                Text(if (position == null) "معامله بازی وجود ندارد" else position.symbol + " / " + position.side + " • ورود " + formatPrice(position.entry), color = Color.White)
            }
        }
        Text("آمار این نسخه در حافظه اجرای فعلی نگهداری می‌شود؛ تاریخچه پایدار و بک‌تست کامل در مراحل بعدی اضافه می‌شود.", color = Muted, fontSize = 10.sp)
    }
}

@Composable
private fun SettingsPage(owner: String, risk: Float, onRisk: (Float) -> Unit, auto: Boolean, onAuto: (Boolean) -> Unit, voice: Boolean, onVoice: (Boolean) -> Unit, rate: Float, onRate: (Float) -> Unit, speak: (String) -> Unit) {
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("تنظیمات", color = Gold, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Text("صاحب برنامه: " + owner, color = Color.White)
        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(14.dp)) {
                Text("ریسک هر معامله دمو: " + String.format(Locale.US, "%.1f%%", risk), color = Gold)
                Slider(value = risk, onValueChange = onRisk, valueRange = 0.25f..3f)
                Text("حالت معامله خودکار دمو", color = Color.White)
                Switch(checked = auto, onCheckedChange = onAuto)
            }
        }
        Card(colors = CardDefaults.cardColors(containerColor = Panel)) {
            Column(Modifier.padding(14.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("اعلان صوتی", color = Color.White)
                    Switch(checked = voice, onCheckedChange = onVoice)
                }
                Text("سرعت صدا: " + String.format(Locale.US, "%.1f", rate), color = Gold)
                Slider(value = rate, onValueChange = onRate, valueRange = 0.7f..1.3f)
                TextButton(onClick = { speak("سلام " + owner + " جان! من دستیار معاملاتی تو هستم.") }) { Text("آزمایش صدا", color = Gold) }
            }
        }
        Text("تمام معاملات این نسخه آزمایشی هستند و سفارش واقعی به نوبیتکس ارسال نمی‌شود.", color = Muted, fontSize = 11.sp)
    }
}

@Composable
private fun SignalBadge(side: String) {
    val color = when (side) { "LONG" -> Green; "SHORT" -> Red; else -> Gold }
    Surface(color = color.copy(alpha = 0.16f), shape = RoundedCornerShape(20.dp)) {
        Text(side, color = color, modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), fontSize = 10.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun CandleChart(data: List<Candle>, modifier: Modifier = Modifier) {
    Canvas(modifier.background(Color(0xFF101217), RoundedCornerShape(12.dp)).padding(8.dp)) {
        if (data.isEmpty()) return@Canvas
        val minPrice = data.minOf { it.low }
        val maxPrice = data.maxOf { it.high }
        val range = max(maxPrice - minPrice, maxPrice * 0.0001)
        val slot = size.width / data.size
        data.forEachIndexed { index, candle ->
            val x = slot * index + slot / 2f
            val yHigh = size.height - ((candle.high - minPrice) / range * size.height).toFloat()
            val yLow = size.height - ((candle.low - minPrice) / range * size.height).toFloat()
            val yOpen = size.height - ((candle.open - minPrice) / range * size.height).toFloat()
            val yClose = size.height - ((candle.close - minPrice) / range * size.height).toFloat()
            val color = if (candle.close >= candle.open) Green else Red
            drawLine(color, Offset(x, yHigh), Offset(x, yLow), strokeWidth = 1.5f)
            val top = min(yOpen, yClose)
            val bottom = max(yOpen, yClose)
            drawLine(color, Offset(x, top), Offset(x, max(top + 2f, bottom)), strokeWidth = max(2f, slot * 0.58f))
        }
    }
}

private fun fetchMarkets(): List<Market> {
    return try {
        val root = JSONObject(httpGet("https://apiv2.nobitex.ir/market/stats"))
        val stats = root.optJSONObject("stats") ?: return emptyList()
        val result = mutableListOf<Market>()
        val keys = stats.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val item = stats.optJSONObject(key) ?: continue
            if (key == "global" || item.optBoolean("isClosed", false)) continue
            val parts = key.split("-")
            if (parts.size != 2) continue
            val symbol = (parts[0] + if (parts[1] == "rls") "IRT" else parts[1]).uppercase(Locale.ROOT)
            val price = item.optString("latest").toDoubleOrNull() ?: item.optString("mark").toDoubleOrNull() ?: continue
            val change = item.optString("dayChange").toDoubleOrNull() ?: 0.0
            val volume = item.optString("volumeDst").toDoubleOrNull() ?: 0.0
            result.add(Market(symbol, key.uppercase(Locale.ROOT), price, change, volume))
        }
        result.sortedByDescending { it.volume }
    } catch (_: Exception) { emptyList() }
}

private fun fetchCandles(symbol: String, resolution: String): List<Candle> {
    return try {
        val to = System.currentTimeMillis() / 1000
        val address = "https://apiv2.nobitex.ir/market/udf/history?symbol=" + symbol + "&resolution=" + resolution + "&countback=120&to=" + to
        val json = JSONObject(httpGet(address))
        if (json.optString("s") != "ok") return emptyList()
        val times = json.optJSONArray("t") ?: return emptyList()
        val opens = json.optJSONArray("o") ?: return emptyList()
        val highs = json.optJSONArray("h") ?: return emptyList()
        val lows = json.optJSONArray("l") ?: return emptyList()
        val closes = json.optJSONArray("c") ?: return emptyList()
        val volumes = json.optJSONArray("v")
        val out = mutableListOf<Candle>()
        val count = min(times.length(), min(opens.length(), min(highs.length(), min(lows.length(), closes.length()))))
        for (i in 0 until count) out.add(Candle(times.optLong(i), opens.optDouble(i), highs.optDouble(i), lows.optDouble(i), closes.optDouble(i), volumes?.optDouble(i) ?: 0.0))
        out
    } catch (_: Exception) { emptyList() }
}

private fun httpGet(address: String): String {
    val connection = (URL(address).openConnection() as HttpURLConnection).apply {
        requestMethod = "GET"
        connectTimeout = 9000
        readTimeout = 9000
        setRequestProperty("Accept", "application/json")
        setRequestProperty("User-Agent", "TradeMohammad-Android")
    }
    try {
        if (connection.responseCode !in 200..299) throw IllegalStateException("HTTP " + connection.responseCode)
        return connection.inputStream.bufferedReader().use { it.readText() }
    } finally { connection.disconnect() }
}

private fun analyze(one: List<Candle>, five: List<Candle>, fifteen: List<Candle>): Signal? {
    if (one.size < 30 || five.size < 30 || fifteen.size < 30) return null
    val directions = listOf(one, five, fifteen).map { list ->
        val closes = list.map { it.close }
        val fast = ema(closes, 9)
        val slow = ema(closes, 21)
        when { closes.last() > fast && fast > slow -> 1; closes.last() < fast && fast < slow -> -1; else -> 0 }
    }
    val rsiValue = rsi(one.map { it.close })
    val last = one.last()
    val previous = one[one.lastIndex - 1]
    val engulfBull = last.close > last.open && previous.close < previous.open && last.close >= previous.open && last.open <= previous.close
    val engulfBear = last.close < last.open && previous.close > previous.open && last.close <= previous.open && last.open >= previous.close
    val doji = abs(last.close - last.open) / max(last.high - last.low, 0.0000001) < 0.12
    val bullCount = directions.count { it > 0 }
    val bearCount = directions.count { it < 0 }
    val side = when { bullCount >= 2 && rsiValue in 48.0..69.0 -> "LONG"; bearCount >= 2 && rsiValue in 31.0..52.0 -> "SHORT"; else -> "WAIT" }
    val candleNote = when { engulfBull -> "پوشای صعودی"; engulfBear -> "پوشای نزولی"; doji -> "دوجی؛ تردید بازار"; else -> "بدون الگوی پوشای مشخص" }
    val score = when (side) {
        "LONG" -> 55 + bullCount * 10 + if (engulfBull) 8 else 0
        "SHORT" -> 55 + bearCount * 10 + if (engulfBear) 8 else 0
        else -> 40 + max(bullCount, bearCount) * 5
    }.coerceIn(0, 95)
    val entry = last.close
    val atr = one.takeLast(14).map { it.high - it.low }.average().coerceAtLeast(entry * 0.001)
    val distance = atr * 1.5
    val stop = if (side == "SHORT") entry + distance else entry - distance
    val target = if (side == "SHORT") entry - distance * 2.0 else entry + distance * 2.0
    val reason = "تأیید روند ۱/۵/۱۵ دقیقه: " + directions.joinToString("/") + " • RSI " + String.format(Locale.US, "%.1f", rsiValue) + " • " + candleNote
    return Signal(side, score, entry, stop, target, reason)
}

private fun ema(values: List<Double>, period: Int): Double {
    val multiplier = 2.0 / (period + 1.0)
    var result = values.take(period).average()
    values.drop(period).forEach { result = (it - result) * multiplier + result }
    return result
}

private fun rsi(values: List<Double>): Double {
    val changes = values.zipWithNext { a, b -> b - a }.takeLast(14)
    val gains = changes.filter { it > 0 }.sum() / 14.0
    val losses = -changes.filter { it < 0 }.sum() / 14.0
    if (losses == 0.0) return 100.0
    val rs = gains / losses
    return 100.0 - (100.0 / (1.0 + rs))
}

private fun formatPrice(value: Double): String = String.format(Locale.US, "%,.0f", value)

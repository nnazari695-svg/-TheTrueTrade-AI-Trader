package com.thetruetrade.scalper

import android.content.Context
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.IntentFilter
import android.os.Bundle
import android.webkit.WebView
import android.webkit.WebViewClient
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private val Bg = Color(0xFF0B0E11)
private val Panel = Color(0xFF131820)
private val Panel2 = Color(0xFF1B222D)
private val Gold = Color(0xFFF0B90B)
private val Muted = Color(0xFF8994A3)
private val Green = Color(0xFF0ECB81)
private val Red = Color(0xFFF6465D)
private val White = Color(0xFFE6E9EF)

data class Market(val symbol:String,val label:String,val price:Double,val change:Double,val volume:Double)
data class Candle(val time:Long,val open:Double,val high:Double,val low:Double,val close:Double,val volume:Double)
data class Signal(val side:String,val score:Int,val entry:Double,val stop:Double,val target:Double,val reason:String,val candleTime:Long=0L)
data class ScanPick(val symbol:String,val price:Double,val change:Double,val signal:Signal,val candleTime:Long,val features:List<Double>,val modelPrediction:Double=0.5)
data class DemoPosition(val symbol:String,val side:String,val entry:Double,val stop:Double,val target:Double,val quantity:Double,val features:List<Double> = emptyList(),val openedAtMillis:Long = System.currentTimeMillis(),val modelPrediction:Double=0.5,val feePercentAtOpen:Double=0.1,val slippagePercentAtOpen:Double=0.05)
data class ClosedTrade(val symbol:String,val side:String,val entry:Double,val exit:Double,val pnl:Double,val closedAtMillis:Long = System.currentTimeMillis(),val durationMillis:Long = 0L,val feeUsdt:Double = 0.0,val netPnlUsdt:Double=0.0)

class MainActivity:ComponentActivity(){
    override fun onCreate(savedInstanceState:Bundle?){super.onCreate(savedInstanceState);setContent{TradeMohammadApp()}}
}

@Composable
private fun TradeMohammadApp(){
    val context= LocalContext.current
    val prefs= remember{context.getSharedPreferences("trade_mohammad_v2",Context.MODE_PRIVATE)}
    val learner=remember{AdaptiveLearningEngine(context)}
    var learningFeatures by remember{mutableStateOf(emptyList<Double>())}
    var aiProbability by remember{mutableDoubleStateOf(0.5)}
    var owner by remember{mutableStateOf(prefs.getString("owner","")?:"")}
    var nameDraft by remember{mutableStateOf("")}
    var askName by remember{mutableStateOf(owner.isBlank())}
    var markets by remember{mutableStateOf(emptyList<Market>())}
    var scanResults by remember{mutableStateOf(emptyList<ScanPick>())}
    var scanUpdatedAtMillis by remember{mutableLongStateOf(0L)}
    var marketUpdatedAtMillis by remember{mutableLongStateOf(0L)}
    var freshnessClock by remember{mutableLongStateOf(System.currentTimeMillis())}
    var selected by remember{mutableStateOf("BTCIRT")}
    var timeframe by remember{mutableStateOf("15")}
    var candles by remember{mutableStateOf(emptyList<Candle>())}
    var signal by remember{mutableStateOf<Signal?>(null)}
    var connection by remember{mutableStateOf("اتصال به بازار…")}
    var tab by remember{mutableIntStateOf(0)}
    var autoDemo by remember{mutableStateOf(prefs.getBoolean("auto_demo",false))}
    var risk by remember{mutableFloatStateOf(prefs.getFloat("risk",1f).let{if(it.isFinite())it.coerceIn(0.25f,3f) else 1f})}
    var balance by remember{mutableDoubleStateOf((prefs.getString("demo_balance","1000.0")?.toDoubleOrNull()?:1000.0).let{if(it.isFinite()&&it>=0.0)it else 1000.0})}
    var position by remember{mutableStateOf(loadPosition(prefs.getString("open_position",null)))}
    var history by remember{mutableStateOf(loadHistory(prefs.getString("trade_history",null)))}
    var lastAutoSignalKey by remember{mutableStateOf(prefs.getString("last_auto_signal_key","")?:"")}
    var voiceOn by remember{mutableStateOf(prefs.getBoolean("voice_on",true))}
    var speechRate by remember{mutableFloatStateOf(prefs.getFloat("speech_rate",1f).let{if(it.isFinite())it.coerceIn(0.7f,1.3f) else 1f})}
    var feePercent by remember{mutableFloatStateOf(prefs.getFloat("fee_percent",0.1f).let{if(it.isFinite())it.coerceIn(0f,1f) else 0.1f})}
    var slippagePercent by remember{mutableFloatStateOf(prefs.getFloat("slippage_percent",0.05f).let{if(it.isFinite())it.coerceIn(0f,0.5f) else 0.05f})}
    val tts=remember{mutableStateOf<TextToSpeech?>(null)}
    val latestPosition by rememberUpdatedState(position)
    val latestMarkets by rememberUpdatedState(markets)
    val latestAuto by rememberUpdatedState(autoDemo)
    val latestRisk by rememberUpdatedState(risk)
    val latestSlippage by rememberUpdatedState(slippagePercent)
    val latestFee by rememberUpdatedState(feePercent)
    val latestBalance by rememberUpdatedState(balance)
    val latestSignalKey by rememberUpdatedState(lastAutoSignalKey)
    val latestSelected by rememberUpdatedState(selected)
    val latestTimeframe by rememberUpdatedState(timeframe)
    val latestMarketUpdate by rememberUpdatedState(marketUpdatedAtMillis)
    val marketFresh=marketUpdatedAtMillis>0L&&freshnessClock-marketUpdatedAtMillis<=25000L

    DisposableEffect(context){
        val engine=TextToSpeech(context){status->if(status==TextToSpeech.SUCCESS){try{tts.value?.language=Locale("fa","IR")}catch(_:Exception){}}}
        tts.value=engine
        onDispose{engine.stop();engine.shutdown();tts.value=null}
    }
    fun speak(message:String){
        if(voiceOn){tts.value?.setSpeechRate(speechRate);tts.value?.speak(message,TextToSpeech.QUEUE_FLUSH,null,"trade_notice")}
    }
    LaunchedEffect(owner){if(owner.isNotBlank()){delay(500);speak("سلام "+owner+" جان. به ترید محمد خوش آمدی.")}}
    LaunchedEffect(Unit){while(isActive){freshnessClock=System.currentTimeMillis();delay(5000)}}

    // Keep monitoring prioritized by Android while automation or a demo position is active.
    LaunchedEffect(position?.symbol,position?.openedAtMillis){
        val serviceIntent=Intent(context,MarketMonitorService::class.java)
        if(position!=null){
            if(android.os.Build.VERSION.SDK_INT>=android.os.Build.VERSION_CODES.O) context.startForegroundService(serviceIntent)
            else context.startService(serviceIntent)
        }else context.stopService(serviceIntent)
    }

    DisposableEffect(context){
        val receiver=object:BroadcastReceiver(){
            override fun onReceive(receiverContext:Context?,intent:Intent?){
                if(intent?.action==MarketMonitorService.ACTION_POSITION_CLOSED){
                    learner.reload()
                    balance=(prefs.getString("demo_balance","1000.0")?.toDoubleOrNull()?:1000.0).let{if(it.isFinite()&&it>=0.0)it else 1000.0}
                    position=loadPosition(prefs.getString("open_position",null))
                    val updatedHistory=loadHistory(prefs.getString("trade_history",null))
                    history=updatedHistory
                    updatedHistory.lastOrNull()?.let { trade ->
                        val result=when { trade.netPnlUsdt>0.0->"با سود"; trade.netPnlUsdt<0.0->"با زیان"; else->"بدون سود یا زیان" }
                        speak("معامله دمو روی "+trade.symbol+" بسته شد. "+result+" خالص "+String.format(Locale.US,"%.2f",kotlin.math.abs(trade.netPnlUsdt))+" تتر.")
                    }
                }
            }
        }
        val filter=IntentFilter(MarketMonitorService.ACTION_POSITION_CLOSED)
        if(android.os.Build.VERSION.SDK_INT>=33){
            context.registerReceiver(receiver,filter,Context.RECEIVER_NOT_EXPORTED)
        }else{
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver,filter)
        }
        val lifecycle=(context as ComponentActivity).lifecycle
        val observer=LifecycleEventObserver{_,event->
            if(event==Lifecycle.Event.ON_RESUME){
                learner.reload()
                balance=(prefs.getString("demo_balance","1000.0")?.toDoubleOrNull()?:1000.0).let{if(it.isFinite()&&it>=0.0)it else 1000.0}
                position=loadPosition(prefs.getString("open_position",null))
                history=loadHistory(prefs.getString("trade_history",null))
            }
        }
        lifecycle.addObserver(observer)
        onDispose{
            lifecycle.removeObserver(observer)
            try{context.unregisterReceiver(receiver)}catch(_:Exception){}
        }
    }

    // Persist the demo account and preferences locally so closing the app does not reset them.
    LaunchedEffect(balance){prefs.edit().putString("demo_balance",balance.toString()).apply()}
    LaunchedEffect(position){prefs.edit().putString("open_position",position?.let{encodePosition(it)}).apply()}
    LaunchedEffect(history){prefs.edit().putString("trade_history",encodeHistory(history)).apply()}
    LaunchedEffect(autoDemo){prefs.edit().putBoolean("auto_demo",autoDemo).apply()}
    LaunchedEffect(risk){prefs.edit().putFloat("risk",risk).apply()}
    LaunchedEffect(voiceOn){prefs.edit().putBoolean("voice_on",voiceOn).apply()}
    LaunchedEffect(speechRate){prefs.edit().putFloat("speech_rate",speechRate).apply()}
    LaunchedEffect(feePercent){prefs.edit().putFloat("fee_percent",feePercent).apply()}
    LaunchedEffect(slippagePercent){prefs.edit().putFloat("slippage_percent",slippagePercent).apply()}


    LaunchedEffect(Unit){
        var retryDelay=10000L
        while(isActive){
            val result=withContext(Dispatchers.IO){fetchMarkets()}
            if(result.isNotEmpty()){
                markets=result
                marketUpdatedAtMillis=System.currentTimeMillis()
                if(result.none{it.symbol==selected})selected=result.first().symbol
                connection="متصل • "+result.size+" بازار"
                retryDelay=10000L
                delay(10000)
            }else{
                connection="اتصال برقرار نشد؛ تلاش مجدد"
                delay(retryDelay)
                retryDelay=(retryDelay*2).coerceAtMost(60000L)
            }
        }
    }
    // Controlled market scanner: rank by traded volume, then request OHLC only
    // for a small candidate set to avoid flooding the public market API.
    LaunchedEffect(Unit){
        var scanOffset=0
        while(isActive){
            val currentMarkets=latestMarkets
            if(currentMarkets.isEmpty()||System.currentTimeMillis()-latestMarketUpdate>15000L){delay(5000);continue}
            val rankedMarkets=currentMarkets.filter{!it.symbol.equals("USDTIRT",true)&&marketVolumeUsdt(it,currentMarkets)>0.0}
                .sortedByDescending{marketVolumeUsdt(it,currentMarkets)}
            val batchSize=min(5,rankedMarkets.size)
            val candidates=if(batchSize==0)emptyList() else (0 until batchSize).map{rankedMarkets[(scanOffset+it)%rankedMarkets.size]}
            if(rankedMarkets.isNotEmpty())scanOffset=(scanOffset+batchSize)%rankedMarkets.size
            val found=withContext(Dispatchers.IO){
                val out=mutableListOf<ScanPick>()
                for(m in candidates){
                    // Fetch the three timeframes concurrently for each market to reduce scan latency.
                    val oneRequest=async{fetchCandles(m.symbol,"1")}
                    val fiveRequest=async{fetchCandles(m.symbol,"5")}
                    val fifteenRequest=async{fetchCandles(m.symbol,"15")}
                    val one=oneRequest.await()
                    val five=fiveRequest.await()
                    val fifteen=fifteenRequest.await()
                    val raw=analyze(one,five,fifteen)
                    val base=raw?.let{rebaseSignal(it,m.price)}
                    if(base!=null&&base.side!="WAIT"){
                        val features=AdaptiveLearningEngine.extract(one,five,fifteen,base.side)
                        val prediction=if(features.isNotEmpty())learner.probability(features) else 0.5
                        val scored=if(learner.isValidated&&features.isNotEmpty())base.copy(
                            score=(base.score*0.65+prediction*100.0*0.35).toInt().coerceIn(0,100),
                            reason=base.reason+" • اعتبارسنجی مدل "+String.format(Locale.US,"%.0f%%",learner.validationAccuracy*100)
                        )else base
                        if(scored.score>=70)out.add(ScanPick(m.symbol,m.price,m.change,scored,scored.candleTime,features,prediction))
                    }
                }
                out.sortedByDescending{it.signal.score}
            }
            scanResults=found
            scanUpdatedAtMillis=System.currentTimeMillis()
            // Revalidate the chosen scanner candidate with brand-new candles immediately
            // before entry; a 90-second-old scan result must never open a demo position.
            val pick=found.firstOrNull{it.signal.score>=72&&it.signal.side!="WAIT"}
            if(latestAuto&&latestPosition==null&&pick!=null&&System.currentTimeMillis()-latestMarketUpdate<=25000L){
                val refreshedSets=withContext(Dispatchers.IO){
                    val one=async{fetchCandles(pick.symbol,"1")}
                    val five=async{fetchCandles(pick.symbol,"5")}
                    val fifteen=async{fetchCandles(pick.symbol,"15")}
                    Triple(one.await(),five.await(),fifteen.await())
                }
                val refreshed=analyze(refreshedSets.first,refreshedSets.second,refreshedSets.third)
                val freshMarkets=latestMarkets
                val freshMarket=freshMarkets.firstOrNull{it.symbol==pick.symbol}
                if(latestAuto&&latestPosition==null&&refreshed!=null&&refreshed.side==pick.signal.side&&refreshed.side!="WAIT"&&
                    refreshed.score>=65&&freshMarket!=null&&System.currentTimeMillis()-latestMarketUpdate<=25000L){
                    val base=rebaseSignal(refreshed,freshMarket.price)
                    val features=AdaptiveLearningEngine.extract(refreshedSets.first,refreshedSets.second,refreshedSets.third,base.side)
                    val prediction=if(features.isNotEmpty())learner.probability(features) else 0.5
                    val scored=if(learner.isValidated&&features.isNotEmpty())base.copy(
                        score=(base.score*0.65+prediction*100.0*0.35).toInt().coerceIn(0,100)
                    )else base
                    val candleKey=pick.symbol+":"+scored.side+":"+scored.candleTime
                    if(scored.score>=72&&candleKey!=latestSignalKey){
                        val freshSignal=applyEntrySlippage(scored,latestSlippage.toDouble())
                        val quoteRate=quoteToUsdtRate(pick.symbol,freshMarkets)
                        if(freshSignal!=null&&quoteRate>0.0){
                            val qty=calculateDemoQuantity(latestBalance,latestRisk.toDouble(),freshSignal.entry,freshSignal.stop,quoteRate,latestFee.toDouble(),latestSlippage.toDouble())
                            if(qty>0.0){
                                position=DemoPosition(pick.symbol,freshSignal.side,freshSignal.entry,freshSignal.stop,freshSignal.target,qty,features,modelPrediction=prediction,feePercentAtOpen=latestFee.toDouble().coerceIn(0.0,1.0),slippagePercentAtOpen=latestSlippage.toDouble().coerceIn(0.0,0.5))
                                lastAutoSignalKey=candleKey
                                prefs.edit().putString("last_auto_signal_key",candleKey).apply()
                                speak("فرصت بازار تأیید شد. معامله دمو "+freshSignal.side+" روی "+pick.symbol+" باز شد.")
                            }
                        }
                    }
                }
            }
            delay(90000)
        }
    }
    LaunchedEffect(selected,timeframe){
        val requestedSymbol=selected
        val requestedTimeframe=timeframe
        val cacheKey=candleCacheKey(requestedSymbol,requestedTimeframe)
        candles=loadCandles(prefs.getString(cacheKey,null))
        while(isActive){
            val data=withContext(Dispatchers.IO){fetchCandles(requestedSymbol,requestedTimeframe)}
            if(latestSelected==requestedSymbol&&latestTimeframe==requestedTimeframe&&data.isNotEmpty()){
                candles=data
                prefs.edit().putString(cacheKey,encodeCandles(data.takeLast(240))).apply()
            }
            delay(15000)
        }
    }
    LaunchedEffect(selected){
        val requestedSymbol=selected
        signal=null
        learningFeatures=emptyList()
        aiProbability=0.5
        while(isActive){
            val sets=withContext(Dispatchers.IO){
                val a=async{fetchCandles(requestedSymbol,"1")}
                val b=async{fetchCandles(requestedSymbol,"5")}
                val c=async{fetchCandles(requestedSymbol,"15")}
                Triple(a.await(),b.await(),c.await())
            }
            if(latestSelected==requestedSymbol){
                val raw=analyze(sets.first,sets.second,sets.third)
                val livePrice=latestMarkets.firstOrNull{it.symbol==requestedSymbol}?.price
                val adjustedRaw=raw?.let{rebaseSignal(it,livePrice?:it.entry)}
                val features=AdaptiveLearningEngine.extract(sets.first,sets.second,sets.third,adjustedRaw?.side?:"LONG")
                learningFeatures=features
                aiProbability=if(features.isNotEmpty())learner.probability(features) else 0.5
                signal=if(adjustedRaw==null)null else if(learner.isValidated&&features.isNotEmpty()) adjustedRaw.copy(
                    score=(adjustedRaw.score*0.65+aiProbability*100.0*0.35).toInt().coerceIn(0,100),
                    reason=adjustedRaw.reason+" • دقت ارزیابی اخیر مدل "+String.format(Locale.US,"%.0f%%",learner.validationAccuracy*100)
                ) else adjustedRaw
            }
            delay(45000)
        }
    }
    MaterialTheme(colorScheme=darkColorScheme(primary=Gold,background=Bg,surface=Panel,onBackground=White,onSurface=White)){
        Column(Modifier.fillMaxSize().background(Bg)){
            Row(Modifier.fillMaxWidth().background(Panel).padding(horizontal=14.dp,vertical=10.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                Column{
                    Text("TRADE MOHAMMAD",color=Gold,fontSize=17.sp,fontWeight=FontWeight.Black)
                    Text(if(marketUpdatedAtMillis>0L&&!marketFresh)"داده بازار قدیمی • تلاش برای اتصال مجدد" else connection,color=if(connection.startsWith("متصل")&&marketFresh)Green else Muted,fontSize=10.sp)
                }
                Column(horizontalAlignment=Alignment.End){
                    Text("DEMO MODE",color=Gold,fontSize=10.sp,fontWeight=FontWeight.Bold)
                    Text(markets.firstOrNull{it.symbol==selected}?.let{formatPrice(it.price)}?:"—",color=White,fontWeight=FontWeight.Bold)
                }
                TextButton(onClick={
                    context.startActivity(Intent(context, com.codeskraps.freqdroid.MainActivity::class.java))
                }) {
                    Text("FreqDroid",color=Gold,fontSize=10.sp,fontWeight=FontWeight.Bold)
                }
            }
            when(tab){
                0->ChartScreen(markets,selected,{selected=it;signal=null;candles=emptyList()},timeframe,{timeframe=it;candles=emptyList()},candles,signal,position,balance,autoDemo,{autoDemo=it},risk,marketFresh,{capitalUsdt->
                    val s=signal
                    if(position==null&&s!=null&&s.side!="WAIT"&&marketFresh&&System.currentTimeMillis()-marketUpdatedAtMillis<=25000L){
                        val currentPrice=markets.firstOrNull{it.symbol==selected}?.price?:s.entry
                        val liveSignal=applyEntrySlippage(rebaseSignal(s,currentPrice),slippagePercent.toDouble())
                        val quoteRate=quoteToUsdtRate(selected,markets)
                        val qty=liveSignal?.takeIf{capitalUsdt.isFinite()&&capitalUsdt>0.0&&capitalUsdt<=balance}
                            ?.let{calculateDemoQuantity(capitalUsdt,risk.toDouble(),it.entry,it.stop,quoteRate,feePercent.toDouble(),slippagePercent.toDouble())}?:0.0
                        if(liveSignal!=null&&qty>0.0){
                            position=DemoPosition(selected,liveSignal.side,liveSignal.entry,liveSignal.stop,liveSignal.target,qty,learningFeatures,modelPrediction=if(learningFeatures.isNotEmpty())learner.probability(learningFeatures) else 0.5,feePercentAtOpen=feePercent.toDouble().coerceIn(0.0,1.0),slippagePercentAtOpen=slippagePercent.toDouble().coerceIn(0.0,0.5))
                            val manualSignalKey=selected+":"+liveSignal.side+":"+liveSignal.candleTime
                            if(liveSignal.candleTime>0L){
                                lastAutoSignalKey=manualSignalKey
                                prefs.edit().putString("last_auto_signal_key",manualSignalKey).apply()
                            }
                            speak("معامله دمو با دستور شما باز شد.")
                        }else speak("معامله باز نشد؛ لغزش قیمت یا نرخ تبدیل، ورود امنی باقی نگذاشت.")
                    }else if(position==null&&s!=null&&s.side!="WAIT"){
                        speak("داده قیمت تازه نیست؛ بعد از به‌روزرسانی بازار دوباره تلاش کن.")
                    }
                },{
                    val currentPosition=position
                    val closeIntent=Intent(context,MarketMonitorService::class.java)
                        .setAction(MarketMonitorService.ACTION_CLOSE_DEMO_POSITION)
                        .putExtra(MarketMonitorService.EXTRA_POSITION_SYMBOL,currentPosition?.symbol)
                        .putExtra(MarketMonitorService.EXTRA_POSITION_OPENED_AT,currentPosition?.openedAtMillis?:0L)
                    if(android.os.Build.VERSION.SDK_INT>=android.os.Build.VERSION_CODES.O)context.startForegroundService(closeIntent)
                    else context.startService(closeIntent)
                    speak("درخواست بستن معامله دمو ارسال شد.")
                })
                1->MarketsScreen(markets,selected,{selected=it;signal=null;candles=emptyList()},scanResults,scanUpdatedAtMillis)
                2->AnalysisScreen(selected,signal,candles,timeframe,{timeframe=it;candles=emptyList()},{speak(it)})
                3->ReportsScreen(balance,history,position)
                else->SettingsScreen(owner,risk,{risk=it},autoDemo,{autoDemo=it},voiceOn,{voiceOn=it},speechRate,{speechRate=it},{speak(it)},learner.samples,if(learner.samples>0)learner.wins.toDouble()/learner.samples else 0.0,learner.validationSamples,learner.validationAccuracy,learner.isValidated,feePercent,{feePercent=it},slippagePercent,{slippagePercent=it})
            }
            NavigationBar(containerColor=Panel,contentColor=Gold,tonalElevation=0.dp){
                val labels=listOf("نمودار","بازارها","تحلیل","گزارش","تنظیمات")
                val icons=listOf("▥","◈","⌁","▤","⚙")
                labels.forEachIndexed{index,label->
                    NavigationBarItem(selected=tab==index,onClick={tab=index},
                        icon={Text(icons[index],fontSize=19.sp,color=if(tab==index)Gold else Muted)},
                        label={Text(label,fontSize=10.sp)},
                        colors=NavigationBarItemDefaults.colors(selectedIconColor=Gold,selectedTextColor=Gold,indicatorColor=Color(0xFF342B16),unselectedTextColor=Muted))
                }
            }
        }
    }
    if(askName){
        AlertDialog(onDismissRequest={},containerColor=Panel,
            title={Text("Trade Mohammad",color=Gold,fontWeight=FontWeight.Bold)},
            text={Column{Text("دوست داری با چه اسمی صدات کنم؟",color=White);OutlinedTextField(value=nameDraft,onValueChange={nameDraft=it},label={Text("نام دلخواه")},singleLine=true)}},
            confirmButton={TextButton(onClick={if(nameDraft.isNotBlank()){owner=nameDraft.trim();prefs.edit().putString("owner",owner).apply();askName=false}}){Text("ذخیره",color=Gold)}})
    }
}

@Composable
private fun ChartScreen(markets:List<Market>,selected:String,onSelect:(String)->Unit,timeframe:String,onTimeframe:(String)->Unit,candles:List<Candle>,signal:Signal?,position:DemoPosition?,balance:Double,autoDemo:Boolean,onAuto:(Boolean)->Unit,risk:Float,marketFresh:Boolean,onOpen:(Double)->Unit,onClose:()->Unit){
    var showCapitalDialog by remember{mutableStateOf(false)}
    var capitalText by remember{mutableStateOf(String.format(Locale.US,"%.2f",balance))}
    val capitalValue=capitalText.trim().replace(",",".").toDoubleOrNull()
    val positionMarket=position?.let{p->markets.firstOrNull{it.symbol==p.symbol}}
    val positionQuoteRate=position?.let{quoteToUsdtRate(it.symbol,markets)}?:0.0
    val floatingPnl=if(position!=null&&positionMarket!=null&&positionQuoteRate>0.0)
        calculateDemoSettlement(position,positionMarket.price,position.feePercentAtOpen,position.slippagePercentAtOpen,positionQuoteRate).netPnlUsdt
        else null
    Column(Modifier.fillMaxSize()){
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).background(Panel).padding(7.dp),horizontalArrangement=Arrangement.spacedBy(6.dp)){
            markets.take(20).forEach{m->Surface(color=if(m.symbol==selected)Color(0xFF3B321B)else Panel2,shape=RoundedCornerShape(7.dp),modifier=Modifier.clickable{onSelect(m.symbol)}){
                Text(m.symbol,color=if(m.symbol==selected)Gold else Muted,modifier=Modifier.padding(horizontal=9.dp,vertical=8.dp),fontSize=11.sp,fontWeight=FontWeight.Bold)
            }}
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(bottom=6.dp)){
            val market=markets.firstOrNull{it.symbol==selected}
            Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=9.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                Column{Text(selected,color=White,fontSize=18.sp,fontWeight=FontWeight.Bold);Text((market?.label?:"Nobitex spot")+(if(selected.endsWith("IRT",true))" • قیمت API به ریال" else ""),color=Muted,fontSize=10.sp)}
                Column(horizontalAlignment=Alignment.End){
                    Text(market?.let{formatPrice(it.price)}?:"—",color=White,fontSize=17.sp,fontWeight=FontWeight.Bold)
                    val change=market?.change?:0.0
                    Text(String.format(Locale.US,"%+.2f%%",change),color=if(change>=0)Green else Red,fontSize=11.sp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=10.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                Row{listOf("1","5","15").forEach{tf->TextButton(onClick={onTimeframe(tf)},contentPadding=PaddingValues(horizontal=10.dp,vertical=1.dp)){Text(tf+"m",color=if(timeframe==tf)Gold else Muted,fontWeight=if(timeframe==tf)FontWeight.Bold else FontWeight.Normal)}}}
                Column(horizontalAlignment=Alignment.End){
                    Text("OHLC واقعی نوبیتکس • "+candles.size+" کندل",color=Muted,fontSize=10.sp)
                    val last=candles.lastOrNull()
                    if(last!=null){
                        val age=(System.currentTimeMillis()/1000L-last.time-timeframe.toLongOrNull()?.times(60L).orZero()).coerceAtLeast(0L)
                        Text(formatCandleTime(last.time)+(if(age>timeframe.toLongOrNull()?.times(120L).orZero())" • داده با تأخیر" else " • تازه"),color=if(age>timeframe.toLongOrNull()?.times(120L).orZero())Red else Green,fontSize=9.sp)
                    }else Text("در انتظار داده واقعی…",color=Red,fontSize=9.sp)
                }
            }
            TradingChart(candles,Modifier.fillMaxWidth().height(360.dp))
            Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=7.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)){
                Text("● EMA 9",color=Gold,fontSize=9.sp);Text("● EMA 21",color=Color(0xFF4C9AFF),fontSize=9.sp);Text("● VOL",color=Muted,fontSize=9.sp)
            }
            Row(Modifier.fillMaxWidth().padding(horizontal=12.dp),horizontalArrangement=Arrangement.spacedBy(7.dp)){
                SmallMetric("موجودی دمو",String.format(Locale.US,"%.2f USDT",balance),Modifier.weight(1f))
                SmallMetric("ریسک هر معامله",String.format(Locale.US,"%.1f%%",risk),Modifier.weight(1f))
            }
            Card(Modifier.fillMaxWidth().padding(10.dp),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(11.dp)){
                Column(Modifier.padding(12.dp)){
                    Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Text("تحلیل چندتایم‌فریمی",color=White,fontWeight=FontWeight.Bold);SignalTag(signal?.side?:"WAIT")}
                    Text(signal?.reason?:"در حال دریافت داده‌های تحلیلی…",color=Muted,fontSize=11.sp,modifier=Modifier.padding(top=6.dp))
                    if(signal!=null){Text("امتیاز "+signal.score+"/100 • ورود "+formatPrice(signal.entry),color=Gold,fontSize=11.sp);Text("حد ضرر "+formatPrice(signal.stop)+" • حد سود "+formatPrice(signal.target),color=White,fontSize=11.sp)}
                    Button(onClick={capitalText=String.format(Locale.US,"%.2f",balance);showCapitalDialog=true},enabled=signal!=null&&signal.side!="WAIT"&&position==null&&marketFresh&&balance>0.0,modifier=Modifier.fillMaxWidth().padding(top=7.dp),colors=ButtonDefaults.buttonColors(containerColor=Gold,contentColor=Color.Black)){Text(if(marketFresh)"باز کردن معامله دمو" else "در انتظار قیمت زنده",fontWeight=FontWeight.Bold)}
                }
            }
            Card(Modifier.fillMaxWidth().padding(horizontal=10.dp),colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(11.dp)){
                Row(Modifier.fillMaxWidth().padding(12.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                    Column(Modifier.weight(1f)){
                        Text("معامله خودکار دمو",color=White,fontWeight=FontWeight.Bold)
                        Text(if(position==null)"بدون موقعیت باز" else position.symbol+" • "+position.side+" • ورود "+formatPrice(position.entry),color=Muted,fontSize=10.sp)
                        if(position!=null){
                            Text(
                                if(floatingPnl==null)"قیمت یا نرخ تبدیل برای محاسبه سود شناور در دسترس نیست"
                                else (if(marketFresh)"سود/زیان شناور تقریبی: " else "آخرین سود/زیان (داده قدیمی): ")+String.format(Locale.US,"%+.2f USDT",floatingPnl),
                                color=if(floatingPnl==null)Muted else if(floatingPnl>=0.0)Green else Red,
                                fontSize=10.sp
                            )
                        }
                    }
                    if(position!=null)TextButton(onClick=onClose){Text("بستن معامله",color=Red,fontWeight=FontWeight.Bold)}
                    Switch(checked=autoDemo,onCheckedChange=onAuto,colors=SwitchDefaults.colors(checkedThumbColor=Gold,checkedTrackColor=Color(0xFF6C5518)))
                }
            }
        }
    }
    if(showCapitalDialog){
        AlertDialog(
            onDismissRequest={showCapitalDialog=false},
            containerColor=Panel,
            title={Text("مبلغ ورود به معامله",color=Gold,fontWeight=FontWeight.Bold)},
            text={
                Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                    Text("سرمایه‌ای که می‌خواهی به این معامله دمو اختصاص بدهی را به USDT وارد کن.",color=White,fontSize=13.sp)
                    OutlinedTextField(
                        value=capitalText,
                        onValueChange={capitalText=it.filter{ch->ch.isDigit()||ch=='.'||ch==','}},
                        label={Text("سرمایه معامله (USDT)")},
                        singleLine=true
                    )
                    Text("موجودی دمو: "+String.format(Locale.US,"%.2f USDT",balance),color=Muted,fontSize=11.sp)
                    Text("ریسک محاسباتی: "+String.format(Locale.US,"%.2f USDT",((capitalValue?:0.0).coerceAtLeast(0.0)*risk/100.0)),color=Muted,fontSize=11.sp)
                    if(capitalValue==null||!capitalValue.isFinite()||capitalValue<=0.0||capitalValue>balance){
                        Text("مبلغ باید بیشتر از صفر و حداکثر برابر موجودی دمو باشد.",color=Red,fontSize=11.sp)
                    }
                }
            },
            confirmButton={
                TextButton(
                    enabled=capitalValue!=null&&capitalValue.isFinite()&&capitalValue>0.0&&capitalValue<=balance,
                    onClick={capitalValue?.let{onOpen(it);showCapitalDialog=false}}
                ){Text("تأیید و باز کردن معامله",color=Gold)}
            },
            dismissButton={TextButton(onClick={showCapitalDialog=false}){Text("انصراف",color=Muted)}}
        )
    }
}

@Composable
private fun TradingChart(data:List<Candle>,modifier:Modifier=Modifier){
    val context=LocalContext.current
    val json=remember(data){
        val a=JSONArray()
        data.forEach{c->a.put(JSONObject().put("time",c.time).put("open",c.open).put("high",c.high).put("low",c.low).put("close",c.close).put("volume",c.volume))}
        a.toString()
    }
    AndroidView(modifier=modifier.background(Color(0xFF0B0E11)),factory={
        WebView(context).apply{
            tag=false to json
            setBackgroundColor(android.graphics.Color.rgb(11,14,17))
            settings.javaScriptEnabled=true
            settings.domStorageEnabled=true
            settings.loadsImagesAutomatically=false
            settings.setSupportZoom(false)
            webViewClient=object:WebViewClient(){
                override fun onPageFinished(view:WebView,url:String){
                    val latest=(view.tag as? Pair<*,*>)?.second as? String?: "[]"
                    view.tag=true to latest
                    view.evaluateJavascript("setCandles("+latest+")",null)
                }
            }
            loadUrl("file:///android_asset/chart.html")
        }
    },update={web->
        val loaded=(web.tag as? Pair<*,*>)?.first==true
        web.tag=loaded to json
        if(loaded)web.evaluateJavascript("setCandles("+json+")",null)
    },onRelease={web->web.stopLoading();web.removeAllViews();web.destroy()})
}

@Composable
private fun SmallMetric(label:String,value:String,modifier:Modifier=Modifier){
    Card(modifier,colors=CardDefaults.cardColors(containerColor=Panel),shape=RoundedCornerShape(9.dp)){
        Column(Modifier.padding(10.dp)){Text(label,color=Muted,fontSize=9.sp);Text(value,color=Gold,fontSize=12.sp,fontWeight=FontWeight.Bold)}
    }
}

@Composable
private fun MarketsScreen(markets:List<Market>,selected:String,onSelect:(String)->Unit,scanResults:List<ScanPick>,scanUpdatedAtMillis:Long){
    Column(Modifier.fillMaxSize().padding(horizontal=12.dp)){
        Text("بازارهای نوبیتکس",color=Gold,fontWeight=FontWeight.Bold,fontSize=18.sp,modifier=Modifier.padding(top=12.dp))
        Text("قیمت جفت‌های RLS به ریال نمایش داده می‌شود.",color=Muted,fontSize=10.sp,modifier=Modifier.padding(bottom=8.dp))
        Card(colors=CardDefaults.cardColors(containerColor=Panel),modifier=Modifier.fillMaxWidth().padding(bottom=8.dp)){
            Column(Modifier.padding(10.dp)){
                Text("فرصت‌های شناسایی‌شده",color=Gold,fontWeight=FontWeight.Bold,fontSize=13.sp)
                Text("اسکن چرخشی بازارها • ۵ بازار در هر نوبت • "+if(scanUpdatedAtMillis>0L)"آخرین بررسی: "+formatCandleTime(scanUpdatedAtMillis/1000L) else "در انتظار نخستین بررسی",color=Muted,fontSize=9.sp)
                if(scanResults.isEmpty())Text("فعلاً سیگنال واجد شرایطی پیدا نشده است.",color=Muted,fontSize=10.sp,modifier=Modifier.padding(top=6.dp))
                scanResults.forEach{pick->
                    Row(Modifier.fillMaxWidth().clickable{onSelect(pick.symbol)}.padding(vertical=7.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                        Column{Text(pick.symbol,color=White,fontWeight=FontWeight.Bold,fontSize=11.sp);Text(String.format(Locale.US,"%+.2f%%",pick.change),color=Muted,fontSize=9.sp)}
                        Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)){
                            SignalTag(pick.signal.side)
                            Text(pick.signal.score.toString()+"/100",color=Gold,fontSize=10.sp)
                        }
                    }
                }
            }
        }
        LazyColumn(verticalArrangement=Arrangement.spacedBy(5.dp)){
            items(markets,key={it.symbol}){m->
                Row(Modifier.fillMaxWidth().background(if(m.symbol==selected)Color(0xFF302817)else Panel, RoundedCornerShape(9.dp)).clickable{onSelect(m.symbol)}.padding(12.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){
                    Column{Text(m.symbol,color=White,fontWeight=FontWeight.Bold);Text(m.label,color=Muted,fontSize=10.sp)}
                    Column(horizontalAlignment=Alignment.End){Text(formatPrice(m.price),color=White,fontWeight=FontWeight.Bold);Text(String.format(Locale.US,"%+.2f%%",m.change),color=if(m.change>=0)Green else Red,fontSize=11.sp)}
                }
            }
        }
    }
}

@Composable
private fun AnalysisScreen(symbol:String,signal:Signal?,candles:List<Candle>,timeframe:String,onTimeframe:(String)->Unit,speak:(String)->Unit){
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)){
        Text("تحلیل تکنیکال",color=Gold,fontSize=19.sp,fontWeight=FontWeight.Bold);Text(symbol+" • داده OHLC نوبیتکس"+(if(symbol.endsWith("IRT",true))" • قیمت API به ریال" else ""),color=Muted,fontSize=11.sp)
        Row(horizontalArrangement=Arrangement.spacedBy(4.dp),modifier=Modifier.padding(vertical=8.dp)){listOf("1","5","15").forEach{tf->FilterChip(selected=timeframe==tf,onClick={onTimeframe(tf)},label={Text(tf+" دقیقه")})}}
        TradingChart(candles,Modifier.fillMaxWidth().height(300.dp))
        Card(Modifier.fillMaxWidth().padding(top=10.dp),colors=CardDefaults.cardColors(containerColor=Panel)){
            Column(Modifier.padding(14.dp)){
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween){Text("سیگنال",color=White,fontWeight=FontWeight.Bold);SignalTag(signal?.side?:"WAIT")}
                Text(signal?.reason?:"داده کافی دریافت نشده است.",color=Muted,fontSize=12.sp,modifier=Modifier.padding(top=8.dp))
                if(signal!=null){Text("امتیاز: "+signal.score+"/100",color=Gold);Text("ورود: "+formatPrice(signal.entry),color=White);Text("حد ضرر: "+formatPrice(signal.stop),color=Red);Text("حد سود: "+formatPrice(signal.target),color=Green)}
                TextButton(onClick={speak(signal?.reason?:"داده کافی برای تحلیل وجود ندارد.")}){Text("پخش صوتی تحلیل",color=Gold)}
            }
        }
        Text("موتور تحلیل این نسخه قانون‌محور است؛ مدل یادگیری ماشین آموزش‌دیده ادعا نمی‌شود.",color=Muted,fontSize=10.sp,modifier=Modifier.padding(top=10.dp))
    }
}

@Composable
private fun ReportsScreen(balance:Double,history:List<ClosedTrade>,position:DemoPosition?){
    Column(Modifier.fillMaxSize().padding(14.dp)){
        Text("گزارش معاملات دمو",color=Gold,fontSize=18.sp,fontWeight=FontWeight.Bold)
        SmallMetric("موجودی",String.format(Locale.US,"%.2f USDT",balance),Modifier.fillMaxWidth().padding(top=10.dp))
        SmallMetric("معاملات بسته‌شده",history.size.toString(),Modifier.fillMaxWidth().padding(top=8.dp))
        SmallMetric("سود و زیان ثبت‌شده",String.format(Locale.US,"%+.2f USDT",history.sumOf{it.netPnlUsdt}),Modifier.fillMaxWidth().padding(top=8.dp))
        Text("سود و زیان خالص با کسر کارمزد و لغزش تنظیم‌شده محاسبه می‌شود؛ معاملات قدیمی‌تر ممکن است پیش از فعال شدن این تنظیمات ثبت شده باشند.",color=Muted,fontSize=10.sp,modifier=Modifier.padding(top=5.dp))
        SmallMetric("نرخ برد",if(history.isEmpty())"—" else String.format(Locale.US,"%.1f%%",history.count{it.netPnlUsdt>0}.toDouble()/history.size*100),Modifier.fillMaxWidth().padding(top=8.dp))
        SmallMetric("میانگین هر معامله",if(history.isEmpty())"—" else String.format(Locale.US,"%+.2f USDT",history.sumOf{it.netPnlUsdt}/history.size),Modifier.fillMaxWidth().padding(top=8.dp))
        if(position!=null)Text("موقعیت باز: "+position.symbol+" / "+position.side+" • "+formatPrice(position.entry),color=Gold,modifier=Modifier.padding(top=12.dp))
        Text("تاریخچه ذخیره‌شده معاملات",color=White,fontWeight=FontWeight.Bold,modifier=Modifier.padding(top=16.dp,bottom=8.dp))
        LazyColumn(verticalArrangement=Arrangement.spacedBy(6.dp)){
            items(history){t->Row(Modifier.fillMaxWidth().background(Panel,RoundedCornerShape(8.dp)).padding(11.dp),horizontalArrangement=Arrangement.SpaceBetween){
                Column(Modifier.weight(1f)){Text(t.symbol+" • "+t.side,color=White,fontWeight=FontWeight.Bold);Text("ورود "+formatPrice(t.entry)+" / خروج "+formatPrice(t.exit),color=Muted,fontSize=10.sp);Text("زمان: "+if(t.closedAtMillis>0)java.text.SimpleDateFormat("yyyy/MM/dd HH:mm",Locale.getDefault()).format(java.util.Date(t.closedAtMillis)) else "قدیمی",color=Muted,fontSize=9.sp);Text("مدت: "+formatDuration(t.durationMillis),color=Muted,fontSize=9.sp)}
                Text(String.format(Locale.US,"%+.2f USDT",t.netPnlUsdt),color=if(t.netPnlUsdt>=0)Green else Red,fontWeight=FontWeight.Bold)
            }}
        }
    }
}

@Composable
private fun SettingsScreen(owner:String,risk:Float,onRisk:(Float)->Unit,auto:Boolean,onAuto:(Boolean)->Unit,voice:Boolean,onVoice:(Boolean)->Unit,rate:Float,onRate:(Float)->Unit,speak:(String)->Unit,learningSamples:Int,learningWinRate:Double,validationSamples:Int,validationAccuracy:Double,learningValidated:Boolean,feePercent:Float,onFee:(Float)->Unit,slippagePercent:Float,onSlippage:(Float)->Unit){
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Text("تنظیمات",color=Gold,fontSize=19.sp,fontWeight=FontWeight.Bold);Text("نام صاحب برنامه: "+owner,color=White)
        Card(colors=CardDefaults.cardColors(containerColor=Panel)){Column(Modifier.padding(14.dp)){
            Text("هوش مصنوعی یادگیرنده روی دستگاه",color=Gold,fontWeight=FontWeight.Bold)
            Text("معاملات آموزشی: "+learningSamples+" • نرخ برد: "+String.format(Locale.US,"%.1f%%",learningWinRate*100),color=White,fontSize=12.sp)
            Text("ارزیابی پیش‌بینی‌های قبلی: "+validationSamples+" • دقت متوازن اخیر: "+String.format(Locale.US,"%.1f%%",validationAccuracy*100),color=White,fontSize=12.sp)
            Text(if(learningValidated)"مدل فقط پس از حداقل ۳۰ نمونه آموزشی، ۲۰ پیش‌بینی ارزیابی‌شده و دقت متوازن حداقل ۵۵٪ در امتیاز سیگنال اثر می‌گذارد." else "مدل فعلاً در حالت آزمایشی است و تا عبور از آزمون ارزیابی اخیر، امتیاز سیگنال را تغییر نمی‌دهد.",color=Muted,fontSize=10.sp)
        }}
        Card(colors=CardDefaults.cardColors(containerColor=Panel)){Column(Modifier.padding(14.dp)){
            Text("ریسک هر معامله: "+String.format(Locale.US,"%.1f%%",risk),color=Gold);Slider(value=risk,onValueChange=onRisk,valueRange=0.25f..3f)
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Text("معامله خودکار دمو",color=White);Switch(checked=auto,onCheckedChange=onAuto)}
        }}
        Card(colors=CardDefaults.cardColors(containerColor=Panel)){Column(Modifier.padding(14.dp)){
            Text("هزینه‌های شبیه‌سازی",color=Gold,fontWeight=FontWeight.Bold)
            Text("کارمزد هر سمت معامله: "+String.format(Locale.US,"%.2f%%",feePercent),color=White,fontSize=12.sp)
            Slider(value=feePercent,onValueChange=onFee,valueRange=0f..1f)
            Text("لغزش نامطلوب قیمت: "+String.format(Locale.US,"%.2f%%",slippagePercent),color=White,fontSize=12.sp)
            Slider(value=slippagePercent,onValueChange=onSlippage,valueRange=0f..0.5f)
            Text("این هزینه‌ها روی معاملات بعدی اعمال می‌شوند؛ مقدار واقعی کارمزد حساب نوبیتکس را وارد کن.",color=Muted,fontSize=10.sp)
        }}
        Card(colors=CardDefaults.cardColors(containerColor=Panel)){Column(Modifier.padding(14.dp)){
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically){Text("اعلان صوتی",color=White);Switch(checked=voice,onCheckedChange=onVoice)}
            Text("سرعت صدا: "+String.format(Locale.US,"%.1f",rate),color=Gold);Slider(value=rate,onValueChange=onRate,valueRange=0.7f..1.3f)
            TextButton(onClick={speak("سلام "+owner+" جان. صدای برنامه آماده است.")}){Text("آزمایش صدا",color=Gold)}
        }}
        Text("فقط معاملات شبیه‌سازی‌شده؛ هیچ سفارش واقعی یا دسترسی حساب صرافی وجود ندارد. وقتی موقعیت دمو باز است، سرویس اعلان‌دار حد ضرر و حد سود را در پس‌زمینه پایش می‌کند؛ اسکن خودکار فرصت‌های جدید هنوز به فعال ماندن صفحه برنامه نیاز دارد.",color=Muted,fontSize=11.sp)
    }
}

@Composable
private fun SignalTag(side:String){
    val c=when(side){"LONG"->Green;"SHORT"->Red;else->Gold}
    Surface(color=c.copy(alpha=0.14f),shape=RoundedCornerShape(7.dp)){Text(side,color=c,modifier=Modifier.padding(horizontal=10.dp,vertical=5.dp),fontSize=10.sp,fontWeight=FontWeight.Bold)}
}


private fun candleCacheKey(symbol:String,timeframe:String)="ohlc_"+symbol+"_"+timeframe
private fun encodeCandles(items:List<Candle>):String=JSONArray().also{a->
    items.forEach{c->a.put(JSONObject().put("time",c.time).put("open",c.open).put("high",c.high).put("low",c.low).put("close",c.close).put("volume",c.volume))}
}.toString()
private fun loadCandles(raw:String?):List<Candle> = try{
    if(raw.isNullOrBlank())emptyList() else JSONArray(raw).let{a->
        (0 until a.length()).mapNotNull{i->try{a.getJSONObject(i).let{j->
            Candle(j.getLong("time"),j.getDouble("open"),j.getDouble("high"),j.getDouble("low"),j.getDouble("close"),j.optDouble("volume",0.0))
        }.takeIf{c->isValidCandle(c)}}catch(_:Exception){null}}
    }.distinctBy{it.time}.sortedBy{it.time}.takeLast(240)
}catch(_:Exception){emptyList()}

private fun encodePosition(p:DemoPosition):String = JSONObject()
    .put("symbol",p.symbol).put("side",p.side).put("entry",p.entry).put("stop",p.stop)
    .put("target",p.target).put("quantity",p.quantity)
    .put("features",JSONArray().also{a->p.features.forEach{a.put(it)}}).put("openedAtMillis",p.openedAtMillis).put("modelPrediction",p.modelPrediction).put("feePercentAtOpen",p.feePercentAtOpen).put("slippagePercentAtOpen",p.slippagePercentAtOpen).toString()

internal fun isValidDemoPosition(p:DemoPosition):Boolean =
    p.symbol.isNotBlank()&&(p.side=="LONG"||p.side=="SHORT")&&
    p.entry.isFinite()&&p.stop.isFinite()&&p.target.isFinite()&&p.quantity.isFinite()&&
    p.entry>0.0&&p.stop>0.0&&p.target>0.0&&p.quantity>0.0&&p.openedAtMillis>0L&&
    p.modelPrediction.isFinite()&&p.modelPrediction in 0.0..1.0&&
    p.feePercentAtOpen.isFinite()&&p.feePercentAtOpen in 0.0..1.0&&
    p.slippagePercentAtOpen.isFinite()&&p.slippagePercentAtOpen in 0.0..0.5&&
    (p.features.isEmpty()||p.features.size==AdaptiveLearningEngine.FEATURE_COUNT)&&p.features.all{it.isFinite()}&&
    (if(p.side=="LONG")p.stop<p.entry&&p.target>p.entry else p.stop>p.entry&&p.target<p.entry)

private fun loadPosition(raw:String?):DemoPosition? = try{
    if(raw.isNullOrBlank()) null else JSONObject(raw).let{j->
        val a=j.optJSONArray("features")?:JSONArray()
        val p=DemoPosition(j.getString("symbol"),j.getString("side"),j.getDouble("entry"),
            j.getDouble("stop"),j.getDouble("target"),j.getDouble("quantity"),
            (0 until a.length()).map{a.getDouble(it)},j.optLong("openedAtMillis",System.currentTimeMillis()),j.optDouble("modelPrediction",0.5),j.optDouble("feePercentAtOpen",0.1),j.optDouble("slippagePercentAtOpen",0.05))
        p.takeIf{isValidDemoPosition(it)}
    }
}catch(_:Exception){null}

private fun encodeHistory(items:List<ClosedTrade>):String = JSONArray().also{a->
    items.take(500).forEach{t->a.put(JSONObject().put("symbol",t.symbol).put("side",t.side)
        .put("entry",t.entry).put("exit",t.exit).put("pnl",t.pnl).put("closedAtMillis",t.closedAtMillis).put("durationMillis",t.durationMillis).put("feeUsdt",t.feeUsdt).put("netPnlUsdt",t.netPnlUsdt))}
}.toString()

private fun loadHistory(raw:String?):List<ClosedTrade> = try{
    if(raw.isNullOrBlank()) emptyList() else JSONArray(raw).let{a->
        (0 until a.length()).mapNotNull{i->try{a.getJSONObject(i).let{j->
            val t=ClosedTrade(j.getString("symbol"),j.getString("side"),j.getDouble("entry"),
                j.getDouble("exit"),j.getDouble("pnl"),j.optLong("closedAtMillis",0L),j.optLong("durationMillis",0L),j.optDouble("feeUsdt",0.0),j.optDouble("netPnlUsdt",j.optDouble("pnl",0.0)-j.optDouble("feeUsdt",0.0)))
            t.takeIf{it.symbol.isNotBlank()&&(it.side=="LONG"||it.side=="SHORT")&&it.entry.isFinite()&&it.exit.isFinite()&&it.pnl.isFinite()&&it.feeUsdt.isFinite()&&it.netPnlUsdt.isFinite()&&it.entry>0.0&&it.exit>0.0&&it.feeUsdt>=0.0&&it.durationMillis>=0L}
        }}catch(_:Exception){null}}.take(500)
    }
}catch(_:Exception){emptyList()}

internal fun fetchMarkets():List<Market>{
    return try{
        val response=JSONObject(httpGet("https://apiv2.nobitex.ir/market/stats"))
        if(response.optString("status")!="ok")return emptyList()
        val stats=response.optJSONObject("stats")?:return emptyList()
        val out=mutableListOf<Market>();val keys=stats.keys()
        while(keys.hasNext()){
            val key=keys.next();val item=stats.optJSONObject(key)?:continue
            if(key=="global"||item.optBoolean("isClosed",false))continue
            val parts=key.split("-");if(parts.size!=2)continue
            val symbol=(parts[0]+if(parts[1].equals("rls",true))"IRT" else parts[1]).uppercase(Locale.ROOT)
            val price=item.optString("latest").toDoubleOrNull()?:item.optString("mark").toDoubleOrNull()?:continue
            if(!price.isFinite()||price<=0.0)continue
            val change=item.optString("dayChange").toDoubleOrNull()?.takeIf{it.isFinite()}?:0.0
            val volume=item.optString("volumeDst").toDoubleOrNull()?.takeIf{it.isFinite()&&it>=0.0}?:0.0
            out.add(Market(symbol,key.uppercase(Locale.ROOT),price,change,volume))
        }
        out.sortedByDescending{marketVolumeUsdt(it,out)}
    }catch(_:Exception){emptyList()}
}

internal fun fetchCandles(symbol:String,resolution:String):List<Candle>{
    val to=System.currentTimeMillis()/1000L
    val seconds=(resolution.toLongOrNull()?:15L)*60L
    return fetchCandlesRange(symbol,resolution,to-seconds*240L,to)
}

internal fun fetchCandlesRange(symbol:String,resolution:String,from:Long,to:Long):List<Candle>{
    if(from<=0L||to<=from)return emptyList()
    return try{
        val url="https://apiv2.nobitex.ir/market/udf/history?symbol="+symbol+"&resolution="+resolution+"&from="+from+"&to="+to
        val j=JSONObject(httpGet(url));if(j.optString("s")!="ok")return emptyList()
        val t=j.optJSONArray("t")?:return emptyList();val o=j.optJSONArray("o")?:return emptyList();val h=j.optJSONArray("h")?:return emptyList();val l=j.optJSONArray("l")?:return emptyList();val c=j.optJSONArray("c")?:return emptyList();val v=j.optJSONArray("v")
        val n=min(t.length(),min(o.length(),min(h.length(),min(l.length(),c.length()))));val out=ArrayList<Candle>(min(n,500))
        for(i in 0 until n){
            val candle=Candle(t.optLong(i),o.optDouble(i),h.optDouble(i),l.optDouble(i),c.optDouble(i),v?.optDouble(i)?:0.0)
            if(candle.time>=from&&candle.time<=to&&isValidCandle(candle))out.add(candle.copy(volume=(candle.volume.takeIf{it.isFinite()&&it>=0.0}?:0.0)))
        }
        out.distinctBy{it.time}.sortedBy{it.time}.takeLast(500)
    }catch(_:Exception){emptyList()}
}

internal fun isValidCandle(c:Candle):Boolean =
    c.time>0L&&c.open.isFinite()&&c.high.isFinite()&&c.low.isFinite()&&c.close.isFinite()&&
    c.volume.isFinite()&&c.volume>=0.0&&c.open>0.0&&c.high>0.0&&c.low>0.0&&c.close>0.0&&
    c.high>=max(c.open,c.close)&&c.low<=min(c.open,c.close)&&c.high>=c.low

private fun httpGet(address:String):String{
    val c=URL(address).openConnection() as HttpURLConnection
    c.requestMethod="GET";c.connectTimeout=6000;c.readTimeout=6000;c.setRequestProperty("Accept","application/json");c.setRequestProperty("User-Agent","TradeMohammad-Android")
    try{if(c.responseCode !in 200..299)throw IllegalStateException("HTTP "+c.responseCode);return c.inputStream.bufferedReader().use{it.readText()}}finally{c.disconnect()}
}

private fun analyze(one:List<Candle>,five:List<Candle>,fifteen:List<Candle>):Signal?{
    // Exclude the currently-forming candle so signals only use closed OHLC bars.
    val nowSeconds=System.currentTimeMillis()/1000L
    val oneClosed=closedCandles(one,1L,nowSeconds)
    val fiveClosed=closedCandles(five,5L,nowSeconds)
    val fifteenClosed=closedCandles(fifteen,15L,nowSeconds)
    if(oneClosed.size<30||fiveClosed.size<30||fifteenClosed.size<30)return null
    if(oneClosed.last().time+120L<nowSeconds||fiveClosed.last().time+600L<nowSeconds||fifteenClosed.last().time+1800L<nowSeconds)return null
    // The 15-minute candle is the decision timeframe; 5m confirms direction.
    // 1m is used only as a timing veto, never as the entry/stop price source.
    val primary=fifteenClosed
    val closes15=primary.map{it.close}
    val closes5=fiveClosed.map{it.close}
    val emaFast15=ema(closes15,9);val emaSlow15=ema(closes15,21)
    val emaFast5=ema(closes5,9);val emaSlow5=ema(closes5,21)
    val oneFast=ema(oneClosed.map{it.close},9);val oneSlow=ema(oneClosed.map{it.close},21)
    val direction15=when{closes15.last()>emaFast15&&emaFast15>emaSlow15->1;closes15.last()<emaFast15&&emaFast15<emaSlow15->-1;else->0}
    val direction5=when{closes5.last()>emaFast5&&emaFast5>emaSlow5->1;closes5.last()<emaFast5&&emaFast5<emaSlow5->-1;else->0}
    val direction1=when{oneClosed.last().close>oneFast&&oneFast>oneSlow->1;oneClosed.last().close<oneFast&&oneFast<oneSlow->-1;else->0}
    val r=rsi(closes15)
    val last=primary.last();val prev=primary[primary.lastIndex-1]
    val bull=last.close>last.open&&prev.close<prev.open&&last.close>=prev.open&&last.open<=prev.close
    val bear=last.close<last.open&&prev.close>prev.open&&last.close<=prev.open&&last.open>=prev.close
    val side=when{
        direction15==1&&direction5==1&&direction1>=0&&r in 48.0..69.0->"LONG"
        direction15==-1&&direction5==-1&&direction1<=0&&r in 31.0..52.0->"SHORT"
        else->"WAIT"
    }
    val score=when(side){
        "LONG"->(65+(if(bull)8 else 0)+(if(direction1==1)5 else 0)).coerceIn(0,95)
        "SHORT"->(65+(if(bear)8 else 0)+(if(direction1==-1)5 else 0)).coerceIn(0,95)
        else->40
    }
    val entry=last.close
    val atr=(averageTrueRange(primary,14)?:return null).coerceAtLeast(entry*0.001)
    val distance=atr*1.5
    val stop=if(side=="SHORT")entry+distance else entry-distance
    val target=if(side=="SHORT")entry-distance*2 else entry+distance*2
    val reason="مبنای ورود: کندل ۱۵ دقیقه • تأیید ۵ دقیقه • فیلتر ۱ دقیقه: "+direction1+" • RSI(15m) "+String.format(Locale.US,"%.1f",r)+" • "+(if(bull)"پوشای صعودی" else if(bear)"پوشای نزولی" else "EMA")
    return Signal(side,score,entry,stop,target,reason,last.time)
}
private fun ema(values:List<Double>,period:Int):Double{val k=2.0/(period+1.0);var x=values.take(period).average();values.drop(period).forEach{x=(it-x)*k+x};return x}
internal fun closedCandles(candles:List<Candle>,intervalMinutes:Long,nowSeconds:Long):List<Candle>{
    if(candles.isEmpty())return emptyList()
    val last=candles.last()
    return if(last.time+intervalMinutes*60L<=nowSeconds)candles else candles.dropLast(1)
}
internal fun averageTrueRange(candles:List<Candle>,period:Int=14):Double?{
    if(period<=0||candles.size<period+1)return null
    val trueRanges=mutableListOf<Double>()
    for(i in 1 until candles.size){
        val current=candles[i];val previousClose=candles[i-1].close
        if(!current.high.isFinite()||!current.low.isFinite()||!previousClose.isFinite())return null
        val trueRange=max(current.high-current.low,max(abs(current.high-previousClose),abs(current.low-previousClose)))
        if(!trueRange.isFinite()||trueRange<0.0)return null
        trueRanges.add(trueRange)
    }
    var atr=trueRanges.take(period).average()
    for(trueRange in trueRanges.drop(period))atr=(atr*(period-1)+trueRange)/period
    return atr.takeIf{it.isFinite()&&it>=0.0}
}

internal fun rsi(values:List<Double>):Double{
    val changes=values.zipWithNext{a,b->b-a}
    if(changes.size<14||changes.any{!it.isFinite()})return 50.0
    var averageGain=changes.take(14).sumOf{max(it,0.0)}/14.0
    var averageLoss=changes.take(14).sumOf{max(-it,0.0)}/14.0
    for(change in changes.drop(14)){
        averageGain=(averageGain*13.0+max(change,0.0))/14.0
        averageLoss=(averageLoss*13.0+max(-change,0.0))/14.0
    }
    if(averageGain<=1e-12&&averageLoss<=1e-12)return 50.0
    if(averageLoss<=1e-12)return 100.0
    if(averageGain<=1e-12)return 0.0
    val rs=averageGain/averageLoss
    return 100.0-100.0/(1.0+rs)
}
private fun marketVolumeUsdt(market:Market,markets:List<Market>):Double{
    if(market.symbol.endsWith("USDT",true))return market.volume.coerceAtLeast(0.0)
    if(market.symbol.endsWith("IRT",true)){
        val usdtIrt=markets.firstOrNull{it.symbol.equals("USDTIRT",true)}?.price?:return 0.0
        return if(usdtIrt>0.0)market.volume/usdtIrt else 0.0
    }
    return 0.0
}
private fun Long?.orZero():Long=this?:0L

internal fun quoteToUsdtRate(symbol:String,markets:List<Market>):Double{
    // Nobitex uses RLS (rial) as the API quote currency for IRT markets.
    // The USDTIRT quote is also in rials, so dividing quote PnL by it is unit-consistent.
    if(symbol.endsWith("IRT",ignoreCase=true)){
        return markets.firstOrNull{it.symbol.equals("USDTIRT",true)}?.price?.takeIf{it>0.0}?:0.0
    }
    if(symbol.endsWith("USDT",ignoreCase=true))return 1.0
    return 0.0
}

private fun formatCandleTime(seconds:Long):String=java.text.SimpleDateFormat("MM/dd HH:mm",Locale.getDefault()).format(java.util.Date(seconds*1000L))
private fun formatPrice(v:Double):String{
    val decimals=when{v>=1_000_000.0->0;v>=100.0->2;v>=1.0->4;v>=0.01->6;else->8}
    return String.format(Locale.US,"%,."+decimals+"f",v).replace(" ","")
}
internal fun resolveDemoExitPrice(position:DemoPosition,livePrice:Double?,livePriceFresh:Boolean,completedCandles:List<Candle>):Double?{
    val firstTouched=completedCandles.firstOrNull{c->
        if(position.side=="LONG")c.low<=position.stop||c.high>=position.target
        else c.high>=position.stop||c.low<=position.target
    }
    val candleExit=firstTouched?.let{c->
        val stop=if(position.side=="LONG")c.low<=position.stop else c.high>=position.stop
        if(stop){
            if(position.side=="LONG"&&c.open<position.stop)c.open
            else if(position.side=="SHORT"&&c.open>position.stop)c.open
            else position.stop
        }else position.target
    }
    val live=livePrice?.takeIf{livePriceFresh&&it.isFinite()&&it>0.0}
    val stopNow=live!=null&&(if(position.side=="LONG")live<=position.stop else live>=position.stop)
    val targetNow=live!=null&&(if(position.side=="LONG")live>=position.target else live<=position.target)
    return candleExit?:when{stopNow->live;targetNow->position.target;else->null}
}

internal fun rebaseSignal(signal:Signal,currentPrice:Double):Signal{
    if(!currentPrice.isFinite()||currentPrice<=0.0)return signal
    val originalStopDistance=abs(signal.entry-signal.stop)
    val originalTargetDistance=abs(signal.target-signal.entry)
    val largestDistance=max(originalStopDistance,originalTargetDistance)
    val scale=if(largestDistance>currentPrice*0.5)currentPrice*0.5/largestDistance else 1.0
    val stopDistance=originalStopDistance*scale
    val targetDistance=originalTargetDistance*scale
    val stop=if(signal.side=="SHORT")currentPrice+stopDistance else currentPrice-stopDistance
    val target=if(signal.side=="SHORT")currentPrice-targetDistance else currentPrice+targetDistance
    return signal.copy(entry=currentPrice,stop=stop,target=target)
}
internal fun learnerMayInfluence(samples:Int,validationSamples:Int,validationAccuracy:Double):Boolean = samples>=30&&validationSamples>=20&&validationAccuracy.isFinite()&&validationAccuracy>=0.55

internal fun applyEntrySlippage(signal:Signal,slippagePercent:Double):Signal?{
    if(!slippagePercent.isFinite()||slippagePercent<0.0||slippagePercent>5.0||
        !signal.entry.isFinite()||signal.entry<=0.0||
        !signal.stop.isFinite()||!signal.target.isFinite())return null
    val fraction=slippagePercent/100.0
    val adjustedEntry=when(signal.side){
        "LONG"->signal.entry*(1.0+fraction)
        "SHORT"->signal.entry*(1.0-fraction)
        else->return null
    }
    // Stop and target remain at their strategy levels. Slippage changes the fill,
    // not the planned exit orders; reject a fill that has already crossed either level.
    return signal.copy(entry=adjustedEntry).takeIf{it.entry.isFinite()&&it.entry>0.0&&it.stop>0.0&&it.target>0.0&&
        (if(it.side=="LONG")it.stop<it.entry&&it.target>it.entry else it.stop>it.entry&&it.target<it.entry)}
}

internal fun nextCompletedCandleCursor(currentFrom:Long,completed:List<Candle>):Long =
    completed.maxOfOrNull{it.time}?.plus(60L) ?: currentFrom

internal fun mergeCandles(first:List<Candle>,second:List<Candle>):List<Candle>{
    val byTime=LinkedHashMap<Long,Candle>()
    first.forEach{byTime[it.time]=it}
    // Later WebSocket updates must replace the older REST copy of the same candle.
    second.forEach{byTime[it.time]=it}
    return byTime.values.sortedBy{it.time}.takeLast(240)
}

internal data class DemoSettlement(val exitPrice:Double,val grossPnlUsdt:Double,val feeUsdt:Double,val netPnlUsdt:Double)

internal fun calculateDemoSettlement(position:DemoPosition,rawExitPrice:Double,feePercent:Double,slippagePercent:Double,quoteToUsdt:Double):DemoSettlement{
    if(!rawExitPrice.isFinite()||rawExitPrice<=0.0||!feePercent.isFinite()||feePercent<0.0||
        !slippagePercent.isFinite()||slippagePercent<0.0||!quoteToUsdt.isFinite()||quoteToUsdt<=0.0)
        return DemoSettlement(rawExitPrice,0.0,0.0,0.0)
    val slip=slippagePercent/100.0
    val exit=if(position.side=="LONG")rawExitPrice*(1.0-slip) else rawExitPrice*(1.0+slip)
    val grossQuote=if(position.side=="LONG")(exit-position.entry)*position.quantity else(position.entry-exit)*position.quantity
    val gross=grossQuote/quoteToUsdt
    val fees=((position.entry*position.quantity+exit*position.quantity)/quoteToUsdt)*(feePercent/100.0)
    return DemoSettlement(exit,gross,fees,gross-fees)
}

internal fun calculateDemoQuantity(
    balanceUsdt:Double,riskPercent:Double,entry:Double,stop:Double,quoteToUsdt:Double,
    feePercent:Double=0.0,slippagePercent:Double=0.0
):Double{
    if(!balanceUsdt.isFinite()||!riskPercent.isFinite()||!entry.isFinite()||!stop.isFinite()||
        !quoteToUsdt.isFinite()||!feePercent.isFinite()||!slippagePercent.isFinite())return 0.0
    if(balanceUsdt<=0.0||riskPercent<=0.0||entry<=0.0||stop<=0.0||stop==entry||quoteToUsdt<=0.0||
        feePercent !in 0.0..1.0||slippagePercent !in 0.0..0.5)return 0.0
    val equityQuote=balanceUsdt*quoteToUsdt
    val slip=slippagePercent/100.0
    val fee=feePercent/100.0
    val adverseStopFill=if(stop<entry)stop*(1.0-slip) else stop*(1.0+slip)
    val grossLossPerUnit=abs(entry-adverseStopFill)
    val feePerUnit=(entry+adverseStopFill)*fee
    val riskPerUnit=grossLossPerUnit+feePerUnit
    if(!equityQuote.isFinite()||!riskPerUnit.isFinite()||riskPerUnit<=0.0)return 0.0
    val riskQuantity=(equityQuote*riskPercent/100.0)/riskPerUnit
    val maxSpotQuantity=equityQuote/entry
    return min(riskQuantity,maxSpotQuantity).takeIf{it.isFinite()&&it>0.0}?:0.0
}
private fun formatDuration(ms:Long):String{
    val total=(ms/1000).coerceAtLeast(0L);val h=total/3600;val m=(total%3600)/60;val sec=total%60
    return if(h>0)"${h}س ${m}د" else if(m>0)"${m}د ${sec}ث" else "${sec}ث"
}

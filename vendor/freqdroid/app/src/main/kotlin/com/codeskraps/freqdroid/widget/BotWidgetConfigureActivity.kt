package com.codeskraps.freqdroid.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.lifecycle.lifecycleScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.applySystemBarStyle
import com.codeskraps.freqdroid.feature.common.ui.App
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

/**
 * Widget configuration activity launched by the system when the user drops a
 * [BotWidget] on their home screen. Lists the aggregate "Summary" option plus
 * every enabled bot; on selection, persists the choice via [writeWidgetSelection]
 * and finishes with [Activity.RESULT_OK].
 */
class BotWidgetConfigureActivity : ComponentActivity() {

    private val botLocal: BotLocalDataSource by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val appWidgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID

        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        setResult(Activity.RESULT_CANCELED)

        setContent {
            App(onDarkThemeChange = ::applySystemBarStyle) {
                ConfigureScreen(
                    loadBots = { botLocal.getEnabledBots() },
                    onPicked = { selection ->
                        finishWithSelection(appWidgetId, selection)
                    }
                )
            }
        }
    }

    private fun finishWithSelection(appWidgetId: Int, selection: PickedSelection) {
        lifecycleScope.launch {
            val glanceId = GlanceAppWidgetManager(this@BotWidgetConfigureActivity)
                .getGlanceIdBy(appWidgetId)
            when (selection) {
                PickedSelection.Summary -> writeWidgetSelection(
                    this@BotWidgetConfigureActivity, glanceId, BotWidgetPrefs.SELECTION_SUMMARY, null
                )
                is PickedSelection.Bot -> writeWidgetSelection(
                    this@BotWidgetConfigureActivity, glanceId, BotWidgetPrefs.SELECTION_BOT, selection.botId
                )
            }
            BotWidget().update(this@BotWidgetConfigureActivity, glanceId)

            val result = Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            setResult(Activity.RESULT_OK, result)
            finish()
        }
    }
}

private sealed class PickedSelection {
    data object Summary : PickedSelection()
    data class Bot(val botId: Long) : PickedSelection()
}

@Composable
private fun ConfigureScreen(
    loadBots: suspend () -> List<Bot>,
    onPicked: (PickedSelection) -> Unit
) {
    var bots by remember { mutableStateOf<List<Bot>>(emptyList()) }

    LaunchedEffect(Unit) { bots = loadBots() }

    Scaffold { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "Choose widget source",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(4.dp))

            PickerRow(
                primary = "All bots",
                secondary = "Every bot that's turned on",
                onClick = { onPicked(PickedSelection.Summary) }
            )

            HorizontalDivider()

            if (bots.isEmpty()) {
                Text(
                    text = "No enabled bots — add or enable a bot to show here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(bots, key = { it.id }) { bot ->
                        PickerRow(
                            primary = bot.name,
                            secondary = bot.apiUrl,
                            onClick = { onPicked(PickedSelection.Bot(bot.id)) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(primary: String, secondary: String?, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(text = primary, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (!secondary.isNullOrBlank()) {
                Text(
                    text = secondary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

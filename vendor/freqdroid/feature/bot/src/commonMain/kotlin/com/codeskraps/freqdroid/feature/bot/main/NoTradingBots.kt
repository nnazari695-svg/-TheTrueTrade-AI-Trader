package com.codeskraps.freqdroid.feature.bot.main

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.ChromeAction
import com.codeskraps.freqdroid.feature.common.navigation.ChromeIcon
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.LocalWideShell
import com.codeskraps.freqdroid.feature.common.navigation.ProvideChrome
import com.codeskraps.freqdroid.feature.common.navigation.ScreenChrome
import com.codeskraps.freqdroid.feature.common.ui.LocalBottomBarPadding

/** Bots, Pairs and Stats ([title]) while only backtest servers are saved. */
@Composable
internal fun NoTradingBots(title: String) {
    val navigator = LocalAppNavigator.current
    ProvideChrome(
        ScreenChrome(
            title = title,
            items = listOfNotNull(
                ChromeAction(ChromeIcon.Settings, "Settings", onClick = { navigator.push(AppRoute.Settings) })
                    .takeUnless { LocalWideShell.current }
            )
        )
    )
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp).padding(bottom = LocalBottomBarPadding.current),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("No trading bots yet", style = MaterialTheme.typography.titleMedium)
        Text(
            "Only backtest servers are saved. They're in the Backtest tab.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Button(onClick = { navigator.push(AppRoute.BotSetup()) }) { Text("Add bot") }
    }
}

package com.codeskraps.freqdroid.feature.dashboard.scope

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import kotlinx.coroutines.flow.map
import org.koin.compose.koinInject

/** The enabled bots, in the user's order, for the Stats tab's bot pills. */
@Composable
internal fun rememberEnabledBots(): List<Bot> {
    val botDataSource: BotLocalDataSource = koinInject()
    val bots by remember { botDataSource.observeBots().map { bots -> bots.filter { it.isEnabled } } }
        .collectAsState(initial = emptyList())
    return bots
}

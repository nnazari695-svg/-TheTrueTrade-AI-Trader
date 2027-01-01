package com.codeskraps.freqdroid.feature.bot.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach

class BotChannelsViewModel(
    botLocalDataSource: BotLocalDataSource
) : ViewModel() {

    private val _bots = MutableStateFlow<List<Bot>>(emptyList())
    val bots: StateFlow<List<Bot>> = _bots.asStateFlow()

    init {
        botLocalDataSource.observeBots()
            .onEach { _bots.value = it }
            .launchIn(viewModelScope)
    }
}

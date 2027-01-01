package com.codeskraps.freqdroid.feature.common.screens.botconfig

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.model.Bot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class BotConfigViewModel(
    private val remoteDataSource: BotStatsRemoteDataSource,
    private val botLocalDataSource: BotLocalDataSource
) : ViewModel() {

    private val _state = MutableStateFlow(BotConfigState())
    val state: StateFlow<BotConfigState> = _state.asStateFlow()

    private var currentBot: Bot? = null

    fun setBot(bot: Bot) {
        if (currentBot?.id == bot.id && _state.value.info != null) return
        currentBot = bot
        _state.update { it.copy(info = null, sysInfo = null, isLoading = true, error = null) }
        viewModelScope.launch { fetch() }
    }

    fun setBotById(botId: Long) {
        if (currentBot?.id == botId && _state.value.info != null) return
        _state.update { it.copy(info = null, sysInfo = null, isLoading = true, error = null) }
        viewModelScope.launch {
            val bot = botLocalDataSource.getBotById(botId)
            if (bot == null) {
                _state.update { it.copy(isLoading = false, error = "Bot not found") }
                return@launch
            }
            currentBot = bot
            fetch()
        }
    }

    fun refresh() {
        viewModelScope.launch { fetch() }
    }

    private suspend fun fetch() {
        val bot = currentBot ?: return
        // Alongside, not part of the config: a failure only leaves the Host section out.
        viewModelScope.launch {
            val sys = try {
                remoteDataSource.fetchSysInfo(bot)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            _state.update { it.copy(sysInfo = sys) }
        }
        try {
            val info = remoteDataSource.fetchGeneralInfo(bot)
            _state.update { it.copy(info = info, isLoading = false, error = null) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.update { it.copy(isLoading = false, error = e.message) }
        }
    }
}

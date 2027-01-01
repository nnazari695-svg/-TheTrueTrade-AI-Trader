package com.codeskraps.freqdroid.feature.bot.botsetup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.codeskraps.freqdroid.domain.analytics.UsageStats
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.model.DemoBot
import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.datasource.BotStatsRemoteDataSource
import com.codeskraps.freqdroid.domain.usecase.SyncNewBotTradesUseCase
import com.codeskraps.freqdroid.feature.common.ui.BOT_PALETTE
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * The colour for a bot added next to [existing] bots' colours: none for the first bot (the theme's
 * primary), else the first of [BOT_PALETTE] none of them has, cycling once all are taken.
 */
internal fun nextBotColor(existing: List<String?>): String? {
    if (existing.isEmpty()) return null
    val used = existing.mapNotNull { it?.uppercase() }.toSet()
    return BOT_PALETTE.firstOrNull { it.uppercase() !in used } ?: BOT_PALETTE[existing.size % BOT_PALETTE.size]
}

class BotSetupViewModel(
    private val botLocalDataSource: BotLocalDataSource,
    private val syncNewBotTrades: SyncNewBotTradesUseCase,
    private val botStatsRemoteDataSource: BotStatsRemoteDataSource,
    private val usageStats: UsageStats = UsageStats.NoOp,
) : ViewModel() {

    companion object {
        /** Saving waits this long at most to learn a server's kind. */
        private val KIND_TIMEOUT = 5.seconds
        private val API_V1_SUFFIX = Regex("/api/v1/?$")
    }

    private fun normalizeUrl(raw: String): String =
        raw.trim().trimEnd('/').replace(API_V1_SUFFIX, "")

    private val _state = MutableStateFlow(BotSetupState())
    val state: StateFlow<BotSetupState> = _state.asStateFlow()

    private var colorSuggested = false

    /**
     * Adding a bot next to others: preselects the first colour none of them has, so their badges
     * tell them apart. Once: coming back to the screen keeps what the user picked, Default too.
     */
    fun suggestColor() {
        if (colorSuggested || _state.value.editingBotId != null) return
        colorSuggested = true
        viewModelScope.launch {
            val color = nextBotColor(botLocalDataSource.getAllBots().map { it.color })
            _state.update { if (it.color == null) it.copy(color = color) else it }
        }
    }

    /**
     * Fills the form from the stored bot, once: the screen calls this again when it comes back
     * (rotation, returning to the app), which must not overwrite what the user has typed.
     */
    fun loadBot(botId: Long) {
        if (_state.value.editingBotId == botId) return
        viewModelScope.launch {
            val bot = botLocalDataSource.getBotById(botId)
            if (bot == null) {
                _state.update { it.copy(error = "This bot no longer exists") }
                return@launch
            }
            loadBot(bot)
        }
    }

    private fun loadBot(bot: Bot) {
        _state.update {
            it.copy(
                editingBotId = bot.id,
                name = bot.name,
                apiUrl = bot.apiUrl,
                username = bot.username,
                password = bot.password,
                color = bot.color,
                error = if (bot.needsCredentials) {
                    "The saved password couldn't be restored on this device. Enter it again."
                } else null
            )
        }
    }

    fun onNameChange(value: String) {
        _state.update { it.copy(name = value) }
    }

    fun onApiUrlChange(value: String) {
        _state.update { it.copy(apiUrl = value, detectedKind = null) }
    }

    fun onUsernameChange(value: String) {
        _state.update { it.copy(username = value, detectedKind = null) }
    }

    fun onPasswordChange(value: String) {
        _state.update { it.copy(password = value, detectedKind = null) }
    }

    fun onColorChange(value: String?) {
        _state.update { it.copy(color = value) }
    }

    fun snackbarMessageShown() {
        _state.update { it.copy(snackbarMessage = null) }
    }

    fun testConnection() {
        val current = _state.value
        if (current.apiUrl.isBlank() || current.username.isBlank() || current.password.isBlank()) {
            _state.update { it.copy(error = "URL, username and password are required to test") }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(isTesting = true, error = null, detectedKind = null) }
            try {
                val url = normalizeUrl(current.apiUrl)
                val kind = botStatsRemoteDataSource.testConnection(url, current.username.trim(), current.password.trim())
                _state.update {
                    // Typed over while it ran: this is about the old address.
                    val same = it.apiUrl == current.apiUrl && it.username == current.username && it.password == current.password
                    it.copy(isTesting = false, snackbarMessage = "Connection successful", detectedKind = kind.takeIf { same })
                }
            } catch (e: Exception) {
                _state.update { it.copy(isTesting = false, error = e.message ?: "Connection failed") }
            }
        }
    }

    /** Adds the built-in demo bot (a simulated FreqTrade answered inside the app). */
    fun addDemoBot() {
        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                if (botLocalDataSource.existsByUrl(DemoBot.API_URL)) {
                    _state.update {
                        it.copy(isLoading = false, snackbarMessage = "The demo bot is already in your bot list")
                    }
                    return@launch
                }
                val color = nextBotColor(botLocalDataSource.getAllBots().map { it.color })
                val newId = botLocalDataSource.insertBot(DemoBot.newBot().copy(color = color))
                // Only whether it was the demo bot: never a bot's name, URL or login
                usageStats.trackEvent("bot_added", mapOf("demo" to true))
                syncNewBotTrades(newId)
                _state.update { it.copy(isLoading = false, isSaved = true) }
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = e.message ?: "Failed to add the demo bot") }
            }
        }
    }

    /**
     * What the server at [url] is: the connection test's answer, else asked now. Null when it doesn't
     * answer within [KIND_TIMEOUT]: a bot can be saved while it's off.
     */
    private suspend fun detectKind(current: BotSetupState, url: String): BotKind? =
        current.detectedKind ?: withTimeoutOrNull(KIND_TIMEOUT) {
            try {
                botStatsRemoteDataSource.testConnection(url, current.username.trim(), current.password.trim())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
        }

    fun saveBot() {
        val current = _state.value
        if (current.name.isBlank() || current.apiUrl.isBlank() ||
            current.username.isBlank() || current.password.isBlank()
        ) {
            _state.update { it.copy(error = "All fields are required") }
            return
        }

        viewModelScope.launch {
            _state.update { it.copy(isLoading = true, error = null) }
            try {
                val trimmedUrl = normalizeUrl(current.apiUrl)
                val editingId = current.editingBotId
                if (editingId != null) {
                    // Update existing bot
                    val existing = botLocalDataSource.getBotById(editingId)
                    if (existing != null) {
                        // Only a new name or colour: the server isn't asked, as its kind changing
                        // would move the bot and drop its trades unannounced.
                        val sameServer = existing.apiUrl == trimmedUrl &&
                            existing.username == current.username.trim() && existing.password == current.password.trim()
                        val kind = (if (sameServer) current.detectedKind else detectKind(current, trimmedUrl))
                            // No answer: as it was, unless it's another server now.
                            ?: existing.kind.takeIf { existing.apiUrl == trimmedUrl } ?: BotKind.TRADING
                        botLocalDataSource.updateBot(
                            existing.copy(
                                name = current.name.trim(),
                                apiUrl = trimmedUrl,
                                username = current.username.trim(),
                                password = current.password.trim(),
                                color = current.color,
                                kind = kind
                            )
                        )
                        if (kind == BotKind.TRADING && existing.kind != kind && existing.isEnabled) syncNewBotTrades(editingId)
                    }
                    _state.update { it.copy(isLoading = false, isSaved = true) }
                } else {
                    // Insert new bot
                    if (botLocalDataSource.existsByUrl(trimmedUrl)) {
                        _state.update {
                            it.copy(isLoading = false, snackbarMessage = "A bot with this URL already exists")
                        }
                        return@launch
                    }
                    val kind = detectKind(current, trimmedUrl) ?: BotKind.TRADING
                    val newId = botLocalDataSource.insertBot(
                        Bot(
                            name = current.name.trim(),
                            apiUrl = trimmedUrl,
                            username = current.username.trim(),
                            password = current.password.trim(),
                            color = current.color,
                            kind = kind
                        )
                    )
                    usageStats.trackEvent("bot_added", mapOf("demo" to false))
                    // Full trade sync for the new bot, outside viewModelScope: this screen
                    // closes on isSaved, which would cancel it. Don't block navigation on it.
                    if (kind == BotKind.TRADING) syncNewBotTrades(newId)
                    _state.update { it.copy(isLoading = false, isSaved = true) }
                }
            } catch (e: Exception) {
                _state.update { it.copy(isLoading = false, error = e.message ?: "Failed to save bot") }
            }
        }
    }
}

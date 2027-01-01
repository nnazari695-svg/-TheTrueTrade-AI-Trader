package com.codeskraps.freqdroid.feature.bot.botsetup

import com.codeskraps.freqdroid.domain.model.BotKind
import com.codeskraps.freqdroid.domain.util.isCleartextToPublicHost

data class BotSetupState(
    val name: String = "",
    val apiUrl: String = "https://",
    val username: String = "",
    val password: String = "",
    /** "#RRGGBB", or null for the theme's primary colour. */
    val color: String? = null,
    val isLoading: Boolean = false,
    val isTesting: Boolean = false,
    val error: String? = null,
    val isSaved: Boolean = false,
    val snackbarMessage: String? = null,
    val editingBotId: Long? = null,
    /** What the last connection test or save found at this address and login; null when not known. */
    val detectedKind: BotKind? = null
) {
    /** Plain http:// to a public host: show a (non-blocking) warning under the URL field. */
    val showCleartextWarning: Boolean get() = isCleartextToPublicHost(apiUrl)
}

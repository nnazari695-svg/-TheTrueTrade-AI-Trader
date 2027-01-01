package com.codeskraps.freqdroid.domain.model

data class Bot(
    val id: Long = 0,
    val name: String,
    val apiUrl: String,
    val username: String,
    val password: String,
    val isEnabled: Boolean = true,
    val sortOrder: Int = 0,
    /** The colour the user gave the bot ("#RRGGBB"), or null for the theme's primary colour. */
    val color: String? = null,
    /**
     * The stored password could not be read back: it's missing after a restore to
     * another device, or its Keystore key is gone. [password] is then empty and the
     * bot reports [BotStatus.UNAUTHORIZED] until the user enters it again.
     */
    val needsCredentials: Boolean = false,
    /** Whether it trades or runs backtests, as its server last said. */
    val kind: BotKind = BotKind.TRADING
) {
    // Keep the password out of logs and crash reports.
    override fun toString(): String =
        "Bot(id=$id, name=$name, apiUrl=$apiUrl, username=$username, password=***, " +
            "isEnabled=$isEnabled, sortOrder=$sortOrder, color=$color, needsCredentials=$needsCredentials, kind=$kind)"
}

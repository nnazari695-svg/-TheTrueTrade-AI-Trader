package com.codeskraps.freqdroid.core.local.secure

import com.codeskraps.freqdroid.domain.model.Bot

/** Bot passwords in the [SecureStore], keyed by bot id. */
class BotCredentials(private val store: SecureStore) {

    fun read(botId: Long): SecretRead = store.read(passwordKey(botId))

    fun write(botId: Long, password: String) = store.write(passwordKey(botId), password)

    fun delete(botId: Long) = store.delete(passwordKey(botId))

    /**
     * Fills in [Bot.password]. A password that is missing or can't be decrypted
     * leaves it empty and sets [Bot.needsCredentials], which reports the bot as
     * UNAUTHORIZED until the user enters the password again.
     */
    fun attachTo(bot: Bot): Bot = when (val read = read(bot.id)) {
        is SecretRead.Value -> bot.copy(password = read.value, needsCredentials = false)
        SecretRead.Missing, SecretRead.Unreadable -> bot.copy(password = "", needsCredentials = true)
    }

    companion object {
        fun passwordKey(botId: Long) = "bot_password_$botId"
    }
}

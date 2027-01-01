package com.codeskraps.freqdroid.core.local.secure

import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase

/**
 * Moves the passwords older versions kept in plaintext into the [SecureStore].
 *
 * Migration 7 parks each bot's password in settingsEntity as
 * `legacy_bot_password_<id>`, because SQL can't encrypt. The ntfy password has
 * always been the `ntfy_password` settings row. This runs whenever the database
 * opens. It does nothing once both are gone, and a row whose write fails is kept
 * and retried on the next launch.
 *
 * Afterwards it VACUUMs, so the deleted rows and the dropped password columns
 * don't linger in free pages of the file.
 */
class LegacyCredentialMigrator(
    private val database: FreqDroidDatabase,
    private val driver: SqlDriver,
    private val store: SecureStore,
) {

    /** Returns how many secrets were moved. */
    fun migrate(): Int {
        val settings = database.settingsQueries
        val legacyBots = settings.selectLegacyBotPasswords().executeAsList()
        val ntfyPassword = settings.selectByKey(NTFY_PASSWORD_KEY).executeAsOneOrNull()
        if (legacyBots.isEmpty() && ntfyPassword == null) return 0

        var moved = 0
        legacyBots.forEach { row ->
            val botId = row.key.removePrefix(LEGACY_BOT_PASSWORD_PREFIX).toLongOrNull()
            val stored = botId == null || runCatching {
                store.write(BotCredentials.passwordKey(botId), row.value_)
            }.isSuccess
            if (stored) {
                settings.deleteByKey(row.key)
                if (botId != null) moved++
            }
        }
        if (ntfyPassword != null) {
            val stored = ntfyPassword.isEmpty() ||
                runCatching { store.write(NTFY_PASSWORD_KEY, ntfyPassword) }.isSuccess
            if (stored) {
                settings.deleteByKey(NTFY_PASSWORD_KEY)
                if (ntfyPassword.isNotEmpty()) moved++
            }
        }
        scrubFreePages()
        return moved
    }

    private fun scrubFreePages() {
        // Best effort: a failed VACUUM leaves the old pages, it must not stop the app.
        runCatching { driver.execute(null, "VACUUM", 0) }
        runCatching {
            // Returns a row, so it has to go through executeQuery on Android.
            driver.executeQuery(null, "PRAGMA wal_checkpoint(TRUNCATE)", { QueryResult.Unit }, 0)
        }
    }

    companion object {
        const val LEGACY_BOT_PASSWORD_PREFIX = "legacy_bot_password_"

        /** Same key in the settings table (legacy) and the [SecureStore]. */
        const val NTFY_PASSWORD_KEY = "ntfy_password"
    }
}

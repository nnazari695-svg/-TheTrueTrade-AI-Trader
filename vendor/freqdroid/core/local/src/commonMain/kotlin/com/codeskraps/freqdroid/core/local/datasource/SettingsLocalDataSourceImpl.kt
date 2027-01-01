package com.codeskraps.freqdroid.core.local.datasource

import com.codeskraps.freqdroid.core.local.db.FreqDroidDatabase
import com.codeskraps.freqdroid.core.local.secure.SecureStore
import com.codeskraps.freqdroid.core.local.secure.valueOrNull
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource

class SettingsLocalDataSourceImpl(
    private val database: FreqDroidDatabase,
    private val secureStore: SecureStore
) : SettingsLocalDataSource {

    override fun getString(key: String, default: String): String =
        database.settingsQueries.selectByKey(key).executeAsOneOrNull() ?: default

    override fun putString(key: String, value: String) {
        database.settingsQueries.upsert(key, value)
    }

    override fun getSecret(key: String): String? = secureStore.read(key).valueOrNull()

    override fun putSecret(key: String, value: String) {
        if (value.isEmpty()) secureStore.delete(key) else secureStore.write(key, value)
    }
}

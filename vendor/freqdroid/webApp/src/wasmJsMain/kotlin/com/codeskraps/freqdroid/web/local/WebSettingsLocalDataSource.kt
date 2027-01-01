package com.codeskraps.freqdroid.web.local

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource

/**
 * Settings in [storage] (localStorage) under `freqdroid.setting.<key>`, the same keys as the
 * phones' settings table; secrets (the ntfy password) through [secrets], encrypted.
 */
class WebSettingsLocalDataSource(
    private val storage: KeyValueStorage,
    private val secrets: WebSecretStore
) : SettingsLocalDataSource {

    override fun getString(key: String, default: String): String = storage.get(PREFIX + key) ?: default
    override fun putString(key: String, value: String) = storage.set(PREFIX + key, value)

    /** Forgets [key], so [getString] gives its default again. */
    fun remove(key: String) = storage.remove(PREFIX + key)

    override fun getSecret(key: String): String? = secrets.get(key)
    override fun putSecret(key: String, value: String) = secrets.put(key, value)

    private companion object {
        const val PREFIX = "freqdroid.setting."
    }
}

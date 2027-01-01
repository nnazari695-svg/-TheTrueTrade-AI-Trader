package com.codeskraps.freqdroid.domain.datasource

interface SettingsLocalDataSource {
    fun getString(key: String, default: String): String
    fun putString(key: String, value: String)

    /**
     * Secrets (passwords) bypass the settings table and are kept encrypted in the
     * platform secure store. Null when nothing is stored or it can't be decrypted.
     */
    fun getSecret(key: String): String?

    /** Stores [value] encrypted. An empty value deletes the secret. */
    fun putSecret(key: String, value: String)
}

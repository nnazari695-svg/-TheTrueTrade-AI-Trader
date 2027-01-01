package com.codeskraps.freqdroid.core.local.secure

/**
 * In-memory [SecureStore]. Keys in [unreadable] behave like entries whose
 * Keystore key is gone; keys in [failingWrites] throw on write.
 */
class FakeSecureStore : SecureStore {
    val values = mutableMapOf<String, String>()
    val unreadable = mutableSetOf<String>()
    val failingWrites = mutableSetOf<String>()

    override fun read(key: String): SecretRead = when {
        key in unreadable -> SecretRead.Unreadable
        key in values -> SecretRead.Value(values.getValue(key))
        else -> SecretRead.Missing
    }

    override fun write(key: String, value: String) {
        if (key in failingWrites) error("Keystore unavailable")
        unreadable -= key
        values[key] = value
    }

    override fun delete(key: String) {
        unreadable -= key
        values -= key
    }
}

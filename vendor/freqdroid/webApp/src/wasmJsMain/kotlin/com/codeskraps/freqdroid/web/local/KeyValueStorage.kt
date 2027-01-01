package com.codeskraps.freqdroid.web.local

import kotlinx.browser.localStorage

/** String storage that survives a reload: [BrowserLocalStorage] in the app, a map in tests. */
interface KeyValueStorage {
    fun get(key: String): String?
    fun set(key: String, value: String)
    fun remove(key: String)
    fun keys(): List<String>
}

/**
 * The browser's localStorage for this site. Where it isn't available or is full (some private
 * windows, a quota), writes are dropped and reads find nothing, so the app still runs for the
 * session.
 */
object BrowserLocalStorage : KeyValueStorage {
    override fun get(key: String): String? = try { localStorage.getItem(key) } catch (_: Throwable) { null }

    override fun set(key: String, value: String) {
        try { localStorage.setItem(key, value) } catch (_: Throwable) { }
    }

    override fun remove(key: String) {
        try { localStorage.removeItem(key) } catch (_: Throwable) { }
    }

    override fun keys(): List<String> = try {
        (0 until localStorage.length).mapNotNull { localStorage.key(it) }
    } catch (_: Throwable) {
        emptyList()
    }
}

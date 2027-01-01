package com.codeskraps.freqdroid.web.local

/** In memory, for tests. */
class MapKeyValueStorage : KeyValueStorage {
    val map = linkedMapOf<String, String>()
    override fun get(key: String): String? = map[key]
    override fun set(key: String, value: String) { map[key] = value }
    override fun remove(key: String) { map.remove(key) }
    override fun keys(): List<String> = map.keys.toList()
}

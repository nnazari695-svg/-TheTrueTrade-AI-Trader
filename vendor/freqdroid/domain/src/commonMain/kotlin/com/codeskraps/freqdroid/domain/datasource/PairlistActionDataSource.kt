package com.codeskraps.freqdroid.domain.datasource

interface PairlistActionDataSource {
    /** Adds the given pair to the bot's blacklist. Returns the updated blacklist. */
    suspend fun addToBlacklist(botId: Long, pair: String): List<String>

    /** Removes the given pair from the bot's blacklist. Returns the updated blacklist. */
    suspend fun removeFromBlacklist(botId: Long, pair: String): List<String>
}

package com.codeskraps.freqdroid.domain.datasource

import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.CandleJob
import com.codeskraps.freqdroid.domain.model.CandleRequest
import com.codeskraps.freqdroid.domain.model.CandleStore

/** Downloading candles from the exchange to a FreqTrade webserver. It runs one download at a time and can't stop one. */
interface CandleDownloadDataSource {
    suspend fun store(server: Bot): CandleStore

    /**
     * Starts one and gives its id. Of a pair and timeframe the server has already, FreqTrade gets only
     * what comes after them or, with [earlier], only what comes before.
     */
    suspend fun start(server: Bot, request: CandleRequest, earlier: Boolean): String

    suspend fun job(server: Bot, id: String): CandleJob

    /** The id of the one that's running, whoever asked for it; null without one, or from a server too old to say. */
    suspend fun running(server: Bot): String?
}

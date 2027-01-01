package com.codeskraps.freqdroid.domain.datasource

import com.codeskraps.freqdroid.domain.model.BacktestJob
import com.codeskraps.freqdroid.domain.model.BacktestRequest
import com.codeskraps.freqdroid.domain.model.BacktestSetup
import com.codeskraps.freqdroid.domain.model.BacktestStrategy
import com.codeskraps.freqdroid.domain.model.Bot

/** Running a backtest on a FreqTrade webserver. It runs one at a time, whoever asked for it. */
interface BacktestJobDataSource {
    suspend fun setup(server: Bot): BacktestSetup

    /**
     * Loads [name] on the server, so it fails for a strategy with an error in it. A trading bot answers too, for the
     * strategy it runs, as it was when it started.
     */
    suspend fun strategy(server: Bot, name: String): BacktestStrategy

    /** Throws when the server refuses, as it does while another backtest or analysis runs. */
    suspend fun start(server: Bot, request: BacktestRequest)

    /** How the last one is doing. Once it has ended the answer holds the whole result, so ask only until then. */
    suspend fun job(server: Bot): BacktestJob

    /** Whether one is running, from a small answer; false from a server too old to say. */
    suspend fun isRunning(server: Bot): Boolean

    /** Asks it to stop. FreqTrade forgets that while it loads the candles, so ask until it has. */
    suspend fun stop(server: Bot)
}

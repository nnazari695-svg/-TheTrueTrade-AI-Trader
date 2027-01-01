package com.codeskraps.freqdroid.domain.datasource

interface BotControlDataSource {
    suspend fun startTrading(botId: Long): String
    suspend fun stopTrading(botId: Long): String
    suspend fun stopBuy(botId: Long): String
    suspend fun reloadConfig(botId: Long): String
    suspend fun forceExitAll(botId: Long): String
}

package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource
import com.codeskraps.freqdroid.domain.model.TradeCustomData

/** What the strategy stored on a trade, fetched with the trade and not cached. */
class GetTradeCustomDataUseCase(
    private val remoteDataSource: TradeRemoteDataSource
) {
    suspend operator fun invoke(botId: Long, tradeId: Int): List<TradeCustomData> =
        remoteDataSource.fetchTradeCustomData(botId, tradeId)
}

package com.codeskraps.freqdroid.domain.usecase

import com.codeskraps.freqdroid.domain.datasource.TradeRemoteDataSource
import com.codeskraps.freqdroid.domain.model.TradeDetail

class GetTradeDetailUseCase(
    private val remoteDataSource: TradeRemoteDataSource
) {
    suspend operator fun invoke(botId: Long, tradeId: Int): TradeDetail =
        remoteDataSource.fetchTradeDetail(botId, tradeId)
}

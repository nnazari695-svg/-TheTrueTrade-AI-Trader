package com.codeskraps.freqdroid.core.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class ForceExitPayload(
    @SerialName("tradeid") val tradeId: String,
    @SerialName("ordertype") val orderType: String? = null,
    @SerialName("amount") val amount: Double? = null,
    @SerialName("price") val price: Double? = null
)

@Serializable
data class ForceEnterPayload(
    @SerialName("pair") val pair: String,
    @SerialName("side") val side: String = "long",
    @SerialName("price") val price: Double? = null,
    @SerialName("ordertype") val orderType: String? = null,
    @SerialName("stakeamount") val stakeAmount: Double? = null,
    @SerialName("entry_tag") val entryTag: String? = null,
    @SerialName("leverage") val leverage: Double? = null
)

@Serializable
data class ResultMsg(
    val result: String = ""
)

@Serializable
data class DeleteTradeResponse(
    @SerialName("cancel_order_count") val cancelOrderCount: Int = 0,
    val result: String = "",
    @SerialName("result_msg") val resultMsg: String = "",
    @SerialName("trade_id") val tradeId: Int = 0
)

@Serializable
data class StatusResponse(val status: String = "")

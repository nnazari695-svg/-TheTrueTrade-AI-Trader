package com.codeskraps.freqdroid.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class PairLock(
    val id: Int,
    val pair: String,
    val lockEndTime: String,
    val reason: String,
    val side: String,
    val active: Boolean
)

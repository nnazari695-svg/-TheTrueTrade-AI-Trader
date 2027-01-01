package com.codeskraps.freqdroid.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class PairlistInfo(
    val methods: List<String> = emptyList(),
    val whitelist: List<String> = emptyList(),
    val blacklist: List<String> = emptyList()
)

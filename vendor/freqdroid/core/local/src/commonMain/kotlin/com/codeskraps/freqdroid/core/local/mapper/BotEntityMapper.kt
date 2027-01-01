package com.codeskraps.freqdroid.core.local.mapper

import com.codeskraps.freqdroid.core.local.db.BotEntity
import com.codeskraps.freqdroid.core.local.secure.BotCredentials
import com.codeskraps.freqdroid.domain.model.Bot
import com.codeskraps.freqdroid.domain.model.BotKind

fun BotEntity.toDomain(credentials: BotCredentials): Bot = credentials.attachTo(
    Bot(
        id = id,
        name = name,
        apiUrl = api_url,
        username = username,
        password = "",
        isEnabled = is_enabled != 0L,
        sortOrder = sort_order.toInt(),
        color = color,
        kind = BotKind.fromName(kind)
    )
)

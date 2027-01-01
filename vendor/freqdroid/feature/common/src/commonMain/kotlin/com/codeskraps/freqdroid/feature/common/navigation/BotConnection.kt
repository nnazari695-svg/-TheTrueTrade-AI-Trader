package com.codeskraps.freqdroid.feature.common.navigation

import com.codeskraps.freqdroid.domain.model.Bot

/**
 * True when [other] talks to the same FreqTrade instance the same way: same bot, URL and
 * credentials. ViewModels use it to tell a real change (refetch everything) from a rename,
 * reorder or enable toggle (just keep the fresh copy).
 */
fun Bot.sameConnectionAs(other: Bot?): Boolean =
    other != null && id == other.id && apiUrl == other.apiUrl &&
        username == other.username && password == other.password

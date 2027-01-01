package com.codeskraps.freqdroid.domain.usecase

import kotlin.test.Test
import kotlin.test.assertEquals

class WidgetRefreshDueTest {

    private val now = 1_800_000_000_000L
    private fun due(screenOn: Boolean, minutesAgo: Int) =
        isWidgetRefreshDue(screenOn, lastMs = now - minutesAgo * 60_000L, nowMs = now)

    @Test
    fun everyRunWithTheScreenOn() = assertEquals(true, due(screenOn = true, minutesAgo = 15))

    @Test
    fun aboutOnceAnHourWithItOff() =
        assertEquals(listOf(false, false, false, true), listOf(15, 30, 45, 59).map { due(screenOn = false, minutesAgo = it) })

    @Test
    fun theFirstRunAndAfterTheClockIsSetBack() {
        assertEquals(true, isWidgetRefreshDue(screenOn = false, lastMs = 0, nowMs = now))
        assertEquals(true, due(screenOn = false, minutesAgo = -120))
    }
}

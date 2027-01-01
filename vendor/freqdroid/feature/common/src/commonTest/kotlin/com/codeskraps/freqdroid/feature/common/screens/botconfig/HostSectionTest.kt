package com.codeskraps.freqdroid.feature.common.screens.botconfig

import com.codeskraps.freqdroid.domain.model.BotSysInfo
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HostSectionTest {

    @Test
    fun cpuSaysHowManyCoresWhenKnown() {
        assertEquals("12 % of 4 cores", hostCpu(BotSysInfo(cpuPct = 12.4, cpuCount = 4, ramPct = 0.0)))
        assertEquals("13 % of 1 core", hostCpu(BotSysInfo(cpuPct = 12.6, cpuCount = 1, ramPct = 0.0)))
        assertEquals("12 %", hostCpu(BotSysInfo(cpuPct = 12.0, ramPct = 0.0)))
    }

    @Test
    fun loadAveragesOnlyWhenSent() {
        val sys = BotSysInfo(cpuPct = 0.0, load1m = 0.42, load5m = 0.38, load15m = 1.5, ramPct = 0.0)
        assertEquals("0.42 / 0.38 / 1.5", hostLoad(sys))
        assertNull(hostLoad(BotSysInfo(cpuPct = 0.0, ramPct = 0.0)))
    }
}

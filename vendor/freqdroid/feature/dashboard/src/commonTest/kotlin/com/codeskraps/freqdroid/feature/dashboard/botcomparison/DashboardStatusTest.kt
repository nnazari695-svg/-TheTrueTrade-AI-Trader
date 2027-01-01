package com.codeskraps.freqdroid.feature.dashboard.botcomparison

import com.codeskraps.freqdroid.domain.model.BotApiException
import com.codeskraps.freqdroid.domain.model.BotAuthException
import com.codeskraps.freqdroid.domain.model.BotStatus
import com.codeskraps.freqdroid.domain.sync.SyncStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DashboardStatusTest {

    private val ok = SyncStatus(lastSuccessMs = 1, lastAttemptMs = 1)
    private fun failed(e: Throwable) = SyncStatus(lastAttemptMs = 2, lastError = e, failures = 1)

    @Test
    fun unknownBeforeAnyFetch() {
        assertNull(dashboardStatus(null, null))
        assertNull(dashboardStatus(SyncStatus(inFlight = true), null))
    }

    @Test
    fun onlineWhenTheFetchesWorked() {
        assertEquals(BotStatus.ONLINE, dashboardStatus(ok, ok))
        assertEquals(BotStatus.ONLINE, dashboardStatus(ok, null))
    }

    @Test
    fun offlineWhenEitherFailed() {
        assertEquals(BotStatus.OFFLINE, dashboardStatus(ok, failed(Exception("timeout"))))
    }

    @Test
    fun onlineWhenItAnsweredTheBalanceWithAnError() {
        val refused = failed(BotApiException("The bot has no /balance (HTTP 404)", 404))
        assertEquals(BotStatus.ONLINE, dashboardStatus(ok, refused))
        // A proxy answers 502 for a bot that's down, so general info has to have worked.
        assertEquals(BotStatus.OFFLINE, dashboardStatus(refused, refused))
        assertEquals(BotStatus.OFFLINE, dashboardStatus(null, refused))
    }

    @Test
    fun aLoginErrorWins() {
        assertEquals(
            BotStatus.UNAUTHORIZED,
            dashboardStatus(failed(Exception("timeout")), failed(BotAuthException("401")))
        )
    }
}

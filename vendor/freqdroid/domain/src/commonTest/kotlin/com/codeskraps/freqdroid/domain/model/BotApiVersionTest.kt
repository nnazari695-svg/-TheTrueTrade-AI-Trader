package com.codeskraps.freqdroid.domain.model

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class BotApiVersionTest {

    @Test
    fun floatMinorIsHundredths() {
        // 2.50 is serialised as 2.5; it must not read as minor 5.
        assertEquals(BotApiVersion(2, 50), BotApiVersion.fromApiFloat(2.5))
        assertEquals(BotApiVersion(2, 51), BotApiVersion.fromApiFloat(2.51))
        assertEquals(BotApiVersion(2, 40), BotApiVersion.fromApiFloat(2.4))
        assertEquals(BotApiVersion(1, 0), BotApiVersion.fromApiFloat(1.0))
    }

    @Test
    fun floatNoiseRoundsToNearestHundredth() {
        assertEquals(BotApiVersion(2, 35), BotApiVersion.fromApiFloat(2.3499999999))
        assertEquals(BotApiVersion(2, 48), BotApiVersion.fromApiFloat(2.48000001))
    }

    @Test
    fun comparesNumerically() {
        val v250 = BotApiVersion.fromApiFloat(2.5)!!
        val v248 = BotApiVersion.fromApiFloat(2.48)!!
        val v24 = BotApiVersion.fromApiFloat(2.4)!!
        val v235 = BotApiVersion.fromApiFloat(2.35)!!
        assertTrue(v250 > v248)
        assertTrue(v24 > v235)
        assertTrue(BotApiVersion(3, 0) > BotApiVersion(2, 99))
    }

    @Test
    fun missingOrBogusIsNull() {
        assertNull(BotApiVersion.fromApiFloat(null))
        assertNull(BotApiVersion.fromApiFloat(0.0))
        assertNull(BotApiVersion.fromApiFloat(Double.NaN))
        assertNull(BotApiVersion.parse("abc"))
        assertEquals(BotApiVersion(2, 50), BotApiVersion.parse(" 2.5 "))
    }

    @Test
    fun printsTwoDigitMinor() {
        assertEquals("2.50", BotApiVersion.fromApiFloat(2.5).toString())
        assertEquals("2.05", BotApiVersion(2, 5).toString())
    }

    @Test
    fun historicBalanceNeeds248() {
        assertFalse(BotApiVersion.fromApiFloat(2.47)!!.supports(ApiFeature.HISTORIC_BALANCE))
        assertTrue(BotApiVersion.fromApiFloat(2.48)!!.supports(ApiFeature.HISTORIC_BALANCE))
        assertTrue(BotApiVersion.fromApiFloat(2.5)!!.supports(ApiFeature.HISTORIC_BALANCE))
    }

    @Test
    fun pairCandlesPostNeeds235() {
        assertFalse(BotApiVersion.fromApiFloat(2.34)!!.supports(ApiFeature.PAIR_CANDLES_POST))
        assertTrue(BotApiVersion.fromApiFloat(2.35)!!.supports(ApiFeature.PAIR_CANDLES_POST))
        // 2.4 is 2.40, not older than 2.35
        assertTrue(BotApiVersion.fromApiFloat(2.4)!!.supports(ApiFeature.PAIR_CANDLES_POST))
    }

    @Test
    fun cancelOpenOrderNeeds224() {
        assertFalse(BotApiVersion.fromApiFloat(2.23)!!.supports(ApiFeature.CANCEL_OPEN_ORDER))
        // 2.3 is 2.30
        assertTrue(BotApiVersion.fromApiFloat(2.3)!!.supports(ApiFeature.CANCEL_OPEN_ORDER))
    }

    @Test
    fun requirementNamesReleaseWhenKnown() {
        assertEquals("Requires FreqTrade 2026.4+", ApiFeature.HISTORIC_BALANCE.requirement)
        assertEquals("Requires FreqTrade API 2.24+", ApiFeature.CANCEL_OPEN_ORDER.requirement)
    }
}

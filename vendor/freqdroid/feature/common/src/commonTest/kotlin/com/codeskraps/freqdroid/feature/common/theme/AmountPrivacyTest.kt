package com.codeskraps.freqdroid.feature.common.theme

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.domain.settings.SettingsRepositoryImpl
import com.codeskraps.freqdroid.feature.common.ui.fmtAmount2
import com.codeskraps.freqdroid.feature.common.ui.fmtMoney
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedMoney
import com.codeskraps.freqdroid.feature.common.ui.fmtSignedPct
import com.codeskraps.freqdroid.feature.common.util.CurrencyAmount
import com.codeskraps.freqdroid.feature.common.util.formatTotals
import com.codeskraps.freqdroid.feature.common.widget.widgetText
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AmountPrivacyTest {

    private class MapSettings : SettingsLocalDataSource {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String, default: String) = values[key] ?: default
        override fun putString(key: String, value: String) { values[key] = value }
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) = Unit
    }

    private fun prefs(settings: SettingsLocalDataSource) =
        UiPrefs(SettingsRepositoryImpl(settings, NtfyDeliveryMode.FOREGROUND_SERVICE))

    @AfterTest
    fun showAmountsAgain() {
        AmountPrivacy.hidden = false
    }

    @Test
    fun theChoiceIsKeptAndFollowedOnTheNextLaunch() {
        val settings = MapSettings()
        prefs(settings).apply {
            assertFalse(hideAmounts.value)
            setHideAmounts(true)
            assertTrue(AmountPrivacy.hidden)
        }
        AmountPrivacy.hidden = false
        prefs(settings).apply {
            assertTrue(hideAmounts.value)
            assertTrue(AmountPrivacy.hidden, "a new UiPrefs puts the stored choice in force")
            setHideAmounts(false)
        }
        assertFalse(prefs(settings).hideAmounts.value)
        assertFalse(AmountPrivacy.hidden)
    }

    @Test
    fun moneyIsHiddenAndPercentagesStay() {
        AmountPrivacy.hidden = true
        assertEquals(HIDDEN_AMOUNT, fmtMoney(12.5, "USDT"))
        assertEquals(HIDDEN_AMOUNT, fmtSignedMoney(12.5, "USDT"), "no + before a hidden amount")
        assertEquals(HIDDEN_AMOUNT, fmtAmount2(-3.0, signed = true))
        assertEquals(HIDDEN_AMOUNT, maskAmount("0.0042"))
        assertEquals(
            "$HIDDEN_AMOUNT USDT · $HIDDEN_AMOUNT BTC",
            listOf(CurrencyAmount("USDT", 10.0), CurrencyAmount("BTC", 0.1)).formatTotals()
        )
        assertEquals("$HIDDEN_AMOUNT USDT", CurrencyAmount("USDT", 1234.5).widgetText(signed = true))
        assertEquals("+1.20%", fmtSignedPct(1.2))
    }

    @Test
    fun amountsShowWhenItIsOff() {
        assertEquals("+12.50", fmtSignedMoney(12.5, "USDT"))
        assertEquals("+3.00", fmtAmount2(3.0, signed = true))
        assertEquals("-3.00", fmtAmount2(-3.0, signed = true))
        assertEquals("0.0042", maskAmount("0.0042"))
    }
}

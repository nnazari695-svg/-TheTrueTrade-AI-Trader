package com.codeskraps.freqdroid.feature.common.lock

import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.domain.settings.SettingsRepositoryImpl
import com.codeskraps.freqdroid.domain.sync.MutableAppLifecycle
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class AppLockTest {

    private class MapSettings : SettingsLocalDataSource {
        val values = mutableMapOf<String, String>()
        override fun getString(key: String, default: String) = values[key] ?: default
        override fun putString(key: String, value: String) { values[key] = value }
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) = Unit
    }

    private class FakeDevice : DeviceAuth {
        var available = true
        var answer = true
        val reasons = mutableListOf<String>()
        /** Set to hold the prompt open until completed. */
        var pending: CompletableDeferred<Boolean>? = null
        override fun isAvailable() = available
        override fun methodName() = "Face ID"
        override suspend fun authenticate(reason: String): Boolean {
            reasons += reason
            return pending?.await() ?: answer
        }
    }

    private class Setup(
        scope: TestScope,
        val settings: MapSettings = MapSettings(),
        withDevice: Boolean = true,
    ) {
        val prefs = UiPrefs(SettingsRepositoryImpl(settings, NtfyDeliveryMode.FOREGROUND_SERVICE))
        val device = FakeDevice()
        val lifecycle = MutableAppLifecycle()
        var clock = 1_000_000L
        var resets = 0
        val lock = AppLock(
            prefs, device.takeIf { withDevice }, lifecycle, scope.backgroundScope,
            resetData = { resets++ }, now = { clock }, iterations = 10, hashing = Dispatchers.Unconfined,
        )

        fun away(ms: Long) {
            lifecycle.setForeground(false)
            clock += ms
            lifecycle.setForeground(true)
        }
    }

    private fun test(block: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher(), testBody = block)

    private suspend fun Setup.turnOn(pin: String = PIN) {
        assertTrue(lock.setPin(pin))
    }

    @Test
    fun offItNeverLocks() = test {
        val s = Setup(this)
        s.lifecycle.setForeground(true)
        s.away(60 * 60_000L)
        assertFalse(s.lock.locked.value)
        assertFalse(s.lock.enabled.value)
    }

    @Test
    fun choosingAPinTurnsItOnAndItLocksFromTheNextLaunch() = test {
        val s = Setup(this)
        s.turnOn()
        assertTrue(s.lock.enabled.value)
        assertFalse(s.lock.locked.value, "choosing the PIN doesn't lock the app there and then")
        assertFalse(s.settings.values.values.any { PIN in it }, "the PIN itself is never kept")

        val relaunched = Setup(this, s.settings)
        assertTrue(relaunched.lock.locked.value)
        assertEquals(PinCheck.Wrong(4), relaunched.lock.unlockWithPin("000000"))
        assertTrue(relaunched.lock.locked.value)
        assertEquals(PinCheck.Correct, relaunched.lock.unlockWithPin(PIN))
        assertFalse(relaunched.lock.locked.value)
    }

    @Test
    fun itLocksInTheBackgroundAndUnlocksWithinTheTimeWithoutAsking() = test {
        val s = Setup(this)
        s.lifecycle.setForeground(true)
        s.turnOn()
        s.lock.setLockAfter(LockAfter.FIVE_MINUTES)

        s.lifecycle.setForeground(false)
        assertTrue(s.lock.locked.value, "the app switcher shows the lock screen")
        s.clock += 4 * 60_000L
        s.lifecycle.setForeground(true)
        assertFalse(s.lock.locked.value)

        s.away(5 * 60_000L)
        assertTrue(s.lock.locked.value)
    }

    @Test
    fun atOnceLocksEveryTime() = test {
        val s = Setup(this)
        s.lifecycle.setForeground(true)
        s.turnOn()
        s.lock.setLockAfter(LockAfter.AT_ONCE)
        s.away(0L)
        assertTrue(s.lock.locked.value)
    }

    @Test
    fun fiveWrongPinsMakeItWaitLongerEachTimeAndTheWaitOutlivesARelaunch() = test {
        val s = Setup(this)
        s.turnOn()
        repeat(4) { assertEquals(PinCheck.Wrong(4 - it), s.lock.confirm("000000")) }
        assertEquals(PinCheck.Wait(s.clock + 30_000L), s.lock.confirm("000000"))
        assertEquals(PinCheck.Wait(s.clock + 30_000L), s.lock.confirm(PIN), "not even the right PIN while waiting")

        val relaunched = Setup(this, s.settings).apply { clock = s.clock }
        assertEquals(PinCheck.Wait(s.clock + 30_000L), relaunched.lock.unlockWithPin(PIN))
        relaunched.clock += 30_000L
        assertEquals(PinCheck.Wait(relaunched.clock + 60_000L), relaunched.lock.confirm("000000"), "doubles")
        relaunched.clock += 60_000L
        assertEquals(PinCheck.Correct, relaunched.lock.unlockWithPin(PIN))
        assertEquals(PinCheck.Wrong(4), relaunched.lock.confirm("000000"), "a right PIN starts the count again")
    }

    @Test
    fun theWaitStopsGrowingAtAnHour() {
        assertEquals(30_000L, AppLock.waitMs(0))
        assertEquals(60 * 60_000L, AppLock.waitMs(7))
        assertEquals(60 * 60_000L, AppLock.waitMs(100))
    }

    @Test
    fun turningOffAndChangingThePinNeedTheCurrentOneFirst() = test {
        val s = Setup(this)
        s.turnOn()
        val later = Setup(this, s.settings)
        assertFalse(later.lock.turnOff())
        assertFalse(later.lock.setPin("222222"))

        assertEquals(PinCheck.Correct, later.lock.confirm(PIN))
        assertTrue(later.lock.setPin("222222"))
        later.clock += 61_000L
        assertFalse(later.lock.turnOff(), "a confirmation lasts a minute")
        assertTrue(later.lock.confirmWithDevice("Turn off App lock"))
        assertTrue(later.lock.turnOff())
        assertFalse(later.lock.enabled.value)
        assertEquals("", s.settings.values["app_lock_pin"])
    }

    @Test
    fun faceIdOpensItWhenOfferedAndNotOtherwise() = test {
        val s = Setup(this)
        s.turnOn()
        val later = Setup(this, s.settings)
        assertTrue(later.lock.offersDeviceUnlock())
        later.lock.setDeviceUnlock(false)
        assertFalse(later.lock.unlockWithDevice())
        assertTrue(later.device.reasons.isEmpty())
        later.lock.setDeviceUnlock(true)
        later.device.answer = false
        assertFalse(later.lock.unlockWithDevice())
        assertTrue(later.lock.locked.value)
        later.device.answer = true
        assertTrue(later.lock.unlockWithDevice())
        assertFalse(later.lock.locked.value)

        val web = Setup(this, s.settings, withDevice = false)
        assertFalse(web.lock.offersDeviceUnlock())
        assertFalse(web.lock.unlockWithDevice())
    }

    @Test
    fun theBackgroundTheDevicesPromptCausesDoesntLockAgain() = test {
        val s = Setup(this)
        s.turnOn()
        s.lock.setLockAfter(LockAfter.AT_ONCE)
        val later = Setup(this, s.settings)
        later.lifecycle.setForeground(true)
        val prompt = CompletableDeferred<Boolean>()
        later.device.pending = prompt
        launch { later.lock.unlockWithDevice() }
        assertTrue(later.lock.authenticating.value)
        // Android's PIN screen is another app: the process goes to the background and back.
        later.away(5_000L)
        prompt.complete(true)
        assertFalse(later.lock.authenticating.value)
        assertFalse(later.lock.locked.value)
    }

    @Test
    fun aForgottenPinWithADeviceLockOpensItForANewPin() = test {
        val s = Setup(this)
        s.turnOn()
        val later = Setup(this, s.settings)
        repeat(5) { later.lock.confirm("000000") }
        assertTrue(later.lock.recoverWithDevice())
        assertFalse(later.lock.locked.value)
        assertTrue(later.lock.setPin("333333"), "a new PIN without the old one")
        assertEquals(PinCheck.Correct, later.lock.confirm("333333"), "and no wait left over")
        assertEquals(0, later.resets)
    }

    @Test
    fun aForgottenPinWithoutADeviceLockRemovesTheBotsAndTurnsItOff() = test {
        val s = Setup(this, withDevice = false)
        s.turnOn()
        val later = Setup(this, s.settings, withDevice = false)
        assertFalse(later.lock.recoverWithDevice())
        later.lock.resetAndUnlock()
        assertEquals(1, later.resets)
        assertFalse(later.lock.locked.value)
        assertFalse(later.lock.enabled.value)
    }

    private companion object {
        const val PIN = "482913"
    }
}

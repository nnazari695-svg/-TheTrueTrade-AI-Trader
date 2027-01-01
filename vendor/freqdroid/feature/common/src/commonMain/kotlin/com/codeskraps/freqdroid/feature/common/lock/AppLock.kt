package com.codeskraps.freqdroid.feature.common.lock

import com.codeskraps.freqdroid.domain.sync.AppLifecycle
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import com.codeskraps.freqdroid.feature.common.util.currentTimeMillis
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Settings → Security → Lock after: how long the app may be away before it asks again. */
enum class LockAfter(val label: String, val ms: Long) {
    AT_ONCE("At once", 0L),
    FIVE_MINUTES("5 min", 5 * 60_000L),
    FIFTEEN_MINUTES("15 min", 15 * 60_000L),
    THIRTY_MINUTES("30 min", 30 * 60_000L);

    companion object {
        val DEFAULT = FIVE_MINUTES
    }
}

/** What a PIN typed at [AppLock] came to. */
sealed interface PinCheck {
    data object Correct : PinCheck
    /** Wrong; [triesBeforeWait] more before the app makes you wait. */
    data class Wrong(val triesBeforeWait: Int) : PinCheck
    /** Too many wrong tries: nothing is checked until [untilMs]. */
    data class Wait(val untilMs: Long) : PinCheck
}

/**
 * App lock (Settings → Security), on every platform: FreqDroid's own six-digit PIN to open the
 * app, with the device's Face ID, Touch ID or fingerprint ([DeviceAuth]) as a shortcut where
 * there is one. Locked from launch while it's on.
 *
 * It locks as the app leaves the front (the background on a phone, a hidden tab on the web), so
 * the app switcher shows the lock screen and not the bots, and opens again without asking when
 * the app is back within [LockAfter]. The background the device's own prompt causes (Android's
 * PIN screen is another app's) doesn't count.
 *
 * Five wrong PINs in a row make the next try wait 30 s, doubling with each wrong one after, up to
 * an hour; nothing is ever deleted for it. A forgotten PIN: with the device's lock, it proves who
 * you are and a new PIN is chosen ([recoverWithDevice]); without one (web, desktop) the bots saved
 * here are removed ([resetAndUnlock]), as anyone at the computer could clear its storage anyway.
 *
 * Turning App lock off and changing the PIN need the PIN, or the shortcut, within the last minute
 * ([confirm]).
 */
class AppLock(
    private val prefs: UiPrefs,
    private val device: DeviceAuth?,
    lifecycle: AppLifecycle,
    scope: CoroutineScope,
    /** Removes the bots saved here, for a PIN forgotten where there's no device lock to fall back on. */
    private val resetData: suspend () -> Unit,
    private val now: () -> Long = ::currentTimeMillis,
    private val iterations: Int = PinHash.ITERATIONS,
    /** Where the PIN is hashed: a few hundred milliseconds of work, off the main thread. */
    private val hashing: CoroutineDispatcher = Dispatchers.Default,
) {
    private val _locked = MutableStateFlow(prefs.appLock.value)
    /** The lock screen shows. */
    val locked: StateFlow<Boolean> = _locked.asStateFlow()

    private val _authenticating = MutableStateFlow(false)
    /** The device's prompt is up (iPhone's privacy cover stays off under it). */
    val authenticating: StateFlow<Boolean> = _authenticating.asStateFlow()

    private val _choosingNewPin = MutableStateFlow(false)
    /** After "Forgot PIN?" with the device's lock: the lock screen asks for a new PIN in its place. */
    val choosingNewPin: StateFlow<Boolean> = _choosingNewPin.asStateFlow()

    val enabled: StateFlow<Boolean> get() = prefs.appLock
    val lockAfter: StateFlow<LockAfter> get() = prefs.lockAfter
    /** Settings → Security → Unlock with Face ID (or the fingerprint): the shortcut is offered. */
    val deviceUnlock: StateFlow<Boolean> get() = prefs.deviceUnlock

    /** When the app last left the front unlocked; null while in front or locked. */
    private var backgroundedAt: Long? = null
    /** When the PIN or the shortcut was last given, for turning off and changing the PIN. */
    private var confirmedAt: Long? = null

    init {
        scope.launch {
            lifecycle.isForeground.collect { foreground -> if (foreground) onForeground() else onBackground() }
        }
    }

    /** A phone, which has a device lock to offer (none set up, maybe); not the web or a desktop. */
    val onPhone: Boolean get() = device != null

    /** The device has Face ID, Touch ID, a fingerprint or a lock of its own to use as the shortcut. */
    fun hasDeviceAuth(): Boolean = device?.isAvailable() == true

    /** The shortcut's name ("Face ID", "fingerprint or face"); null without one. */
    fun deviceAuthName(): String? = device?.takeIf { it.isAvailable() }?.methodName()

    /** The lock screen offers the shortcut. */
    fun offersDeviceUnlock(): Boolean = prefs.deviceUnlock.value && hasDeviceAuth()

    /** When the wait for too many wrong PINs ends; 0 or past when there's none. */
    fun waitUntil(): Long = prefs.pinWaitUntil.value

    /** Checks [pin]; correct, it opens the app. */
    suspend fun unlockWithPin(pin: String): PinCheck =
        confirm(pin).also { if (it == PinCheck.Correct) _locked.value = false }

    /** The shortcut; given, it opens the app. */
    suspend fun unlockWithDevice(): Boolean {
        if (!offersDeviceUnlock()) return false
        val ok = askDevice("Unlock FreqDroid")
        if (ok) {
            confirmedAt = now()
            _locked.value = false
        }
        return ok
    }

    /** Checks [pin], counting wrong tries; correct, it's good for [turnOff] and [setPin] for a minute. */
    suspend fun confirm(pin: String): PinCheck {
        val t = now()
        val waitUntil = prefs.pinWaitUntil.value
        if (waitUntil > t) return PinCheck.Wait(waitUntil)
        val stored = prefs.appLockPin.value
        val ok = stored.isNotEmpty() && withContext(hashing) { PinHash.matches(pin, stored) }
        if (ok) {
            prefs.setPinFailures(0, 0L)
            confirmedAt = now()
            return PinCheck.Correct
        }
        val failures = prefs.pinFailures.value + 1
        val over = failures - FREE_TRIES
        return if (over >= 0) {
            val until = now() + waitMs(over)
            prefs.setPinFailures(failures, until)
            PinCheck.Wait(until)
        } else {
            prefs.setPinFailures(failures, 0L)
            PinCheck.Wrong(triesBeforeWait = -over)
        }
    }

    /** The shortcut, for [turnOff] and [setPin], when the lock screen or Settings offers it. */
    suspend fun confirmWithDevice(reason: String): Boolean {
        if (!hasDeviceAuth()) return false
        return askDevice(reason).also { if (it) confirmedAt = now() }
    }

    /**
     * Keeps [pin] as the new PIN: turning App lock on when it's off, otherwise changing it, which
     * needs [confirm] or the shortcut first. False if it wasn't allowed.
     */
    suspend fun setPin(pin: String): Boolean {
        require(pin.length == PIN_LENGTH && pin.all { it in '0'..'9' }) { "a PIN is $PIN_LENGTH digits" }
        if (prefs.appLock.value && !recentlyConfirmed()) return false
        val record = withContext(hashing) { PinHash.create(pin, iterations) }
        prefs.setAppLockPin(record)
        prefs.setPinFailures(0, 0L)
        _choosingNewPin.value = false
        return true
    }

    /** Leaves "Choose a new PIN" with the old one kept. */
    fun keepOldPin() {
        _choosingNewPin.value = false
    }

    /** Turns App lock off, after [confirm] or the shortcut. False if it wasn't given. */
    fun turnOff(): Boolean {
        if (!prefs.appLock.value) return true
        if (!recentlyConfirmed()) return false
        prefs.setAppLockPin("")
        prefs.setPinFailures(0, 0L)
        confirmedAt = null
        return true
    }

    fun setLockAfter(after: LockAfter) = prefs.setLockAfter(after)

    fun setDeviceUnlock(on: Boolean) = prefs.setDeviceUnlock(on)

    /** "Forgot PIN?" where the device has a lock: given, the app opens and a new PIN can be set. */
    suspend fun recoverWithDevice(): Boolean {
        if (!hasDeviceAuth()) return false
        val ok = askDevice("Choose a new FreqDroid PIN")
        if (ok) {
            confirmedAt = now()
            prefs.setPinFailures(0, 0L)
            _choosingNewPin.value = true
            _locked.value = false
        }
        return ok
    }

    /** "Forgot PIN?" without a device lock: removes the bots saved here, turns App lock off and opens. */
    suspend fun resetAndUnlock() {
        resetData()
        prefs.setAppLockPin("")
        prefs.setPinFailures(0, 0L)
        _locked.value = false
    }

    private fun recentlyConfirmed(): Boolean = confirmedAt?.let { now() - it < CONFIRM_FOR_MS } == true

    private suspend fun askDevice(reason: String): Boolean {
        val auth = device ?: return false
        if (_authenticating.value) return false
        _authenticating.value = true
        return try {
            auth.authenticate(reason)
        } finally {
            _authenticating.value = false
        }
    }

    private fun onBackground() {
        if (_authenticating.value || !prefs.appLock.value || _locked.value) return
        backgroundedAt = now()
        _locked.value = true
    }

    private fun onForeground() {
        val since = backgroundedAt ?: return
        backgroundedAt = null
        if (now() - since < prefs.lockAfter.value.ms) _locked.value = false
    }

    companion object {
        const val PIN_LENGTH = 6
        /** Wrong PINs in a row before the app makes you wait. */
        const val FREE_TRIES = 5
        private const val FIRST_WAIT_MS = 30_000L
        private const val MAX_WAIT_MS = 60 * 60_000L
        private const val CONFIRM_FOR_MS = 60_000L

        /** 30 s for the first wrong try past [FREE_TRIES], doubling after, up to an hour. */
        internal fun waitMs(over: Int): Long {
            var wait = FIRST_WAIT_MS
            repeat(over.coerceAtMost(20)) { wait = (wait * 2).coerceAtMost(MAX_WAIT_MS) }
            return wait
        }
    }
}

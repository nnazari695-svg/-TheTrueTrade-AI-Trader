package com.codeskraps.freqdroid.feature.common.theme

import androidx.compose.ui.graphics.Color
import com.codeskraps.chartlib.model.ChartStyle
import com.codeskraps.freqdroid.domain.settings.SettingsRepository
import com.codeskraps.freqdroid.feature.common.lock.LockAfter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val KEY_THEME_MODE          = "theme_mode"
private const val KEY_PRIMARY_COLOR       = "primary_color"
private const val KEY_CANDLE_STYLE        = "candle_style"
private const val KEY_CHART_MARKERS       = "chart_marker_placement"
private const val KEY_CHART_LOG_SCALE     = "chart_log_scale"
// Its key from when only the chart had it; kept so the choice carries over.
private const val KEY_TIME_ZONE           = "chart_time_zone"
private const val KEY_WORKSPACE_SUMMARY   = "workspace_summary_width"
private const val KEY_WORKSPACE_CHART     = "workspace_chart_share"
private const val KEY_WORKSPACE_DETAIL    = "workspace_detail_width"
private const val KEY_LIST_PANE           = "list_pane_width"
private const val KEY_HIDE_AMOUNTS        = "hide_amounts"
private const val KEY_APP_LOCK_PIN        = "app_lock_pin"
private const val KEY_PIN_FAILURES        = "app_lock_pin_failures"
private const val KEY_PIN_WAIT_UNTIL      = "app_lock_pin_wait_until"
private const val KEY_DEVICE_UNLOCK       = "app_lock_device_unlock"
private const val KEY_LOCK_AFTER          = "app_lock_after"

/**
 * The UI's own preferences (Settings → Appearance and the chart's), typed, over
 * [SettingsRepository]'s stored strings. The notification settings are [SettingsRepository]'s
 * own: `:core:notifications` reads them without this class.
 */
class UiPrefs(private val settings: SettingsRepository) {

    private val _themeMode = MutableStateFlow(
        ThemeMode.entries.firstOrNull { it.name == settings.string(KEY_THEME_MODE, "").value }
            ?: ThemeMode.SYSTEM
    )
    val themeMode: StateFlow<ThemeMode> = _themeMode.asStateFlow()

    fun setThemeMode(mode: ThemeMode) {
        settings.putString(KEY_THEME_MODE, mode.name)
        _themeMode.value = mode
    }

    private val _primaryColor = MutableStateFlow(
        settings.string(KEY_PRIMARY_COLOR, "").value.toColorOrNull()
    )
    val primaryColor: StateFlow<Color?> = _primaryColor.asStateFlow()

    fun setPrimaryColor(color: Color?) {
        settings.putString(KEY_PRIMARY_COLOR, color?.toHexString() ?: "")
        _primaryColor.value = color
    }

    // Stored by ChartLib's ChartStyle name. Up to 3.6.1 it held STANDARD or HEIKIN_ASHI.
    private val _chartStyle = MutableStateFlow(
        when (val stored = settings.string(KEY_CANDLE_STYLE, "").value) {
            "STANDARD" -> ChartStyle.Candles
            "HEIKIN_ASHI" -> ChartStyle.HeikinAshi
            else -> ChartStyle.entries.firstOrNull { it.name == stored } ?: ChartStyle.Candles
        }
    )
    val chartStyle: StateFlow<ChartStyle> = _chartStyle.asStateFlow()

    fun setChartStyle(style: ChartStyle) {
        settings.putString(KEY_CANDLE_STYLE, style.name)
        _chartStyle.value = style
    }

    private val _chartLogScale = MutableStateFlow(settings.string(KEY_CHART_LOG_SCALE, "false").value == "true")
    val chartLogScale: StateFlow<Boolean> = _chartLogScale.asStateFlow()

    fun setChartLogScale(log: Boolean) {
        settings.putString(KEY_CHART_LOG_SCALE, if (log) "true" else "false")
        _chartLogScale.value = log
    }

    private val _timeZone = MutableStateFlow(
        DisplayTimeZone.entries.firstOrNull { it.name == settings.string(KEY_TIME_ZONE, "").value }
            ?: DisplayTimeZone.DEFAULT
    )
    /** Settings → Appearance → Time zone: the bot's times, the chart's included. */
    val timeZone: StateFlow<DisplayTimeZone> = _timeZone.asStateFlow()

    fun setTimeZone(zone: DisplayTimeZone) {
        settings.putString(KEY_TIME_ZONE, zone.name)
        _timeZone.value = zone
    }

    private val _chartMarkerPlacement = MutableStateFlow(
        ChartMarkerPlacement.entries.firstOrNull { it.name == settings.string(KEY_CHART_MARKERS, "").value }
            ?: ChartMarkerPlacement.DEFAULT
    )
    val chartMarkerPlacement: StateFlow<ChartMarkerPlacement> = _chartMarkerPlacement.asStateFlow()

    fun setChartMarkerPlacement(placement: ChartMarkerPlacement) {
        settings.putString(KEY_CHART_MARKERS, placement.name)
        _chartMarkerPlacement.value = placement
    }

    private val _workspaceSummaryWidth = MutableStateFlow(settings.positive(KEY_WORKSPACE_SUMMARY))
    /** The bot workspace's summary, in dp, as dragged; null until it is. One for every bot. */
    val workspaceSummaryWidth: StateFlow<Float?> = _workspaceSummaryWidth.asStateFlow()

    fun setWorkspaceSummaryWidth(width: Float?) {
        settings.putString(KEY_WORKSPACE_SUMMARY, width?.toString() ?: "")
        _workspaceSummaryWidth.value = width
    }

    private val _workspaceChartShare = MutableStateFlow(settings.positive(KEY_WORKSPACE_CHART)?.takeIf { it < 1f })
    /** The bot workspace's chart, as a part of the height, as dragged; null until it is. */
    val workspaceChartShare: StateFlow<Float?> = _workspaceChartShare.asStateFlow()

    fun setWorkspaceChartShare(share: Float?) {
        settings.putString(KEY_WORKSPACE_CHART, share?.toString() ?: "")
        _workspaceChartShare.value = share
    }

    private val _workspaceDetailWidth = MutableStateFlow(settings.positive(KEY_WORKSPACE_DETAIL))
    /** What's open on the workspace's right, in dp, as dragged; null until it is. */
    val workspaceDetailWidth: StateFlow<Float?> = _workspaceDetailWidth.asStateFlow()

    fun setWorkspaceDetailWidth(width: Float?) {
        settings.putString(KEY_WORKSPACE_DETAIL, width?.toString() ?: "")
        _workspaceDetailWidth.value = width
    }

    private val _hideAmounts = MutableStateFlow(settings.string(KEY_HIDE_AMOUNTS, "false").value == "true")
        .also { AmountPrivacy.hidden = it.value }
    /** Privacy mode: money amounts hidden ([AmountPrivacy]). */
    val hideAmounts: StateFlow<Boolean> = _hideAmounts.asStateFlow()

    fun setHideAmounts(hide: Boolean) {
        settings.putString(KEY_HIDE_AMOUNTS, if (hide) "true" else "false")
        _hideAmounts.value = hide
        AmountPrivacy.hidden = hide
    }

    // App lock's PIN, as PinHash keeps it; empty while App lock is off.
    private val _appLockPin = MutableStateFlow(settings.string(KEY_APP_LOCK_PIN, "").value)
    internal val appLockPin: StateFlow<String> = _appLockPin.asStateFlow()
    private val _appLock = MutableStateFlow(_appLockPin.value.isNotEmpty())
    /** App lock is on ([com.codeskraps.freqdroid.feature.common.lock.AppLock], which turns it on and off). */
    val appLock: StateFlow<Boolean> = _appLock.asStateFlow()

    internal fun setAppLockPin(record: String) {
        settings.putString(KEY_APP_LOCK_PIN, record)
        _appLockPin.value = record
        _appLock.value = record.isNotEmpty()
    }

    // Wrong PINs in a row, and when the wait they earned ends: kept, so closing the app doesn't skip it.
    private val _pinFailures = MutableStateFlow(settings.string(KEY_PIN_FAILURES, "0").value.toIntOrNull() ?: 0)
    internal val pinFailures: StateFlow<Int> = _pinFailures.asStateFlow()
    private val _pinWaitUntil = MutableStateFlow(settings.string(KEY_PIN_WAIT_UNTIL, "0").value.toLongOrNull() ?: 0L)
    internal val pinWaitUntil: StateFlow<Long> = _pinWaitUntil.asStateFlow()

    internal fun setPinFailures(failures: Int, waitUntilMs: Long) {
        settings.putString(KEY_PIN_FAILURES, failures.toString())
        settings.putString(KEY_PIN_WAIT_UNTIL, waitUntilMs.toString())
        _pinFailures.value = failures
        _pinWaitUntil.value = waitUntilMs
    }

    private val _deviceUnlock = MutableStateFlow(settings.string(KEY_DEVICE_UNLOCK, "true").value == "true")
    /** Settings → Security → Unlock with Face ID (or the fingerprint); on until turned off. */
    val deviceUnlock: StateFlow<Boolean> = _deviceUnlock.asStateFlow()

    fun setDeviceUnlock(on: Boolean) {
        settings.putString(KEY_DEVICE_UNLOCK, if (on) "true" else "false")
        _deviceUnlock.value = on
    }

    private val _lockAfter = MutableStateFlow(
        LockAfter.entries.firstOrNull { it.name == settings.string(KEY_LOCK_AFTER, "").value } ?: LockAfter.DEFAULT
    )
    val lockAfter: StateFlow<LockAfter> = _lockAfter.asStateFlow()

    fun setLockAfter(after: LockAfter) {
        settings.putString(KEY_LOCK_AFTER, after.name)
        _lockAfter.value = after
    }

    private val _listPaneWidth = MutableStateFlow(settings.positive(KEY_LIST_PANE))
    /** A list's width beside its detail, in dp, as dragged; null until it is. One for every list. */
    val listPaneWidth: StateFlow<Float?> = _listPaneWidth.asStateFlow()

    fun setListPaneWidth(width: Float?) {
        settings.putString(KEY_LIST_PANE, width?.toString() ?: "")
        _listPaneWidth.value = width
    }
}

// ---- private helpers ----

private fun SettingsRepository.positive(key: String): Float? =
    string(key, "").value.toFloatOrNull()?.takeIf { it.isFinite() && it > 0f }

private fun String.toColorOrNull(): Color? {
    if (length != 7 || this[0] != '#') return null
    return try {
        val r = substring(1, 3).toInt(16)
        val g = substring(3, 5).toInt(16)
        val b = substring(5, 7).toInt(16)
        Color(r, g, b)
    } catch (_: NumberFormatException) {
        null
    }
}

private fun Color.toHexString(): String {
    val r = (red   * 255).toInt().coerceIn(0, 255)
    val g = (green * 255).toInt().coerceIn(0, 255)
    val b = (blue  * 255).toInt().coerceIn(0, 255)
    return "#${r.toString(16).padStart(2, '0')}${g.toString(16).padStart(2, '0')}${b.toString(16).padStart(2, '0')}"
}

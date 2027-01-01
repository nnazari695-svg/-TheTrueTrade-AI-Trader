package com.codeskraps.freqdroid

import com.codeskraps.freqdroid.feature.bot.main.AppNavigation
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.codeskraps.freqdroid.domain.sync.SyncEngine
import com.codeskraps.freqdroid.domain.sync.SyncKind
import com.codeskraps.freqdroid.feature.bot.main.NtfyDeepLink
import com.codeskraps.freqdroid.feature.bot.main.NtfyDeepLinkStore
import com.codeskraps.freqdroid.feature.bot.main.WidgetDeepLink
import com.codeskraps.freqdroid.feature.bot.main.WidgetDeepLinkStore
import com.codeskraps.freqdroid.feature.common.lock.AppLock
import com.codeskraps.freqdroid.feature.common.lock.AppLockGate
import com.codeskraps.freqdroid.feature.common.ui.App
import com.codeskraps.freqdroid.lock.AndroidDeviceAuth
import com.codeskraps.freqdroid.ntfy.NtfyIntentHelper
import com.codeskraps.freqdroid.widget.WidgetIntentHelper
import kotlinx.coroutines.launch
import org.koin.android.ext.android.inject

// A FragmentActivity for BiometricPrompt (App lock, AndroidDeviceAuth).
class MainActivity : FragmentActivity() {

    private val deepLinkStore: NtfyDeepLinkStore by inject()
    private val widgetDeepLinkStore: WidgetDeepLinkStore by inject()
    private val engine: SyncEngine by inject()
    private val deviceAuth: AndroidDeviceAuth by inject()
    private val appLock: AppLock by inject()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleNtfyIntent(intent)
        handleWidgetIntent(intent)
        deviceAuth.attach(this)
        hideFromRecentsWhileLocked()

        setContent {
            App(onDarkThemeChange = ::applySystemBarStyle) {
                AppLockGate {
                    AppNavigation()
                }
            }
        }
    }

    override fun onDestroy() {
        deviceAuth.detach(this)
        super.onDestroy()
    }

    /** With App lock on, Recents shows no picture of the app (Android 13 and up). */
    private fun hideFromRecentsWhileLocked() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.CREATED) {
                appLock.enabled.collect { on -> setRecentsScreenshotEnabled(!on) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleNtfyIntent(intent)
        handleWidgetIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        // Closed trades the app missed while it was away; a close bumps what depends on it.
        lifecycleScope.launch { engine.refreshEnabled(listOf(SyncKind.ClosedTrades)) }
    }

    private fun handleNtfyIntent(intent: Intent?) {
        val nav = intent?.getStringExtra(NtfyIntentHelper.EXTRA_NAV) ?: return

        val link = when (nav) {
            NtfyIntentHelper.NAV_NOTIFICATIONS -> NtfyDeepLink.Notifications
            else -> null
        } ?: return

        deepLinkStore.post(link)
    }

    private fun handleWidgetIntent(intent: Intent?) {
        val nav = intent?.getStringExtra(WidgetIntentHelper.EXTRA_WIDGET_NAV) ?: return

        val link = when (nav) {
            WidgetIntentHelper.NAV_SUMMARY -> WidgetDeepLink.Summary
            WidgetIntentHelper.NAV_BOT -> {
                val botId = intent.getLongExtra(WidgetIntentHelper.EXTRA_WIDGET_BOT_ID, -1L)
                if (botId > 0) WidgetDeepLink.BotComparison(botId) else null
            }
            else -> null
        } ?: return

        widgetDeepLinkStore.post(link)
    }
}

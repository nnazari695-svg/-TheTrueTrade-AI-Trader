package com.codeskraps.freqdroid.feature.bot.main

import androidx.compose.foundation.clickable
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.navigation.LocalAppNavigator
import com.codeskraps.freqdroid.domain.datasource.SettingsLocalDataSource
import com.codeskraps.freqdroid.domain.ntfy.NtfyDeliveryMode
import com.codeskraps.freqdroid.domain.settings.SettingsRepositoryImpl
import com.codeskraps.freqdroid.feature.common.theme.UiPrefs
import org.koin.core.context.startKoin
import org.koin.core.context.stopKoin
import org.koin.dsl.module
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test

/** [PaneDisplay] while the window crosses the width for two panes: a resized browser or Android window. */
@OptIn(ExperimentalTestApi::class)
class PaneDisplayTest {
    private val backStack = mutableStateListOf(StackEntry.Main)
    private val navigator = BackStackNavigator(backStack)
    private var areaWidth by mutableStateOf(WIDE)

    private object NoSettings : SettingsLocalDataSource {
        override fun getString(key: String, default: String) = default
        override fun putString(key: String, value: String) = Unit
        override fun getSecret(key: String): String? = null
        override fun putSecret(key: String, value: String) = Unit
    }

    /** The panes' dragged widths come from [UiPrefs]. */
    @BeforeTest
    fun startPrefs() {
        startKoin {
            modules(module { single { UiPrefs(SettingsRepositoryImpl(NoSettings, NtfyDeliveryMode.FOREGROUND_SERVICE)) } })
        }
    }

    @AfterTest
    fun stopPrefs() = stopKoin()

    private fun ComposeUiTest.show(tab: MainTab) = setContent {
        val scenes = remember(areaWidth) { PaneSceneStrategy(areaWidth, Dp.Unspecified, backStack, navigator, { tab }) }
        CompositionLocalProvider(LocalAppNavigator provides navigator) {
            PaneDisplay(backStack, scenes, onBack = navigator::pop) { entry ->
                var taps by rememberSaveable { mutableIntStateOf(0) }
                Text("${entry.route ?: "tabs"} $taps", Modifier.clickable { taps++ })
            }
        }
    }

    private fun ComposeUiTest.resize(width: Dp) {
        areaWidth = width
        waitForIdle()
    }

    private fun ComposeUiTest.push(route: AppRoute) {
        navigator.push(route)
        waitForIdle()
    }

    private fun ComposeUiTest.pop() {
        navigator.pop()
        waitForIdle()
    }

    /** The tabs were blank after back: the wide layout's scene was still there, and had their entry. */
    @Test
    fun backShowsTheTabsAfterTheWindowGotNarrow() = runComposeUiTest {
        show(MainTab.STATS)
        onNodeWithText("tabs 0").performClick()
        resize(NARROW)
        onNodeWithText("tabs 1").assertIsDisplayed()
        push(TRADE)
        onNodeWithText("$TRADE 0").assertIsDisplayed()
        pop()
        onNodeWithText("tabs 1").assertIsDisplayed()
    }

    @Test
    fun backShowsTheTabsAfterGoingNarrowWithAScreenOnTop() = runComposeUiTest {
        show(MainTab.STATS)
        push(TRADE)
        resize(NARROW)
        onNodeWithText("$TRADE 0").assertIsDisplayed()
        pop()
        onNodeWithText("tabs 0").assertIsDisplayed()
    }

    /** List and detail side by side, then one at a time, then side by side again, keeping what each saved. */
    @Test
    fun listAndDetailSurviveNarrowAndWideAgain() = runComposeUiTest {
        show(MainTab.BOTS)
        push(BOT)
        onNodeWithText("tabs 0").performClick()
        onNodeWithText("$BOT 0").performClick()
        repeat(2) {
            resize(NARROW)
            onNodeWithText("$BOT 1").assertIsDisplayed()
            push(TRADE)
            onNodeWithText("$TRADE 0").assertIsDisplayed()
            pop()
            onNodeWithText("$BOT 1").assertIsDisplayed()
            resize(WIDE)
            onNodeWithText("tabs 1").assertIsDisplayed()
            onNodeWithText("$BOT 1").assertIsDisplayed()
        }
        resize(NARROW)
        pop()
        onNodeWithText("tabs 1").assertIsDisplayed()
    }

    @Test
    fun aStackThatStartedNarrowSurvivesWideAndNarrowAgain() = runComposeUiTest {
        areaWidth = NARROW
        show(MainTab.BOTS)
        push(BOT)
        onNodeWithText("$BOT 0").performClick()
        push(TRADE)
        pop()
        resize(WIDE)
        onNodeWithText("tabs 0").assertIsDisplayed()
        onNodeWithText("$BOT 1").assertIsDisplayed()
        // The bot moves from the detail pane to the list pane, and back.
        push(TRADE)
        onNodeWithText("$BOT 1").assertIsDisplayed()
        onNodeWithText("$TRADE 0").assertIsDisplayed()
        resize(NARROW)
        onNodeWithText("$TRADE 0").assertIsDisplayed()
        pop()
        onNodeWithText("$BOT 1").assertIsDisplayed()
        pop()
        onNodeWithText("tabs 0").assertIsDisplayed()
        resize(WIDE)
        push(AppRoute.Settings)
        resize(NARROW)
        onNodeWithText("${AppRoute.Settings} 0").assertIsDisplayed()
        pop()
        onNodeWithText("tabs 0").assertIsDisplayed()
    }

    private companion object {
        val WIDE = TwoPaneMinWidth
        val NARROW = 412.dp
        val BOT = AppRoute.Bot(1)
        val TRADE = AppRoute.TradeDetail(1, 2)
    }
}

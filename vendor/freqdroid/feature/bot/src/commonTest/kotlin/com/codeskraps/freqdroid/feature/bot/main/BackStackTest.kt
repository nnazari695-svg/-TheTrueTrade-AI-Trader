package com.codeskraps.freqdroid.feature.bot.main

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.SaverScope
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import com.codeskraps.freqdroid.feature.common.screens.trade.TradeMode
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertSame

/**
 * Android saves the back stack with the activity's state when the app goes to the background
 * and brings it back after the process is killed (3.8.0 crashed there on a route that couldn't
 * be saved). Every route must survive the trip.
 */
class BackStackTest {

    private val routes = listOf(
        AppRoute.Bots,
        AppRoute.Pairs,
        AppRoute.Stats,
        AppRoute.Bot(botId = 3),
        AppRoute.Chart(botId = 3, pair = "x"),
        AppRoute.Trade(),
        AppRoute.Trade(botId = 3, pair = "x", tradeId = 4, mode = TradeMode.EXIT),
        AppRoute.TradeDetail(botId = 3, tradeId = 4),
        AppRoute.Logs(botId = 3),
        AppRoute.BotConfig(botId = 3),
        AppRoute.BotSetup(),
        AppRoute.BotSetup(botId = 3),
        AppRoute.Notifications(),
        AppRoute.Notifications(botName = "x"),
        AppRoute.Settings,
        AppRoute.ManageBots,
        AppRoute.NtfySettings,
        AppRoute.BotChannels,
        AppRoute.ColourSettings,
    )

    private val scope = SaverScope { true }

    @Test
    fun everyRouteSurvivesTheTrip() {
        val stack = mutableStateListOf(StackEntry.Main).apply { routes.forEach { add(StackEntry.of(it)) } }

        val saved = with(BackStackSaver) { scope.save(stack) }!!
        val restored = BackStackSaver.restore(saved)!!

        assertEquals(stack.toList(), restored.toList())
    }

    @Test
    fun objectRoutesStayTheSameObject() {
        // Exhaustive `when`s compare data objects; a restored one must still be the object.
        val stack = mutableStateListOf(StackEntry.of(AppRoute.Settings))
        val restored = BackStackSaver.restore(with(BackStackSaver) { scope.save(stack) }!!)!!
        assertSame(AppRoute.Settings, restored.single().route)
    }

    @Test
    fun theSameRouteTwiceIsTwoEntries() {
        val stack = mutableStateListOf(StackEntry.Main)
        val navigator = BackStackNavigator(stack)

        navigator.push(AppRoute.Bot(1))
        navigator.push(AppRoute.Bot(1))

        assertEquals(3, stack.size)
        assertNotEquals(stack[1].id, stack[2].id)
    }

    @Test
    fun popStopsAtTheRootAndPopToRootClears() {
        val stack = mutableStateListOf(StackEntry.Main)
        val navigator = BackStackNavigator(stack)

        navigator.pop()
        assertEquals(listOf(StackEntry.Main), stack.toList())

        navigator.push(AppRoute.Settings)
        navigator.push(AppRoute.ManageBots)
        navigator.popToRoot()
        assertEquals(listOf(StackEntry.Main), stack.toList())
    }

    @Test
    fun theRailsSettingsOpenOverTheScreenAndOnlyOnce() {
        val stack = mutableStateListOf(StackEntry.Main, StackEntry.of(AppRoute.Bot(1)))
        val navigator = BackStackNavigator(stack)
        openSettings(stack, navigator)
        assertEquals(listOf(null, AppRoute.Bot(1), AppRoute.Settings), stack.map { it.route })
        // Again, from one of its pages: back to Settings.
        navigator.push(AppRoute.ManageBots)
        openSettings(stack, navigator)
        openSettings(stack, navigator)
        assertEquals(listOf(null, AppRoute.Bot(1), AppRoute.Settings), stack.map { it.route })
    }
}

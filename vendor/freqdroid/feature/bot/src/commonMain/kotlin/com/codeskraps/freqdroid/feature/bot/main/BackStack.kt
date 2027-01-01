package com.codeskraps.freqdroid.feature.bot.main

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.snapshots.SnapshotStateList
import com.codeskraps.freqdroid.feature.common.navigation.AppNavigator
import com.codeskraps.freqdroid.feature.common.navigation.AppRoute
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlin.random.Random

/**
 * One screen on Android's back stack: [route], or the bottom bar ([MainShell]) when null. [id]
 * is new for every push, so the same route can be on the stack twice, each with its own state
 * and ViewModels.
 */
@Serializable
data class StackEntry(val route: AppRoute?, val id: String) {
    companion object {
        /** The bottom bar, at the root of the stack once there are bots. */
        val Main = StackEntry(route = null, id = "main")

        fun of(route: AppRoute) = StackEntry(route, Random.nextLong().toULong().toString(16))
    }
}

private val entriesSerializer = ListSerializer(StackEntry.serializer())

/**
 * Saves the back stack with the activity's state, as JSON: Android brings the stack back after
 * the process is killed in the background. A route that doesn't serialize fails to compile
 * rather than crashing there.
 */
val BackStackSaver: Saver<SnapshotStateList<StackEntry>, String> = Saver(
    save = { Json.encodeToString(entriesSerializer, it.toList()) },
    restore = { saved -> mutableStateListOf<StackEntry>().apply { addAll(Json.decodeFromString(entriesSerializer, saved)) } }
)

/** [AppNavigator] on a back stack of [StackEntry]s. `pop` on the root does nothing. */
class BackStackNavigator(private val stack: SnapshotStateList<StackEntry>) : AppNavigator {
    override fun push(route: AppRoute) {
        stack.add(StackEntry.of(route))
    }

    override fun pop() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    override fun popToRoot() {
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
}

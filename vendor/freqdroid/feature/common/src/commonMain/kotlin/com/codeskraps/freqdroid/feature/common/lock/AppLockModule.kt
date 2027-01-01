package com.codeskraps.freqdroid.feature.common.lock

import com.codeskraps.freqdroid.domain.datasource.BotLocalDataSource
import com.codeskraps.freqdroid.domain.sync.AppLifecycle
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import org.koin.core.scope.Scope

/**
 * [AppLock] as each platform binds it, from the start (`createdAtStart`), so it's locked before
 * the first screen. [main] is `Dispatchers.Main.immediate` where there is one, so the lifecycle
 * reaches it before the screen decides whether to ask; the web's Main has no immediate.
 * A PIN forgotten without [device] removes the bots saved here. [lifecycle] is when the app
 * leaves the front: the web's is the tab's visibility, which the app's own doesn't follow.
 */
fun Scope.newAppLock(
    device: DeviceAuth?,
    main: CoroutineDispatcher,
    lifecycle: AppLifecycle = get(),
): AppLock {
    val koin = getKoin()
    return AppLock(
        prefs = get(),
        device = device,
        lifecycle = lifecycle,
        scope = CoroutineScope(SupervisorJob() + main),
        resetData = {
            val bots = koin.get<BotLocalDataSource>()
            bots.getAllBots().forEach { bots.deleteBot(it.id) }
        },
    )
}

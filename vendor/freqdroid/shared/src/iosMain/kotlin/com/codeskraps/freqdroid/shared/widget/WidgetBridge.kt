package com.codeskraps.freqdroid.shared.widget

import com.codeskraps.freqdroid.domain.ntfy.PUSH_WIDGET_REFRESH_DELAY
import com.codeskraps.freqdroid.domain.usecase.RefreshWidgetsUseCase
import com.codeskraps.freqdroid.feature.bot.main.WidgetDeepLink
import com.codeskraps.freqdroid.feature.bot.main.WidgetDeepLinkStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/**
 * Swift-callable bridge for the iOS home-screen widget. Mirrors
 * `IosBgPollBridge` and lets Swift:
 *
 *  - get notified when a fresh snapshot lands (so it can reload widget timelines);
 *  - ask the Kotlin layer to fetch what the widgets show (on app resume or inside a
 *    BGAppRefreshTask) or to save what's cached, from callback-style code that can't
 *    call Kotlin `suspend` directly;
 *  - forward a `freqdroid://widget/...` deep link into [WidgetDeepLinkStore].
 */
class WidgetBridge {
    internal var refreshWidgets: RefreshWidgetsUseCase? = null
    internal var writer: IosWidgetSnapshotWriter? = null
    internal var deepLinkStore: WidgetDeepLinkStore? = null
    var onSnapshotUpdatedCallback: (() -> Unit)? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Main thread only. */
    private var pushRefresh: Job? = null

    /** Fetches every enabled bot; [completion] runs when the widgets' snapshot is saved. */
    fun refresh(completion: (Boolean) -> Unit) {
        run(completion) {
            refreshWidgets?.invoke()
            writer?.write()
        }
    }

    /**
     * [refresh] for a relay push that woke the app. A new one replaces one still waiting or
     * fetching, whose [completion] gets false. iOS gives about 30 seconds, so a bot that doesn't
     * answer is left out. Call it on the main thread.
     */
    fun refreshAfterPush(completion: (Boolean) -> Unit) {
        pushRefresh?.cancel()
        pushRefresh = run(completion) {
            delay(PUSH_WIDGET_REFRESH_DELAY)
            withTimeoutOrNull(PUSH_FETCH_LIMIT) { refreshWidgets?.invoke() }
            writer?.write()
        }
    }

    /** Saves what's cached, for the home screen the user is about to see. */
    fun save(completion: (Boolean) -> Unit) {
        run(completion) { writer?.write() }
    }

    private fun run(completion: (Boolean) -> Unit, work: suspend () -> Unit): Job =
        scope.launch {
            try {
                work()
                completion(true)
            } catch (_: Throwable) {
                completion(false)
            }
        }

    fun postSummaryDeepLink() {
        deepLinkStore?.post(WidgetDeepLink.Summary)
    }

    fun postBotDeepLink(botId: Long) {
        deepLinkStore?.post(WidgetDeepLink.BotComparison(botId))
    }

    private companion object {
        val PUSH_FETCH_LIMIT = 18.seconds
    }
}

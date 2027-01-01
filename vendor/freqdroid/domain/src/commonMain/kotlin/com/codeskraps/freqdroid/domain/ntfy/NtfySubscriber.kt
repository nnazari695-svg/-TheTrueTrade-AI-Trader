package com.codeskraps.freqdroid.domain.ntfy

interface NtfySubscriber {
    /** Start listening on all configured bot topics. No-op if already running. */
    fun start(
        configs: List<Pair<String, NtfyConfig>>,
        onMessageReceived: ((botName: String, ntfyId: String, title: String, message: String, topic: String, priority: Int) -> Unit)? = null
    )
    /** Stop all active subscriptions. */
    fun stop()
}

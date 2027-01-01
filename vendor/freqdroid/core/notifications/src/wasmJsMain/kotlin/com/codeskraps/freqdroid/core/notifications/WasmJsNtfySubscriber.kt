package com.codeskraps.freqdroid.core.notifications

import com.codeskraps.freqdroid.domain.ntfy.NtfyConfig
import com.codeskraps.freqdroid.domain.ntfy.NtfySubscriber

class WasmJsNtfySubscriber : NtfySubscriber {
    override fun start(
        configs: List<Pair<String, NtfyConfig>>,
        onMessageReceived: ((botName: String, ntfyId: String, title: String, message: String, topic: String, priority: Int) -> Unit)?
    ) {
        // Stub: web notifications not yet implemented
    }

    override fun stop() {
        // Stub
    }
}

package com.codeskraps.freqdroid.domain.ntfy

enum class NtfyDeliveryMode {
    /** Persistent SSE stream in a foreground service — live, battery-intensive. */
    FOREGROUND_SERVICE,
    /** Periodic WorkManager job that polls ntfy's cached messages — gentler on battery. */
    WORK_MANAGER,
    /**
     * FreqTrade webhook posts to push.freqdroid.com which forwards to FCM.
     * Encrypted end-to-FCM with NaCl sealed box. Battery-friendly real push.
     */
    FCM_RELAY
}

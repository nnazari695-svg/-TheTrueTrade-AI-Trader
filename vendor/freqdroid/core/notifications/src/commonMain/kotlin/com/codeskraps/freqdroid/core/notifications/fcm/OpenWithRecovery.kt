package com.codeskraps.freqdroid.core.notifications.fcm

/**
 * Opens a store whose encryption key may be gone, e.g. a file restored from a
 * backup without its Keystore key. When [open] throws, the next of [resets] runs
 * (each one more drastic) and [open] is tried again. After the last reset, the
 * failure propagates.
 */
fun <T> openWithRecovery(
    open: () -> T,
    resets: List<() -> Unit>,
    onReset: (attempt: Int, cause: Exception) -> Unit = { _, _ -> },
): T {
    var attempt = 0
    while (true) {
        try {
            return open()
        } catch (e: Exception) {
            if (attempt >= resets.size) throw e
            onReset(attempt + 1, e)
            resets[attempt]()
            attempt++
        }
    }
}

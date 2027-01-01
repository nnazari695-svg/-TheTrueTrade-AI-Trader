package com.codeskraps.freqdroid.domain.ntfy

/** Sends Settings → Notifications' test message to an ntfy server (`:core:notifications`). */
fun interface NtfyTester {
    /** Posts a test message to [serverUrl]'s `freqdroid-test` topic, with basic auth when both are set. */
    suspend fun sendTest(serverUrl: String, username: String, password: String): NtfyTestResult
}

sealed interface NtfyTestResult {
    /** Accepted, or rate-limited (429): the server is reachable and the login works. */
    data object Sent : NtfyTestResult
    data class Rejected(val status: Int, val description: String) : NtfyTestResult
    data class Failed(val message: String?) : NtfyTestResult
}

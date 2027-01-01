package com.codeskraps.freqdroid.domain.model

/**
 * The built-in demo bot: a simulated FreqTrade that runs inside the app, for trying FreqDroid
 * without a bot of your own (and for App Review). Its URL is under `.invalid`, a top-level
 * domain that never resolves, and `:core:remote` answers every call to it in memory, so nothing
 * leaves the phone.
 */
object DemoBot {
    const val NAME = "Demo bot"
    const val API_URL = "https://demo.freqdroid.invalid"
    const val USERNAME = "demo"
    const val PASSWORD = "demo"

    fun isDemo(apiUrl: String): Boolean = apiUrl.trim().trimEnd('/').equals(API_URL, ignoreCase = true)

    fun newBot(): Bot = Bot(name = NAME, apiUrl = API_URL, username = USERNAME, password = PASSWORD)
}

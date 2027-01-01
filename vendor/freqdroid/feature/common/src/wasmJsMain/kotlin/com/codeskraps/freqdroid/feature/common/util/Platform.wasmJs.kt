package com.codeskraps.freqdroid.feature.common.util

import kotlinx.browser.window

class WasmJsPlatform : Platform {
    override val name: String = "Web"
    override val isWeb: Boolean = true
    override val blocksHttpBots: Boolean
        get() = window.location.protocol.equals("https:", ignoreCase = true)
}

actual fun getPlatform(): Platform = WasmJsPlatform()

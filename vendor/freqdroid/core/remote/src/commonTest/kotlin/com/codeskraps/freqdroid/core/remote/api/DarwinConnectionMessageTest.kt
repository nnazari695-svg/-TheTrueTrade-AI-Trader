package com.codeskraps.freqdroid.core.remote.api

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class DarwinConnectionMessageTest {

    // What Ktor's Darwin engine said on the iPhone simulator with the test bot down (shortened).
    private val refused = "Exception in http request: Error Domain=NSURLErrorDomain Code=-1004 " +
        "\"Could not connect to the server.\" UserInfo={_kCFStreamErrorCodeKey=61, " +
        "NSUnderlyingError=0x10dfea820 {Error Domain=kCFErrorDomainCFNetwork Code=-1004 \"(null)\"}, " +
        "NSLocalizedDescription=Could not connect to the server., " +
        "NSErrorFailingURLStringKey=http://localhost:8080/api/v1/trade/13}"

    @Test
    fun cannotConnect() {
        assertEquals("Could not connect — is the bot running on this address/port?", darwinConnectionMessage(refused))
    }

    @Test
    fun timeoutAndNoInternet() {
        assertEquals("Connection timed out — is the bot running?", darwinConnectionMessage("Error Domain=NSURLErrorDomain Code=-1001 \"x\""))
        assertEquals("No internet connection", darwinConnectionMessage("Error Domain=NSURLErrorDomain Code=-1009 \"x\""))
    }

    @Test
    fun otherCodesKeepOnlyTheDescription() {
        val msg = "Error Domain=NSURLErrorDomain Code=-1011 \"x\" UserInfo={NSLocalizedDescription=Bad server response., NSErrorFailingURLKey=http://h}"
        assertEquals("Connection failed: Bad server response.", darwinConnectionMessage(msg))
    }

    @Test
    fun notDarwin() {
        assertNull(darwinConnectionMessage("Connection refused"))
    }
}

package com.codeskraps.freqdroid.domain.util

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class CleartextUrlTest {

    @Test
    fun httpsNeverWarns() {
        assertFalse(isCleartextToPublicHost("https://bot.example.com"))
        assertFalse(isCleartextToPublicHost("https://203.0.113.5:8080"))
        assertFalse(isCleartextToPublicHost("HTTPS://bot.example.com"))
    }

    @Test
    fun httpToPublicHostWarns() {
        listOf(
            "http://bot.example.com",
            "http://bot.example.com:8080/api/v1",
            "HTTP://Bot.Example.com",
            "  http://203.0.113.5:8080  ",
            "http://8.8.8.8",
            "http://172.32.0.1",          // just outside 172.16/12
            "http://172.15.255.255",
            "http://192.169.0.1",
            "http://100.128.0.1",         // just outside 100.64/10
            "http://user:pw@bot.example.com",
            "http://[2001:db8::1]:8080",
            "http://[::ffff:8.8.8.8]",
            "http://mybot.local.example.com",
        ).forEach { assertTrue(isCleartextToPublicHost(it), it) }
    }

    @Test
    fun httpToPrivateOrLocalHostDoesNotWarn() {
        listOf(
            "http://10.0.0.5:8080",
            "http://172.16.0.1",
            "http://172.31.255.254",
            "http://192.168.1.20:8080/api/v1",
            "http://127.0.0.1:8080",
            "http://169.254.1.1",
            "http://100.101.102.103:8080",  // Tailscale
            "http://localhost:8080",
            "http://raspberrypi:8080",
            "http://freqtrade.local",
            "http://bot.lan:8080",
            "http://bot.home.arpa",
            "http://bot.tail1234.ts.net",
            "http://[::1]:8080",
            "http://[fd12:3456::1]",
            "http://[fe80::1%25wlan0]",
            "http://[::ffff:192.168.1.2]",
            "http://bot.local.",
        ).forEach { assertFalse(isCleartextToPublicHost(it), it) }
    }

    @Test
    fun incompleteInputDoesNotWarn() {
        assertFalse(isCleartextToPublicHost(""))
        assertFalse(isCleartextToPublicHost("http://"))
        assertFalse(isCleartextToPublicHost("http://:8080"))
        assertFalse(isCleartextToPublicHost("bot.example.com"))
    }

    @Test
    fun malformedIpv4IsTreatedAsHostname() {
        // Not a valid IPv4 literal, so it's a dotted DNS name → public.
        assertTrue(isCleartextToPublicHost("http://192.168.1.300"))
        assertTrue(isCleartextToPublicHost("http://10.0.0"))
    }
}

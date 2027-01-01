package com.codeskraps.freqdroid.core.notifications.fcm

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class OpenWithRecoveryTest {

    @Test
    fun opensWithoutResettingWhenTheStoreIsFine() {
        val resets = mutableListOf<String>()
        val result = openWithRecovery(
            open = { "store" },
            resets = listOf({ resets += "file" }),
        )
        assertEquals("store", result)
        assertEquals(emptyList(), resets)
    }

    @Test
    fun deletesTheCorruptFileAndOpensAFreshOne() {
        var fileCorrupt = true
        val resets = mutableListOf<String>()
        val result = openWithRecovery(
            open = { if (fileCorrupt) error("AEADBadTagException") else "fresh" },
            resets = listOf(
                { resets += "file"; fileCorrupt = false },
                { resets += "key" },
            ),
        )
        assertEquals("fresh", result)
        assertEquals(listOf("file"), resets)
    }

    @Test
    fun escalatesToTheNextResetWhenTheFirstIsNotEnough() {
        var keyBroken = true
        val resets = mutableListOf<String>()
        val result = openWithRecovery(
            open = { if (keyBroken) error("KeyStoreException") else "fresh" },
            resets = listOf(
                { resets += "file" },
                { resets += "key"; keyBroken = false },
            ),
        )
        assertEquals("fresh", result)
        assertEquals(listOf("file", "key"), resets)
    }

    @Test
    fun rethrowsOnceEveryResetHasFailed() {
        var attempts = 0
        assertFailsWith<IllegalStateException> {
            openWithRecovery<String>(
                open = { attempts++; error("still broken") },
                resets = listOf({}, {}),
            )
        }
        assertEquals(3, attempts)
    }
}

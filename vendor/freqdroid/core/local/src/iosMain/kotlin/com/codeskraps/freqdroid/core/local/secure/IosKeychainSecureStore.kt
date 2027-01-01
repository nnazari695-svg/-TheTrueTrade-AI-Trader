@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package com.codeskraps.freqdroid.core.local.secure

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.convert
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryAddValue
import platform.CoreFoundation.CFDictionaryCreateMutable
import platform.CoreFoundation.CFMutableDictionaryRef
import platform.CoreFoundation.CFRelease
import platform.CoreFoundation.CFStringRef
import platform.CoreFoundation.CFTypeRef
import platform.CoreFoundation.CFTypeRefVar
import platform.CoreFoundation.kCFBooleanTrue
import platform.CoreFoundation.kCFTypeDictionaryKeyCallBacks
import platform.CoreFoundation.kCFTypeDictionaryValueCallBacks
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.create
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
import platform.Security.errSecItemNotFound
import platform.Security.errSecSuccess
import platform.Security.kSecAttrAccessible
import platform.Security.kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly
import platform.Security.kSecAttrAccount
import platform.Security.kSecAttrService
import platform.Security.kSecClass
import platform.Security.kSecClassGenericPassword
import platform.Security.kSecMatchLimit
import platform.Security.kSecMatchLimitOne
import platform.Security.kSecReturnData
import platform.Security.kSecValueData
import platform.posix.memcpy

/**
 * Keychain generic passwords under one service, one item per key.
 *
 * `AfterFirstUnlockThisDeviceOnly`: readable by background tasks once the device
 * has been unlocked after boot, and never synced to iCloud Keychain or restored
 * onto another device. A restored database therefore finds its passwords
 * [SecretRead.Missing], and those bots ask for the password again.
 */
class IosKeychainSecureStore(
    private val service: String = DEFAULT_SERVICE
) : SecureStore {

    override fun read(key: String): SecretRead = memScoped {
        val query = CfQuery(key)
        query.add(kSecReturnData, kCFBooleanTrue)
        query.add(kSecMatchLimit, kSecMatchLimitOne)
        val result = alloc<CFTypeRefVar>()
        val status = try {
            SecItemCopyMatching(query.dict, result.ptr)
        } finally {
            query.release()
        }
        when (status) {
            errSecSuccess -> {
                val data = CFBridgingRelease(result.value) as? NSData
                if (data == null) SecretRead.Unreadable
                else SecretRead.Value(data.toByteArray().decodeToString())
            }
            errSecItemNotFound -> SecretRead.Missing
            // e.g. errSecInteractionNotAllowed before the first unlock: transient,
            // so the item is left alone.
            else -> SecretRead.Unreadable
        }
    }

    override fun write(key: String, value: String) {
        delete(key)
        val query = CfQuery(key)
        try {
            query.addObject(kSecValueData, value.encodeToByteArray().toNSData())
            query.add(kSecAttrAccessible, kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
            val status = SecItemAdd(query.dict, null)
            check(status == errSecSuccess) { "Keychain write failed ($status)" }
        } finally {
            query.release()
        }
    }

    override fun delete(key: String) {
        val query = CfQuery(key)
        val status = try {
            SecItemDelete(query.dict)
        } finally {
            query.release()
        }
        check(status == errSecSuccess || status == errSecItemNotFound) {
            "Keychain delete failed ($status)"
        }
    }

    /** A mutable CFDictionary for `class + service + account`, released by [release]. */
    private inner class CfQuery(account: String) {
        private val retained = mutableListOf<CFTypeRef?>()
        val dict: CFMutableDictionaryRef? = CFDictionaryCreateMutable(
            null, 0, kCFTypeDictionaryKeyCallBacks.ptr, kCFTypeDictionaryValueCallBacks.ptr
        )

        init {
            add(kSecClass, kSecClassGenericPassword)
            addObject(kSecAttrService, service)
            addObject(kSecAttrAccount, account)
        }

        fun add(key: CFStringRef?, value: CFTypeRef?) {
            CFDictionaryAddValue(dict, key, value)
        }

        /** Bridges a Kotlin/ObjC object; the dictionary retains its own reference. */
        fun addObject(key: CFStringRef?, value: Any) {
            val ref = CFBridgingRetain(value)
            retained += ref
            CFDictionaryAddValue(dict, key, ref)
        }

        fun release() {
            retained.forEach { CFRelease(it) }
            retained.clear()
            CFRelease(dict)
        }
    }

    companion object {
        const val DEFAULT_SERVICE = "com.codeskraps.freqdroid.secrets"
    }
}

private fun ByteArray.toNSData(): NSData =
    if (isEmpty()) NSData()
    else usePinned { NSData.create(bytes = it.addressOf(0), length = size.convert()) }

private fun NSData.toByteArray(): ByteArray {
    val size = length.toInt()
    if (size == 0) return ByteArray(0)
    return ByteArray(size).apply {
        usePinned { memcpy(it.addressOf(0), bytes, length) }
    }
}

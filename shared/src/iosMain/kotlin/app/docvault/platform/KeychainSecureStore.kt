@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package app.docvault.platform

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.CoreFoundation.CFDictionaryRef
import platform.CoreFoundation.CFTypeRefVar
import platform.Foundation.CFBridgingRelease
import platform.Foundation.CFBridgingRetain
import platform.Foundation.NSData
import platform.Foundation.NSString
import platform.Foundation.NSUTF8StringEncoding
import platform.Foundation.create
import platform.Foundation.dataUsingEncoding
import platform.Security.SecItemAdd
import platform.Security.SecItemCopyMatching
import platform.Security.SecItemDelete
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

/**
 * Generic-password Keychain items under one service. AfterFirstUnlockThisDeviceOnly: readable for
 * background refresh, never synced to iCloud Keychain or restored onto another device.
 */
class KeychainSecureStore(private val service: String = "app.docvault.secure") : SecureStore {

    private fun query(vararg extra: Pair<Any?, Any?>): CFDictionaryRef? {
        val map = mutableMapOf<Any?, Any?>(kSecClass to kSecClassGenericPassword, kSecAttrService to service)
        extra.forEach { (k, v) -> map[k] = v }
        @Suppress("UNCHECKED_CAST")
        return CFBridgingRetain(map as Map<Any?, *>) as CFDictionaryRef?
    }

    override fun get(key: String): String? = memScoped {
        val q = query(kSecAttrAccount to key, kSecReturnData to true, kSecMatchLimit to kSecMatchLimitOne)
        val result = alloc<CFTypeRefVar>()
        val status = SecItemCopyMatching(q, result.ptr)
        CFBridgingRelease(q)
        if (status != 0) return null
        val data = CFBridgingRelease(result.value) as? NSData ?: return null
        NSString.create(data, NSUTF8StringEncoding)?.toString()
    }

    override fun put(key: String, value: String) {
        remove(key)
        @Suppress("CAST_NEVER_SUCCEEDS")
        val data = (value as NSString).dataUsingEncoding(NSUTF8StringEncoding) ?: return
        val q = query(kSecAttrAccount to key, kSecValueData to data, kSecAttrAccessible to kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly)
        SecItemAdd(q, null)
        CFBridgingRelease(q)
    }

    override fun remove(key: String) {
        val q = query(kSecAttrAccount to key)
        SecItemDelete(q)
        CFBridgingRelease(q)
    }

    override fun clear() {
        val q = query()
        SecItemDelete(q)
        CFBridgingRelease(q)
    }
}

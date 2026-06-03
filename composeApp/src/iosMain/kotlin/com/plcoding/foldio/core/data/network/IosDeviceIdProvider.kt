package com.plcoding.foldio.core.data.network

import com.plcoding.foldio.core.domain.DevicePlatform
import platform.Foundation.NSUUID
import platform.Foundation.NSUserDefaults

/**
 * iOS [DeviceIdProvider] backed by `NSUserDefaults`. Same KDoc rationale
 * as the Android counterpart — the stored value is a debug correlation
 * label, not secret material, so Keychain is unnecessary.
 *
 * `NSUserDefaults` survives app suspension / relaunch and is cleared
 * only on uninstall (acceptable per the contract: a fresh install can
 * present a fresh debug identity).
 */
internal class IosDeviceIdProvider : DeviceIdProvider {

    private val defaults: NSUserDefaults = NSUserDefaults.standardUserDefaults

    // No @Volatile on Kotlin/Native — main-thread serialization is the
    // only writer pattern in practice (DeviceIdProvider is touched by
    // boot + HTTP defaultRequest, both on the main UI dispatcher path
    // for this lookup). A race that double-generates the UUID is benign
    // because the second write would overwrite the first with another
    // UUID — the cached value still converges. The next launch reads
    // the persisted value.
    private var cached: String? = null

    override val platform: DevicePlatform = DevicePlatform.IOS

    override fun deviceId(): String {
        cached?.let { return it }
        val existing = defaults.stringForKey(KEY_DEVICE_ID)
        if (existing != null) {
            cached = existing
            return existing
        }
        val generated = NSUUID().UUIDString
        defaults.setObject(generated, forKey = KEY_DEVICE_ID)
        cached = generated
        return generated
    }

    private companion object {
        const val KEY_DEVICE_ID = "foldio_device_id"
    }
}

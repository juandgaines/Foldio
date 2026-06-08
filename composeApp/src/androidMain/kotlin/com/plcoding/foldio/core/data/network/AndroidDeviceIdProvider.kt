package com.plcoding.foldio.core.data.network

import android.content.Context
import android.content.SharedPreferences
import com.plcoding.foldio.core.domain.DevicePlatform
import java.util.UUID

/**
 * Android [DeviceIdProvider] backed by a plain `SharedPreferences` file
 * dedicated to debug-correlation identity. Not encrypted because the
 * stored value carries no secret material — it is a per-install opaque
 * label that the server uses for log triage (see KDoc on
 * [DeviceIdProvider]).
 *
 * Generation is lazy on first read and `apply()`-persisted (off-thread
 * commit; the in-memory `cached` field guarantees subsequent reads see
 * the new value immediately even before the SharedPreferences fsync
 * completes).
 */
internal class AndroidDeviceIdProvider(context: Context) : DeviceIdProvider {

    private val appContext: Context = context.applicationContext

    // Lazy: the SharedPreferences file is only opened on the first deviceId()
    // read, not at construction — the provider is created during Koin module
    // load but `deviceId()` is first touched later (HTTP defaultRequest / boot
    // log), so we defer the disk-backed prefs open until it's actually needed.
    private val prefs: SharedPreferences by lazy {
        appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    }

    @Volatile
    private var cached: String? = null

    override val platform: DevicePlatform = DevicePlatform.ANDROID

    override fun deviceId(): String {
        cached?.let { return it }
        synchronized(this) {
            cached?.let { return it }
            val existing = prefs.getString(KEY_DEVICE_ID, null)
            if (existing != null) {
                cached = existing
                return existing
            }
            val generated = UUID.randomUUID().toString()
            prefs.edit().putString(KEY_DEVICE_ID, generated).apply()
            cached = generated
            return generated
        }
    }

    private companion object {
        const val PREFS_NAME = "foldio_device_identity"
        const val KEY_DEVICE_ID = "device_id"
    }
}

package com.plcoding.foldio.auth.platform

import androidx.fragment.app.FragmentActivity
import java.lang.ref.WeakReference

/**
 * Single point of indirection between [MasterKeyStore.android.kt] and the foreground
 * Activity that hosts BiometricPrompt.
 *
 * [MasterKeyStore] cannot reference [FragmentActivity] directly because its lifetime
 * is process-scoped (it lives in Koin as a `single`). The activity providing the
 * biometric host is short-lived and may be recreated. MainActivity binds itself
 * here in `onResume` and clears the reference in `onPause`; biometric calls that
 * arrive while no activity is foregrounded fail with [BiometricUnwrapFailure.UNAVAILABLE].
 *
 * Stored as a [WeakReference] so leaks cannot extend the activity's life.
 */
class BiometricActivityHolder {

    @Volatile
    private var ref: WeakReference<FragmentActivity>? = null

    fun bind(activity: FragmentActivity) {
        ref = WeakReference(activity)
    }

    fun unbind(activity: FragmentActivity) {
        if (ref?.get() === activity) {
            ref = null
        }
    }

    fun current(): FragmentActivity? = ref?.get()
}

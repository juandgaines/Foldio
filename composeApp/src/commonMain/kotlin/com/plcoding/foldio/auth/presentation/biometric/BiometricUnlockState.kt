package com.plcoding.foldio.auth.presentation.biometric

import com.plcoding.foldio.core.presentation.util.UiText

/**
 * State for [BiometricUnlockScreen] — the cold-start unlock gate when biometric
 * is enrolled. UPG-001-029 / -030 / -031 / -034.
 */
data class BiometricUnlockState(
    val stage: Stage = Stage.Idle,
    val errorBanner: UiText? = null,
) {
    enum class Stage {
        /** Initial — show the icon + "Unlock" CTA without auto-prompting. */
        Idle,

        /** System biometric prompt is on screen. */
        Authenticating,

        /** Successfully unwrapped master key. Navigation handled via event. */
        Unlocked,

        /**
         * User cancelled or biometric failed — surface "Use passphrase instead"
         * link prominently. UPG-001-031.
         */
        Cancelled,
    }
}

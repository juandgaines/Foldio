package com.plcoding.foldio.auth.presentation.biometric

import com.plcoding.foldio.core.presentation.util.UiText

/**
 * State for [BiometricUnlockScreen] — the cold-start re-lock gate (Figma
 * `Re-lock — Phone` 1949:13004). The screen shows:
 *  - "Welcome back" + cached email + "Locked" chip in the brand pane.
 *  - A master-password field as the primary input.
 *  - "Unlock" CTA → password unlock via [com.plcoding.foldio.auth.domain.AuthRepository.unlockWithPassword]
 *    (offline; uses the cached `wrappedMasterKey` blob).
 *  - "Use biometric unlock" CTA → only when [hasBiometric]; runs the
 *    existing [com.plcoding.foldio.core.domain.crypto.MasterKeyStore.unwrap]
 *    flow which triggers the system biometric prompt.
 *  - "Sign in to a different account" → routes back to LoginRoute.
 *
 * UPG-001-029 / -030 / -031 / -034.
 */
data class BiometricUnlockState(
    val email: String = "",
    val password: String = "",
    val isPasswordVisible: Boolean = false,
    val hasBiometric: Boolean = false,
    val errorBanner: UiText? = null,
    val stage: Stage = Stage.Idle,
) {
    enum class Stage {
        /** Initial — form visible, awaiting user input. */
        Idle,

        /** Either the password unwrap or the system biometric prompt is in flight. */
        Authenticating,

        /** Successfully unwrapped master key. Navigation handled via event. */
        Unlocked,

        /**
         * Biometric unlock cancelled or failed — keep the form visible so the
         * user can fall back to password. UPG-001-031.
         */
        Cancelled,
    }
}

package com.plcoding.foldio.core.presentation.filepicker

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSLock
import platform.Foundation.NSURL

/**
 * Process-local token → [NSURL] registry bridging the iOS picker to
 * [com.plcoding.foldio.upload.data.IosSourceFileFactory].
 *
 * The security scope granted by `UIDocumentPickerViewController` is state on
 * the `NSURL` **object**, not on its path: "Security-scoped URLs have state
 * that round tripping via a string does not preserve" (Apple DTS, forum
 * 685599). `PickedFile.reference` is a `String` in commonMain (Android stores
 * a `content://` URI there), so iOS stores an opaque token and keeps the
 * scope-carrying object here.
 *
 * ### Lifetime: entries live until an explicit logout or password change
 *
 * Entries are dropped only by [clear], wired via [PickedUrlSessionCleanup] —
 * which runs from `AuthRepositoryImpl.logout()` / `confirmPasswordChange()`,
 * the only two sites that invoke `SessionCleanupParticipant`s.
 *
 * That is narrower than "the session ended". The other session-end paths —
 * refresh failure / token reuse (`TokenRefresher`) and server-pushed
 * `SESSION_REVOKED` (`SyncEventDispatcher`, `KtorSyncRepository`) — call
 * `SessionManager.clearSession()` directly, and that function does not run
 * participants at all, so entries survive those. Pre-existing and not
 * specific to this registry: `UploadSessionCleanup` / `DownloadSessionCleanup`
 * have the same blind spot, so in-flight transfers also outlive a revoked
 * session today. The fix belongs in `SessionManagerImpl.clearSession()` and is
 * tracked separately — until then, do not read this as a guarantee.
 *
 * Two things this deliberately does NOT do:
 *
 * - **No consume-on-[resolve].** The name-collision dialog re-runs
 *   `performUpload` with the same `PickedFile` for Keep both / Replace, and
 *   quota recovery retries the same attempt, so one pick can be opened
 *   several times.
 * - **No count-based eviction.** A cap cannot distinguish a token the
 *   ViewModel still holds (`pendingCollision`, `lastUploadAttempt`) from a
 *   dead one, so evicting oldest-first silently discards a live pick and the
 *   user's Keep-both/Replace choice fails as a generic upload error. Only the
 *   ViewModel knows that liveness, so retaining for the session is the safe
 *   approximation available to iosMain.
 *
 * Retention costs one `NSURL` per pick — the registry holds objects, never
 * leases nor file data. Ordinary use is dozens of picks between app kills;
 * a long-lived process with thousands of them still lands well short of
 * memory pressure. Cheaper than a wrong answer.
 *
 * Not durable: a token is meaningless after a process restart. Persisting a
 * pick across process death needs a security-scoped bookmark (tracked for the
 * resume-interrupted-encryption work, which also owns the actionable
 * "pick it again" error for an unresolvable reference).
 */
@OptIn(ExperimentalForeignApi::class)
internal class ScopedUrlRegistry {

    private val lock = NSLock()
    private val entries = mutableMapOf<String, NSURL>()
    private var counter: Long = 0

    /** Registers [url] and returns the opaque token to put in `PickedFile.reference`. */
    fun register(url: NSURL): String {
        lock.lock()
        try {
            val token = "$TOKEN_PREFIX${counter++}"
            entries[token] = url
            return token
        } finally {
            lock.unlock()
        }
    }

    /** Returns the scope-carrying [NSURL] for [token], or null if unknown. */
    fun resolve(token: String): NSURL? {
        lock.lock()
        try {
            return entries[token]
        } finally {
            lock.unlock()
        }
    }

    /** Drops every registered URL. Wired to logout via [PickedUrlSessionCleanup]. */
    fun clear() {
        lock.lock()
        try {
            entries.clear()
        } finally {
            lock.unlock()
        }
    }

    internal fun size(): Int {
        lock.lock()
        try {
            return entries.size
        } finally {
            lock.unlock()
        }
    }

    companion object {
        private const val TOKEN_PREFIX = "foldio-picked-url:"

        /**
         * The picker delegates are ObjC callbacks constructed outside any Koin
         * scope, and must reach the same registry the Koin-wired
         * `IosSourceFileFactory` reads — hence a process-wide singleton, which
         * `PlatformModule.ios.kt` hands back rather than building its own.
         * (`koinInject` in the picker composable, passing the instance down to
         * the delegate, would work too; left as a follow-up rather than DI
         * churn inside a bug fix.)
         */
        val shared = ScopedUrlRegistry()
    }
}

@file:OptIn(ExperimentalForeignApi::class)

package com.plcoding.foldio.core.data

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSBundle
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSSearchPathDirectory
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask
import platform.Foundation.NSApplicationSupportDirectory

/**
 * Single source of truth for Foldio's iOS on-disk roots (ADR-036).
 *
 * `Info.plist`'s `UIFileSharingEnabled` + `LSSupportsOpeningDocumentsInPlace` (#298)
 * expose the WHOLE `Documents` directory in Files → On My iPhone → Foldio. Apple states
 * the precondition as an ordering (Tech Talk 204): *"Once you have verified that your
 * Documents directory only contains files that should be exposed, the Files app can show
 * them"* — and there is no hide-after-the-fact option (DTS 132021). So `Documents` holds
 * ONLY [downloads]; everything private moves to [appSupport] (iOS's `filesDir` analog,
 * never surfaced by file sharing — QA1699) and plaintext staging to [plaintextStaging].
 *
 * The backup flag is **hygiene, not a security boundary** — Apple: it *"exists only to
 * provide guidance… not a mechanism to guarantee"*. SQLCipher is the confidentiality
 * boundary. The flag satisfies Apple's hard must: *"Any file that can be re-created or
 * downloaded must be excluded from the backup."*
 */
internal object IosAppDirectories {

    /**
     * `Library/Application Support/<bundle-id>/` — Android's `filesDir`. Durable, not
     * purgeable, not Files-exposed. Apple: *"consider naming the directory with the app's
     * bundle identifier to avoid potential conflicts with directories the system may
     * create there"*. Application Support does NOT exist by default, hence the
     * intermediate-directory create.
     */
    fun appSupport(): String {
        val bundleId = NSBundle.mainBundle.bundleIdentifier ?: FALLBACK_BUNDLE_ID
        return ensureBackupExcludedDir("${directoryPath(NSApplicationSupportDirectory)}/$bundleId")
    }

    /** `Documents/` — Files-exposed. Nothing but [downloads] may live here. */
    fun documents(): String = directoryPath(NSDocumentDirectory)

    /**
     * `AppSupport/<bundle-id>/export_cipher/` — the #298 export's ciphertext temp, durable so it
     * survives a force-quit between bytes-land and decrypt.
     *
     * Lives here rather than on `IosExportEngine` because it has TWO writers — the engine's
     * cache-hit staging and `IosExportUrlSession`'s background-transfer landing — and the engine's
     * companion is private, so the session hand-rolled its own copy of the path. That copy silently
     * became a *sibling* directory the moment this root gained the bundle-id scope. One definition,
     * both callers: divergence is now structurally impossible rather than comment-enforced.
     */
    fun exportCipher(): String = ensureBackupExcludedDir("${appSupport()}/$EXPORT_CIPHER_DIR")

    /**
     * `Documents/Downloads/` — the ONE user-visible root, surfaced as "On My iPhone →
     * Foldio → Downloads". Exports are copies of cloud objects, so the directory is
     * backup-excluded even though it stays in `Documents`.
     */
    fun downloads(): String = ensureBackupExcludedDir("${documents()}/$DOWNLOADS_DIR")

    /**
     * `tmp/external_edit_plaintext/` — decrypted bytes handed to QuickLook / the share
     * sheet. `tmp` is UNCONDITIONALLY not backed up (no xattr to lose), and iOS has no
     * save-back path today (ADR-030), so nothing re-reads these bytes after hand-off.
     */
    fun plaintextStaging(): String = ensureDir("${NSTemporaryDirectory()}$PLAINTEXT_DIR")

    /**
     * Per-launch preparation. Called from `startKoinIfNeeded` BEFORE the graph resolves
     * anything, because order is mandatory: create dir → mark dir → create files
     * (`setResourceValue` throws if the node doesn't exist).
     *
     * Re-marks on EVERY launch by design: `NSURLIsExcludedFromBackupKey` is an xattr on
     * the directory *inode*, so a delete-and-recreate drops it **silently, with no error**.
     * Apple: *"Because certain file operations can reset resource values, make sure you set
     * an excluded file's resource values each time you save it."* Idempotent — safe to call
     * twice per launch (AppDelegate + scene `configure {}` both route here).
     */
    fun prepare() {
        appSupport()
        // Eager create: an empty Documents may not surface the app in Files at all, and the
        // target layout hits that state on a fresh install (Firefox does the same in Profile.swift).
        downloads()
        sweepPlaintextStaging()
        sweepLegacyDocuments()
    }

    /**
     * Wipes plaintext staging at launch. The dismiss-wipe in `IosExternalEditor` stays, but
     * `completionWithItemsHandler` doesn't fire on every cancellation path and "Save to Files"
     * may copy after dismiss — so a sweep, not a tighter synchronous delete, is the backstop.
     */
    private fun sweepPlaintextStaging() {
        val manager = NSFileManager.defaultManager
        val dir = "${NSTemporaryDirectory()}$PLAINTEXT_DIR"
        if (!manager.fileExistsAtPath(dir)) return
        manager.contentsOfDirectoryAtPath(dir, error = null).orEmpty().forEach { entry ->
            (entry as? String)?.let { manager.removeItemAtPath("$dir/$it", error = null) }
        }
    }

    /**
     * One-shot delete of the pre-ADR-036 `Documents` residue. NOT a migration — the DB,
     * passphrase and session store are re-created empty (users re-authenticate; offline pins
     * re-download). Insurance for TestFlight upgraders who don't delete the app, so their
     * private files stop being browsable. Precedent: Firefox's
     * `AdsClientDocumentsDirectoryMigration.swift`. Best-effort; failures are ignored.
     */
    private fun sweepLegacyDocuments() {
        val defaults = NSUserDefaults.standardUserDefaults
        if (defaults.boolForKey(LEGACY_SWEPT_KEY)) return
        val manager = NSFileManager.defaultManager
        val docs = documents()
        LEGACY_DOCUMENTS_ENTRIES.forEach { entry ->
            manager.removeItemAtPath("$docs/$entry", error = null)
        }
        defaults.setBool(true, forKey = LEGACY_SWEPT_KEY)
    }

    private fun ensureDir(path: String): String {
        val manager = NSFileManager.defaultManager
        if (!manager.fileExistsAtPath(path)) {
            manager.createDirectoryAtPath(
                path,
                withIntermediateDirectories = true,
                attributes = null,
                error = null,
            )
        }
        return path
    }

    /**
     * Marks the DIRECTORY, not its files — Apple's sanctioned idiom and the only approach
     * that can't lose the flag to an atomic replace or race SQLite's creation of `-wal`/`-shm`.
     * Children inherit exclusion from the marked parent.
     */
    private fun ensureBackupExcludedDir(path: String): String {
        ensureDir(path)
        NSURL.fileURLWithPath(path)
            .setResourceValue(true, forKey = NSURLIsExcludedFromBackupKey, error = null)
        return path
    }

    private fun directoryPath(directory: NSSearchPathDirectory): String {
        val url = NSFileManager.defaultManager.URLForDirectory(
            directory = directory,
            inDomain = NSUserDomainMask,
            appropriateForURL = null,
            create = true,
            error = null,
        )?.path
        return requireNotNull(url) { "iOS directory path unavailable for $directory" }
    }

    const val DOWNLOADS_DIR = "Downloads"
    const val EXPORT_CIPHER_DIR = "export_cipher"

    private const val PLAINTEXT_DIR = "external_edit_plaintext"
    private const val FALLBACK_BUNDLE_ID = "com.plcoding.foldio"
    private const val LEGACY_SWEPT_KEY = "foldio.legacyDocumentsSwept.v1"

    /** Everything ADR-036 moved out of `Documents`. `Downloads` is deliberately absent. */
    private val LEGACY_DOCUMENTS_ENTRIES = listOf(
        "foldio.db",
        "foldio.db-wal",
        "foldio.db-shm",
        "foldio.db.key",
        "session.preferences_pb",
        "upload_temp_cipher",
        "download_cipher_cache",
        "external_edit_plaintext",
    )
}

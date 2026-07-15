@file:OptIn(ExperimentalForeignApi::class)

package com.plcoding.foldio.core.data

import com.plcoding.foldio.core.test.TestDispatcherProvider
import com.plcoding.foldio.downloads.data.IosFileDownloadCacheStore
import com.plcoding.foldio.upload.data.IosFileTempCipherStore
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import platform.Foundation.NSFileManager
import platform.Foundation.NSNumber
import platform.Foundation.NSTemporaryDirectory
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey

/**
 * ADR-036 hygiene invariants. `Info.plist`'s `UIFileSharingEnabled` exposes the WHOLE
 * `Documents` directory in Files, so "nothing but Downloads lives there" is a security
 * property, not tidiness — and it's the kind that silently regresses the next time
 * someone reaches for `NSDocumentDirectory`. Firefox needed a migration *after* leaking
 * a DB into Documents; this test is the cheaper version of that lesson.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class IosAppDirectoriesHygieneTest {

    private val manager = NSFileManager.defaultManager

    /**
     * THE invariant: exercising every store that writes durable state must add NOTHING to
     * Documents except `Downloads/`.
     *
     * Asserted as a *delta* rather than "Documents is empty" on purpose — the test host's
     * container is shared with simulator system daemons (`AMDSQLite.db.0`,
     * `com.apple.springboard.appLibrary`, …), which a literal emptiness check would trip
     * over while telling us nothing about Foldio. The delta is immune to that and still
     * fails the moment a Foldio store reaches for `NSDocumentDirectory` again.
     */
    @Test
    fun exercising_the_stores_adds_nothing_to_documents_but_downloads() = runTest {
        IosAppDirectories.prepare()
        val before = documentsEntries()

        // Real writes through the real stores — the paths that lived in Documents pre-ADR-036.
        val dispatchers = TestDispatcherProvider(UnconfinedTestDispatcher(testScheduler))
        val tempCipher = IosFileTempCipherStore(dispatchers)
        val handle = tempCipher.allocate("hygiene-upload")
        tempCipher.append(handle, ByteArray(8) { 1 })

        val downloadCache = IosFileDownloadCacheStore(dispatchers)
        downloadCache.write("hygiene-file", "v1", ByteArray(8) { 2 })
        downloadCache.appendPartial("hygiene-file", "v2", ByteArray(4) { 3 })

        manager.createFileAtPath(
            "${IosAppDirectories.plaintextStaging()}/secret.txt",
            contents = null,
            attributes = null,
        )
        manager.createFileAtPath(
            IosFileDownloadCacheStore.resumeDataPathFor("hygiene-file"),
            contents = null,
            attributes = null,
        )

        val added = documentsEntries() - before
        assertEquals(
            emptySet(),
            added - IosAppDirectories.DOWNLOADS_DIR,
            "Documents is Files-exposed (UIFileSharingEnabled) — only Downloads may live " +
                "there. Route private state through IosAppDirectories.appSupport() and " +
                "plaintext through plaintextStaging().",
        )

        tempCipher.delete(handle)
        downloadCache.delete("hygiene-file", "v1")
        downloadCache.deletePartial("hygiene-file", "v2")
    }

    private fun documentsEntries(): Set<String> =
        manager.contentsOfDirectoryAtPath(IosAppDirectories.documents(), error = null)
            .orEmpty()
            .mapNotNull { it as? String }
            .toSet()

    /** Regression guard for the exact artifacts ADR-036 moved out. */
    @Test
    fun no_private_artifact_is_reachable_under_documents() {
        IosAppDirectories.prepare()
        val docs = IosAppDirectories.documents()

        listOf(
            "foldio.db",
            "foldio.db.key",
            "session.preferences_pb",
            "upload_temp_cipher",
            "download_cipher_cache",
            "external_edit_plaintext",
        ).forEach { leaked ->
            assertTrue(
                !manager.fileExistsAtPath("$docs/$leaked"),
                "$leaked must not be under the Files-exposed Documents dir (ADR-036)",
            )
        }
    }

    /**
     * Both roots must be backup-excluded. A `nil` resource value means "never set" — as
     * much a failure as `false`, and the likelier one, since the xattr lives on the
     * directory inode and vanishes silently if the dir is deleted and recreated.
     */
    @Test
    fun both_persistent_roots_are_backup_excluded() {
        IosAppDirectories.prepare()

        listOf(IosAppDirectories.appSupport(), IosAppDirectories.downloads()).forEach { path ->
            assertTrue(isBackupExcluded(path), "$path is not excluded from backup")
        }
    }

    /**
     * Rule 4, the load-bearing one: delete-and-recreate silently drops the xattr, so
     * `prepare` must re-assert it on EVERY launch rather than only on first create.
     */
    @Test
    fun prepare_reapplies_exclusion_after_the_directory_is_recreated() {
        IosAppDirectories.prepare()
        val appSupport = IosAppDirectories.appSupport()

        // Simulate the flag-losing operation: drop the marked dir and recreate it bare.
        manager.removeItemAtPath(appSupport, error = null)
        manager.createDirectoryAtPath(
            appSupport,
            withIntermediateDirectories = true,
            attributes = null,
            error = null,
        )
        assertTrue(
            !isBackupExcluded(appSupport),
            "precondition: a recreated dir should have lost the xattr",
        )

        IosAppDirectories.prepare()

        assertTrue(isBackupExcluded(appSupport), "prepare() must re-apply the flag every launch")
    }

    /** Plaintext staging must be in `tmp` — unconditionally not backed up, no xattr to lose. */
    @Test
    fun plaintext_staging_lives_under_tmp() {
        val staging = IosAppDirectories.plaintextStaging()

        assertTrue(
            staging.startsWith(NSTemporaryDirectory()),
            "plaintext staging must be under tmp/, was $staging",
        )
        assertTrue(manager.fileExistsAtPath(staging))
    }

    /** The launch sweep backstops the dismiss-wipe that `completionWithItemsHandler` can miss. */
    @Test
    fun prepare_sweeps_leftover_plaintext() {
        val staging = IosAppDirectories.plaintextStaging()
        val leftover = "$staging/leaked.txt"
        manager.createFileAtPath(leftover, contents = null, attributes = null)
        assertTrue(manager.fileExistsAtPath(leftover), "precondition: leftover staged")

        IosAppDirectories.prepare()

        assertTrue(!manager.fileExistsAtPath(leftover), "prepare() must sweep stale plaintext")
    }

    /** Reads the flag back rather than trusting the write. `nil` (never set) is a failure. */
    private fun isBackupExcluded(path: String): Boolean {
        val values = NSURL.fileURLWithPath(path)
            .resourceValuesForKeys(listOf(NSURLIsExcludedFromBackupKey), error = null)
        val excluded = values?.get(NSURLIsExcludedFromBackupKey)
        assertNotNull(excluded, "$path has no NSURLIsExcludedFromBackupKey value at all (never set)")
        return (excluded as? NSNumber)?.boolValue == true
    }
}

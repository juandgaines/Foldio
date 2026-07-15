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
 * ADR-036 hygiene invariants.
 *
 * `Info.plist`'s `UIFileSharingEnabled` exposes the WHOLE `Documents` directory in Files, so
 * "nothing but Downloads lives there" is a security property, not tidiness — and it's the kind
 * that regresses silently the next time someone reaches for `NSDocumentDirectory`. Firefox needed
 * a migration *after* leaking a DB into Documents; this is the cheaper version of that lesson.
 *
 * Two environment facts shape every test here:
 *  - The test host's container is NOT a clean app container — simulator system daemons drop
 *    `AMDSQLite.db.0`, `com.apple.springboard.appLibrary` etc. into Documents. So invariants are
 *    asserted against Foldio-owned names or as deltas, never as "this directory is empty".
 *  - **The container persists across test runs.** Anything a previous (buggy) run created is still
 *    there on the next one, which would sit in a `before` snapshot and mask the very bug the delta
 *    is meant to catch. Every test therefore CLEANS the names it is about to assert on, so it
 *    measures what THIS run creates rather than what a previous one left behind.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class IosAppDirectoriesHygieneTest {

    private val manager = NSFileManager.defaultManager

    /**
     * THE invariant: exercising every store that writes durable state must add NOTHING to
     * Documents except `Downloads/`.
     */
    @Test
    fun exercising_the_stores_adds_nothing_to_documents_but_downloads() = runTest {
        IosAppDirectories.prepare()
        clearFoldioNamesIn(IosAppDirectories.documents())
        val before = entriesOf(IosAppDirectories.documents())

        exerciseEveryStore()

        assertEquals(
            emptySet(),
            entriesOf(IosAppDirectories.documents()) - before - IosAppDirectories.DOWNLOADS_DIR,
            "Documents is Files-exposed (UIFileSharingEnabled) — only Downloads may live there. " +
                "Route private state through IosAppDirectories.appSupport() and plaintext " +
                "through plaintextStaging().",
        )
    }

    /** Absolute regression guard for the exact artifacts ADR-036 moved out of Documents. */
    @Test
    fun no_private_artifact_is_reachable_under_documents() = runTest {
        IosAppDirectories.prepare()
        clearFoldioNamesIn(IosAppDirectories.documents())

        exerciseEveryStore()

        assertNoFoldioNamesIn(
            IosAppDirectories.documents(),
            "must not be under the Files-exposed Documents dir (ADR-036)",
        )
    }

    /**
     * The general net for the bug class that slipped the first review: a store hand-rolls
     * `URLForDirectory(NSApplicationSupportDirectory)` + `/foo` and quietly creates a directory
     * *beside* the bundle-id root instead of inside it. Nothing crashes; the data just lands
     * somewhere nothing else looks and no measurement counts.
     */
    @Test
    fun exercising_the_stores_creates_no_unscoped_app_support_dirs() = runTest {
        IosAppDirectories.prepare()
        val root = appSupportRoot()
        clearFoldioNamesIn(root)

        exerciseEveryStore()

        assertNoFoldioNamesIn(
            root,
            "must be nested inside the bundle-id root, not beside it — resolve it via " +
                "IosAppDirectories, never URLForDirectory",
        )
    }

    /**
     * Pins the export ciphertext dir's shape: scoped under the bundle-id root, excluded, no sibling.
     *
     * What guards the sibling-directory bug is NOT this test — it is that
     * [IosAppDirectories.exportCipher] is the single definition and the duplicate `CIPHER_DIR`
     * constant is gone, so divergence is structurally impossible rather than comment-enforced.
     * This test cannot reach `IosExportUrlSession.moveTempToCipherDir` (it needs a live
     * `URLSession` delegate), and it was verified to still pass with the hand-rolled path
     * reintroduced there — so do not read a green run as proof that writer is correct. That one is
     * device-gated (export a file over the network and assert no un-scoped sibling appears).
     */
    @Test
    fun export_cipher_is_scoped_under_app_support_with_no_unscoped_sibling() = runTest {
        IosAppDirectories.prepare()
        clearFoldioNamesIn(appSupportRoot())

        exerciseEveryStore()

        assertEquals(
            "${IosAppDirectories.appSupport()}/${IosAppDirectories.EXPORT_CIPHER_DIR}",
            IosAppDirectories.exportCipher(),
        )
        assertTrue(isBackupExcluded(IosAppDirectories.exportCipher()))
        assertTrue(
            !manager.fileExistsAtPath("${appSupportRoot()}/${IosAppDirectories.EXPORT_CIPHER_DIR}"),
            "an un-scoped Application Support/export_cipher sibling exists — some writer is " +
                "bypassing IosAppDirectories.exportCipher()",
        )
    }

    /**
     * Both roots must be backup-excluded. A `nil` resource value means "never set" — as much a
     * failure as `false`, and the likelier one, since the xattr lives on the directory inode and
     * vanishes silently if the dir is deleted and recreated.
     */
    @Test
    fun every_persistent_root_is_backup_excluded() {
        IosAppDirectories.prepare()

        listOf(
            IosAppDirectories.appSupport(),
            IosAppDirectories.downloads(),
            IosAppDirectories.exportCipher(),
        ).forEach { path ->
            assertTrue(isBackupExcluded(path), "$path is not excluded from backup")
        }
    }

    /**
     * Rule 4, the load-bearing one: delete-and-recreate silently drops the xattr, so `prepare()`
     * must re-assert it on EVERY launch rather than only on first create.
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
        val leftover = "${IosAppDirectories.plaintextStaging()}/leaked.txt"
        manager.createFileAtPath(leftover, contents = null, attributes = null)
        assertTrue(manager.fileExistsAtPath(leftover), "precondition: leftover staged")

        IosAppDirectories.prepare()

        assertTrue(!manager.fileExistsAtPath(leftover), "prepare() must sweep stale plaintext")
    }

    /**
     * Every store that writes durable state, driven through its real API — this is what makes the
     * assertions above measure real behaviour rather than restating the constants.
     */
    private suspend fun exerciseEveryStore() {
        val dispatchers = TestDispatcherProvider(UnconfinedTestDispatcher())

        val tempCipher = IosFileTempCipherStore(dispatchers)
        val handle = tempCipher.allocate("hygiene-upload")
        tempCipher.append(handle, ByteArray(8) { 1 })

        val downloadCache = IosFileDownloadCacheStore(dispatchers)
        downloadCache.write("hygiene-file", "v1", ByteArray(8) { 2 })
        downloadCache.appendPartial("hygiene-file", "v2", ByteArray(4) { 3 })
        manager.createFileAtPath(
            IosFileDownloadCacheStore.resumeDataPathFor("hygiene-file"),
            contents = null,
            attributes = null,
        )

        // Both export writers resolve through this one definition.
        manager.createFileAtPath(
            "${IosAppDirectories.exportCipher()}/hygiene-export.bin",
            contents = null,
            attributes = null,
        )
        manager.createFileAtPath(
            "${IosAppDirectories.plaintextStaging()}/secret.txt",
            contents = null,
            attributes = null,
        )

        tempCipher.delete(handle)
        downloadCache.delete("hygiene-file", "v1")
        downloadCache.deletePartial("hygiene-file", "v2")
    }

    private fun assertNoFoldioNamesIn(dir: String, why: String) {
        FOLDIO_PRIVATE_NAMES.forEach { name ->
            assertTrue(!manager.fileExistsAtPath("$dir/$name"), "$dir/$name $why")
        }
    }

    /** Removes residue from an earlier run so a `before` snapshot can't mask a live bug. */
    private fun clearFoldioNamesIn(dir: String) {
        FOLDIO_PRIVATE_NAMES.forEach { manager.removeItemAtPath("$dir/$it", error = null) }
    }

    /** Parent of the bundle-id root, i.e. `Library/Application Support/` itself. */
    private fun appSupportRoot(): String = IosAppDirectories.appSupport().substringBeforeLast('/')

    private fun entriesOf(dir: String): Set<String> =
        manager.contentsOfDirectoryAtPath(dir, error = null)
            .orEmpty()
            .mapNotNull { it as? String }
            .toSet()

    /** Reads the flag back rather than trusting the write. `nil` (never set) is a failure. */
    private fun isBackupExcluded(path: String): Boolean {
        val values = NSURL.fileURLWithPath(path)
            .resourceValuesForKeys(listOf(NSURLIsExcludedFromBackupKey), error = null)
        val excluded = values?.get(NSURLIsExcludedFromBackupKey)
        assertNotNull(excluded, "$path has no NSURLIsExcludedFromBackupKey value at all (never set)")
        return (excluded as? NSNumber)?.boolValue == true
    }

    private companion object {
        /** Foldio-owned names that must never appear in Documents or beside the bundle-id root. */
        val FOLDIO_PRIVATE_NAMES = listOf(
            "foldio.db",
            "foldio.db-wal",
            "foldio.db-shm",
            "foldio.db.key",
            "session.preferences_pb",
            "upload_temp_cipher",
            "download_cipher_cache",
            "external_edit_plaintext",
            "export_cipher",
        )
    }
}

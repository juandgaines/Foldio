package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.domain.coroutines.DispatcherProvider
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import platform.Foundation.NSFileManager
import platform.posix.SEEK_END
import platform.posix.SEEK_SET
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.fwrite
import platform.posix.size_t

/**
 * Shared layout for the App-Group "edit exchange" directory — the only channel
 * through which the main app and the `FoldioFileProvider` extension swap bytes
 * (ADR-030 Track B, File Provider). The Swift extension MUST use the SAME group
 * id, directory name, and file names + JSON field names (see [EditExchangeMeta]).
 *
 * Layout: `<appGroupContainer>/Documents/edit_exchange/<itemId>/{payload.bin, meta.json}`
 */
object EditExchangePaths {
    /** Must match the App Group capability on BOTH the app and extension targets. */
    const val GROUP_ID = "group.com.plcoding.foldio"
    const val EXCHANGE_DIR = "edit_exchange"
    const val PAYLOAD_FILE = "payload.bin"
    const val META_FILE = "meta.json"

    const val STATE_CLEAN = "CLEAN"
    const val STATE_DIRTY = "DIRTY"
}

/**
 * Metadata sidecar written next to `payload.bin`. Plain JSON with stable field
 * names so the Swift extension can read/write it without Kotlin serialization.
 *
 * - [state] is `CLEAN` when the main app stages the doc; the extension flips it
 *   to `DIRTY` in `modifyItem` after writing edited bytes back to `payload.bin`.
 * - [baseVersionId] is the OCC base (the version the editor opened).
 */
@Serializable
data class EditExchangeMeta(
    val itemId: String,
    val fileId: String,
    val baseVersionId: String,
    val displayName: String,
    val mimeType: String,
    val parentId: String? = null,
    val state: String = EditExchangePaths.STATE_CLEAN,
)

/**
 * App-Group-backed shuttle for the File Provider edit round-trip (ADR-030
 * Track B). The extension is a thin byte-shuttle; this store is the main-app
 * side that stages plaintext for an edit and drains the edited result.
 *
 * ## Graceful degradation before the App Group exists
 *
 * Until the App Group capability is configured on both targets (Xcode step,
 * Phase B1), `containerURLForSecurityApplicationGroupIdentifier` returns null.
 * Every method then no-ops / returns empty instead of throwing, so the app
 * keeps running and `IosExternalEditor` can fall back to the share-sheet
 * hand-off. [isAvailable] reports whether the container is reachable.
 *
 * File I/O mirrors [IosEditEnvelopeCacheStore] (POSIX `fopen`/`fwrite`/`fread`
 * + atomic temp→rename); no plaintext bytes are ever logged.
 */
@OptIn(ExperimentalForeignApi::class)
internal class IosEditExchangeStore(
    private val dispatchers: DispatcherProvider,
    private val logger: FoldioLogger,
) {

    private val json = Json { ignoreUnknownKeys = true }

    /** True when the App Group container is reachable (entitlement configured). */
    suspend fun isAvailable(): Boolean = withContext(dispatchers.io) { containerPath() != null }

    /**
     * Stages [plaintext] + [meta] (state=CLEAN) under `edit_exchange/<itemId>/`.
     * Returns the absolute payload path, or null if the App Group is unavailable.
     */
    suspend fun stage(meta: EditExchangeMeta, plaintext: ByteArray): String? =
        withContext(dispatchers.io) {
            val itemDir = ensureItemDir(meta.itemId) ?: return@withContext null
            writeAtomic("$itemDir/${EditExchangePaths.PAYLOAD_FILE}", plaintext)
            writeMeta(itemDir, meta.copy(state = EditExchangePaths.STATE_CLEAN))
            "$itemDir/${EditExchangePaths.PAYLOAD_FILE}"
        }

    /** All staged items currently marked DIRTY (edited, awaiting capture). */
    suspend fun listDirty(): List<EditExchangeMeta> = withContext(dispatchers.io) {
        val root = exchangeRoot() ?: return@withContext emptyList()
        val manager = NSFileManager.defaultManager
        val entries = manager.contentsOfDirectoryAtPath(root, error = null)
            ?.filterIsInstance<String>()
            ?: return@withContext emptyList()
        entries.mapNotNull { itemId -> readMeta(itemId) }
            .filter { it.state == EditExchangePaths.STATE_DIRTY }
    }

    suspend fun readMeta(itemId: String): EditExchangeMeta? = withContext(dispatchers.io) {
        val root = exchangeRoot() ?: return@withContext null
        val bytes = readAll("$root/$itemId/${EditExchangePaths.META_FILE}") ?: return@withContext null
        try {
            json.decodeFromString(EditExchangeMeta.serializer(), bytes.decodeToString())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(tag = TAG, message = "corrupt meta.json for $itemId — skipping", throwable = e)
            null
        }
    }

    suspend fun readPayload(itemId: String): ByteArray? = withContext(dispatchers.io) {
        val root = exchangeRoot() ?: return@withContext null
        readAll("$root/$itemId/${EditExchangePaths.PAYLOAD_FILE}")
    }

    /** Removes the whole `<itemId>/` exchange dir (after a successful capture). */
    suspend fun wipe(itemId: String): Unit = withContext(dispatchers.io + NonCancellable) {
        val root = exchangeRoot() ?: return@withContext
        NSFileManager.defaultManager.removeItemAtPath("$root/$itemId", null)
        Unit
    }

    // --- internals ---------------------------------------------------------

    private fun containerPath(): String? =
        NSFileManager.defaultManager
            .containerURLForSecurityApplicationGroupIdentifier(EditExchangePaths.GROUP_ID)
            ?.path

    private fun exchangeRoot(): String? {
        val container = containerPath() ?: return null
        return "$container/Documents/${EditExchangePaths.EXCHANGE_DIR}"
    }

    private fun ensureItemDir(itemId: String): String? {
        val root = exchangeRoot() ?: return null
        val dir = "$root/$itemId"
        val manager = NSFileManager.defaultManager
        if (!manager.fileExistsAtPath(dir)) {
            manager.createDirectoryAtPath(dir, withIntermediateDirectories = true, attributes = null, error = null)
        }
        return dir
    }

    private fun writeMeta(itemDir: String, meta: EditExchangeMeta) {
        val bytes = json.encodeToString(EditExchangeMeta.serializer(), meta).encodeToByteArray()
        writeAtomic("$itemDir/${EditExchangePaths.META_FILE}", bytes)
    }

    private fun writeAtomic(path: String, bytes: ByteArray) {
        val tmp = "$path.tmp"
        val manager = NSFileManager.defaultManager
        if (manager.fileExistsAtPath(tmp)) manager.removeItemAtPath(tmp, null)
        manager.createFileAtPath(tmp, contents = null, attributes = null)
        if (bytes.isNotEmpty()) {
            val file = fopen(tmp, "wb") ?: error("Could not open for write: $tmp")
            try {
                bytes.usePinned { pinned ->
                    val written = fwrite(pinned.addressOf(0), 1.convert<size_t>(), bytes.size.convert<size_t>(), file)
                    require(written.toInt() == bytes.size) { "short write to $tmp: $written/${bytes.size}" }
                }
            } finally {
                fclose(file)
            }
        }
        require(platform.posix.rename(tmp, path) == 0) { "atomic rename failed: $tmp -> $path" }
    }

    private fun readAll(path: String): ByteArray? {
        if (!NSFileManager.defaultManager.fileExistsAtPath(path)) return null
        val file = fopen(path, "rb") ?: return null
        try {
            fseek(file, 0L.convert(), SEEK_END)
            val length = ftell(file)
            fseek(file, 0L.convert(), SEEK_SET)
            if (length < 0L) return null
            require(length <= Int.MAX_VALUE.toLong()) { "exchange file too large: $length at $path" }
            val intLength = length.toInt()
            if (intLength == 0) return ByteArray(0)
            val out = ByteArray(intLength)
            val read = out.usePinned { pinned ->
                fread(pinned.addressOf(0), 1.convert<size_t>(), intLength.convert<size_t>(), file)
            }
            require(read.toInt() == intLength) { "short read from $path: $read/$intLength" }
            return out
        } finally {
            fclose(file)
        }
    }

    private companion object {
        const val TAG = "EditExchange"
    }
}

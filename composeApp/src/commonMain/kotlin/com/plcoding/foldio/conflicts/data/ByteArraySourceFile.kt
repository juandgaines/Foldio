package com.plcoding.foldio.conflicts.data

import com.plcoding.foldio.upload.domain.SourceFile

/**
 * In-memory [SourceFile] backed by a fixed `ByteArray`. Used by the W5'
 * Keep-Both + Save-as-new orchestrations: the user's "mine" plaintext is
 * recovered via `FileContentResolver.loadPlaintext()` (which returns a
 * `ByteArray`) and immediately handed to `UploadRepository.upload()` for
 * a brand-new upload session. There's no on-disk plaintext bridge — the
 * upload pipeline encrypts straight from these bytes into the chunk loop.
 *
 * Lives in `conflicts.data` (not `core` or `upload`) because this is the
 * only consumer; if it grows a second caller it can move into
 * `upload.domain` and pick up a test fixture in commonTest.
 *
 * NOT for general use — `FileContentResolver.loadPlaintext` keeps the whole
 * envelope in memory, so this only fits within R5.4's existing memory
 * envelope (entire plaintext fits in heap). For file sizes that approach
 * the device's memory ceiling we'd need to stream through a temp file like
 * the External-Edit flow does. That's tracked as future work — v1 KEEP_BOTH
 * is fine with the existing constraint.
 */
internal class ByteArraySourceFile(
    private val bytes: ByteArray,
    override val displayName: String,
    override val mimeType: String,
) : SourceFile {

    override val length: Long = bytes.size.toLong()

    override suspend fun readChunk(offset: Long, length: Int): ByteArray {
        val off = offset.toInt()
        require(off >= 0 && off.toLong() <= bytes.size) {
            "offset $offset out of range [0, ${bytes.size}]"
        }
        val end = minOf(off + length, bytes.size)
        return bytes.copyOfRange(off, end)
    }

    override fun close() {
        // No-op — bytes live on the heap; GC frees them when this instance
        // is no longer referenced. The upload pipeline's caller scope drops
        // the SourceFile reference once enqueue returns.
    }
}
